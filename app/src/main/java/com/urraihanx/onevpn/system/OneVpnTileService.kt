package com.urraihanx.onevpn.system

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.urraihanx.onevpn.MainActivity
import com.urraihanx.onevpn.OneVpnApp
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.vpn.Stage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Quick Settings tile: tap to connect (last server or Smart Selection) or disconnect. */
class OneVpnTileService : TileService() {
    private var scope: CoroutineScope? = null
    private var job: Job? = null

    private val app get() = application as OneVpnApp

    override fun onStartListening() {
        super.onStartListening()
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        job = s.launch { app.controller.state.collect { render() } }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onClick() {
        if (app.settings.current.appLockEnabled && AppLock.locked.value) {
            openApp()
            return
        }
        val controller = app.controller
        when (controller.state.value.stage) {
            Stage.IDLE -> {
                if (VpnService.prepare(this) != null) {
                    // First use: the permission dialog needs the app on screen.
                    openApp()
                } else {
                    controller.connectPreferred(reason = "quick settings tile", allowPrompt = false)
                }
            }
            else -> controller.disconnect()
        }
        render()
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 30, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun render() {
        val tile = qsTile ?: return
        val s = app.controller.state.value
        tile.label = getString(R.string.app_name)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_vpn)
        when (s.stage) {
            Stage.CONNECTED -> {
                tile.state = Tile.STATE_ACTIVE
                setSubtitle(tile, s.server?.name ?: getString(R.string.tile_connected))
            }
            Stage.IDLE -> {
                tile.state = Tile.STATE_INACTIVE
                setSubtitle(tile, getString(R.string.tile_tap_to_connect))
            }
            else -> {
                tile.state = Tile.STATE_ACTIVE
                setSubtitle(tile, getString(R.string.tile_connecting))
            }
        }
        tile.updateTile()
    }

    private fun setSubtitle(tile: Tile, text: String) {
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = text
    }
}
