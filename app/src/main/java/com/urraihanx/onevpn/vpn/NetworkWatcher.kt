package com.urraihanx.onevpn.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.urraihanx.onevpn.data.AppLog
import com.urraihanx.onevpn.data.Settings

/**
 * Watches the real (non-VPN) networks through [ConnectivityManager.NetworkCallback] and tells
 * the [VpnController] about three things: the network went away, it came back, and the phone
 * moved between Wi-Fi and mobile data. It also starts the VPN when the phone joins a Wi-Fi
 * network that is not on the trusted list.
 *
 * VPN networks are excluded from the request, so the tunnel's own interface never looks like a switch.
 */
class NetworkWatcher(
    context: Context,
    private val settings: Settings,
    private val controller: VpnController,
) {
    private val app = context.applicationContext
    private val cm = app.getSystemService(ConnectivityManager::class.java)
    private val wifi = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val known = LinkedHashMap<Network, NetworkCapabilities>()
    private var bestHandle = 0L
    private var untrustedCheckedHandle = 0L
    private var started = false

    private fun onSeen(network: Network, caps: NetworkCapabilities) {
        synchronized(known) { known[network] = caps }
        reevaluate()
    }

    private fun onGone(network: Network) {
        synchronized(known) { known.remove(network) }
        reevaluate()
    }

    private val callback: ConnectivityManager.NetworkCallback =
        if (Build.VERSION.SDK_INT >= 31) Api31Callback() else LegacyCallback()

    private inner class LegacyCallback : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = onSeen(network, caps)
        override fun onLost(network: Network) = onGone(network)
    }

    /** FLAG_INCLUDE_LOCATION_INFO is what lets the callback see the Wi-Fi name (with location permission). */
    @androidx.annotation.RequiresApi(31)
    private inner class Api31Callback :
        ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = onSeen(network, caps)
        override fun onLost(network: Network) = onGone(network)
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

        // Untrusted Wi-Fi: once per Wi-Fi network, as soon as it is validated.
        if (net != null && caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            untrustedCheckedHandle != handle
        ) {
            untrustedCheckedHandle = handle
            checkUntrustedWifi(caps)
        }
    }

    private fun checkUntrustedWifi(caps: NetworkCapabilities) {
        val p = settings.current
        if (!p.autoConnectUntrustedWifi) return
        val ssid = readSsid(caps)
        if (ssid != null && ssid in p.trustedSsids) {
            AppLog.i(TAG, "Wi-Fi \"$ssid\" is trusted, not connecting")
            return
        }
        AppLog.i(TAG, "Wi-Fi ${ssid?.let { "\"$it\"" } ?: "(name hidden)"} is not trusted, connecting")
        controller.connectPreferred(reason = "untrusted Wi-Fi", allowPrompt = false)
    }

    /** The current Wi-Fi name, or null when Android hides it (no location permission). */
    @Suppress("DEPRECATION")
    fun readSsid(caps: NetworkCapabilities? = null): String? {
        var ssid: String? = null
        if (Build.VERSION.SDK_INT >= 29 && caps != null) {
            ssid = (caps.transportInfo as? WifiInfo)?.ssid
        }
        if (ssid.isNullOrBlank() || ssid == UNKNOWN_SSID) {
            ssid = try {
                wifi?.connectionInfo?.ssid
            } catch (e: SecurityException) {
                null
            }
        }
        return ssid?.removeSurrounding("\"")?.takeIf { it.isNotBlank() && it != UNKNOWN_SSID }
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
        const val UNKNOWN_SSID = "<unknown ssid>"
    }
}
