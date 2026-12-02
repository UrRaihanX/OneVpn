package com.urraihanx.onevpn.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.urraihanx.onevpn.data.ConfigTools
import com.urraihanx.onevpn.data.HistoryStore
import com.urraihanx.onevpn.data.Server
import com.urraihanx.onevpn.data.SessionRecord
import com.urraihanx.onevpn.data.ServerRepository
import com.urraihanx.onevpn.data.Settings
import com.urraihanx.onevpn.data.VpnType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class VpnUiState(
    val stage: Stage = Stage.IDLE,
    val detail: String = "",
    val server: Server? = null,
    val error: String? = null,
    val errorKind: ErrorKind = ErrorKind.NONE,
    val connectedAtMs: Long = 0L,
    val bytesIn: Long = 0L,
    val bytesOut: Long = 0L,
    val speedIn: Long = 0L,
    val speedOut: Long = 0L,
    val speedInHistory: List<Long> = emptyList(),
    val speedOutHistory: List<Long> = emptyList(),
) {
    val isConnected: Boolean get() = stage == Stage.CONNECTED
    val isIdle: Boolean get() = stage == Stage.IDLE
    val isBusy: Boolean get() = stage != Stage.IDLE && stage != Stage.CONNECTED
}

/**
 * Single entry point for both protocols. Owns the 25 second connect timeout,
 * auto-reconnect, session stats and the hand-off of the VPN permission dialog
 * to the Activity. Must be created on the main thread; [scope] must run on Main.
 */
