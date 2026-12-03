package com.urraihanx.onevpn.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.urraihanx.onevpn.OneVpnApp
import com.urraihanx.onevpn.data.AppLog

/**
 * Starts the VPN after the phone boots when "Connect on device boot" is on.
 *
 * Needs the VPN permission to have been granted once already. A receiver has no screen to
 * show the system dialog on, so without it the attempt is logged and skipped.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext as OneVpnApp
        if (!app.settings.current.autoConnectOnBoot) return
        if (VpnService.prepare(context) != null) {
            AppLog.i("Boot", "Skipped auto-connect: VPN permission not granted yet")
            return
        }
        AppLog.i("Boot", "Device booted, connecting")
        app.controller.connectPreferred(reason = "device boot", allowPrompt = false)
    }
}
