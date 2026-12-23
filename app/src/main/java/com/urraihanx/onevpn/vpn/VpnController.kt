package com.urraihanx.onevpn.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.AppLog
import com.urraihanx.onevpn.data.ConfigTools
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.ServerPicker
import com.urraihanx.onevpn.data.Server
import com.urraihanx.onevpn.data.ServerRepository
import com.urraihanx.onevpn.data.Settings
import com.urraihanx.onevpn.data.VpnType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
 * Single entry point for both protocols. Owns the connect timeout (a setting),
 * auto-reconnect, the app-level kill switch, session stats and the hand-off of the
 * VPN permission dialog to the Activity. Must be created on the main thread; [scope] must run on Main.
 */
class VpnController(
    private val app: Context,
    private val repo: ServerRepository,
    private val settings: Settings,
    private val scope: CoroutineScope,
    private val picker: ServerPicker,
) {
    private val openVpn = OpenVpnEngine(app)
    private val wireGuard = WireGuardEngine(
        context = app,
        scope = scope,
        shouldPollFast = { appInForeground || settings.current.liveSpeedNotification },
    )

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
    private var switching = false
    private var timedOut = false
    private val failedServerIds = linkedSetOf<String>()
    private var failoverAttempts = 0
    private var autoRetries = 0
    private val authRetriesByServer = HashMap<String, Int>()
    private var connectedAt = 0L
    private var switchJob: Job? = null

    /** The tunnel dropped while the phone had no network; reconnect as soon as one is back. */
    private var awaitingNetwork = false

    /** An auto-connect (launch, tile, shortcut) that found no reachable server, usually because the network was not up yet. */
    private var preferredRetry: String? = null

    /** Updated by [NetworkWatcher]. */
    @Volatile var underlyingOnline = true

    /** Used to keep status alerts for when the app is not on screen. */
    @Volatile var appInForeground = true

    init {
        scope.launch { openVpn.events.collect { onEvent(openVpn, it) } }
        scope.launch { wireGuard.events.collect { onEvent(wireGuard, it) } }
    }

    // ---- public API -------------------------------------------------------

    fun connect(server: Server) {
        pending = null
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
        switching = false
        timedOut = false
        failedServerIds.clear()
        authRetriesByServer.clear()
        failoverAttempts = 0
        awaitingNetwork = false
        preferredRetry = null
        switchJob?.cancel()
        KillSwitchService.stop(app)
        retryJob?.cancel()
        cancelTimeout()
        connectJob?.cancel()
        pending = null
        val engine = active
        if (engine == null) {
            _state.update { it.reset() }
            return
        }
        _state.update { it.copy(stage = Stage.DISCONNECTING, detail = app.getString(R.string.detail_closing_tunnel)) }
        engine.stop()
    }

    /** Drops the current tunnel and connects again, so changed settings (DNS, split tunneling) apply. */
    fun reconnect() {
        val server = _state.value.server ?: return
        pending = null
        connectJob?.cancel()
        connectJob = scope.launch { doConnect(server, isAutoRetry = false) }
    }

    /**
     * Connects to the last used server, or picks one with Smart Server Selection.
     * Used by launch, the Quick Settings tile, and the app shortcut. When [allowPrompt] is false and the
     * VPN permission is still missing, it reports that instead of opening a dialog nobody can see.
     */
    fun connectPreferred(reason: String, allowPrompt: Boolean = true) {
        if (_state.value.stage != Stage.IDLE) return
        AppLog.i(TAG, "Auto-connect: $reason")
        connectJob?.cancel()
        connectJob = scope.launch {
            val server = withContext(Dispatchers.IO) { picker.lastUsed() } ?: picker.pickBest()?.server
            if (server == null) {
                preferredRetry = if (allowPrompt) null else reason
                fail(app.getString(R.string.err_no_reachable_server), ErrorKind.OTHER)
                return@launch
            }
            preferredRetry = null
            doConnect(server, isAutoRetry = false, allowPrompt = allowPrompt)
        }
    }

    /** Stops the blackhole interface without touching the tunnel. */
    fun releaseKillSwitch() = KillSwitchService.stop(app)

    /** The real network is gone. */
    fun onNetworkLost() {
        underlyingOnline = false
    }

    /** A real network is available again after none. */
    fun onNetworkBack() {
        underlyingOnline = true
        scope.launch {
            preferredRetry?.let { reason ->
                preferredRetry = null
                connectPreferred(reason, allowPrompt = false)
                return@launch
            }
            val server = _state.value.server ?: return@launch
            if (awaitingNetwork && !userStopped && _state.value.stage == Stage.IDLE) {
                awaitingNetwork = false
                autoRetries = 0
                AppLog.i(TAG, "Network is back, reconnecting")
                connectJob?.cancel()
                connectJob = scope.launch { doConnect(server, isAutoRetry = true) }
            }
        }
    }

    /** Wi-Fi to mobile data or the reverse. A tunnel built on the old network is rebuilt. */
    fun onNetworkSwitched() {
        underlyingOnline = true
        scope.launch {
            val s = _state.value
            if (!settings.current.autoReconnect || userStopped) return@launch
            if (s.stage != Stage.CONNECTED && s.stage != Stage.RECONNECTING) return@launch
            val server = s.server ?: return@launch
            switchJob?.cancel()
            switchJob = scope.launch {
                delay(NETWORK_SETTLE_MS)
                val now = _state.value.stage
                if (userStopped || (now != Stage.CONNECTED && now != Stage.RECONNECTING)) return@launch
                AppLog.i(TAG, "Rebuilding the tunnel after a network switch")
                connectJob?.cancel()
                connectJob = scope.launch { doConnect(server, isAutoRetry = true) }
            }
        }
    }

    fun dismissError() {
        _state.update { it.copy(error = null, errorKind = ErrorKind.NONE) }
    }

    /** Answer to a request on [permissionRequests]. */
    fun onPermissionResult(granted: Boolean) {
        val p = pending ?: return
        pending = null
        if (!granted) {
            fail(app.getString(R.string.err_vpn_permission_declined), ErrorKind.PERMISSION)
            _state.update { it.reset(keepError = true) }
            return
        }
        connectJob?.cancel()
        connectJob = scope.launch {
            connectLock.withLock {
                if (userStopped) return@withLock
                startTimeout()
                launchEngine(p.server, p.config)
            }
        }
    }

    // ---- connect flow -----------------------------------------------------

    private suspend fun doConnect(server: Server, isAutoRetry: Boolean, allowPrompt: Boolean = true) {
        connectLock.withLock {
            retryJob?.cancel()
            pending = null
            if (_state.value.stage != Stage.IDLE) {
                val runningEngine = active
                if (runningEngine != null) {
                    switching = true
                    try {
                        runningEngine.stop()
                        if (!waitUntilIdle()) {
                            fail(app.getString(R.string.err_prev_session_timeout), ErrorKind.OTHER)
                            return@withLock
                        }
                    } finally {
                        switching = false
                    }
                } else {
                    // Previous attempt was cancelled while preparing/fetching before any engine started.
                    cancelTimeout()
                    _state.update { it.reset() }
                }
            }
            userStopped = false
            timedOut = false
            if (!isAutoRetry) {
                autoRetries = 0
                authRetriesByServer.clear()
                failedServerIds.clear()
                failoverAttempts = 0
            }
            settings.update { it.copy(selectedId = server.id) }
            _state.update {
                VpnUiState(stage = Stage.PREPARING, detail = app.getString(R.string.detail_preparing_profile), server = server)
            }
            startTimeout()

            val raw = try {
                repo.fetchConfig(server)
            } catch (e: CancellationException) {
                cancelTimeout()
                if (active == null) _state.update { it.reset() }
                throw e
            } catch (e: Exception) {
                cancelTimeout()
                fail(e.message ?: app.getString(R.string.err_load_profile), ErrorKind.OTHER)
                _state.update { it.reset(keepError = true) }
                if (!server.imported) {
                    failedServerIds.add(server.id)
                    scheduleFailover()
                }
                return@withLock
            }
            val config = raw

            val permission = VpnService.prepare(app)
            if (permission != null && !allowPrompt) {
                // No screen to show the system dialog on (e.g., Quick Settings tile).
                cancelTimeout()
                fail(app.getString(R.string.err_vpn_permission_needed), ErrorKind.PERMISSION)
                _state.update { it.reset(keepError = true) }
                return@withLock
            }
            if (permission != null) {
                // The timer must not run while the system dialog is open.
                cancelTimeout()
                pending = Pending(server, config)
                _state.update { it.copy(detail = app.getString(R.string.detail_waiting_permission)) }
                _permissionRequests.tryEmit(permission)
                return@withLock
            }
            launchEngine(server, config)
        }
    }

    private suspend fun waitUntilIdle(): Boolean {
        val becameIdle = withTimeoutOrNull(4_000L) {
            _state.first { it.stage == Stage.IDLE }
            true
        } ?: false
        if (becameIdle) delay(250)
        return becameIdle
    }

    private fun launchEngine(server: Server, config: String) {
        val engine: VpnEngine = if (server.vpnType == VpnType.WIREGUARD) wireGuard else openVpn
        active = engine
        if (server.vpnType == VpnType.WIREGUARD) StatusService.start(app)

        val (user, pass) = resolveCredentials(server, config)
        if (server.vpnType == VpnType.OPENVPN && ConfigTools.requiresAuthUserPass(config) && user.isEmpty() && pass.isEmpty()) {
            cancelTimeout()
            active = null
            StatusService.stop(app)
            fail(app.getString(R.string.err_auth_required), ErrorKind.AUTH)
            _state.update { it.reset(keepError = true) }
            return
        }
        try {
            engine.start(server, config, user, pass, optionsFor(settings.current))
        } catch (e: Exception) {
            cancelTimeout()
            active = null
            StatusService.stop(app)
            fail(e.message ?: app.getString(R.string.err_vpn_start), ErrorKind.OTHER)
            _state.update { it.reset(keepError = true) }
            if (!server.imported) {
                failedServerIds.add(server.id)
                scheduleFailover()
            }
        }
    }

    private fun optionsFor(p: Prefs) = TunnelOptions(
        dns = p.effectiveDns(),
        splitMode = p.splitMode,
        splitApps = p.splitApps,
        allowLan = p.allowLan,
        mtu = p.mtu,
        blockIpv6 = p.blockIpv6,
        persistTun = p.killSwitch,
        proxy = if (p.proxyConfigured()) {
            ProxyConfig(p.proxyType, p.proxyHost.trim(), p.proxyPort, p.proxyUser, p.proxyPass)
        } else null,
        connectTimeoutSec = p.connectTimeoutSec,
        showSpeedInNotification = p.liveSpeedNotification,
    )

    /** Applies the live speed toggle to a tunnel that is already up. */
    fun applyLiveSpeedSetting() = openVpn.setLiveSpeed(settings.current.liveSpeedNotification)

    // ---- engine events ----------------------------------------------------

    private fun onEvent(engine: VpnEngine, event: EngineEvent) {
        if (engine !== active) {
            // A tunnel the OpenVPN service restarted on its own after the process was killed.
            val adopt = active == null && engine === openVpn &&
                event is EngineEvent.StageChanged && event.stage != Stage.IDLE
            if (!adopt) return
            active = engine
            userStopped = false
            if (_state.value.server == null) {
                scope.launch {
                    val last = withContext(Dispatchers.IO) { picker.lastUsed() }
                    if (last != null && active === openVpn) {
                        _state.update { if (it.server == null) it.copy(server = last) else it }
                    }
                }
            }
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
                awaitingNetwork = false
                KillSwitchService.stop(app)
                AppLog.i(TAG, "Connected to ${prev.server?.name}")
                if (!appInForeground && settings.current.statusAlerts) {
                    StatusAlerts.post(app, StatusAlerts.Kind.CONNECTED, prev.server?.name.orEmpty())
                }
                connectedAt = System.currentTimeMillis()
                timedOut = false
                failedServerIds.clear()
                authRetriesByServer.clear()
                failoverAttempts = 0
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
                connectedAt = 0L
                if (lasted >= STABLE_SESSION_MS) autoRetries = 0
                val server = prev.server
                if (engine === wireGuard) StatusService.stop(app)
                active = null
                _state.update { it.reset(keepError = true, keepServer = true) }

                val dropped = !event.intended && !userStopped && !switching &&
                    (wasConnected || prev.stage == Stage.RECONNECTING)
                if (dropped) {
                    AppLog.i(TAG, "Tunnel dropped unexpectedly (${server?.name})")
                    if (!appInForeground && settings.current.statusAlerts) {
                        StatusAlerts.post(app, StatusAlerts.Kind.DROPPED, server?.name.orEmpty())
                    }
                    if (settings.current.killSwitch) KillSwitchService.start(app)
                }
                if (switching) return
                if (!userStopped && isTransientAuthFailure(server, wasConnected, _state.value.errorKind)) {
                    handleBusyServer(server!!)
                    return
                }
                if (timedOut && !userStopped && server != null && !server.imported) {
                    failedServerIds.add(server.id)
                    timedOut = false
                    scheduleFailover(preferredCountryCode = server.countryCode)
                } else {
                    maybeAutoReconnect(server, wasConnected, event.intended)
                }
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
            delay(settings.current.connectTimeoutSec * 1000L)
            val stage = _state.value.stage
            if (stage != Stage.CONNECTED && stage != Stage.IDLE) {
                timedOut = true
                val timedOutServer = _state.value.server
                if (timedOutServer != null && !timedOutServer.imported) failedServerIds.add(timedOutServer.id)
                fail(app.getString(R.string.err_connection_timeout), ErrorKind.TIMEOUT)
                val engine = active
                if (engine == null) {
                    _state.update { it.reset(keepError = true) }
                    if (timedOutServer != null && !timedOutServer.imported) {
                        scheduleFailover(preferredCountryCode = timedOutServer.countryCode)
                    }
                } else {
                    _state.update { it.copy(stage = Stage.DISCONNECTING, detail = app.getString(R.string.detail_closing_tunnel)) }
                    engine.stop()
                }
            }
        }
    }

    private fun cancelTimeout() {
        timeoutJob?.cancel()
        timeoutJob = null
    }

    /**
     * Public VPNGate (SoftEther) relays reply with AUTH_FAILED when their SecureNAT DHCP pool or
     * session limit is temporarily congested, even though the shared vpn/vpn credentials are valid.
     * Retry the same relay with a short backoff first, then fail over to another relay (preferring
     * the same country) before surfacing a clear busy-server error.
     */
    private fun handleBusyServer(server: Server) {
        if (!underlyingOnline) {
            _state.update {
                it.reset(keepServer = true).copy(
                    error = app.getString(R.string.err_auth_busy),
                    errorKind = ErrorKind.AUTH,
                )
            }
            return
        }
        val tries = authRetriesByServer.merge(server.id, 1, Int::plus) ?: 1
        if (tries <= MAX_SAME_SERVER_AUTH_RETRIES) {
            AppLog.i(TAG, "Server ${server.name} rejected login (busy), retrying ($tries/$MAX_SAME_SERVER_AUTH_RETRIES)")
            _state.update {
                it.copy(
                    stage = Stage.RECONNECTING,
                    detail = app.getString(R.string.detail_server_busy_retrying, tries, MAX_SAME_SERVER_AUTH_RETRIES),
                    error = null,
                    errorKind = ErrorKind.NONE,
                )
            }
            retryJob?.cancel()
            retryJob = scope.launch {
                delay(AUTH_RETRY_DELAY_MS * tries)
                if (userStopped || _state.value.stage != Stage.RECONNECTING) return@launch
                connectJob?.cancel()
                connectJob = scope.launch { doConnect(server, isAutoRetry = true) }
            }
            return
        }
        authRetriesByServer.remove(server.id)
        failedServerIds.add(server.id)
        val onExhausted = {
            _state.update {
                it.reset(keepServer = true).copy(
                    error = app.getString(R.string.err_auth_busy),
                    errorKind = ErrorKind.AUTH,
                )
            }
        }
        if (failoverAttempts >= MAX_FAILOVER_ATTEMPTS) {
            onExhausted()
            return
        }
        AppLog.i(TAG, "Server ${server.name} keeps rejecting login (busy), failing over")
        _state.update {
            it.copy(
                stage = Stage.RECONNECTING,
                detail = app.getString(R.string.detail_server_busy_switching),
                error = null,
                errorKind = ErrorKind.NONE,
            )
        }
        scheduleFailover(preferredCountryCode = server.countryCode, onExhausted = onExhausted)
    }

    private fun scheduleFailover(
        preferredCountryCode: String? = null,
        onExhausted: (() -> Unit)? = null,
    ) {
        if (userStopped || failoverAttempts >= MAX_FAILOVER_ATTEMPTS) {
            onExhausted?.invoke()
            return
        }
        failoverAttempts++
        connectJob?.cancel()
        connectJob = scope.launch {
            val next = picker.pickBest(
                excludeIds = failedServerIds,
                preferredCountryCode = preferredCountryCode,
            )?.server
            if (next == null) {
                if (!userStopped) onExhausted?.invoke()
                return@launch
            }
            val stage = _state.value.stage
            if (!userStopped && (stage == Stage.IDLE || stage == Stage.RECONNECTING)) {
                AppLog.i(TAG, "Failing over to ${next.name} (attempt $failoverAttempts)")
                doConnect(next, isAutoRetry = true)
            }
        }
    }

    private fun maybeAutoReconnect(server: Server?, wasConnected: Boolean, intended: Boolean) {
        if (!wasConnected || userStopped || intended || server == null) return
        if (!settings.current.autoReconnect) return
        val kind = _state.value.errorKind
        if (kind == ErrorKind.AUTH || kind == ErrorKind.PERMISSION) return
        if (!underlyingOnline) {
            // Retrying with no network only burns attempts. NetworkWatcher resumes this.
            awaitingNetwork = true
            return
        }
        if (autoRetries >= MAX_AUTO_RETRIES) {
            fail(app.getString(R.string.err_connection_dropping), ErrorKind.OTHER)
            if (!appInForeground && settings.current.statusAlerts) {
                StatusAlerts.post(app, StatusAlerts.Kind.GAVE_UP, server.name)
            }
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

    internal companion object {
        const val TAG = "VpnController"
        const val NETWORK_SETTLE_MS = 2_500L
        const val MAX_AUTO_RETRIES = 1
        const val MAX_FAILOVER_ATTEMPTS = 3
        const val MAX_SAME_SERVER_AUTH_RETRIES = 2
        const val AUTH_RETRY_DELAY_MS = 2_500L
        const val STABLE_SESSION_MS = 120_000L
        const val HISTORY_LEN = 60

        /**
         * Initial AUTH_FAILED from a synced public VPNGate relay almost always means the relay is
         * temporarily full or its DHCP pool timed out, not that the shared vpn/vpn login is wrong.
         */
        fun isTransientAuthFailure(server: Server?, wasConnected: Boolean, kind: ErrorKind): Boolean =
            kind == ErrorKind.AUTH && !wasConnected && server != null &&
                !server.imported && server.isPublicFree

        fun resolveCredentials(server: Server, config: String): Pair<String, String> {
            if (server.vpnType != VpnType.OPENVPN || !ConfigTools.requiresAuthUserPass(config)) return "" to ""
            if (server.username.isNotEmpty() || server.password.isNotEmpty()) {
                return server.username to server.password
            }
            // Only public VPNGate servers use the well-known vpn/vpn credentials.
            return if (!server.imported && server.isPublicFree) "vpn" to "vpn" else "" to ""
        }
    }
}
