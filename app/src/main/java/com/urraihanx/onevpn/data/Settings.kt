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

/** How Quick Connect ranks servers. */
enum class ServerSelection {
    /** Probe the best few candidates several times and take the most stable low latency. */
    FASTEST,
    /** Single quick probe, lowest latency wins. */
    LOW_PING,
}

enum class ProxyType { NONE, HTTP, SOCKS5 }

/** [tag] is a BCP 47 language tag; empty means follow the system. */
enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ENGLISH("en"),
    BENGALI("bn"),
}

/** Resolver choice. PRESET keys live in [ConfigTools.dnsPresets]; "custom" uses the two typed addresses. */
const val DNS_OFF = "off"
const val DNS_CUSTOM = "custom"

const val MTU_AUTO = 0
const val MTU_MIN = 1280
const val MTU_MAX = 1500

const val CONNECT_TIMEOUT_BUILTIN_SEC = 30
val CONNECT_TIMEOUT_CHOICES = listOf(15, 25, 30, 40)

/** Fallback resolvers used by DNS leak protection when nothing else is configured. */
private val LEAK_PROTECTION_DNS = listOf("1.1.1.1", "1.0.0.1")

data class Prefs(
    val selectedId: String? = null,
    val autoReconnect: Boolean = true,
    val favorites: Set<String> = emptySet(),
    val lastSyncMillis: Long = 0L,
    /** True once the first-run intro was finished or skipped. */
    val onboardingDone: Boolean = false,

    // Protocol
    val vpnPreference: VpnPreference = VpnPreference.AUTO,
    val transportPreference: TransportPreference = TransportPreference.AUTO,

    // Connection
    val autoConnectOnLaunch: Boolean = false,
    val autoConnectOnBoot: Boolean = false,
    val autoConnectUntrustedWifi: Boolean = false,
    val trustedSsids: Set<String> = emptySet(),
    val connectTimeoutSec: Int = CONNECT_TIMEOUT_BUILTIN_SEC,
    val serverSelection: ServerSelection = ServerSelection.FASTEST,

    // Security and privacy
    val killSwitch: Boolean = true,
    val threatProtection: Boolean = false,
    val dnsLeakProtection: Boolean = true,
    val blockIpv6: Boolean = true,
    val appLockEnabled: Boolean = false,
    val appLockBiometric: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",

    // Custom DNS
    val dnsMode: String = DNS_OFF,
    val customDns1: String = "",
    val customDns2: String = "",

    // Network and routing
    val splitMode: SplitMode = SplitMode.OFF,
    val splitApps: Set<String> = emptySet(),
    val allowLan: Boolean = false,
    /** [MTU_AUTO] or a value in [MTU_MIN]..[MTU_MAX]. */
    val mtu: Int = MTU_AUTO,
    val proxyType: ProxyType = ProxyType.NONE,
    val proxyHost: String = "",
    val proxyPort: Int = 0,
    val proxyUser: String = "",
    val proxyPass: String = "",

    // System and performance
    val liveSpeedNotification: Boolean = true,
    val statusAlerts: Boolean = true,
    val autoRefreshServers: Boolean = true,

    // App
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val accent: String = "cyan",
    val animations: Boolean = true,
    val haptics: Boolean = true,
    val sound: Boolean = false,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val autoUpdateCheck: Boolean = true,
    val lastUpdateCheckMillis: Long = 0L,

    // Diagnostics
    val verboseLogging: Boolean = false,
) {
    /** The resolvers the Custom DNS page picked. Empty means "not set". */
    fun dnsServers(): List<String> = when (dnsMode) {
        DNS_OFF -> emptyList()
        DNS_CUSTOM -> listOf(customDns1.trim(), customDns2.trim())
            .filter { it.isNotEmpty() && ConfigTools.isValidDns(it) }
        else -> ConfigTools.dnsPresets[dnsMode].orEmpty()
    }

    /**
     * The resolvers that will actually be applied, in order of precedence:
     * Custom DNS, then Threat protection, then DNS leak protection fallback.
     * Empty means "leave as the server pushes".
     */
    fun effectiveDns(): List<String> {
        val custom = dnsServers()
        if (custom.isNotEmpty()) return custom
        if (threatProtection) return ConfigTools.dnsPresets.getValue("adguard")
        return if (dnsLeakProtection) LEAK_PROTECTION_DNS else emptyList()
    }

    /** True when Threat protection is on but Custom DNS is overriding it. */
    fun threatProtectionOverridden(): Boolean = threatProtection && dnsServers().isNotEmpty()

    /** Split tunneling only counts when it has apps to act on. */
    fun splitActive(): Boolean = splitMode != SplitMode.OFF && splitApps.isNotEmpty()

    fun proxyConfigured(): Boolean =
        proxyType != ProxyType.NONE && proxyHost.isNotBlank() && proxyPort in 1..65535

    fun hasPin(): Boolean = pinHash.isNotEmpty() && pinSalt.isNotEmpty()
}

