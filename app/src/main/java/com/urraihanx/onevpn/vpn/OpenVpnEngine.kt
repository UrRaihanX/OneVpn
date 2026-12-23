package com.urraihanx.onevpn.vpn

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.res.Resources
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.urraihanx.onevpn.data.AppLog
import com.urraihanx.onevpn.data.ConfigTools
import com.urraihanx.onevpn.data.Server
import com.urraihanx.onevpn.data.SplitMode
import de.blinkt.openvpn.VpnProfile
import de.blinkt.openvpn.core.ConfigParser
import de.blinkt.openvpn.core.ConnectionStatus
import de.blinkt.openvpn.core.LogItem
import de.blinkt.openvpn.core.OpenVPNManagement
import de.blinkt.openvpn.core.OpenVPNService
import de.blinkt.openvpn.core.OpenVPNThread
import de.blinkt.openvpn.core.ProfileManager
import de.blinkt.openvpn.core.VPNLaunchHelper
import de.blinkt.openvpn.core.VpnStatus
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.File
import java.io.StringReader
import java.util.Locale

/**
 * OpenVPN backend on top of the ics-openvpn based engine
 * (`com.github.nizwar:openvpn_library`). The engine's own VpnService posts the
 * foreground notification (status, speed, Disconnect), so nothing extra is shown here.
 * All engine API use is confined to this file.
 */
