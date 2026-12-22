package com.urraihanx.onevpn.system

import com.urraihanx.onevpn.BuildConfig
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
import com.urraihanx.onevpn.data.AppLog
import com.urraihanx.onevpn.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    data class Available(
        val version: String,
        val notes: String,
        val downloadUrl: String,
        val pageUrl: String,
        val sha256: String? = null,
    ) : UpdateResult {
        val canDownloadInApp: Boolean
            get() = !sha256.isNullOrBlank() && UpdateManager.isTrustedReleaseDownloadUrl(downloadUrl)
    }
    data class Failed(val reason: String) : UpdateResult
}

/** Checks releases and securely stages verified APK updates. */
sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(val percent: Int, val bytes: Long, val total: Long) : UpdateDownloadState
    data object Verifying : UpdateDownloadState
    data class Ready(val file: File) : UpdateDownloadState
    data class Failed(val reason: String) : UpdateDownloadState
}

class UpdateManager(
    private val context: Context,
    private val client: OkHttpClient,
    private val settings: Settings,
) {
    private val _download = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val download: StateFlow<UpdateDownloadState> = _download.asStateFlow()
    private val downloadLock = Mutex()

    suspend fun download(update: UpdateResult.Available) {
        if (!downloadLock.tryLock()) return
        try {
            _download.value = UpdateDownloadState.Downloading(0, 0, 0)
            val file = withContext(Dispatchers.IO) {
                val expected = update.sha256 ?: error("Release SHA-256 checksum missing. APK download was stopped.")
                check(isTrustedReleaseDownloadUrl(update.downloadUrl)) {
                    "This release has no trusted APK asset for in-app installation."
                }
                val folder = File(context.cacheDir, "updates").apply { mkdirs() }
                val temp = File(folder, "onevpn-update.apk.part")
                val target = File(folder, "onevpn-update.apk")
                val request = Request.Builder().url(update.downloadUrl)
                    .header("User-Agent", "OneVPN/" + BuildConfig.VERSION_NAME).build()
                client.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "APK download failed: HTTP " + response.code }
                    val body = response.body ?: error("Empty APK response")
                    val total = body.contentLength().coerceAtLeast(0)
                    check(total <= MAX_APK_BYTES) { "Update APK exceeds maximum allowed size." }
                    var count = 0L
                    body.byteStream().use { input ->
                        temp.outputStream().buffered().use { output ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                count += n
                                if (count > MAX_APK_BYTES) {
                                    temp.delete()
                                    error("Update APK exceeds maximum allowed size.")
                                }
                                output.write(buffer, 0, n)
                                val percent = if (total > 0) ((count * 100) / total).toInt().coerceIn(0, 100) else -1
                                _download.value = UpdateDownloadState.Downloading(percent, count, total)
                            }
                        }
                    }
                    check(count > 0) { "Downloaded APK is empty" }
                }
                _download.value = UpdateDownloadState.Verifying
                val digest = MessageDigest.getInstance("SHA-256")
                temp.inputStream().buffered().use { input ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        digest.update(buffer, 0, n)
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                if (!actual.equals(expected, ignoreCase = true)) {
                    temp.delete()
                    error("APK checksum mismatch. File rejected.")
                }
                if (!verifyApkSignatureMatchesCurrentApp(temp)) {
                    temp.delete()
                    error("APK signing certificate mismatch. Update rejected.")
                }
                if (target.exists()) target.delete()
                check(temp.renameTo(target)) { "Could not finalize APK file" }
                target
            }
            _download.value = UpdateDownloadState.Ready(file)
        } catch (e: Exception) {
            AppLog.e(TAG, "APK download/verification failed", e)
            _download.value = UpdateDownloadState.Failed(e.message ?: "Update failed")
        } finally {
            downloadLock.unlock()
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyApkSignatureMatchesCurrentApp(apkFile: File): Boolean {
        return try {
            val pm = context.packageManager
            val installedDigests = signingDigestsForInstalled(pm, context.packageName)
            val archiveDigests = signingDigestsForArchive(pm, apkFile.absolutePath)
            if (installedDigests.isEmpty() || archiveDigests.isEmpty()) return false
            if (installedDigests.size > 1 || archiveDigests.size > 1) {
                installedDigests == archiveDigests
            } else {
                installedDigests.first() == archiveDigests.first()
            }
        } catch (e: Exception) {
            AppLog.e(TAG, "APK signature check failed", e)
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun signingDigestsForInstalled(pm: PackageManager, pkg: String): Set<String> {
        val info = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
        }
        return extractCertDigests(info)
    }

    @Suppress("DEPRECATION")
    private fun signingDigestsForArchive(pm: PackageManager, path: String): Set<String> {
        val info = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES)
        } ?: return emptySet()
        return extractCertDigests(info)
    }

    @Suppress("DEPRECATION")
    private fun extractCertDigests(info: android.content.pm.PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val signingInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners else signingInfo.signingCertificateHistory
        } else {
            info.signatures
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.map { sig ->
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }.toSet()
    }

    fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= 26) {
            context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun installDownloaded(): Boolean {
        val ready = _download.value as? UpdateDownloadState.Ready ?: return false
        if (!canInstallPackages()) {
            openInstallPermissionSettings()
            return false
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", ready.file)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    fun resetDownload() { _download.value = UpdateDownloadState.Idle }

    private val _result = MutableStateFlow<UpdateResult>(UpdateResult.Idle)
    val result: StateFlow<UpdateResult> = _result.asStateFlow()

    private val _dialogVisible = MutableStateFlow(false)
    val dialogVisible: StateFlow<Boolean> = _dialogVisible.asStateFlow()

    /** The automatic check only opens a dialog once per found version. */
    private var announced: String? = null

    fun dismiss() {
        (_result.value as? UpdateResult.Available)?.let { announced = it.version }
        _dialogVisible.value = false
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
        if (outcome is UpdateResult.Available && outcome.version != announced) {
            _dialogVisible.value = true
        }
    }

    private fun fetchViaWebFallback(): UpdateResult? {
        val request = Request.Builder()
            .url(RELEASES_LATEST_WEB)
            .header("User-Agent", "OneVPN/${BuildConfig.VERSION_NAME}")
            .build()
        return runCatching {
            client.newCall(request).execute().use { r ->
                if (r.code == 404) return@use UpdateResult.NoRelease
                if (!r.isSuccessful) return@use null
                val finalUrl = r.request.url.toString()
                if (!finalUrl.contains("/releases/tag/")) return@use UpdateResult.NoRelease
                val tag = finalUrl.substringAfter("/releases/tag/")
                    .substringBefore("?")
                    .substringBefore("#")
                    .trim()
                if (tag.isEmpty() || tag.contains("/") || tag.contains("..")) return@use UpdateResult.NoRelease
                if (!isNewer(tag, BuildConfig.VERSION_NAME)) return@use UpdateResult.UpToDate
                val candidateApkUrl = "$RELEASES_DOWNLOAD_PREFIX$tag/OneVPN.apk"
                val candidateShaUrl = "$RELEASES_DOWNLOAD_PREFIX$tag/OneVPN.apk.sha256"
                val checksum = runCatching {
                    client.newCall(Request.Builder().url(candidateShaUrl).header("User-Agent", "OneVPN").build())
                        .execute().use { resp ->
                            if (resp.isSuccessful) {
                                Regex("(?i)\\b[a-f0-9]{64}\\b")
                                    .find(com.urraihanx.onevpn.data.IoSafety.readBodyBounded(resp.body, MAX_CHECKSUM_BYTES))
                                    ?.value
                            } else null
                        }
                }.getOrNull()
                UpdateResult.Available(
                    version = tag.removePrefix("v").removePrefix("V"),
                    notes = "",
                    sha256 = checksum,
                    downloadUrl = if (checksum != null) candidateApkUrl else finalUrl,
                    pageUrl = finalUrl,
                )
            }
        }.getOrNull()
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
                if (r.code == 403 || r.code == 429) {
                    return fetchViaWebFallback() ?: UpdateResult.Failed("Rate limit reached. Try again later.")
                }
                if (!r.isSuccessful) return UpdateResult.Failed("HTTP ${r.code}")
                val root = Json.parseToJsonElement(
                    com.urraihanx.onevpn.data.IoSafety.readBodyBounded(r.body, MAX_RELEASE_JSON_BYTES),
                ).jsonObject
                if (root["draft"]?.jsonPrimitive?.content == "true") return UpdateResult.NoRelease
                val tag = root["tag_name"]?.jsonPrimitive?.content ?: return UpdateResult.Failed("No tag in response")
                if (!isNewer(tag, BuildConfig.VERSION_NAME)) return UpdateResult.UpToDate
                val page = root["html_url"]?.jsonPrimitive?.content ?: RELEASES_PAGE
                val assets = root["assets"]?.jsonArray?.map { it as JsonObject }.orEmpty()
                val apk = assets.firstOrNull {
                    it["name"]?.jsonPrimitive?.content?.endsWith(".apk", ignoreCase = true) == true
                }?.get("browser_download_url")?.jsonPrimitive?.content
                val notes = root["body"]?.let { (it as? JsonPrimitive)?.content }.orEmpty().take(1500)
                val noteChecksum = Regex("(?i)SHA256\\s*[:=]\\s*([a-f0-9]{64})").find(notes)?.groupValues?.get(1)
                val checksumUrl = assets.firstOrNull {
                    val name = it["name"]?.jsonPrimitive?.content.orEmpty().lowercase()
                    name.endsWith(".sha256") || name.endsWith(".sha256sum")
                }?.get("browser_download_url")?.jsonPrimitive?.content
                val assetChecksum = checksumUrl?.let { url ->
                    runCatching {
                        client.newCall(Request.Builder().url(url).header("User-Agent", "OneVPN").build())
                            .execute().use { response ->
                                if (response.isSuccessful) Regex("(?i)\\b[a-f0-9]{64}\\b")
                                    .find(
                                        com.urraihanx.onevpn.data.IoSafety.readBodyBounded(response.body, MAX_CHECKSUM_BYTES),
                                    )?.value else null
                            }
                    }.getOrNull()
                }
                val checksum = noteChecksum ?: assetChecksum
                UpdateResult.Available(
                    version = tag.removePrefix("v").removePrefix("V"),
                    notes = notes,
                    sha256 = checksum,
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
        private const val MAX_APK_BYTES = 100L * 1024 * 1024
        private const val MAX_RELEASE_JSON_BYTES = 512L * 1024
        private const val MAX_CHECKSUM_BYTES = 8L * 1024
        const val RELEASES_URL = "https://api.github.com/repos/UrRaihanX/OneVpn/releases/latest"
        const val RELEASES_PAGE = "https://github.com/UrRaihanX/OneVpn/releases"
        const val RELEASES_LATEST_WEB = "https://github.com/UrRaihanX/OneVpn/releases/latest"
        const val RELEASES_DOWNLOAD_PREFIX = "https://github.com/UrRaihanX/OneVpn/releases/download/"

        fun isTrustedReleaseDownloadUrl(url: String): Boolean =
            url.startsWith(RELEASES_DOWNLOAD_PREFIX) && !url.contains("..") && url.endsWith(".apk", ignoreCase = true)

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
