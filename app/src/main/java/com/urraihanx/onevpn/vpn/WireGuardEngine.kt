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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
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
import java.util.concurrent.atomic.AtomicLong

/**
 * WireGuard backend using the official userspace [GoBackend]. The backend's own
 * VpnService carries the tunnel; the foreground notification comes from
 * [StatusService], which the controller starts for WireGuard sessions.
 */
class WireGuardEngine(
    context: Context,
    private val scope: CoroutineScope,
    private val shouldPollFast: () -> Boolean = { true },
) : VpnEngine {

    private val appContext = context.applicationContext
    private val backend = GoBackend(appContext)

    private val tunnel = object : Tunnel {
        override fun getName(): String = TUNNEL_NAME

        override fun onStateChange(newState: Tunnel.State) {
            if (newState == Tunnel.State.DOWN && running && sessionGen.get() == activeGen) {
                running = false
                statsJob?.cancel()
                statsJob = null
                AppLog.i("WireGuard", "Tunnel went down unexpectedly (onStateChange)")
                _events.tryEmit(EngineEvent.StageChanged(Stage.IDLE, "", intended = false))
            }
        }
    }

    private val _events = MutableSharedFlow<EngineEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: SharedFlow<EngineEvent> = _events.asSharedFlow()

    /** Serializes start and stop so a stop never races a tunnel that is still coming up. */
    private val lock = Mutex()
    private val sessionGen = AtomicLong(0L)

    @Volatile private var running = false
    @Volatile private var activeGen = 0L
    private var statsJob: Job? = null

    override fun start(server: Server, config: String, username: String, password: String, options: TunnelOptions) {
        val effectiveOptions = if (options.splitActive) {
            val pm = appContext.packageManager
            val installed = options.splitApps.filterTo(linkedSetOf()) { pkg ->
                runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
            }
            options.copy(splitApps = installed)
        } else options

        // Validate synchronously so a bad profile reports through the caller.
        val parsed: Config = try {
            val text = ConfigTools.applyWireGuardTunnel(config, effectiveOptions)
            Config.parse(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))
        } catch (e: Exception) {
            throw IllegalArgumentException("Could not read the WireGuard configuration: ${e.message}")
        }
        AppLog.i(
            "WireGuard",
            "start: lan=${effectiveOptions.allowLan} blockV6=${effectiveOptions.blockIpv6} mtu=${effectiveOptions.mtu} dns=${effectiveOptions.dns}",
        )
        val myGen = sessionGen.incrementAndGet()
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                if (sessionGen.get() != myGen) return@withLock
                try {
                    _events.tryEmit(EngineEvent.StageChanged(Stage.CONNECTING, "Opening WireGuard tunnel"))
                    backend.setState(tunnel, Tunnel.State.UP, parsed)
                    if (sessionGen.get() != myGen) {
                        runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
                        return@withLock
                    }
                    val selfExcludedFromTunnel = options.splitActive && (
                        (options.splitMode == SplitMode.ONLY && appContext.packageName !in options.splitApps) ||
                            (options.splitMode == SplitMode.BYPASS && appContext.packageName in options.splitApps)
                        )
                    if (selfExcludedFromTunnel) {
                        // When OneVPN itself bypasses the tunnel (ONLY without self, or BYPASS with self),
                        // probing external IPs would leak outside the VPN and never increment rx.
                        AppLog.i("WireGuard", "Skipping active handshake probe (self excluded in ${options.splitMode})")
                        if (backend.getState(tunnel) != Tunnel.State.UP) {
                            running = false
                            _events.tryEmit(EngineEvent.Failure("WireGuard tunnel did not come up.", ErrorKind.OTHER))
                            _events.tryEmit(EngineEvent.StageChanged(Stage.IDLE, "", intended = false))
                            return@withLock
                        }
                    } else {
                        _events.tryEmit(EngineEvent.StageChanged(Stage.AUTHENTICATING, "Verifying WireGuard handshake"))
                        val deadline = System.nanoTime() +
                            options.connectTimeoutSec.coerceIn(8, 30) * 1_000_000_000L
                        var received = false
                        var nextProbeAt = 0L
                        while (sessionGen.get() == myGen && System.nanoTime() < deadline) {
                            val now = System.nanoTime()
                            if (now >= nextProbeAt) {
                                nextProbeAt = now + PROBE_RETRY_INTERVAL_NS
                                triggerHandshakeProbes()
                            }
                            if (backend.getStatistics(tunnel).totalRx() > 0L) {
                                received = true
                                break
                            }
                            delay(500)
                        }
                        if (sessionGen.get() != myGen) {
                            runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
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
                    activeGen = myGen
                    running = true
                    _events.tryEmit(EngineEvent.StageChanged(Stage.CONNECTED, "Traffic is going through the tunnel"))
                    startStats(myGen)
                } catch (e: Exception) {
                    running = false
                    val cancelled = sessionGen.get() != myGen
                    val text = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                    AppLog.e("WireGuard", "tunnel failed", e)
                    if (!cancelled) {
                        _events.tryEmit(EngineEvent.Failure("WireGuard failed: $text", ErrorKind.OTHER))
                        _events.tryEmit(EngineEvent.StageChanged(Stage.IDLE, "", intended = false))
                    }
                }
            }
        }
    }

    override fun stop() {
        val stopGen = sessionGen.incrementAndGet()
        _events.tryEmit(EngineEvent.StageChanged(Stage.DISCONNECTING, "Closing tunnel"))
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                if (sessionGen.get() != stopGen) return@withLock
                statsJob?.cancel()
                statsJob = null
                runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
                running = false
                _events.tryEmit(EngineEvent.StageChanged(Stage.IDLE, "", intended = true))
            }
        }
    }

    /** Fires parallel outbound TCP probes so the peer answers and completes the WireGuard handshake. */
    private suspend fun triggerHandshakeProbes() = coroutineScope {
        PROBE_HOSTS.map { host ->
            async(Dispatchers.IO) {
                runCatching {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(host, 443), PROBE_TIMEOUT_MS)
                    }
                }
            }
        }.awaitAll()
    }

    /** Polls byte counters (1s when visible or live speed notification is on, 5s otherwise) and guards against silent drops. */
    private fun startStats(myGen: Long) {
        statsJob?.cancel()
        statsJob = scope.launch(Dispatchers.IO) {
            var prevIn = 0L
            var prevOut = 0L
            while (isActive && running && sessionGen.get() == myGen) {
                val intervalMs = if (shouldPollFast()) STATS_FAST_MS else STATS_IDLE_MS
                delay(intervalMs)
                if (sessionGen.get() != myGen) break
                try {
                    val stats = backend.getStatistics(tunnel)
                    val rx = stats.totalRx()
                    val tx = stats.totalTx()
                    val sec = (intervalMs / 1000L).coerceAtLeast(1L)
                    _events.tryEmit(
                        EngineEvent.Traffic(
                            totalIn = rx,
                            totalOut = tx,
                            speedIn = ((rx - prevIn) / sec).coerceAtLeast(0),
                            speedOut = ((tx - prevOut) / sec).coerceAtLeast(0),
                        ),
                    )
                    prevIn = rx
                    prevOut = tx
                    if (sessionGen.get() == myGen && backend.getState(tunnel) == Tunnel.State.DOWN) {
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
        val PROBE_HOSTS = listOf("1.1.1.1", "8.8.8.8", "9.9.9.9")
        const val PROBE_TIMEOUT_MS = 900
        const val PROBE_RETRY_INTERVAL_NS = 2_500_000_000L
        const val STATS_FAST_MS = 1_000L
        const val STATS_IDLE_MS = 5_000L
    }
}
