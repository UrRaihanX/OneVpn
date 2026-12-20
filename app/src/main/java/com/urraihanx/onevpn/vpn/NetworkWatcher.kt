package com.urraihanx.onevpn.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.urraihanx.onevpn.data.AppLog

/**
 * Watches the real (non-VPN) networks through [ConnectivityManager.NetworkCallback] and tells
 * the [VpnController] about three things: the network went away, it came back, and the phone
 * moved between Wi-Fi and mobile data.
 *
 * VPN networks are excluded from the request, so the tunnel's own interface never looks like a switch.
 */
class NetworkWatcher(
    context: Context,
    private val controller: VpnController,
) {
    private val app = context.applicationContext
    private val cm = app.getSystemService(ConnectivityManager::class.java)

    private val known = LinkedHashMap<Network, NetworkCapabilities>()
    private var bestHandle = 0L
    private var started = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            synchronized(known) { known[network] = caps }
            reevaluate()
        }

        override fun onLost(network: Network) {
            synchronized(known) { known.remove(network) }
            reevaluate()
        }
    }

    fun start() {
        if (started) return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        try {
            cm.registerNetworkCallback(request, callback)
            started = true
        } catch (e: Exception) {
            AppLog.e(TAG, "Could not watch the network", e)
        }
    }

    @Synchronized
    private fun reevaluate() {
        val (net, caps) = synchronized(known) {
            // Android prefers Wi-Fi over mobile data, so do the same.
            known.entries.sortedByDescending { it.value.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }
                .firstOrNull()?.let { it.key to it.value }
        } ?: (null to null)

        val handle = net?.networkHandle ?: 0L
        if (handle != bestHandle) {
            val previous = bestHandle
            bestHandle = handle
            when {
                handle == 0L -> {
                    AppLog.i(TAG, "No network")
                    controller.onNetworkLost()
                }
                previous == 0L -> {
                    AppLog.i(TAG, "Network back (${describe(caps)})")
                    controller.onNetworkBack()
                }
                else -> {
                    AppLog.i(TAG, "Network switched to ${describe(caps)}")
                    controller.onNetworkSwitched()
                }
            }
        }
    }

    private fun describe(caps: NetworkCapabilities?): String = when {
        caps == null -> "unknown"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        else -> "other"
    }

    private companion object {
        const val TAG = "Network"
    }
}
