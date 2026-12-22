package com.urraihanx.onevpn.data

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Syncs the server list from `UrRaihanX/OneVpnServer` (branch `data`), caches it
 * on disk, downloads and sanitizes profiles, and stores user-imported profiles.
 */
class ServerRepository(
    context: Context,
    client: OkHttpClient,
) {
    private val appContext = context.applicationContext
    private val http = client.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val serverListSerializer = ListSerializer(Server.serializer())
    private val storeLock = Mutex()

    private val cacheFile = File(appContext.filesDir, "servers_cache.json")
    private val importedIndex = File(appContext.filesDir, "imported_servers.json")
    private val configDir = File(appContext.filesDir, "configs").apply { mkdirs() }
    private val importDir = File(appContext.filesDir, "imports").apply { mkdirs() }

    // ---- sync -------------------------------------------------------------

    fun loadCached(): List<Server> = readList(cacheFile)

    fun loadImported(): List<Server> = readList(importedIndex)

    /** Bytes used by the synced server list and downloaded profiles. Imported profiles are not counted. */
    fun cacheSizeBytes(): Long =
        (if (cacheFile.exists()) cacheFile.length() else 0L) +
            (configDir.listFiles()?.sumOf { it.length() } ?: 0L)

    /**
     * Deletes the synced server list and every downloaded profile. Profiles the user
     * imported are kept. Returns the number of bytes freed.
     */
    suspend fun clearCache(): Long = withContext(Dispatchers.IO) {
        storeLock.withLock {
            val before = cacheSizeBytes()
            cacheFile.delete()
            configDir.listFiles()?.forEach { it.delete() }
            before - cacheSizeBytes()
        }
    }

    /**
     * Fast path: servers_meta.json, then servers.json, from raw.githubusercontent.com
     * (no API quota). Fallback: Git Trees API scan for .ovpn and .conf blobs.
     * Never throws; failures come back as cached data plus a warning.
     */
    suspend fun sync(): SyncResult = withContext(Dispatchers.IO) {
        val cached = loadCached()
        val prevPing = cached.mapNotNull { s -> s.pingMs?.let { s.id to it } }.toMap()
        try {
            for (file in META_FILES) {
                val parsed = tryMetaFile(file, prevPing)
                if (!parsed.isNullOrEmpty()) return@withContext commit(parsed)
            }
            if (ManifestVerifier.isEnforcementEnabled()) {
                return@withContext SyncResult(cached, true, "Server list signature verification failed. Showing cached servers.")
            }
            val tree = tryTreeApi(prevPing)
            if (tree.rateLimited) {
                return@withContext SyncResult(cached, true, "GitHub rate limit reached. Showing cached servers.")
            }
            if (tree.servers.isNotEmpty()) return@withContext commit(tree.servers)
            if (tree.notFound) {
                return@withContext SyncResult(
                    cached, true,
                    "Repository $OWNER/$REPO (branch $BRANCH) not found or private.",
                )
            }
            SyncResult(cached, true, "No servers found in $OWNER/$REPO ($BRANCH).")
        } catch (e: IOException) {
            SyncResult(cached, true, "Offline or network timeout. Showing cached servers.")
        } catch (e: Exception) {
            SyncResult(cached, true, "Sync failed. Showing cached servers.")
        }
    }

    private suspend fun commit(servers: List<Server>): SyncResult = storeLock.withLock {
        val sorted = servers.sortedWith(compareBy<Server>({ it.country }, { it.name }))
        runCatching {
            IoSafety.writeAtomicText(cacheFile, SecureStore.encrypt(json.encodeToString(serverListSerializer, sorted)))
        }
        pruneConfigCache(sorted)
        SyncResult(sorted, false, null)
    }

    private fun tryMetaFile(file: String, prevPing: Map<String, Int>): List<Server>? {
        val (code, body) = get(rawUrl(file), MAX_LIST_BYTES) ?: return null
        if (code != 200) return null
        if (ManifestVerifier.isEnforcementEnabled()) {
            val (sigCode, sigBody) = get(rawUrl("$file.sig"), 4096L) ?: return null
            if (sigCode != 200) return null
            val ok = ManifestVerifier.verifyBase64(
                body.toByteArray(Charsets.UTF_8),
                sigBody.trim(),
                ManifestVerifier.PINNED_PUBLIC_KEY_B64,
            )
            if (!ok) {
                AppLog.e("ServerRepository", "Rejected $file: invalid Ed25519 manifest signature")
                return null
            }
        }
        return runCatching { parseServers(body, prevPing) }.getOrNull()
    }

    private class TreeAttempt(
        val servers: List<Server> = emptyList(),
        val notFound: Boolean = false,
        val rateLimited: Boolean = false,
    )

    private fun tryTreeApi(prevPing: Map<String, Int>): TreeAttempt {
        val url = "https://api.github.com/repos/$OWNER/$REPO/git/trees/$BRANCH?recursive=1"
        val request = Request.Builder().url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .header("X-GitHub-Api-Version", "2022-11-28")
            .build()
        http.newCall(request).execute().use { resp ->
            val code = resp.code
            if (code == 404) return TreeAttempt(notFound = true)
            if (code == 429 || (code == 403 && resp.header("x-ratelimit-remaining") == "0")) {
                return TreeAttempt(rateLimited = true)
            }
            if (code != 200) return TreeAttempt()
            val body = IoSafety.readBodyBounded(resp.body, MAX_LIST_BYTES)
            val root = json.parseToJsonElement(body) as? JsonObject
                ?: return TreeAttempt()
            val tree = root["tree"] as? JsonArray ?: return TreeAttempt()
            val out = ArrayList<Server>()
            for (entry in tree) {
                val o = entry as? JsonObject ?: continue
                if (o.str("type") != "blob") continue
                val path = o.str("path")
                val server = serverFromPath(path, "0", prevPing[path]) ?: continue
                out.add(server)
            }
            return TreeAttempt(servers = out)
        }
    }

    // ---- parsing ----------------------------------------------------------

    /**
     * Schema of servers_meta.json / servers.json:
     * `{ last_updated_unix, servers: [ { ip, port, protocol, country, country_code,
     * flag_emoji, city, source, username, password, config_path, config_url, ... } ] }`.
     * A bare top-level array is accepted too. Entries whose config is a `.conf`
     * (or whose `vpn_type`/`type` says wireguard) are treated as WireGuard.
     */
    internal fun parseServers(body: String, prevPing: Map<String, Int>): List<Server> {
        val root = json.parseToJsonElement(body)
        var version = "0"
        val list: JsonArray = when (root) {
            is JsonObject -> {
                version = root.str("last_updated_unix").ifEmpty { "0" }
                root["servers"] as? JsonArray ?: JsonArray(emptyList())
            }
            is JsonArray -> root
            else -> return emptyList()
        }
        val out = ArrayList<Server>()
        val seen = HashSet<String>()
        for (e in list) {
            val o = e as? JsonObject ?: continue
            val rawPath = configPathOf(o) ?: continue
            val path = normalizeConfigPath(rawPath)
            if (!isSafeRepoPath(path)) continue
            val lowerPath = path.lowercase()
            val declared = (o.str("vpn_type") + o.str("type")).lowercase()
            val type = when {
                declared.contains("wireguard") || lowerPath.endsWith(".conf") -> VpnType.WIREGUARD
                lowerPath.endsWith(".ovpn") -> VpnType.OPENVPN
                else -> continue
            }
            if (!seen.add(path)) continue

            val ip = o.str("ip")
            val port = (o["port"] as? JsonPrimitive)?.intOrNull ?: 0
            val stem = path.substringAfterLast('/').substringBeforeLast('.')
                .replace(Regex("[_\\-]+"), " ").trim()
            val name = when {
                ip.isEmpty() -> stem
                port > 0 -> "$ip:$port"
                else -> ip
            }
            val detected = detectCountry(path)
            val country = o.str("country")
            val code = o.str("country_code").uppercase()
            val flag = o.str("flag_emoji")
            val proto = o.str("protocol").lowercase()
            val transport = when {
                type == VpnType.WIREGUARD -> "UDP"
                proto.contains("tcp") -> "TCP"
                proto.contains("udp") -> "UDP"
                else -> transportFromPath(path)
            }
            val configSha = o.str("config_sha256").lowercase().takeIf { SHA256_HEX.matches(it) }.orEmpty()
            out.add(
                Server(
                    id = path,
                    name = name,
                    host = ip.ifEmpty { stem },
                    port = port,
                    country = country.ifEmpty { detected.name },
                    countryCode = code.ifEmpty { detected.code },
                    flag = flag.ifEmpty { detected.flag },
                    city = o.str("city"),
                    transport = transport,
                    type = type.name,
                    configUrl = rawUrl(path) + "?v=" + version,
                    source = o.str("source"),
                    username = o.str("username"),
                    password = o.str("password"),
                    version = version,
                    pingMs = prevPing[path],
                    continent = o.str("continent"),
                    continentCode = o.str("continent_code").uppercase().takeIf { it != "XX" }.orEmpty(),
                    region = o.str("region"),
                    regionName = o.str("region_name"),
                    isp = o.str("isp").takeUnless { it.equals("Unknown", ignoreCase = true) }.orEmpty(),
                    org = o.str("org"),
                    asn = o.str("asn"),
                    asName = o.str("as_name"),
                    latitude = o.dbl("latitude"),
                    longitude = o.dbl("longitude"),
                    timezone = o.str("timezone"),
                    utcOffsetSeconds = o.dbl("utc_offset_seconds")?.toInt(),
                    speedMbps = o.dbl("speed_mbps"),
                    mobile = o.bool("mobile"),
                    proxy = o.bool("proxy"),
                    hosting = o.bool("hosting"),
                    geoOk = o.bool("geo_ok"),
                    geoSource = o.str("geo_source"),
                    serverId = o.str("id"),
                    dataUpdatedUnix = version.takeIf { it != "0" }.orEmpty(),
                    configSha256 = configSha,
                ),
            )
        }
        return out
    }

    private fun serverFromPath(path: String, version: String, prevPing: Int?): Server? {
        if (!isSafeRepoPath(path)) return null
        val lower = path.lowercase()
        val type = when {
            lower.endsWith(".ovpn") -> VpnType.OPENVPN
            lower.endsWith(".conf") -> VpnType.WIREGUARD
            else -> return null
        }
        val stem = path.substringAfterLast('/').substringBeforeLast('.')
            .replace(Regex("[_\\-]+"), " ").trim()
        val detected = detectCountry(path)
        return Server(
            id = path,
            name = stem,
            host = stem,
            country = detected.name,
            countryCode = detected.code,
            flag = detected.flag,
            transport = if (type == VpnType.WIREGUARD) "UDP" else transportFromPath(path),
            type = type.name,
            configUrl = rawUrl(path),
            version = version,
            pingMs = prevPing,
        )
    }

    private fun configPathOf(o: JsonObject): String? {
        for (key in listOf("config_path", "file", "filename", "path")) {
            val v = o.str(key)
            if (v.isNotEmpty()) return v
        }
        val url = o.str("config_url")
        if (url.isNotEmpty()) {
            val last = url.substringBefore('?').substringAfterLast('/')
            if (last.isNotEmpty()) return last
        }
        return null
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

    private fun JsonObject.dbl(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    // ---- configs ----------------------------------------------------------

    /** Returns the sanitized config text for [server], downloading it on first use. */
    suspend fun fetchConfig(server: Server): String = withContext(Dispatchers.IO) {
        if (server.imported) {
            val f = existingImportFile(server.id)
                ?: throw IOException("Imported profile file is missing.")
            val decrypted = SecureStore.decryptOrNull(f.readText())
                ?: throw IOException("Could not decrypt imported profile.")
            return@withContext decrypted
        }
        val cached = configCacheFile(server)
        val baseConfig = if (cached.exists() && cached.length() > 0) {
            SecureStore.decryptOrNull(cached.readText())
        } else null
        val prepared = if (!baseConfig.isNullOrBlank()) {
            baseConfig
        } else {
            val (code, body) = get(server.configUrl, MAX_CONFIG_BYTES) ?: throw IOException("Could not download ${server.name}.")
            if (code != 200 || body.isBlank()) throw IOException("Failed to download ${server.name} (HTTP $code).")
            if (!verifyConfigIntegrity(body, server.configSha256)) {
                throw IOException("Server profile integrity check failed for ${server.name}.")
            }
            val clean = prepare(server.vpnType, body)
            runCatching { IoSafety.writeAtomicText(cached, SecureStore.encrypt(clean)) }
            clean
        }
        if (server.vpnType == VpnType.OPENVPN && server.source.equals("riseup", ignoreCase = true)) {
            val fresh = obtainRiseupClientCreds()
            if (fresh != null) {
                return@withContext ConfigTools.replaceInlineCertAndKey(prepared, fresh.first, fresh.second)
            }
            if (!prepared.contains("<cert>", ignoreCase = true) || !prepared.contains("<key>", ignoreCase = true)) {
                throw IOException("Could not fetch RiseupVPN client certificate.")
            }
        }
        prepared
    }

    private fun obtainRiseupClientCreds(): Pair<String, String>? {
        val credsFile = File(appContext.filesDir, "riseup_client_creds.dat")
        val now = System.currentTimeMillis()
        // Reuse locally cached device-specific Riseup cert if valid for at least 24 more hours.
        if (credsFile.exists() && credsFile.length() > 0) {
            val cached = runCatching {
                val plain = SecureStore.decryptOrNull(credsFile.readText()) ?: return@runCatching null
                val parts = plain.split("\n---ONEVPN-CREDS---\n")
                if (parts.size != 3) return@runCatching null
                val expiresAt = parts[0].toLongOrNull() ?: return@runCatching null
                if (expiresAt - now > RISEUP_CERT_REFRESH_MARGIN_MS) parts[1] to parts[2] else null
            }.getOrNull()
            if (cached != null) return cached
        }
        // Fetch a fresh anonymous per-device certificate directly from Riseup's LEAP API.
        return runCatching {
            val (code, bundle) = get(RISEUP_CERT_URL, MAX_CERT_BYTES) ?: return@runCatching null
            if (code != 200 || bundle.isBlank()) return@runCatching null
            val certMatch = Regex("""-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----""", RegexOption.DOT_MATCHES_ALL)
                .find(bundle) ?: return@runCatching null
            val keyMatch = Regex(
                """-----BEGIN (?:PRIVATE KEY|RSA PRIVATE KEY|EC PRIVATE KEY)-----.*?-----END (?:PRIVATE KEY|RSA PRIVATE KEY|EC PRIVATE KEY)-----""",
                RegexOption.DOT_MATCHES_ALL,
            ).find(bundle) ?: return@runCatching null
            val certPem = certMatch.value.trim()
            val keyPem = keyMatch.value.trim()
            val cf = java.security.cert.CertificateFactory.getInstance("X.509")
            val x509 = cf.generateCertificate(certPem.byteInputStream()) as java.security.cert.X509Certificate
            val expiresAt = x509.notAfter.time
            if (expiresAt <= now + 3_600_000L) return@runCatching null
            val payload = "$expiresAt\n---ONEVPN-CREDS---\n$certPem\n---ONEVPN-CREDS---\n$keyPem"
            runCatching { IoSafety.writeAtomicText(credsFile, SecureStore.encrypt(payload)) }
            certPem to keyPem
        }.onFailure {
            AppLog.e("ServerRepository", "Could not fetch fresh RiseupVPN client cert", it)
        }.getOrNull()
    }

    private fun prepare(type: VpnType, raw: String): String = when (type) {
        VpnType.OPENVPN -> ConfigTools.sanitizeOvpn(raw)
        VpnType.WIREGUARD -> ConfigTools.sanitizeWireGuard(raw)
    }

    private fun configCacheFile(server: Server): File =
        File(configDir, cacheKey("${server.id}\u0000${server.version}\u0000${server.configSha256}") + ".cfg")

    private fun existingImportFile(id: String): File? {
        val current = File(importDir, cacheKey(id) + ".cfg")
        if (current.exists()) return current
        val legacy = File(importDir, legacySafeName(id) + ".cfg")
        return if (legacy.exists()) legacy else null
    }

    private fun pruneConfigCache(active: List<Server>) {
        val keep = active.map { configCacheFile(it).name }.toSet()
        configDir.listFiles()?.forEach { f -> if (f.name !in keep) f.delete() }
    }

    // ---- import -----------------------------------------------------------

    /**
     * Stores a user-provided .ovpn or .conf and returns the new server entry.
     * @throws IllegalArgumentException with a user-readable message on bad input.
     */
    suspend fun importConfig(displayName: String, text: String): Server = withContext(Dispatchers.IO) {
        require(text.isNotBlank()) { "The file is empty." }
        require(text.length <= MAX_IMPORT_CHARS) { "The file is too large for a VPN profile." }
        val type = ConfigTools.detectType(text)
            ?: throw IllegalArgumentException("Not a valid .ovpn or WireGuard .conf file.")
        val prepared = prepare(type, text)

        val endpoint = when (type) {
            VpnType.OPENVPN -> ConfigTools.extractRemote(prepared)
            VpnType.WIREGUARD -> ConfigTools.extractWireGuardEndpoint(prepared)
        }
        val transport = when (type) {
            VpnType.WIREGUARD -> "UDP"
            VpnType.OPENVPN -> ConfigTools.extractProtocol(prepared, "AUTO")
        }
        val id = "import-" + UUID.randomUUID().toString().take(8)
        val name = displayName.substringBeforeLast('.').ifBlank { "Imported profile" }
        storeLock.withLock {
            IoSafety.writeAtomicText(File(importDir, cacheKey(id) + ".cfg"), SecureStore.encrypt(prepared))

            val server = Server(
                id = id,
                name = name,
                host = endpoint?.first.orEmpty(),
                port = endpoint?.second ?: 0,
                country = "Imported",
                countryCode = "IM",
                flag = "📁",
                transport = transport,
                type = type.name,
                source = "Imported",
                imported = true,
            )
            val all = readListStrict(importedIndex) + server
            IoSafety.writeAtomicText(importedIndex, SecureStore.encrypt(json.encodeToString(serverListSerializer, all)))
            server
        }
    }

    suspend fun removeImported(id: String) = withContext(Dispatchers.IO) {
        storeLock.withLock {
            val rest = readListStrict(importedIndex).filterNot { it.id == id }
            IoSafety.writeAtomicText(importedIndex, SecureStore.encrypt(json.encodeToString(serverListSerializer, rest)))
            File(importDir, cacheKey(id) + ".cfg").delete()
            File(importDir, legacySafeName(id) + ".cfg").delete()
        }
    }

    /** Persists updated latency measurements into the cached and imported server lists. */
    suspend fun savePings(pings: Map<String, Int?>) = withContext(Dispatchers.IO) {
        if (pings.isEmpty()) return@withContext
        storeLock.withLock {
            val cached = loadCached()
            if (cached.isNotEmpty()) {
                val updated = cached.map { s -> if (s.id in pings) s.copy(pingMs = pings[s.id]) else s }
                runCatching {
                    IoSafety.writeAtomicText(cacheFile, SecureStore.encrypt(json.encodeToString(serverListSerializer, updated)))
                }
            }
            val imported = runCatching { readListStrict(importedIndex) }.getOrNull()
            if (!imported.isNullOrEmpty()) {
                val updated = imported.map { s -> if (s.id in pings) s.copy(pingMs = pings[s.id]) else s }
                runCatching {
                    IoSafety.writeAtomicText(importedIndex, SecureStore.encrypt(json.encodeToString(serverListSerializer, updated)))
                }
            }
        }
    }

    // ---- latency ----------------------------------------------------------

    /**
     * TCP connect time to the server endpoint. UDP and WireGuard servers rarely
     * answer TCP on their own port, so 443 and 80 are tried as a reachability
     * fallback and Smart Fastest does not exclude them.
     */
    suspend fun ping(server: Server): Int? = withContext(Dispatchers.IO) {
        var host = server.host
        var port = server.port
        if (host.isBlank() || port <= 0) {
            val endpoint = runCatching {
                val cfg = fetchConfig(server)
                when (server.vpnType) {
                    VpnType.OPENVPN -> ConfigTools.extractRemote(cfg)
                    VpnType.WIREGUARD -> ConfigTools.extractWireGuardEndpoint(cfg)
                }
            }.getOrNull() ?: return@withContext null
            host = endpoint.first
            port = endpoint.second
        }
        tcpProbe(host, port, 2500)?.let { return@withContext it }
        if (server.transport != "TCP" || server.vpnType == VpnType.WIREGUARD) {
            for (fallback in intArrayOf(443, 80)) {
                if (fallback == port) continue
                tcpProbe(host, fallback, 1200)?.let { return@withContext it }
            }
            icmpProbe(host, 1500)?.let { return@withContext it }
        }
        null
    }

    private fun icmpProbe(host: String, timeoutMs: Int): Int? = try {
        val start = SystemClock.elapsedRealtime()
        if (InetAddress.getByName(host).isReachable(timeoutMs)) {
            (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1)
        } else null
    } catch (e: Exception) {
        null
    }

    private fun tcpProbe(host: String, port: Int, timeoutMs: Int): Int? = try {
        Socket().use { s ->
            val start = SystemClock.elapsedRealtime()
            s.connect(InetSocketAddress(host, port), timeoutMs)
            (SystemClock.elapsedRealtime() - start).toInt()
        }
    } catch (e: Exception) {
        null
    }

    // ---- helpers ----------------------------------------------------------

    private fun get(url: String, maxBytes: Long): Pair<Int, String>? {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        return http.newCall(request).execute().use { resp ->
            resp.code to IoSafety.readBodyBounded(resp.body, maxBytes)
        }
    }

    private fun readList(file: File): List<Server> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val raw = SecureStore.decryptOrNull(file.readText()) ?: return emptyList()
            if (raw.isBlank()) emptyList() else json.decodeFromString(serverListSerializer, raw)
        }.getOrDefault(emptyList())
    }

    private fun readListStrict(file: File): List<Server> {
        if (!file.exists() || file.length() == 0L) return emptyList()
        val text = file.readText()
        if (text.isBlank()) return emptyList()
        val raw = SecureStore.decryptOrNull(text)
            ?: throw IOException("Could not decrypt stored profiles; aborting write to prevent data loss.")
        return if (raw.isBlank()) emptyList() else json.decodeFromString(serverListSerializer, raw)
    }

    private fun legacySafeName(s: String): String = s.replace(Regex("[^A-Za-z0-9._-]"), "_")

    companion object {
        const val OWNER = "UrRaihanX"
        const val REPO = "OneVpnServer"
        const val BRANCH = "data"
        private const val USER_AGENT = "OneVPN-Android/2.0"
        private const val MAX_IMPORT_CHARS = 512 * 1024
        private const val MAX_LIST_BYTES = 8L * 1024 * 1024
        private const val MAX_CONFIG_BYTES = 512L * 1024
        private const val MAX_CERT_BYTES = 64L * 1024
        private const val RISEUP_CERT_URL = "https://api.black.riseup.net/3/cert"
        private const val RISEUP_CERT_REFRESH_MARGIN_MS = 24L * 60 * 60 * 1000
        private val META_FILES = listOf("servers_meta.json", "servers.json")
        private val SHA256_HEX = Regex("^[0-9a-f]{64}$")

        fun isSafeRepoPath(path: String): Boolean {
            if (path.isBlank() || path.length > 512) return false
            if (path.startsWith("/") || path.endsWith("/") || path.contains('\\')) return false
            if (path.any { it.code < 0x20 || it.code == 0x7f }) return false
            val lowered = path.lowercase()
            if (lowered.contains("%2e") || lowered.contains("%2f") || lowered.contains("%5c")) return false
            val segments = path.split('/')
            return segments.all { seg -> seg.isNotEmpty() && seg != "." && seg != ".." }
        }

        fun sha256Hex(text: String): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        /** Verifies [body] against [expectedSha256]. Blank checksums are accepted for older server feeds. */
        fun verifyConfigIntegrity(body: String, expectedSha256: String): Boolean {
            val expected = expectedSha256.trim().lowercase()
            if (expected.isEmpty()) return true
            if (!SHA256_HEX.matches(expected)) return false
            return sha256Hex(body) == expected
        }

        fun cacheKey(s: String): String {
            val clean = s.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
            val hash = sha256Hex(s).take(12)
            return "${clean}_$hash"
        }

        fun rawUrl(path: String): String {
            val encoded = path.split('/').joinToString("/") {
                URLEncoder.encode(it, "UTF-8").replace("+", "%20")
            }
            return "https://raw.githubusercontent.com/$OWNER/$REPO/$BRANCH/$encoded"
        }

        fun normalizeConfigPath(raw: String): String {
            var p = raw.trim()
            while (p.startsWith("/")) p = p.substring(1)
            if (!p.contains('/')) p = "configs/$p"
            return p
        }

        fun transportFromPath(path: String): String {
            val lower = path.lowercase()
            return when {
                lower.contains("tcp") -> "TCP"
                lower.contains("udp") -> "UDP"
                else -> "AUTO"
            }
        }

        private data class Country(val code: String, val name: String, val flag: String, val keys: List<String>)

        private val countries = listOf(
            Country("US", "United States", "🇺🇸", listOf("us", "usa", "united states", "america", "newyork", "dallas", "miami", "losangeles", "chicago")),
            Country("SG", "Singapore", "🇸🇬", listOf("sg", "singapore")),
            Country("JP", "Japan", "🇯🇵", listOf("jp", "japan", "tokyo", "osaka")),
            Country("GB", "United Kingdom", "🇬🇧", listOf("uk", "gb", "britain", "england", "london")),
            Country("DE", "Germany", "🇩🇪", listOf("de", "germany", "frankfurt", "berlin", "munich")),
            Country("NL", "Netherlands", "🇳🇱", listOf("nl", "netherlands", "holland", "amsterdam")),
            Country("FR", "France", "🇫🇷", listOf("fr", "france", "paris")),
            Country("CA", "Canada", "🇨🇦", listOf("ca", "canada", "toronto", "montreal", "vancouver")),
            Country("AU", "Australia", "🇦🇺", listOf("au", "australia", "sydney", "melbourne")),
            Country("IN", "India", "🇮🇳", listOf("in", "india", "mumbai", "bangalore", "delhi")),
            Country("BD", "Bangladesh", "🇧🇩", listOf("bd", "bangladesh", "dhaka")),
            Country("KR", "South Korea", "🇰🇷", listOf("kr", "korea", "seoul")),
            Country("HK", "Hong Kong", "🇭🇰", listOf("hk", "hongkong", "hong kong")),
            Country("TW", "Taiwan", "🇹🇼", listOf("tw", "taiwan", "taipei")),
            Country("CH", "Switzerland", "🇨🇭", listOf("ch", "switzerland", "zurich")),
            Country("SE", "Sweden", "🇸🇪", listOf("se", "sweden", "stockholm")),
            Country("RU", "Russia", "🇷🇺", listOf("ru", "russia", "moscow")),
            Country("TR", "Turkey", "🇹🇷", listOf("tr", "turkey", "istanbul")),
        )

        private val unknown = Country("UN", "Global Server", "🌐", emptyList())

        /** Guesses a country from the file path when the JSON carries none. */
        private fun detectCountry(path: String): Country {
            val lower = path.lowercase()
            val tokens = lower.replace(Regex("[^a-z0-9]+"), " ").trim().split(' ').filter { it.isNotEmpty() }.toSet()
            for (c in countries) {
                for (k in c.keys) {
                    if (k.length <= 2) {
                        if (k in tokens) return c
                    } else if (lower.contains(k)) {
                        return c
                    }
                }
            }
            return unknown
        }
    }
}