class VpnController(
    private val app: Context,
    private val repo: ServerRepository,
    private val settings: Settings,
    private val history: HistoryStore,
    private val scope: CoroutineScope,
) {
    private val openVpn = OpenVpnEngine(app)
    private val wireGuard = WireGuardEngine(app, scope)

    private val _state = MutableStateFlow(VpnUiState())
    val state: StateFlow<VpnUiState> = _state.asStateFlow()

    /** Emits the system VPN permission intent. The Activity launches it and calls [onPermissionResult]. */
    private val _permissionRequests = MutableSharedFlow<Intent>(extraBufferCapacity = 1)
    val permissionRequests: SharedFlow<Intent> = _permissionRequests.asSharedFlow()

    private class Pending(val server: Server, val config: String)

    private val connectLock = Mutex()
    private var active: VpnEngine? = null
    private var pending: Pending? = null
    private var connectJob: Job? = null
    private var timeoutJob: Job? = null
    private var retryJob: Job? = null
    private var userStopped = false
    private var autoRetries = 0
    private var connectedAt = 0L

    /** Auto-reconnect only runs while the app is on screen, so Disconnect in a notification is never overridden. */
    @Volatile var appInForeground = true

    init {
        scope.launch { openVpn.events.collect { onEvent(openVpn, it) } }
        scope.launch { wireGuard.events.collect { onEvent(wireGuard, it) } }
    }

    // ---- public API -------------------------------------------------------

    fun connect(server: Server) {
        connectJob?.cancel()
        connectJob = scope.launch { doConnect(server, isAutoRetry = false) }
    }

    fun toggle(server: Server?) {
        val s = _state.value
        when {
            s.stage != Stage.IDLE -> disconnect()
            server != null -> connect(server)
        }
    }

    fun disconnect() {
        userStopped = true
        retryJob?.cancel()
        cancelTimeout()
        connectJob?.cancel()
        pending = null
        val engine = active
        if (engine == null) {
            _state.update { it.reset() }
            return
        }
        _state.update { it.copy(stage = Stage.DISCONNECTING, detail = "Closing tunnel") }
        engine.stop()
    }

    /** Drops the current tunnel and connects again, so changed settings (DNS, split tunneling) apply. */
    fun reconnect() {
        val server = _state.value.server ?: return
        connectJob?.cancel()
        connectJob = scope.launch { doConnect(server, isAutoRetry = false) }
    }

    fun dismissError() {
        _state.update { it.copy(error = null, errorKind = ErrorKind.NONE) }
    }

    /** Answer to a request on [permissionRequests]. */
    fun onPermissionResult(granted: Boolean) {
        val p = pending ?: return
        pending = null
        if (!granted) {
            fail("VPN permission was declined.", ErrorKind.PERMISSION)
            _state.update { it.reset(keepError = true) }
            return
        }
        startTimeout()
        scope.launch { launchEngine(p.server, p.config) }
    }

    // ---- connect flow -----------------------------------------------------

    private suspend fun doConnect(server: Server, isAutoRetry: Boolean) {
        connectLock.withLock {
            retryJob?.cancel()
            if (_state.value.stage != Stage.IDLE) {
                active?.stop()
                waitUntilIdle()
            }
            userStopped = false
            if (!isAutoRetry) autoRetries = 0
            settings.update { it.copy(selectedId = server.id) }
            _state.update {
                VpnUiState(stage = Stage.PREPARING, detail = "Preparing profile", server = server)
            }
            startTimeout()

            val raw = try {
                repo.fetchConfig(server)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                cancelTimeout()
                fail(e.message ?: "Could not load the server profile.", ErrorKind.OTHER)
                _state.update { it.reset(keepError = true) }
                return@withLock
            }
            val config = raw

            val permission = VpnService.prepare(app)
            if (permission != null) {
                // The timer must not run while the system dialog is open.
                cancelTimeout()
                pending = Pending(server, config)
                _state.update { it.copy(detail = "Waiting for VPN permission") }
                _permissionRequests.tryEmit(permission)
                return@withLock
            }
            launchEngine(server, config)
        }
    }

    private suspend fun waitUntilIdle() {
        var waited = 0
        while (_state.value.stage != Stage.IDLE && waited < 4000) {
            delay(100)
            waited += 100
        }
        delay(250)
    }

    private fun launchEngine(server: Server, config: String) {
        val engine: VpnEngine = if (server.vpnType == VpnType.WIREGUARD) wireGuard else openVpn
        active = engine
        if (server.vpnType == VpnType.WIREGUARD) StatusService.start(app)

        val (user, pass) = credentialsFor(server, config)
        try {
            val prefs = settings.prefs.value
            engine.start(
                server, config, user, pass,
                TunnelOptions(
                    dns = prefs.dnsServers(),
                    splitMode = prefs.splitMode,
                    splitApps = prefs.splitApps,
                ),
            )
        } catch (e: Exception) {
            cancelTimeout()
            active = null
            StatusService.stop(app)
            fail(e.message ?: "Could not start the VPN.", ErrorKind.OTHER)
            _state.update { it.reset(keepError = true) }
        }
    }

    private fun credentialsFor(server: Server, config: String): Pair<String, String> {
        if (server.vpnType != VpnType.OPENVPN || !ConfigTools.requiresAuthUserPass(config)) return "" to ""
        // Public VPNGate servers accept vpn/vpn; the server JSON carries the same values.
        return server.username.ifEmpty { "vpn" } to server.password.ifEmpty { "vpn" }
    }

    // ---- engine events ----------------------------------------------------

    private fun onEvent(engine: VpnEngine, event: EngineEvent) {
        if (engine !== active) {
            // A tunnel the OpenVPN service restarted on its own after the process was killed.
            val adopt = active == null && engine === openVpn &&
                event is EngineEvent.StageChanged && event.stage != Stage.IDLE
            if (!adopt) return
            active = engine
            userStopped = false
        }
        when (event) {
            is EngineEvent.StageChanged -> onStage(engine, event)
            is EngineEvent.Traffic -> onTraffic(event)
            is EngineEvent.Failure -> {
                if (!userStopped || event.kind == ErrorKind.AUTH) {
                    _state.update { it.copy(error = event.message, errorKind = event.kind) }
                }
            }
        }
    }

    private fun onStage(engine: VpnEngine, event: EngineEvent.StageChanged) {
        val prev = _state.value
        when (event.stage) {
            Stage.CONNECTED -> {
                cancelTimeout()
                retryJob?.cancel()
                connectedAt = System.currentTimeMillis()
                _state.update {
                    it.copy(
                        stage = Stage.CONNECTED,
                        detail = event.detail,
                        connectedAtMs = connectedAt,
                        error = null,
                        errorKind = ErrorKind.NONE,
                        bytesIn = 0, bytesOut = 0, speedIn = 0, speedOut = 0,
                        speedInHistory = emptyList(), speedOutHistory = emptyList(),
                    )
                }
            }
            Stage.IDLE -> {
                cancelTimeout()
                val wasConnected = prev.stage == Stage.CONNECTED
                val lasted = if (connectedAt > 0) System.currentTimeMillis() - connectedAt else 0L
                val startedAt = connectedAt
                connectedAt = 0L
                if (lasted >= STABLE_SESSION_MS) autoRetries = 0
                val server = prev.server
                if (wasConnected && server != null && lasted >= MIN_RECORDED_MS) {
                    history.add(
                        SessionRecord(
                            serverName = server.name,
                            country = server.country,
                            flag = server.flag,
                            type = server.type,
                            startedAtMs = startedAt,
                            durationSec = lasted / 1000,
                            bytesIn = prev.bytesIn,
                            bytesOut = prev.bytesOut,
                        ),
                    )
                }
                if (engine === wireGuard) StatusService.stop(app)
                active = null
                _state.update { it.reset(keepError = true, keepServer = true) }
                maybeAutoReconnect(server, wasConnected, event.intended)
            }
            else -> {
                // Late engine chatter after the user pressed Disconnect.
                if (prev.stage == Stage.DISCONNECTING && event.stage != Stage.DISCONNECTING) return
                _state.update { it.copy(stage = event.stage, detail = event.detail) }
            }
        }
    }

    private fun onTraffic(t: EngineEvent.Traffic) {
        _state.update {
            if (it.stage != Stage.CONNECTED) return@update it
            it.copy(
                bytesIn = t.totalIn,
                bytesOut = t.totalOut,
                speedIn = t.speedIn,
                speedOut = t.speedOut,
                speedInHistory = (it.speedInHistory + t.speedIn).takeLast(HISTORY_LEN),
                speedOutHistory = (it.speedOutHistory + t.speedOut).takeLast(HISTORY_LEN),
            )
        }
    }

    // ---- timeout and auto-reconnect ---------------------------------------

    private fun startTimeout() {
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(CONNECT_TIMEOUT_MS)
            val stage = _state.value.stage
            if (stage != Stage.CONNECTED && stage != Stage.IDLE) {
                userStopped = true
                fail("Connection timed out. Please try another server.", ErrorKind.TIMEOUT)
                val engine = active
                if (engine == null) {
                    _state.update { it.reset(keepError = true) }
                } else {
                    _state.update { it.copy(stage = Stage.DISCONNECTING, detail = "Closing tunnel") }
                    engine.stop()
                }
            }
        }
    }

    private fun cancelTimeout() {
        timeoutJob?.cancel()
        timeoutJob = null
    }

    private fun maybeAutoReconnect(server: Server?, wasConnected: Boolean, intended: Boolean) {
        if (!wasConnected || userStopped || intended || server == null) return
        if (!settings.prefs.value.autoReconnect || !appInForeground) return
        val kind = _state.value.errorKind
        if (kind == ErrorKind.AUTH || kind == ErrorKind.PERMISSION) return
        if (autoRetries >= MAX_AUTO_RETRIES) {
            fail("The connection keeps dropping. Try another server.", ErrorKind.OTHER)
            return
        }
        autoRetries++
        val delayMs = 2000L * autoRetries
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(delayMs)
            if (userStopped || _state.value.stage != Stage.IDLE) return@launch
            connectJob?.cancel()
            // Not a child of retryJob: doConnect cancels retryJob itself.
            connectJob = scope.launch { doConnect(server, isAutoRetry = true) }
        }
    }

    // ---- helpers ----------------------------------------------------------

    private fun fail(message: String, kind: ErrorKind) {
        _state.update { it.copy(error = message, errorKind = kind) }
    }

    private fun VpnUiState.reset(keepError: Boolean = false, keepServer: Boolean = true): VpnUiState =
        VpnUiState(
            stage = Stage.IDLE,
            server = if (keepServer) server else null,
            error = if (keepError) error else null,
            errorKind = if (keepError) errorKind else ErrorKind.NONE,
        )

    private companion object {
        const val CONNECT_TIMEOUT_MS = 25_000L
        const val MAX_AUTO_RETRIES = 3
        const val STABLE_SESSION_MS = 120_000L
        const val MIN_RECORDED_MS = 3_000L
        const val HISTORY_LEN = 60
    }
}
