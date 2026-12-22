package com.urraihanx.onevpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.urraihanx.onevpn.MainActivity
import com.urraihanx.onevpn.OneVpnApp
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * App-level kill switch. When a tunnel drops by itself this service takes over the VPN
 * slot with an interface that routes all IPv4 and IPv6 traffic into a socket nobody reads,
 * so nothing leaves the device unprotected. The app's own uid is excluded, otherwise the
 * engine could not reach the server to reconnect.
 *
 * It ends when the tunnel is back, when the user disconnects, or when the user taps Unblock.
 * Only the system's Always-on VPN with "Block connections without VPN" is fully leak-proof;
 * this covers the window in which the app itself is alive.
 */
class KillSwitchService : VpnService() {

    private var blackhole: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as OneVpnApp
        ensureChannel()
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED else 0,
            )
        } catch (e: Exception) {
            AppLog.e(TAG, "Could not show the kill switch notification", e)
        }
        when (intent?.action) {
            ACTION_STOP, ACTION_UNBLOCK_USER -> {
                release()
                return START_NOT_STICKY
            }
            ACTION_RECONNECT -> app.controller.reconnect()
        }
        if (blackhole == null) {
            blackhole = try {
                Builder()
                    .setSession("OneVPN kill switch")
                    .addAddress("10.255.255.2", 32)
                    .addAddress("fd00:ffff::2", 128)
                    .addDnsServer("10.255.255.1")
                    .addDnsServer("fd00:ffff::1")
                    .addRoute("0.0.0.0", 0)
                    .addRoute("::", 0)
                    .addDisallowedApplication(packageName)
                    .setBlocking(true)
                    .establish()
            } catch (e: Exception) {
                AppLog.e(TAG, "Could not start the kill switch", e)
                null
            }
            AppLog.i(TAG, if (blackhole != null) "Kill switch active, traffic blocked" else "Kill switch failed to start")
        }
        if (blackhole == null) {
            release()
            return START_NOT_STICKY
        }
        setActiveState(true)
        return START_NOT_STICKY
    }

    /** Another VPN took the slot, which is what a successful reconnect does. */
    override fun onRevoke() {
        AppLog.i(TAG, "Kill switch released (another VPN took over)")
        release()
        super.onRevoke()
    }

    override fun onDestroy() {
        closeInterface()
        setActiveState(false)
        startRequested = false
        super.onDestroy()
    }

    private fun release() {
        closeInterface()
        setActiveState(false)
        startRequested = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun closeInterface() {
        try {
            blackhole?.close()
        } catch (e: Exception) {
            // Already closed.
        }
        blackhole = null
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 10,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val reconnect = PendingIntent.getService(
            this, 11,
            Intent(this, KillSwitchService::class.java).setAction(ACTION_RECONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val unblock = PendingIntent.getService(
            this, 12,
            Intent(this, KillSwitchService::class.java).setAction(ACTION_UNBLOCK_USER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vpn)
            .setContentTitle(getString(R.string.kill_switch_notification_title))
            .setContentText(getString(R.string.kill_switch_notification_text))
            .setContentIntent(open)
            .addAction(0, getString(R.string.action_reconnect), reconnect)
            .addAction(0, getString(R.string.action_unblock), unblock)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.channel_kill_switch),
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        }
    }

    companion object {
        private const val TAG = "KillSwitch"
        private const val CHANNEL_ID = "onevpn_kill_switch"
        private const val NOTIFICATION_ID = 7002
        private const val ACTION_STOP = "com.urraihanx.onevpn.KILL_SWITCH_STOP"
        private const val ACTION_UNBLOCK_USER = "com.urraihanx.onevpn.KILL_SWITCH_UNBLOCK_USER"
        private const val ACTION_RECONNECT = "com.urraihanx.onevpn.KILL_SWITCH_RECONNECT"

        private val _activeFlow = MutableStateFlow(false)
        val activeFlow: StateFlow<Boolean> = _activeFlow.asStateFlow()

        /** True while the blackhole interface is up. */
        @Volatile
        var active: Boolean = false
            private set

        @Volatile
        private var startRequested: Boolean = false

        private fun setActiveState(isActive: Boolean) {
            active = isActive
            _activeFlow.value = isActive
        }

        fun start(context: Context) {
            startRequested = true
            try {
                ContextCompat.startForegroundService(context, Intent(context, KillSwitchService::class.java))
            } catch (e: Exception) {
                startRequested = false
                AppLog.e(TAG, "Background start was refused", e)
            }
        }

        fun stop(context: Context) {
            if (!active && !startRequested) return
            startRequested = false
            try {
                context.startService(Intent(context, KillSwitchService::class.java).setAction(ACTION_STOP))
            } catch (e: Exception) {
                context.stopService(Intent(context, KillSwitchService::class.java))
            }
        }
    }
}
