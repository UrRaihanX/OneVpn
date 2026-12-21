package com.urraihanx.onevpn.vpn

import android.content.Context
import com.urraihanx.onevpn.data.AppLog
import com.urraihanx.onevpn.data.ConfigTools
import com.urraihanx.onevpn.data.Server
import com.urraihanx.onevpn.data.SplitMode
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayInputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * WireGuard backend using the official userspace [GoBackend]. The backend's own
 * VpnService carries the tunnel; the foreground notification comes from
 * [StatusService], which the controller starts for WireGuard sessions.
 */
class WireGuardEngine(
    context: Context,
    private val scope: CoroutineScope,
) : VpnEngine {

    private val appContext = context.applicationContext
    private val backend = GoBackend(appContext)

    private val tunnel = object : Tunnel {
        override fun getName(): String = TUNNEL_NAME

        // State is tracked through setState() results and polling.
        override fun onStateChange(newState: Tunnel.State) = Unit
    }

    private val _events = MutableSharedFlow<EngineEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: SharedFlow<EngineEvent> = _events.asSharedFlow()

    /** Serializes start and stop so a stop never races a tunnel that is still coming up. */
    private val lock = Mutex()

    @Volatile private var running = false
    @Volatile private var stopRequested = false
    private var statsJob: Job? = null

    override fun start(server: Server, config: String, username: String, password: String, options: TunnelOptions) {
        // Validate synchronously so a bad profile reports through the caller.
        val parsed: Config = try {
            val text = ConfigTools.applyWireGuardTunnel(config, options)
            Config.parse(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))
        } catch (e: Exception) {
            throw IllegalArgumentException("Could not read the WireGuard configuration: ${e.message}")
        }
        AppLog.i(
            "WireGuard",
            "start: lan=${options.allowLan} blockV6=${options.blockIpv6} mtu=${options.mtu} dns=${options.dns}",
        )
        stopRequested = false
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                try {
                    _events.tryEmit(EngineEvent.StageChanged(Stage.CONNECTING, "Opening WireGuard tunnel"))
                    backend.setState(tunnel, Tunnel.State.UP, parsed)
                    if (stopRequested) {
                        runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
                        _events.tryEmit(EngineEvent.StageChanged(Stage.IDLE, "", intended = true))
                        return@withLock
                    }
                    val selfExcludedFromTunnel = options.splitActive &&
                        options.splitMode == SplitMode.ONLY &&
                        appContext.packageName !in options.splitApps
                    if (selfExcludedFromTunnel) {
                        // In ONLY split-tunnel mode, sockets opened by OneVPN bypass the tunnel,
                        // so probing external IPs would leak outside the VPN and never increment rx.
                        AppLog.i("WireGuard", "Skipping active handshake probe in ONLY split-tunnel mode")
                        if (backend.getState(tunnel) != Tunnel.State.UP) {
                            running = false
                            _events.tryEmit(EngineEvent.Failure("WireGuard tunnel did not come up.", ErrorKind.OTHER))
                            _events.tryEmit(EngineEvent.StageChanged(Stage.IDLE, "", intended = false))
                            return@withLock
                        }
                    } else {
                        _events.tryEmit(EngineEvent.StageChanged(Stage.AUTHENTICATING, "Verifying WireGuard handshake"))
                        // Generate outbound traffic so the peer can respond and establish its handshake.
                        listOf("1.1.1.1", "8.8.8.8", "9.9.9.9").forEach { host ->
                            runCatching {
                                Socket().use { socket ->
                                    socket.connect(InetSocketAddress(host, 443), 900)
                                }
                            }
                        }
                        val deadline = System.nanoTime() +
                            options.connectTimeoutSec.coerceIn(8, 30) * 1_000_000_000L
                        var received = false
                        while (!stopRequested && System.nanoTime() < deadline) {
                            if (backend.getStatistics(tunnel).totalRx() > 0L) {
                                received = true
                                break
                            }
                            delay(500)
                        }
                        if (stopRequested) {
                            runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
                            _events.tryEmit(EngineEvent.StageChanged(Stage.IDLE, "", intended = true))
                            return@withLock
                        }
                        if (!received) {
                            runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
                            running = false
                            _events.tryEmit(EngineEvent.Failure("WireGuard handshake timed out. No inbound tunnel traffic was received.", ErrorKind.TIMEOUT))
                            _events.tryEmit(EngineEvent.StageChanged(Stage.IDLE, "", intended = false))
                            return@withLock
                        }
                    }
                    running = true
                    _events.tryEmit(EngineEvent.StageChanged(Stage.CONNECTED, "Traffic is going through the tunnel"))
                    startStats()
                } catch (e: Exception) {
                    running = false
                    val text = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                    AppLog.e("WireGuard", "tunnel failed", e)
                    _events.tryEmit(EngineEvent.Failure("WireGuard failed: $text", ErrorKind.OTHER))
                    _events.tryEmit(EngineEvent.StageChanged(Stage.IDLE, "", intended = stopRequested))
                }
            }
        }
    }

    override fun stop() {
        stopRequested = true
        _events.tryEmit(EngineEvent.StageChanged(Stage.DISCONNECTING, "Closing tunnel"))
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                statsJob?.cancel()
                statsJob = null
                runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
                running = false
                _events.tryEmit(EngineEvent.StageChanged(Stage.IDLE, "", intended = true))
            }
        }
    }

    /** Polls byte counters once a second and notices a tunnel that went down by itself. */
    private fun startStats() {
        statsJob?.cancel()
        statsJob = scope.launch(Dispatchers.IO) {
            var prevIn = 0L
            var prevOut = 0L
            while (isActive && running) {
                delay(1000)
                try {
                    val stats = backend.getStatistics(tunnel)
                    val rx = stats.totalRx()
                    val tx = stats.totalTx()
                    _events.tryEmit(
                        EngineEvent.Traffic(
                            totalIn = rx,
                            totalOut = tx,
                            speedIn = (rx - prevIn).coerceAtLeast(0),
                            speedOut = (tx - prevOut).coerceAtLeast(0),
                        ),
                    )
                    prevIn = rx
                    prevOut = tx
                    if (!stopRequested && backend.getState(tunnel) == Tunnel.State.DOWN) {
                        running = false
                        _events.tryEmit(EngineEvent.StageChanged(Stage.IDLE, "", intended = false))
                        return@launch
                    }
                } catch (e: Exception) {
                    // Transient backend error; the next tick retries.
                }
            }
        }
    }

    private companion object {
        const val TUNNEL_NAME = "onevpn"
    }
}
