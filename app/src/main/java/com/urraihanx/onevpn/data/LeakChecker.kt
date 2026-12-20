package com.urraihanx.onevpn.data

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class LeakTestResult(
    val checking: Boolean = false,
    val checkedAtMs: Long = 0L,
    val publicIp: String = "",
    val ipv6Address: String = "",
    val location: String = "",
    val isp: String = "",
    val dnsServers: List<String> = emptyList(),
    val error: String? = null,
)

class LeakChecker(
    context: Context,
    client: OkHttpClient,
) {
    private val appContext = context.applicationContext
    private val http = client.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()
    private val v6Http = client.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun run(): LeakTestResult = withContext(Dispatchers.IO) {
        val dns = activeDnsServers()
        val ipv6 = fetchIpv6().orEmpty()
        val geo = fetchIpWhoIs() ?: fetchIpify()
        if (geo != null) {
            geo.copy(
                checking = false,
                checkedAtMs = System.currentTimeMillis(),
                ipv6Address = ipv6,
                dnsServers = dns,
            )
        } else {
            LeakTestResult(
                checking = false,
                checkedAtMs = System.currentTimeMillis(),
                ipv6Address = ipv6,
                dnsServers = dns,
                error = "Could not reach IP check service.",
            )
        }
    }

    private fun activeDnsServers(): List<String> = runCatching {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = cm.activeNetwork ?: return@runCatching emptyList()
        val props = cm.getLinkProperties(active) ?: return@runCatching emptyList()
        props.dnsServers.mapNotNull { it.hostAddress?.trim() }.filter { it.isNotEmpty() }.distinct()
    }.getOrDefault(emptyList())

    private fun fetchIpWhoIs(): LeakTestResult? = runCatching {
        val req = Request.Builder()
            .url("https://ipwho.is/")
            .header("User-Agent", "OneVPN")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()) as? JsonObject ?: return@use null
            val ip = (obj["ip"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (ip.isBlank()) return@use null
            val city = (obj["city"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val country = (obj["country"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val conn = obj["connection"] as? JsonObject
            val isp = (conn?.get("isp") as? JsonPrimitive)?.contentOrNull
                ?: (conn?.get("org") as? JsonPrimitive)?.contentOrNull
                ?: ""
            val loc = listOf(city, country).filter { it.isNotBlank() }.joinToString(", ")
            LeakTestResult(publicIp = ip, location = loc, isp = isp)
        }
    }.getOrNull()

    private fun fetchIpify(): LeakTestResult? = runCatching {
        val req = Request.Builder()
            .url("https://api.ipify.org?format=json")
            .header("User-Agent", "OneVPN")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()) as? JsonObject ?: return@use null
            val ip = (obj["ip"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (ip.isBlank()) return@use null
            LeakTestResult(publicIp = ip)
        }
    }.getOrNull()

    /** Probes an IPv6-only endpoint; returns the public IPv6 address if IPv6 is reachable. */
    private fun fetchIpv6(): String? = runCatching {
        val req = Request.Builder()
            .url("https://api6.ipify.org?format=json")
            .header("User-Agent", "OneVPN")
            .build()
        v6Http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()) as? JsonObject ?: return@use null
            val ip = (obj["ip"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            ip.takeIf { it.contains(":") }
        }
    }.getOrNull()
}
