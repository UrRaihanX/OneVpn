package com.urraihanx.onevpn.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VpnPreference(val label: String) {
    AUTO("Automatic"),
    OPENVPN("OpenVPN"),
    WIREGUARD("WireGuard"),
}

enum class TransportPreference(val label: String) {
    AUTO("Automatic"),
    UDP("UDP"),
    TCP("TCP"),
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light"),
    AMOLED("AMOLED black"),
}

enum class SplitMode(val label: String) {
    OFF("Off"),
    /** Selected apps skip the VPN, everything else is tunneled. */
    BYPASS("Bypass VPN"),
    /** Only selected apps use the VPN, everything else goes direct. */
    ONLY("Only selected apps"),
}

/** Resolver choice. PRESET keys live in [ConfigTools.dnsPresets]; "custom" uses the two typed addresses. */
const val DNS_OFF = "off"
const val DNS_CUSTOM = "custom"

data class Prefs(
    val selectedId: String? = null,
    val autoReconnect: Boolean = true,
    val favorites: Set<String> = emptySet(),
    val lastSyncMillis: Long = 0L,

    // Protocol
    val vpnPreference: VpnPreference = VpnPreference.AUTO,
    val transportPreference: TransportPreference = TransportPreference.AUTO,

    // Custom DNS
    val dnsMode: String = DNS_OFF,
    val customDns1: String = "",
    val customDns2: String = "",

    // Appearance
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val accent: String = "cyan",
    val animations: Boolean = true,

    // Split tunneling
    val splitMode: SplitMode = SplitMode.OFF,
    val splitApps: Set<String> = emptySet(),
) {
    /** The resolvers that will actually be applied, in order. Empty means "leave as the server pushes". */
    fun dnsServers(): List<String> = when (dnsMode) {
        DNS_OFF -> emptyList()
        DNS_CUSTOM -> listOf(customDns1.trim(), customDns2.trim())
            .filter { it.isNotEmpty() && ConfigTools.isValidDns(it) }
        else -> ConfigTools.dnsPresets[dnsMode].orEmpty()
    }

    /** Split tunneling only counts when it has apps to act on. */
    fun splitActive(): Boolean = splitMode != SplitMode.OFF && splitApps.isNotEmpty()
}

/** SharedPreferences wrapper that exposes every setting as one observable [Prefs]. */
class Settings(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("onevpn_settings", Context.MODE_PRIVATE)

    private val _prefs = MutableStateFlow(load())
    val prefs: StateFlow<Prefs> = _prefs.asStateFlow()

    /** Applies [change], persists the result and publishes it. */
    @Synchronized
    fun update(change: (Prefs) -> Prefs) {
        val next = change(_prefs.value)
        if (next == _prefs.value) return
        _prefs.value = next
        save(next)
    }

    private fun load(): Prefs = Prefs(
        selectedId = sp.getString("selected_id", null),
        autoReconnect = sp.getBoolean("auto_reconnect", true),
        favorites = sp.getStringSet("favorites", emptySet())?.toSet() ?: emptySet(),
        lastSyncMillis = sp.getLong("last_sync", 0L),
        vpnPreference = enumOf(sp.getString("vpn_pref", null), VpnPreference.AUTO),
        transportPreference = enumOf(sp.getString("transport_pref", null), TransportPreference.AUTO),
        dnsMode = migrateDns(sp.getString("dns_mode", null) ?: sp.getString("dns_preset", null)),
        customDns1 = sp.getString("dns_custom1", "") ?: "",
        customDns2 = sp.getString("dns_custom2", "") ?: "",
        theme = enumOf(sp.getString("theme", null), ThemeMode.SYSTEM),
        accent = sp.getString("accent", "cyan") ?: "cyan",
        animations = sp.getBoolean("animations", true),
        splitMode = enumOf(sp.getString("split_mode", null), SplitMode.OFF),
        splitApps = sp.getStringSet("split_apps", emptySet())?.toSet() ?: emptySet(),
    )

    private fun save(p: Prefs) {
        sp.edit()
            .putString("selected_id", p.selectedId)
            .putBoolean("auto_reconnect", p.autoReconnect)
            .putStringSet("favorites", p.favorites.toSet())
            .putLong("last_sync", p.lastSyncMillis)
            .putString("vpn_pref", p.vpnPreference.name)
            .putString("transport_pref", p.transportPreference.name)
            .putString("dns_mode", p.dnsMode)
            .putString("dns_custom1", p.customDns1)
            .putString("dns_custom2", p.customDns2)
            .putString("theme", p.theme.name)
            .putString("accent", p.accent)
            .putBoolean("animations", p.animations)
            .putString("split_mode", p.splitMode.name)
            .putStringSet("split_apps", p.splitApps.toSet())
            .apply()
    }

    private fun migrateDns(value: String?): String =
        if (value == null || (value != DNS_OFF && value != DNS_CUSTOM && value !in ConfigTools.dnsPresets)) DNS_OFF else value

    private inline fun <reified T : Enum<T>> enumOf(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback
}
