package com.urraihanx.onevpn.vpn

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.urraihanx.onevpn.MainActivity
import com.urraihanx.onevpn.R

/**
 * "Connection status alerts": a plain notification when the VPN connects, drops or gives up.
 * Separate from the ongoing service notification. Skipped when the user turned alerts off,
 * when Android 13+ notification permission is missing, or when the app is on screen.
 */
object StatusAlerts {
    private const val CHANNEL_ID = "onevpn_alerts"
    private const val ID_CONNECTED = 7101
    private const val ID_DROPPED = 7102

    enum class Kind { CONNECTED, DROPPED, GAVE_UP }

    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        return context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    fun post(context: Context, kind: Kind, serverName: String) {
        if (!canPost(context)) return
        ensureChannel(context)
        val (title, text, id) = when (kind) {
            Kind.CONNECTED -> Triple(
                context.getString(R.string.alert_connected_title),
                context.getString(R.string.alert_connected_text, serverName),
                ID_CONNECTED,
            )
            Kind.DROPPED -> Triple(
                context.getString(R.string.alert_dropped_title),
                context.getString(R.string.alert_dropped_text, serverName),
                ID_DROPPED,
            )
            Kind.GAVE_UP -> Triple(
                context.getString(R.string.alert_gave_up_title),
                context.getString(R.string.alert_gave_up_text),
                ID_DROPPED,
            )
        }
        val open = PendingIntent.getActivity(
            context, 20,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val nm = context.getSystemService(NotificationManager::class.java)
        // A connect clears an old drop alert, and the other way round.
        nm.cancel(if (id == ID_CONNECTED) ID_DROPPED else ID_CONNECTED)
        nm.notify(
            id,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_vpn)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .build(),
        )
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.channel_alerts),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }
    }
}