class OpenVpnEngine(context: Context) :
    VpnEngine,
    VpnStatus.StateListener,
    VpnStatus.ByteCountListener,
    VpnStatus.LogListener {

    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val createdAt = System.currentTimeMillis()

    private val _events = MutableSharedFlow<EngineEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: SharedFlow<EngineEvent> = _events.asSharedFlow()

    // All of the below is read and written on the main thread only.
    private var connectionRequested = false
    private var stopRequested = false
    private var authFailed = false
    private var awaitingNewSession = false
    private var lastError: String? = null
    private var lastExitReason: String? = null
    private var lastStage: Stage = Stage.IDLE
    private var session = 0
    private var stopRetriesLeft = 0
    private val stopRetry = Runnable { retryStop() }
    private var stopFallback: Runnable? = null

    init {
        VpnStatus.initLogCache(this.context.cacheDir)
        // Each of these replays the current value right away.
        VpnStatus.addLogListener(this)
        VpnStatus.addByteCountListener(this)
        VpnStatus.addStateListener(this)
    }

    // ---- VpnEngine --------------------------------------------------------

    override fun start(server: Server, config: String, username: String, password: String, options: TunnelOptions) {
        val libs = File(context.applicationInfo.nativeLibraryDir)
        require(File(libs, "libovpnexec.so").exists()) {
            "The OpenVPN engine is not installed for this device (ABI ${android.os.Build.SUPPORTED_ABIS.firstOrNull()})."
        }

        val profile: VpnProfile = try {
            val parser = ConfigParser()
            // Handshake timeout, DNS pull-filter policy, and (TCP only) proxy go in as directives.
            val withOptions = ConfigTools.applyOpenVpnOptions(
                conf = config,
                proxy = options.proxy,
                connectTimeoutSec = options.connectTimeoutSec,
                overrideDns = options.dns.isNotEmpty(),
                blockIpv6 = options.blockIpv6,
            )
            parser.parseConfig(StringReader(withOptions))
            parser.convertProfile()
        } catch (e: Exception) {
            throw IllegalArgumentException("Could not read the OpenVPN configuration: ${e.message}")
        }
        profile.mName = "OneVPN • ${server.name}"
        profile.mProfileCreator = context.packageName
        if (username.isNotEmpty()) profile.mUsername = username
        if (password.isNotEmpty()) profile.mPassword = password

        // A profile without a client certificate converts to a keystore profile, which
        // fails with "select a user certificate". Use username/password instead.
        if (profile.mAuthenticationType == VpnProfile.TYPE_KEYSTORE &&
            profile.mAlias == null &&
            username.isNotEmpty()
        ) {
            profile.mAuthenticationType = VpnProfile.TYPE_USERPASS
        }

        // Custom DNS: the engine replaces whatever the server pushes with these resolvers.
        // Also clear ics-openvpn's default "blinkt.de" search domain so single-label lookups
        // never append .blinkt.de.
        if (profile.mSearchDomain.equals("blinkt.de", ignoreCase = true)) {
            profile.mSearchDomain = ""
        }
        if (options.dns.isNotEmpty()) {
            profile.mOverrideDNS = true
            profile.mDNS1 = options.dns[0]
            profile.mDNS2 = options.dns.getOrElse(1) { "" }
            profile.mSearchDomain = ""
        }

        // LAN bypass, IPv6 handling, MTU and kill switch persistence map to profile fields.
        profile.mAllowLocalLAN = options.allowLan
        profile.mBlockUnusedAddressFamilies = options.blockIpv6
        profile.mPersistTun = options.persistTun
        if (options.mtu != 0) profile.mTunMtu = options.mtu
        OpenVPNService.setShowByteCountInNotification(options.showSpeedInNotification)
        AppLog.i(
            TAG,
            "OpenVPN start: lan=${options.allowLan} blockV6=${options.blockIpv6} persistTun=${options.persistTun} " +
                "mtu=${options.mtu} dns=${options.dns} proxy=${options.proxy?.type} timeout=${options.connectTimeoutSec}s",
        )

        // Split tunneling: the engine adds the packages to the VpnService builder as
        // disallowed (bypass) or allowed (only these apps).
        if (options.splitActive) {
            profile.mAllowedAppsVpn = HashSet(options.splitApps)
            profile.mAllowedAppsVpnAreDisallowed = options.splitMode == SplitMode.BYPASS
        } else {
            profile.mAllowedAppsVpn = HashSet()
            profile.mAllowedAppsVpnAreDisallowed = true
        }

        val problem = profile.checkProfile(context)
        if (!isNoError(problem)) {
            throw IllegalArgumentException(
                runCatching { context.getString(problem) }.getOrDefault("Invalid OpenVPN profile."),
            )
        }

        main.removeCallbacks(stopRetry)
        cancelStopFallback()
        lastError = null
        lastExitReason = null
        stopRequested = false
        authFailed = false
        connectionRequested = true
        session++
        awaitingNewSession = true
        lastStage = Stage.IDLE

        ProfileManager.setTemporaryProfile(context, profile)
        try {
            VPNLaunchHelper.startOpenVpn(profile, context)
        } catch (e: RuntimeException) {
            connectionRequested = false
            awaitingNewSession = false
            throw e
        }
    }

    /** Turns the traffic line in the engine's own notification on or off, also while connected. */
    fun setLiveSpeed(show: Boolean) = OpenVPNService.setShowByteCountInNotification(show)

    override fun stop() {
        if (!connectionRequested && !VpnStatus.isVPNActive()) {
            connectionRequested = false
            clearOpenVpnLogCache()
            emitStage(Stage.IDLE, "", intended = true)
            return
        }
        stopRequested = true
        emitStage(Stage.DISCONNECTING, "Closing tunnel")
        ProfileManager.setConntectedVpnProfileDisconnected(context)
        stopRetriesLeft = STOP_RETRY_ATTEMPTS
        requestServiceStop()
    }

    /** The profile check returns a string resource id; "no_error_found" means valid. */
    private fun isNoError(problem: Int): Boolean = try {
        context.resources.getResourceEntryName(problem) == "no_error_found"
    } catch (e: Resources.NotFoundException) {
        false
    }

    // ---- stopping ---------------------------------------------------------

    /**
     * Right after start() the engine may not be bound yet, so the stop is retried
     * until it answers; as a last resort the process is ended directly.
     */
    private fun requestServiceStop() {
        val stoppedSession = session
        val intent = Intent(context, OpenVPNService::class.java).apply {
            action = OpenVPNService.START_SERVICE
        }
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (!stopRequested || stoppedSession != session) {
                    safeUnbind(this)
                    return
                }
                var stopped = false
                if (binder is OpenVPNService.LocalBinder) {
                    try {
                        stopped = binder.service.stopVPN(false)
                    } catch (e: Exception) {
                        Log.w(TAG, "Graceful stop failed", e)
                    }
                }
                safeUnbind(this)
                if (!stopped) scheduleStopRetry()
            }

            override fun onServiceDisconnected(name: ComponentName?) = Unit
        }
        val bound = try {
            context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not bind to OpenVPNService", e)
            false
        }
        if (!bound) scheduleStopRetry()
    }

    private fun scheduleStopRetry() {
        main.removeCallbacks(stopRetry)
        if (stopRetriesLeft-- > 0) {
            main.postDelayed(stopRetry, STOP_RETRY_INTERVAL_MS)
        } else {
            OpenVPNThread.stop()
            val stoppedSession = session
            cancelStopFallback()
            val fallback = Runnable {
                stopFallback = null
                if (stopRequested && session == stoppedSession && lastStage != Stage.IDLE) {
                    resetConnection()
                    emitStage(Stage.IDLE, "", intended = true)
                }
            }
            stopFallback = fallback
            main.postDelayed(fallback, STOP_RETRY_INTERVAL_MS * 4)
        }
    }

    private fun cancelStopFallback() {
        stopFallback?.let { main.removeCallbacks(it) }
        stopFallback = null
    }

    private fun retryStop() {
        if (stopRequested && (connectionRequested || VpnStatus.isVPNActive())) requestServiceStop()
    }

    private fun safeUnbind(connection: ServiceConnection) {
        try {
            context.unbindService(connection)
        } catch (e: IllegalArgumentException) {
            // Already unbound.
        }
    }

    // ---- VpnStatus listeners (engine threads) -----------------------------

    override fun updateState(
        state: String?,
        logmessage: String?,
        localizedResId: Int,
        level: ConnectionStatus?,
        intent: Intent?,
    ) {
        main.post { onState(state.orEmpty(), logmessage, level) }
    }

    override fun setConnectedVPN(uuid: String?) = Unit

    override fun updateByteCount(inBytes: Long, outBytes: Long, diffIn: Long, diffOut: Long) {
        main.post {
            val interval = OpenVPNManagement.mBytecountInterval.coerceAtLeast(1)
            _events.tryEmit(
                EngineEvent.Traffic(
                    totalIn = inBytes,
                    totalOut = outBytes,
                    speedIn = (diffIn / interval).coerceAtLeast(0),
                    speedOut = (diffOut / interval).coerceAtLeast(0),
                ),
            )
        }
    }

    override fun newLog(logItem: LogItem?) {
        if (logItem == null) return
        // The previous run's log cache is replayed through the listener.
        if (logItem.logtime < createdAt) return
        val line = try {
            logItem.getString(context)
        } catch (e: RuntimeException) {
            logItem.toString()
        }
        if (!line.isNullOrBlank()) AppLog.engine(line)
        if (logItem.logLevel == VpnStatus.LogLevel.ERROR) {
            val text = try {
                logItem.getString(context)
            } catch (e: RuntimeException) {
                logItem.toString()
            }
            main.post { lastError = text }
        }
    }

    // ---- state mapping ----------------------------------------------------

    private fun onState(state: String, message: String?, level: ConnectionStatus?) {
        if (state == "EXITING") {
            lastExitReason = message
            return
        }
        val authFailure = state == "AUTH_FAILED" || level == ConnectionStatus.LEVEL_AUTH_FAILED
        if (authFailure) {
            authFailed = true
            val text = if (message.isNullOrBlank()) "Authentication failed" else "Authentication failed: $message"
            lastError = text
            _events.tryEmit(EngineEvent.Failure(text, ErrorKind.AUTH))
            return
        }
        val stage = mapStage(state) ?: return
        if (awaitingNewSession) {
            // The previous connection finishing; the new one has not reported yet.
            if (stage == Stage.IDLE) return
            awaitingNewSession = false
        }
        if (stage == Stage.IDLE) {
            val intended = stopRequested || authFailed || isSignalExit(lastExitReason)
            val failed = connectionRequested && !intended && lastStage != Stage.IDLE
            if (failed) {
                _events.tryEmit(
                    EngineEvent.Failure(lastError ?: "The OpenVPN process stopped unexpectedly", ErrorKind.OTHER),
                )
            }
            resetConnection()
            emitStage(Stage.IDLE, "", intended = intended)
            return
        }
        emitStage(stage, detailFor(state))
    }

    private fun emitStage(stage: Stage, detail: String, intended: Boolean = false) {
        lastStage = stage
        _events.tryEmit(EngineEvent.StageChanged(stage, detail, intended))
    }

    private fun resetConnection() {
        main.removeCallbacks(stopRetry)
        cancelStopFallback()
        connectionRequested = false
        stopRequested = false
        authFailed = false
        lastExitReason = null
        clearOpenVpnLogCache()
    }

    /** Remove temporary log-cache files written by the embedded ics-openvpn engine. */
    private fun clearOpenVpnLogCache() {
        val cacheDir = context.cacheDir
        ioExecutor.execute {
            cacheDir.listFiles()?.filter { file ->
                file.name.equals("logcache.dat", ignoreCase = true) ||
                    file.name.startsWith("ics-openvpn", ignoreCase = true)
            }?.forEach { file ->
                runCatching { if (file.isDirectory) file.deleteRecursively() else file.delete() }
            }
        }
    }

    private fun mapStage(state: String): Stage? = when (state) {
        "CONNECTED" -> Stage.CONNECTED
        "DISCONNECTED", "NOPROCESS" -> Stage.IDLE
        "CONNECTING", "WAIT", "WAIT_ORBOT", "GET_CONFIG", "ASSIGN_IP", "ADD_ROUTES",
        "RESOLVE", "TCP_CONNECT", "UDP_CONNECT", "VPN_GENERATE_CONFIG" -> Stage.CONNECTING
        "AUTH", "AUTH_PENDING", "NEED", "USER_INPUT" -> Stage.AUTHENTICATING
        "RECONNECTING", "CONNECTRETRY", "NONETWORK" -> Stage.RECONNECTING
        "USER_VPN_PERMISSION" -> Stage.PREPARING
        // SCREENOFF / USERPAUSE and anything unknown: keep the current stage.
        else -> null
    }

    private fun detailFor(state: String): String = when (state) {
        "RESOLVE" -> "Resolving server address"
        "TCP_CONNECT", "UDP_CONNECT", "CONNECTING", "WAIT", "WAIT_ORBOT" -> "Opening connection to server"
        "AUTH", "AUTH_PENDING", "NEED", "USER_INPUT" -> "Authenticating"
        "GET_CONFIG", "VPN_GENERATE_CONFIG" -> "Preparing profile"
        "ASSIGN_IP" -> "Assigning tunnel address"
        "ADD_ROUTES" -> "Adding routes"
        "RECONNECTING", "CONNECTRETRY" -> "Connection dropped, retrying"
        "NONETWORK" -> "Waiting for a network connection"
        "USER_VPN_PERMISSION" -> "Waiting for VPN permission"
        "CONNECTED" -> "Traffic is going through the tunnel"
        else -> ""
    }

    /** The engine reports EXITING "SIGINT" when it is stopped on purpose. */
    private fun isSignalExit(reason: String?): Boolean {
        val upper = reason?.uppercase(Locale.ROOT) ?: return false
        return upper.contains("SIGINT") || upper.contains("SIGTERM")
    }

    private companion object {
        const val TAG = "OneVpnOpenVpn"
        const val STOP_RETRY_INTERVAL_MS = 500L
        const val STOP_RETRY_ATTEMPTS = 20
        val ioExecutor: java.util.concurrent.ExecutorService =
            java.util.concurrent.Executors.newSingleThreadExecutor { r ->
                Thread(r, "onevpn-ovpn-io").apply { isDaemon = true }
            }
    }
}
