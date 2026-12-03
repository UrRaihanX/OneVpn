package com.urraihanx.onevpn.system

import com.urraihanx.onevpn.BuildConfig
import com.urraihanx.onevpn.data.AppLog
import com.urraihanx.onevpn.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/** Result of one check against the GitHub Releases API. */
sealed interface UpdateResult {
    data object Idle : UpdateResult
    data object Checking : UpdateResult
    data object UpToDate : UpdateResult
    /** The repository has no published release yet (HTTP 404). */
    data object NoRelease : UpdateResult
    data class Available(val version: String, val notes: String, val downloadUrl: String, val pageUrl: String) : UpdateResult
    data class Failed(val reason: String) : UpdateResult
}

/** Checks https://api.github.com/repos/UrRaihanX/OneVpn/releases/latest against BuildConfig.VERSION_NAME. */
class UpdateManager(
    private val client: OkHttpClient,
    private val settings: Settings,
) {
    private val _result = MutableStateFlow<UpdateResult>(UpdateResult.Idle)
    val result: StateFlow<UpdateResult> = _result.asStateFlow()

    /** The automatic check only opens a dialog once per found version. */
    private var announced: String? = null

    fun dismiss() {
        (_result.value as? UpdateResult.Available)?.let { announced = it.version }
        _result.value = UpdateResult.Idle
    }

    /** True when a not-yet-announced update should be shown as a dialog. */
    fun pendingAnnouncement(): UpdateResult.Available? =
        (_result.value as? UpdateResult.Available)?.takeIf { it.version != announced }

    /** Once a day at most, only when Auto-Update Check is on. Silent unless a newer release exists. */
    suspend fun autoCheck() {
        val p = settings.current
        if (!p.autoUpdateCheck) return
        if (System.currentTimeMillis() - p.lastUpdateCheckMillis < DAY_MS) return
        check(silent = true)
    }

    suspend fun check(silent: Boolean = false) {
        if (!silent) _result.value = UpdateResult.Checking
        val outcome = withContext(Dispatchers.IO) { fetch() }
        if (outcome !is UpdateResult.Failed) settings.update { it.copy(lastUpdateCheckMillis = System.currentTimeMillis()) }
        _result.value = if (silent && outcome !is UpdateResult.Available) UpdateResult.Idle else outcome
    }

    private fun fetch(): UpdateResult {
        val request = Request.Builder()
            .url(RELEASES_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "OneVPN/${BuildConfig.VERSION_NAME}")
            .build()
        return try {
            client.newCall(request).execute().use { r ->
                if (r.code == 404) return UpdateResult.NoRelease
                if (!r.isSuccessful) return UpdateResult.Failed("HTTP ${r.code}")
                val root = Json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject
                if (root["draft"]?.jsonPrimitive?.content == "true") return UpdateResult.NoRelease
                val tag = root["tag_name"]?.jsonPrimitive?.content ?: return UpdateResult.Failed("No tag in response")
                if (!isNewer(tag, BuildConfig.VERSION_NAME)) return UpdateResult.UpToDate
                val page = root["html_url"]?.jsonPrimitive?.content ?: RELEASES_PAGE
                val apk = root["assets"]?.jsonArray
                    ?.map { it as JsonObject }
                    ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk", ignoreCase = true) == true }
                    ?.get("browser_download_url")?.jsonPrimitive?.content
                UpdateResult.Available(
                    version = tag.removePrefix("v").removePrefix("V"),
                    notes = root["body"]?.let { (it as? JsonPrimitive)?.content }.orEmpty().take(1500),
                    downloadUrl = apk ?: page,
                    pageUrl = page,
                )
            }
        } catch (e: Exception) {
            AppLog.e(TAG, "Update check failed", e)
            UpdateResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    companion object {
        private const val TAG = "Update"
        private const val DAY_MS = 24L * 60 * 60 * 1000
        const val RELEASES_URL = "https://api.github.com/repos/UrRaihanX/OneVpn/releases/latest"
        const val RELEASES_PAGE = "https://github.com/UrRaihanX/OneVpn/releases"

        /** Numeric dotted-version compare. "v2.1.0" > "2.0.0". Pre-release suffixes are ignored. */
        fun isNewer(remote: String, local: String): Boolean {
            fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V")
                .substringBefore('-').substringBefore('+')
                .split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(remote)
            val b = parts(local)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}