/** SharedPreferences wrapper that exposes every setting as one observable [Prefs]. */
class Settings(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("onevpn_settings", Context.MODE_PRIVATE)

    private val _prefs = MutableStateFlow(load())
    val prefs: StateFlow<Prefs> = _prefs.asStateFlow()

    /** Current value, readable from receivers, services and the tile without collecting a flow. */
    val current: Prefs get() = _prefs.value

    /** Applies [change], persists the result and publishes it. */
    @Synchronized
    fun update(change: (Prefs) -> Prefs) {
        val next = change(_prefs.value)
        if (next == _prefs.value) return
        _prefs.value = next
        save(next)
    }

    /** Back to factory settings. Keeps the selected server, favorites and last sync time. */
    fun resetToDefaults() = update {
        Prefs(
            selectedId = it.selectedId,
            favorites = it.favorites,
            lastSyncMillis = it.lastSyncMillis,
            onboardingDone = it.onboardingDone,
        )
    }

    private fun load(): Prefs = Prefs(
        selectedId = sp.getString("selected_id", null),
        autoReconnect = sp.getBoolean("auto_reconnect", true),
        favorites = sp.getStringSet("favorites", emptySet())?.toSet() ?: emptySet(),
        lastSyncMillis = sp.getLong("last_sync", 0L),
        // Installs that predate the intro already have these keys, so they never see it.
        onboardingDone = sp.getBoolean("onboarding_done", sp.contains("last_sync") || sp.contains("selected_id")),
        vpnPreference = enumOf(sp.getString("vpn_pref", null), VpnPreference.AUTO),
        transportPreference = enumOf(sp.getString("transport_pref", null), TransportPreference.AUTO),

        autoConnectOnLaunch = sp.getBoolean("ac_launch", false),
        autoConnectOnBoot = sp.getBoolean("ac_boot", false),
        autoConnectUntrustedWifi = sp.getBoolean("ac_wifi", false),
        trustedSsids = sp.getStringSet("trusted_ssids", emptySet())?.toSet() ?: emptySet(),
        connectTimeoutSec = CONNECT_TIMEOUT_BUILTIN_SEC,
        serverSelection = enumOf(sp.getString("server_selection", null), ServerSelection.FASTEST),

        killSwitch = sp.getBoolean("kill_switch", true),
        threatProtection = sp.getBoolean("threat_protection", false),
        dnsLeakProtection = sp.getBoolean("dns_leak", true),
        blockIpv6 = sp.getBoolean("block_ipv6", true),
        appLockEnabled = sp.getBoolean("app_lock", false),
        appLockBiometric = sp.getBoolean("app_lock_bio", false),
        pinHash = sp.getString("pin_hash", "") ?: "",
        pinSalt = sp.getString("pin_salt", "") ?: "",

        dnsMode = migrateDns(sp.getString("dns_mode", null) ?: sp.getString("dns_preset", null)),
        customDns1 = sp.getString("dns_custom1", "") ?: "",
        customDns2 = sp.getString("dns_custom2", "") ?: "",

        splitMode = enumOf(sp.getString("split_mode", null), SplitMode.OFF),
        splitApps = sp.getStringSet("split_apps", emptySet())?.toSet() ?: emptySet(),
        allowLan = sp.getBoolean("allow_lan", false),
        mtu = sp.getInt("mtu", MTU_AUTO).let { if (it == MTU_AUTO || it in MTU_MIN..MTU_MAX) it else MTU_AUTO },
        proxyType = enumOf(sp.getString("proxy_type", null), ProxyType.NONE),
        proxyHost = sp.getString("proxy_host", "") ?: "",
        proxyPort = sp.getInt("proxy_port", 0),
        proxyUser = SecureStore.decrypt(sp.getString("proxy_user", "") ?: ""),
        proxyPass = SecureStore.decrypt(sp.getString("proxy_pass", "") ?: ""),

        liveSpeedNotification = sp.getBoolean("live_speed", true),
        statusAlerts = sp.getBoolean("status_alerts", true),
        autoRefreshServers = sp.getBoolean("auto_refresh", true),

        theme = enumOf(sp.getString("theme", null), ThemeMode.SYSTEM),
        accent = sp.getString("accent", "cyan") ?: "cyan",
        animations = sp.getBoolean("animations", true),
        haptics = sp.getBoolean("haptics", true),
        sound = sp.getBoolean("sound", false),
        language = enumOf(sp.getString("language", null), AppLanguage.SYSTEM),
        autoUpdateCheck = sp.getBoolean("auto_update", true),
        lastUpdateCheckMillis = sp.getLong("last_update_check", 0L),

        verboseLogging = sp.getBoolean("verbose_log", false),
    )

    private fun save(p: Prefs) {
        sp.edit()
            .putString("selected_id", p.selectedId)
            .putBoolean("auto_reconnect", p.autoReconnect)
            .putStringSet("favorites", p.favorites.toSet())
            .putLong("last_sync", p.lastSyncMillis)
            .putBoolean("onboarding_done", p.onboardingDone)
            .putString("vpn_pref", p.vpnPreference.name)
            .putString("transport_pref", p.transportPreference.name)

            .putBoolean("ac_launch", p.autoConnectOnLaunch)
            .putBoolean("ac_boot", p.autoConnectOnBoot)
            .putBoolean("ac_wifi", p.autoConnectUntrustedWifi)
            .putStringSet("trusted_ssids", p.trustedSsids.toSet())
            .putInt("connect_timeout", p.connectTimeoutSec)
            .putString("server_selection", p.serverSelection.name)

            .putBoolean("kill_switch", p.killSwitch)
            .putBoolean("threat_protection", p.threatProtection)
            .putBoolean("dns_leak", p.dnsLeakProtection)
            .putBoolean("block_ipv6", p.blockIpv6)
            .putBoolean("app_lock", p.appLockEnabled)
            .putBoolean("app_lock_bio", p.appLockBiometric)
            .putString("pin_hash", p.pinHash)
            .putString("pin_salt", p.pinSalt)

            .putString("dns_mode", p.dnsMode)
            .putString("dns_custom1", p.customDns1)
            .putString("dns_custom2", p.customDns2)

            .putString("split_mode", p.splitMode.name)
            .putStringSet("split_apps", p.splitApps.toSet())
            .putBoolean("allow_lan", p.allowLan)
            .putInt("mtu", p.mtu)
            .putString("proxy_type", p.proxyType.name)
            .putString("proxy_host", p.proxyHost)
            .putInt("proxy_port", p.proxyPort)
            .putString("proxy_user", SecureStore.encrypt(p.proxyUser))
            .putString("proxy_pass", SecureStore.encrypt(p.proxyPass))

            .putBoolean("live_speed", p.liveSpeedNotification)
            .putBoolean("status_alerts", p.statusAlerts)
            .putBoolean("auto_refresh", p.autoRefreshServers)

            .putString("theme", p.theme.name)
            .putString("accent", p.accent)
            .putBoolean("animations", p.animations)
            .putBoolean("haptics", p.haptics)
            .putBoolean("sound", p.sound)
            .putString("language", p.language.name)
            .putBoolean("auto_update", p.autoUpdateCheck)
            .putLong("last_update_check", p.lastUpdateCheckMillis)

            .putBoolean("verbose_log", p.verboseLogging)
            .apply()
    }

    private fun migrateDns(value: String?): String =
        if (value == null || (value != DNS_OFF && value != DNS_CUSTOM && value !in ConfigTools.dnsPresets)) DNS_OFF else value

    private inline fun <reified T : Enum<T>> enumOf(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback
}
