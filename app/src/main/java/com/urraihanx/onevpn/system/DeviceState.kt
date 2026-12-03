package com.urraihanx.onevpn.system

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.urraihanx.onevpn.R

/** Reads and opens the Android-side switches that Settings shows live status for. */
object DeviceState {
    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** The one-tap system dialog. It needs REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, declared in the manifest. */
    fun batteryRequestIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))

    /** Fallback list screen, for phones that refuse the one-tap dialog. */
    fun batteryListIntent(): Intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    fun vpnSettingsIntent(): Intent = Intent(Settings.ACTION_VPN_SETTINGS)

    fun appNotificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun appDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    fun notificationsGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun locationGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun backgroundLocationGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    // ---- Quick Settings tile ----------------------------------------------

    private val tileState get() = "tile_state"

    enum class TileStatus { UNKNOWN, ADDED, NOT_ADDED }

    fun tileStatus(context: Context): TileStatus {
        val v = context.getSharedPreferences("onevpn_state", Context.MODE_PRIVATE).getString(tileState, null)
        return TileStatus.entries.firstOrNull { it.name == v } ?: TileStatus.UNKNOWN
    }

    private fun saveTileStatus(context: Context, s: TileStatus) {
        context.getSharedPreferences("onevpn_state", Context.MODE_PRIVATE).edit().putString(tileState, s.name).apply()
    }

    /** Android 13+ only. Shows the system "Add tile?" prompt. Returns false when the call is not available. */
    fun requestAddTile(context: Context, onResult: (TileStatus) -> Unit): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val sbm = context.getSystemService(StatusBarManager::class.java) ?: return false
        sbm.requestAddTileService(
            ComponentName(context, OneVpnTileService::class.java),
            context.getString(R.string.app_name),
            Icon.createWithResource(context, R.drawable.ic_tile_vpn),
            ContextCompat.getMainExecutor(context),
        ) { code ->
            val status = when (code) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED,
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> TileStatus.ADDED
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> TileStatus.NOT_ADDED
                else -> TileStatus.UNKNOWN
            }
            saveTileStatus(context, status)
            onResult(status)
        }
        return true
    }
}
