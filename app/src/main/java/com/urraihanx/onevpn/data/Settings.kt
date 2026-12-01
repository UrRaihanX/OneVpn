package com.urraihanx.onevpn.data

import android.content.Context
import android.content.SharedPreferences

/** Small SharedPreferences wrapper. All reads are cheap, writes are async. */
class Settings(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("onevpn_settings", Context.MODE_PRIVATE)

    var selectedId: String?
        get() = prefs.getString(KEY_SELECTED, null)
        set(value) = prefs.edit().putString(KEY_SELECTED, value).apply()

    var autoReconnect: Boolean
        get() = prefs.getBoolean(KEY_AUTO_RECONNECT, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_RECONNECT, value).apply()

    /** "off" or a key of [ConfigTools.dnsPresets]. */
    var dnsPreset: String
        get() = prefs.getString(KEY_DNS, "off") ?: "off"
        set(value) = prefs.edit().putString(KEY_DNS, value).apply()

    var favorites: Set<String>
        get() = prefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_FAVORITES, value.toSet()).apply()

    var lastSyncMillis: Long
        get() = prefs.getLong(KEY_LAST_SYNC, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC, value).apply()

    fun dnsServers(): List<String> = ConfigTools.dnsPresets[dnsPreset].orEmpty()

    private companion object {
        const val KEY_SELECTED = "selected_id"
        const val KEY_AUTO_RECONNECT = "auto_reconnect"
        const val KEY_DNS = "dns_preset"
        const val KEY_FAVORITES = "favorites"
        const val KEY_LAST_SYNC = "last_sync"
    }
}
