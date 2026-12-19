package com.urraihanx.onevpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.urraihanx.onevpn.MainActivity
import com.urraihanx.onevpn.OneVpnApp
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.system.AppLock
import com.urraihanx.onevpn.ui.formatSpeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground notification for WireGuard sessions: status, server name, live
 * upload/download speed and a Disconnect button. (The OpenVPN engine posts its
 * own notification from its VpnService.)
 */
class StatusService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as OneVpnApp
        val controller = app.controller
        if (intent?.action == ACTION_DISCONNECT) {
            if (app.settings.current.appLockEnabled && AppLock.locked.value) {
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            } else {
                controller.disconnect()
            }
        }
        ensureChannel()
        goForeground(build(controller.state.value))
        job?.cancel()
        job = scope.launch {
            controller.state.collectLatest { s ->
                if (s.isIdle) {
                    stopForegroundCompat()
                    stopSelf()
                } else {
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build(s))
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun goForeground(notification: Notification) {
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED else 0,
            )
        } catch (e: Exception) {
            // The tunnel keeps running without the notification; never crash over it.
            stopSelf()
        }
    }

    @Suppress("DEPRECATION")
    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun build(s: VpnUiState): Notification {
        val name = s.server?.let { "${it.flag} ${it.country} • ${it.name}" } ?: "OneVPN"
        val title = when (s.stage) {
            Stage.CONNECTED -> "Protected"
            Stage.DISCONNECTING -> "Disconnecting"
            Stage.RECONNECTING -> "Reconnecting"
            else -> "Connecting"
        }
        val showSpeed = (application as OneVpnApp).settings.current.liveSpeedNotification
        val text = if (s.isConnected && showSpeed) {
            "$name\n↓ ${formatSpeed(s.speedIn)}   ↑ ${formatSpeed(s.speedOut)}"
        } else {
            name
        }
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val disconnect = PendingIntent.getService(
            this, 1,
            Intent(this, StatusService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vpn)
            .setContentTitle("OneVPN • $title")
            .setContentText(text.substringBefore('\n'))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .addAction(0, getString(R.string.action_disconnect), disconnect)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.channel_status), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "onevpn_wireguard_status"
        private const val NOTIFICATION_ID = 7001
        private const val ACTION_DISCONNECT = "com.urraihanx.onevpn.DISCONNECT"

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, StatusService::class.java))
            } catch (e: Exception) {
                // Background start restriction: the tunnel still works without a notification.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, StatusService::class.java))
        }
    }
}
