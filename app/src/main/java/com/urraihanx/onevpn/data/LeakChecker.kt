package com.urraihanx.onevpn.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class ExternalDnsServer(
    val ip: String,
    val org: String = "",
    val country: String = "",
) {
    fun display(): String {
        val meta = listOf(org, country).filter { it.isNotBlank() }.joinToString(", ")
        return if (meta.isNotBlank()) "$ip ($meta)" else ip
    }
}

data class LeakTestResult(
    val checking: Boolean = false,
    val checkedAtMs: Long = 0L,
    val publicIp: String = "",
    val ipv6Address: String = "",
    val location: String = "",
    val isp: String = "",
    val dnsServers: List<String> = emptyList(),
    val externalDns: List<ExternalDnsServer> = emptyList(),
    val externalDnsLeaking: Boolean? = null,
    val error: String? = null,
) {
    /**
     * bash.ws reports "may be leaking" whenever the DNS resolver ASN/IP differs from the HTTP exit
     * IP — which happens both for public resolvers (1.1.1.1, 8.8.8.8) and when a VPNGate relay
     * forwards port-53 queries through a resolver in the VPN exit country. Treat resolvers as safe
     * only when EVERY observed resolver either sits in the VPN exit country or belongs to the
     * user's configured public DNS provider.
     */
    fun resolversSafeForTunnel(expectedDns: List<String>, serverCountry: String = ""): Boolean {
        if (externalDns.isEmpty()) return false
        val exitCountry = location.substringAfterLast(", ", missingDelimiterValue = location)
            .trim()
            .ifBlank { serverCountry.trim() }
        val expectedSet = expectedDns.map { it.trim() }.toSet()
        return externalDns.all { resolver ->
            resolver.ip in expectedSet ||
                (exitCountry.isNotBlank() && resolver.country.equals(exitCountry, ignoreCase = true)) ||
                matchesExpectedProvider(resolver, expectedSet)
        }
    }

    private fun matchesExpectedProvider(resolver: ExternalDnsServer, expected: Set<String>): Boolean {
        if (expected.isEmpty()) return false
        val org = resolver.org.lowercase()
        if (org.isBlank()) return false
        val wantsCloudflare = expected.any { it in setOf("1.1.1.1", "1.0.0.1", "1.1.1.2", "1.0.0.2") }
        val wantsGoogle = expected.any { it in setOf("8.8.8.8", "8.8.4.4") }
        val wantsQuad9 = expected.any { it in setOf("9.9.9.9", "149.112.112.112") }
        val wantsAdGuard = expected.any { it in setOf("94.140.14.14", "94.140.15.15") }
        return (wantsCloudflare && "cloudflare" in org) ||
            (wantsGoogle && "google" in org) ||
            (wantsQuad9 && ("quad9" in org || "woodynet" in org || "packet clearing" in org)) ||
            (wantsAdGuard && ("adguard" in org || "dataclub" in org))
    }
}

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
    private val random = SecureRandom()

    suspend fun run(): LeakTestResult = withContext(Dispatchers.IO) {
        val dns = activeDnsServers()
        val ipv6 = fetchIpv6().orEmpty()
        val (extDns, extLeaking) = probeExternalDns()
        val geo = fetchIpWhoIs() ?: fetchIpify()
        if (geo != null) {
            geo.copy(
                checking = false,
                checkedAtMs = System.currentTimeMillis(),
                ipv6Address = ipv6,
                dnsServers = dns,
                externalDns = extDns,
                externalDnsLeaking = extLeaking,
            )
        } else {
            LeakTestResult(
                checking = false,
                checkedAtMs = System.currentTimeMillis(),
                ipv6Address = ipv6,
                dnsServers = dns,
                externalDns = extDns,
                externalDnsLeaking = extLeaking,
                error = "Could not reach IP check service.",
            )
        }
    }

    private fun activeDnsServers(): List<String> = runCatching {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        // cm.activeNetwork returns the underlying cellular/Wi-Fi network on Android; prefer the
        // active TRANSPORT_VPN interface when a tunnel is up so we check the tunnel's real DNS.
        @Suppress("DEPRECATION")
        val vpnNetwork = cm.allNetworks.firstOrNull { network ->
            cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
        val target = vpnNetwork ?: cm.activeNetwork ?: return@runCatching emptyList()
        val props = cm.getLinkProperties(target) ?: return@runCatching emptyList()
        props.dnsServers.mapNotNull { it.hostAddress?.trim() }.filter { it.isNotEmpty() }.distinct()
    }.getOrDefault(emptyList())

    /**
     * Performs a real external DNS leak test by resolving unique subdomains through the
     * device's active DNS path and querying which recursive resolvers actually contacted bash.ws.
     */
    private fun probeExternalDns(): Pair<List<ExternalDnsServer>, Boolean?> = runCatching {
        val testId = 1_000_000 + random.nextInt(8_999_999)
        for (i in 1..4) {
            runCatching { InetAddress.getByName("$i.$testId.bash.ws") }
        }
        val req = Request.Builder()
            .url("https://bash.ws/dnsleak/test/$testId?json")
            .header("User-Agent", "OneVPN")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList<ExternalDnsServer>() to null
            val arr = json.parseToJsonElement(IoSafety.readBodyBounded(resp.body, MAX_RESPONSE_BYTES)) as? JsonArray
                ?: return@use emptyList<ExternalDnsServer>() to null
            val servers = ArrayList<ExternalDnsServer>()
            val seen = HashSet<String>()
            var leaking: Boolean? = null
            for (el in arr) {
                val obj = el as? JsonObject ?: continue
                val type = (obj["type"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                when (type) {
                    "dns" -> {
                        val ip = (obj["ip"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                        if (ip.isNotEmpty() && seen.add(ip)) {
                            val org = (obj["org"] as? JsonPrimitive)?.contentOrNull?.trim()
                                ?.ifBlank { (obj["asn"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty() }
                                .orEmpty()
                            val country = (obj["country_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                            servers.add(ExternalDnsServer(ip = ip, org = org, country = country))
                        }
                    }
                    "conclusion" -> {
                        val text = (obj["ip"] as? JsonPrimitive)?.contentOrNull.orEmpty().lowercase()
                        leaking = when {
                            "not leaking" in text -> false
                            "leaking" in text -> true
                            else -> null
                        }
                    }
                }
            }
            servers.take(4) to leaking
        }
    }.getOrDefault(emptyList<ExternalDnsServer>() to null)

    private fun fetchIpWhoIs(): LeakTestResult? = runCatching {
        val req = Request.Builder()
            .url("https://ipwho.is/")
            .header("User-Agent", "OneVPN")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val obj = json.parseToJsonElement(IoSafety.readBodyBounded(resp.body, MAX_RESPONSE_BYTES)) as? JsonObject ?: return@use null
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
            val obj = json.parseToJsonElement(IoSafety.readBodyBounded(resp.body, MAX_RESPONSE_BYTES)) as? JsonObject ?: return@use null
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
            val obj = json.parseToJsonElement(IoSafety.readBodyBounded(resp.body, MAX_RESPONSE_BYTES)) as? JsonObject ?: return@use null
            val ip = (obj["ip"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            ip.takeIf { it.contains(":") }
        }
    }.getOrNull()

    private companion object {
        const val MAX_RESPONSE_BYTES = 128L * 1024
    }
}
