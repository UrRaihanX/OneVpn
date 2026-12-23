package com.urraihanx.onevpn.data

import android.os.Build
import com.urraihanx.onevpn.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * In-memory ring buffer for app and VPN engine log lines. Nothing is written to disk
 * unless the user exports it. Credentials are masked before a line is stored.
 */
object AppLog {
    private const val MAX_LINES = 2000

    private val lock = Any()
    private val lines = ArrayDeque<String>()
    private val time = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    private val mgmtAuthCmd = Regex("""(?i)(MANAGEMENT:\s*CMD\s*'(?:username|password))\b[^'\r\n]*'?""")
    private val secret = Regex("""(?i)\b(privatekey|presharedkey|password|passwd|pass|username|user|auth-user-pass|auth-token|secret|token|proxy_pass|authorization)\b(\s*[=:]\s*|\s+)\S+""")
    private val bearerAuth = Regex("""(?i)\b(bearer)\s+\S+""")
    private val pemPrivateKey = Regex("""(?s)-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----.*?(?:-----END [A-Z0-9 ]*PRIVATE KEY-----|$)""")

    /** Debug lines are only kept while verbose logging is on. Set from [Settings]. */
    @Volatile
    var verbose: Boolean = false

    private val _version = MutableStateFlow(0L)

    /** Bumps on every new line so a viewer can re-read [snapshot]. */
    val version: StateFlow<Long> = _version.asStateFlow()

    fun i(tag: String, message: String) = add("I", tag, message)

    fun e(tag: String, message: String, error: Throwable? = null) {
        add("E", tag, if (error == null) message else "$message: ${error.javaClass.simpleName} ${error.message.orEmpty()}")
    }

    fun d(tag: String, message: String) {
        if (verbose) add("D", tag, message)
    }

    /** A line from the OpenVPN engine. */
    fun engine(message: String) = add("V", "engine", message)

    fun snapshot(): List<String> = synchronized(lock) { lines.toList() }

    fun clear() {
        synchronized(lock) {
            lines.clear()
            _version.value = _version.value + 1
        }
    }

    /** The whole buffer as text with a short device header, ready to copy or export. */
    fun asText(): String {
        val head = buildString {
            appendLine("OneVPN ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Verbose logging: $verbose")
            appendLine("----")
        }
        return head + snapshot().joinToString("\n")
    }

    internal fun redact(message: String): String {
        val noPem = pemPrivateKey.replace(message, "[REDACTED PRIVATE KEY]")
        val noMgmt = mgmtAuthCmd.replace(noPem) { m -> "${m.groupValues[1]} ***'" }
        val noBearer = bearerAuth.replace(noMgmt) { m -> "${m.groupValues[1]} ***" }
        return secret.replace(noBearer) { m -> "${m.groupValues[1]}=***" }
    }

    private fun add(level: String, tag: String, message: String) {
        val clean = redact(message)
        val line = "${LocalTime.now().format(time)} $level/$tag $clean"
        synchronized(lock) {
            if (lines.size >= MAX_LINES) lines.removeFirst()
            lines.addLast(line)
            _version.value = _version.value + 1
        }
    }
}
