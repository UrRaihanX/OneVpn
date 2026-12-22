package com.urraihanx.onevpn.data

import com.urraihanx.onevpn.vpn.ProxyConfig
import com.urraihanx.onevpn.vpn.TunnelOptions
import java.util.Locale

/** Pure helpers for .ovpn and WireGuard .conf text. No Android dependencies. */
object ConfigTools {

    val dnsPresets: Map<String, List<String>> = linkedMapOf(
        "cloudflare" to listOf("1.1.1.1", "1.0.0.1"),
        "google" to listOf("8.8.8.8", "8.8.4.4"),
        "quad9" to listOf("9.9.9.9", "149.112.112.112"),
        "adguard" to listOf("94.140.14.14", "94.140.15.15"),
    )

    private val allowedInlineTags = setOf(
        "ca", "cert", "key", "tls-auth", "tls-crypt", "tls-crypt-v2", "extra-certs",
    )
    private val allowedCiphers = setOf(
        "AES-128-GCM", "AES-192-GCM", "AES-256-GCM", "CHACHA20-POLY1305",
        "AES-128-CBC", "AES-192-CBC", "AES-256-CBC",
        "AES-128-CFB", "AES-256-CFB", "AES-128-OFB", "AES-256-OFB",
    )
    private val allowedAuthDigests = setOf(
        "SHA1", "SHA224", "SHA256", "SHA384", "SHA512",
    )
    private val allowedProtos = setOf(
        "udp", "udp4", "udp6", "tcp", "tcp4", "tcp6",
        "tcp-client", "tcp4-client", "tcp6-client",
    )
    private val safeNoArgDirectives = setOf(
        "client", "tls-client", "nobind", "persist-key", "persist-tun",
        "auth-nocache", "float", "fast-io", "remote-random",
        "mute-replay-warnings", "tls-exit", "pull",
    )
    private val safeIntDirectives = setOf(
        "verb", "mute", "tun-mtu", "mssfix", "fragment", "ping",
        "ping-restart", "ping-exit", "reneg-sec", "hand-window",
        "connect-retry-max", "connect-timeout", "explicit-exit-notify",
        "rcvbuf", "sndbuf", "inactive", "key-direction",
    )
    private val safeCryptoLine = Regex(
        """^(?:-----(?:BEGIN|END) [A-Za-z0-9 -]+-----|""" +
            """[A-Za-z0-9+/=-]{1,256}|""" +
            """(?:Proc-Type|DEK-Info):\s*[A-Za-z0-9,._ -]+|""" +
            """#.*|\s*)$""",
    )
    private val safeHostRegex = Regex("""^[A-Za-z0-9.-]{1,253}$""")
    private val safeDevRegex = Regex("""^tun\d*$""")
    private val safeTlsCipherRegex = Regex("""^[A-Za-z0-9:_@+-]{3,512}$""")
    private val safeX509NameRegex = Regex("""^[A-Za-z0-9._:=/* -]{1,256}$""")
    private val remoteLine = Regex("""^remote\s+([^\s#;]+)\s+(\d+)""", RegexOption.MULTILINE)
    private val wgScriptLine = Regex(
        """^\s*(PreUp|PostUp|PreDown|PostDown|SaveConfig|Table|IncludedApplications|ExcludedApplications)\s*=.*$""",
        RegexOption.IGNORE_CASE,
    )
    private val wgEndpoint = Regex("""^\s*Endpoint\s*=\s*(\S+)""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))

    // ---- detection --------------------------------------------------------

    fun detectType(text: String): VpnType? {
        val lower = text.lowercase()
        if (lower.contains("[interface]") && lower.contains("[peer]")) return VpnType.WIREGUARD
        if (remoteLine.containsMatchIn(text) || Regex("^client\\b", RegexOption.MULTILINE).containsMatchIn(lower)) {
            return VpnType.OPENVPN
        }
        return null
    }

    // ---- OpenVPN ----------------------------------------------------------

    fun extractRemote(ovpn: String): Pair<String, Int>? {
        val m = remoteLine.find(ovpn) ?: return null
        val host = m.groupValues[1]
        val port = m.groupValues[2].toIntOrNull() ?: return null
        if (port <= 0 || port > 65535) return null
        return host to port
    }

    fun extractProtocol(ovpn: String, fallback: String): String {
        val lower = ovpn.lowercase()
        if (Regex("^proto\\s+tcp", RegexOption.MULTILINE).containsMatchIn(lower)) return "TCP"
        if (Regex("^proto\\s+udp", RegexOption.MULTILINE).containsMatchIn(lower)) return "UDP"
        return fallback
    }

    fun requiresAuthUserPass(ovpn: String): Boolean =
        Regex("^auth-user-pass\\b", RegexOption.MULTILINE).containsMatchIn(ovpn)

    /**
     * Filters an OpenVPN profile through a strict directive allowlist, skips all unknown
     * inline blocks (such as `<connection>`), validates inline crypto blocks, verifies a
     * valid `remote` exists, and enforces modern cipher negotiation.
     * @throws IllegalArgumentException when the profile has no usable remote or uses TAP.
     */
    fun sanitizeOvpn(raw: String): String {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        val kept = ArrayList<String>()
        var activeBlockTag: String? = null
        var keepActiveBlock = false
        var inlineBuffer: MutableList<String>? = null
        val tagPattern = Regex("""^<(/?)([A-Za-z0-9_-]+)>$""")

        for (line in normalized.split('\n')) {
            val t = line.trim()
            if (activeBlockTag != null) {
                val closing = tagPattern.matchEntire(t)
                if (closing != null && closing.groupValues[1] == "/" &&
                    closing.groupValues[2].equals(activeBlockTag, ignoreCase = true)
                ) {
                    if (keepActiveBlock) {
                        inlineBuffer?.add("</$activeBlockTag>")
                        kept.addAll(inlineBuffer.orEmpty())
                    }
                    activeBlockTag = null
                    keepActiveBlock = false
                    inlineBuffer = null
                } else if (keepActiveBlock && safeCryptoLine.matches(t)) {
                    inlineBuffer?.add(t)
                }
                continue
            }
            if (t.isEmpty() || t.startsWith("#") || t.startsWith(";")) continue

            val tag = tagPattern.matchEntire(t)
            if (tag != null) {
                val closing = tag.groupValues[1] == "/"
                val name = tag.groupValues[2].lowercase(Locale.ROOT)
                if (!closing) {
                    activeBlockTag = name
                    keepActiveBlock = name in allowedInlineTags
                    inlineBuffer = if (keepActiveBlock) mutableListOf("<$name>") else null
                }
                continue
            }

            val tokens = t.split(Regex("\\s+"))
            val rawDirective = tokens.firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
            val directive = if (rawDirective.startsWith("--")) rawDirective.substring(2) else rawDirective
            val args = if (tokens.size > 1) tokens.subList(1, tokens.size) else emptyList()

            when (directive) {
                "dev" -> {
                    val v = args.firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
                    if (v.startsWith("tap")) throw IllegalArgumentException("TAP OpenVPN profiles are not supported.")
                    if (args.size == 1 && safeDevRegex.matches(v)) kept.add("dev $v")
                }
                "dev-type" -> {
                    val v = args.firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
                    if (v == "tap") throw IllegalArgumentException("TAP OpenVPN profiles are not supported.")
                    if (args.size == 1 && v == "tun") kept.add("dev-type tun")
                }
                "proto" -> {
                    val v = args.firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
                    if (args.size == 1 && v in allowedProtos) kept.add("proto $v")
                }
                "remote" -> {
                    val host = args.getOrNull(0).orEmpty()
                    val port = args.getOrNull(1)?.toIntOrNull()
                    val proto = args.getOrNull(2)?.lowercase(Locale.ROOT)
                    if (port != null && port in 1..65535 && safeHostRegex.matches(host)) {
                        val suffix = if (proto != null && proto in allowedProtos) " $proto" else ""
                        kept.add("remote $host $port$suffix")
                    }
                }
                in safeNoArgDirectives -> {
                    if (args.isEmpty()) kept.add(directive)
                }
                "resolv-retry" -> {
                    val v = args.firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
                    val n = v.toIntOrNull()
                    if (args.size == 1 && (v == "infinite" || (n != null && n in 0..3600))) {
                        kept.add("resolv-retry $v")
                    }
                }
                "keepalive" -> {
                    val a = args.getOrNull(0)?.toIntOrNull()
                    val b = args.getOrNull(1)?.toIntOrNull()
                    if (args.size == 2 && a != null && b != null && a in 1..3600 && b in 1..3600) {
                        kept.add("keepalive $a $b")
                    }
                }
                "connect-retry" -> {
                    val nums = args.mapNotNull { it.toIntOrNull() }
                    if (args.size in 1..2 && nums.size == args.size && nums.all { it in 1..300 }) {
                        kept.add("connect-retry " + nums.joinToString(" "))
                    }
                }
                in safeIntDirectives -> {
                    val n = args.firstOrNull()?.toIntOrNull()
                    if (args.size == 1 && n != null && n in 0..10_000_000) {
                        if (directive != "key-direction" || n in 0..1) {
                            kept.add("$directive $n")
                        }
                    }
                }
                "cipher" -> {
                    val c = args.firstOrNull()?.uppercase(Locale.ROOT).orEmpty()
                    if (args.size == 1 && c in allowedCiphers) kept.add("cipher $c")
                }
                "auth" -> {
                    val a = args.firstOrNull()?.uppercase(Locale.ROOT).orEmpty()
                    if (args.size == 1 && a in allowedAuthDigests) kept.add("auth $a")
                }
                "remote-cert-tls", "ns-cert-type" -> {
                    if (args.size == 1 && args[0].equals("server", ignoreCase = true)) {
                        kept.add("$directive server")
                    }
                }
                "tls-version-min", "tls-version-max" -> {
                    val v = args.firstOrNull().orEmpty()
                    if (args.size == 1 && (v == "1.2" || v == "1.3")) kept.add("$directive $v")
                }
                "tls-cipher", "tls-ciphersuites" -> {
                    val v = args.firstOrNull().orEmpty()
                    if (args.size == 1 && safeTlsCipherRegex.matches(v)) kept.add("$directive $v")
                }
                "verify-x509-name" -> {
                    val joined = args.joinToString(" ")
                    if (args.isNotEmpty() && safeX509NameRegex.matches(joined)) {
                        kept.add("verify-x509-name $joined")
                    }
                }
                "auth-user-pass" -> {
                    // Bare directive only; never allow a credential file path.
                    if (args.isEmpty()) kept.add("auth-user-pass")
                }
                "redirect-gateway" -> {
                    val safeFlags = args.map { it.lowercase(Locale.ROOT) }
                        .filter { it in setOf("def1", "bypass-dhcp", "autolocal", "local") }
                    kept.add(("redirect-gateway " + safeFlags.joinToString(" ")).trim())
                }
                "pull-filter" -> {
                    val lowered = t.lowercase(Locale.ROOT)
                    if (lowered == """pull-filter ignore "route-ipv6"""" ||
                        lowered == """pull-filter ignore "ifconfig-ipv6""""
                    ) {
                        kept.add(t)
                    }
                }
                // All unlisted directives (log, writepid, status, management*, daemon,
                // http-proxy*, socks-proxy*, script-security, up, down, plugin, config,
                // route, dhcp-option, setenv, compress, etc.) are dropped.
            }
        }

        var cfg = kept.joinToString("\n").trim()
        require(extractRemote(cfg) != null) { "Invalid .ovpn: missing valid remote host/port." }

        val safeCiphers = "AES-256-GCM:AES-128-GCM:CHACHA20-POLY1305:AES-256-CBC:AES-128-CBC"
        cfg = cfg.lineSequence()
            .filterNot { line ->
                val key = line.trim().split(Regex("\\s+"), limit = 2).firstOrNull()?.lowercase().orEmpty()
                key == "data-ciphers" || key == "data-ciphers-fallback"
            }
            .joinToString("\n")
            .trimEnd()
        cfg += "\ndata-ciphers $safeCiphers\ndata-ciphers-fallback AES-256-GCM\n"
        return cfg
    }

    /** Replaces (or appends) inline `<cert>` and `<key>` blocks with device-local credentials. */
    fun replaceInlineCertAndKey(ovpn: String, certPem: String, keyPem: String): String {
        val out = ArrayList<String>()
        var skipping: String? = null
        for (line in ovpn.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val t = line.trim().lowercase(Locale.ROOT)
            if (skipping != null) {
                if (t == "</$skipping>") skipping = null
                continue
            }
            if (t == "<cert>" || t == "<key>") {
                skipping = t.removeSurrounding("<", ">")
                continue
            }
            out.add(line)
        }
        return buildString {
            append(out.joinToString("\n").trimEnd())
            append("\n<cert>\n")
            append(certPem.trim())
            append("\n</cert>\n<key>\n")
            append(keyPem.trim())
            append("\n</key>\n")
        }
    }

    // ---- WireGuard --------------------------------------------------------

    /**
     * Normalizes line endings and drops wg-quick only keys (PostUp and friends)
     * that the userspace backend rejects.
     * @throws IllegalArgumentException when the text is not a usable WireGuard config.
     */
    fun sanitizeWireGuard(raw: String): String {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        val kept = normalized.split('\n').filterNot { wgScriptLine.containsMatchIn(it) }
        val cfg = kept.joinToString("\n").trim() + "\n"
        val lower = cfg.lowercase()
        require(lower.contains("[interface]") && lower.contains("[peer]")) {
            "Invalid WireGuard config: needs [Interface] and [Peer]."
        }
        require(lower.contains("privatekey")) { "Invalid WireGuard config: missing PrivateKey." }
        return cfg
    }

    /**
     * Rewrites the [Interface] section of a WireGuard config: sets `DNS`, and
     * `IncludedApplications` (mode ONLY) or `ExcludedApplications` (mode BYPASS).
     * Keys are only replaced when there is something to set, so a config's own
     * DNS and app rules survive when the user has these features off.
     */
    fun applyWireGuardOptions(conf: String, dns: List<String>, mode: SplitMode, apps: Set<String>): String {
        val splitOn = mode != SplitMode.OFF && apps.isNotEmpty()
        if (dns.isEmpty() && !splitOn) return conf

        val inserts = ArrayList<String>()
        if (dns.isNotEmpty()) inserts.add("DNS = " + dns.joinToString(", "))
        if (splitOn) {
            val key = if (mode == SplitMode.ONLY) "IncludedApplications" else "ExcludedApplications"
            inserts.add("$key = " + apps.sorted().joinToString(", "))
        }

        val out = ArrayList<String>()
        var inInterface = false
        var inserted = false
        for (line in conf.replace("\r\n", "\n").split('\n')) {
            val t = line.trim()
            if (t.startsWith("[") && t.endsWith("]")) {
                inInterface = t.equals("[Interface]", ignoreCase = true)
                out.add(line)
                if (inInterface && !inserted) {
                    out.addAll(inserts)
                    inserted = true
                }
                continue
            }
            if (inInterface) {
                val key = t.substringBefore('=').trim().lowercase()
                val drop = (dns.isNotEmpty() && key == "dns") ||
                    (splitOn && (key == "includedapplications" || key == "excludedapplications"))
                if (drop) continue
            }
            out.add(line)
        }
        require(inserted) { "Invalid WireGuard config: missing [Interface]." }
        return out.joinToString("\n")
    }

    /** True for a literal IPv4 or IPv6 address. Hostnames are not accepted (no DoH or DoT here). */
    fun isValidDns(value: String): Boolean {
        val v = value.trim()
        if (v.isEmpty()) return false
        val octet = "(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)"
        if (Regex("^$octet(\\.$octet){3}$").matches(v)) return v != "0.0.0.0"
        if (v.length <= 39 && v.count { it == ':' } in 2..7 && Regex("^[0-9a-fA-F:]+$").matches(v)) {
            return !v.contains(":::")
        }
        return false
    }

    /** host to port from the first `Endpoint = host:port` line. */
    fun extractWireGuardEndpoint(conf: String): Pair<String, Int>? {
        val value = wgEndpoint.find(conf)?.groupValues?.get(1) ?: return null
        val idx = value.lastIndexOf(':')
        if (idx <= 0) return null
        val host = value.substring(0, idx).trim('[', ']')
        val port = value.substring(idx + 1).toIntOrNull() ?: return null
        if (host.isEmpty() || port <= 0 || port > 65535) return null
        return host to port
    }

    // ---- per-connection options -------------------------------------------

    private val ovpnOverridable = Regex(
        """^\s*(connect-timeout|http-proxy|http-proxy-retry|http-proxy-timeout|http-proxy-option|socks-proxy|socks-proxy-retry)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** True for a plain DNS name or IP literal a proxy could be reached at. */
    fun isValidProxyHost(value: String): Boolean {
        val v = value.trim()
        if (v.isEmpty() || v.length > 253) return false
        if (isValidDns(v)) return true
        return Regex("^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?(\\.[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*$").matches(v)
    }

    /**
     * Adds the handshake timeout and, over TCP only, the proxy to an OpenVPN profile.
     * Existing `connect-timeout` and proxy lines are replaced; everything else is kept.
     * The directives are parsed by the engine's own config parser.
     */
    fun applyOpenVpnOptions(
        conf: String,
        proxy: ProxyConfig?,
        connectTimeoutSec: Int,
        overrideDns: Boolean = false,
        blockIpv6: Boolean = false,
    ): String {
        val proxy = proxy?.copy(host = proxy.host.replace(Regex("[\\r\n]"), "").trim(), user = proxy.user.replace(Regex("[\\r\n]"), ""), password = proxy.password.replace(Regex("[\\r\n]"), ""))
        val useProxy = proxy != null && proxy.type != com.urraihanx.onevpn.data.ProxyType.NONE &&
            extractProtocol(conf, "UDP") == "TCP"
        val out = ArrayList<String>()
        var skipBlock: String? = null
        for (line in conf.replace("\r\n", "\n").split('\n')) {
            val t = line.trim()
            if (skipBlock != null) {
                if (t.equals(skipBlock, ignoreCase = true)) skipBlock = null
                continue
            }
            if (useProxy && t.equals("<http-proxy-user-pass>", ignoreCase = true)) {
                skipBlock = "</http-proxy-user-pass>"
                continue
            }
            val lowered = t.lowercase(Locale.ROOT)
            val key = lowered.split(Regex("\\s+"), limit = 2).firstOrNull().orEmpty()
            val isDnsPullFilter = key == "pull-filter" && lowered.contains("dhcp-option")
            val isIpv6PullFilter = key == "pull-filter" &&
                (lowered.contains("route-ipv6") || lowered.contains("ifconfig-ipv6"))
            val replaced = key == "connect-timeout" ||
                isDnsPullFilter ||
                isIpv6PullFilter ||
                (useProxy && ovpnOverridable.containsMatchIn(line)) ||
                (useProxy && key == "http-proxy-user-pass")
            if (replaced) continue
            out.add(line)
        }
        if (overrideDns) {
            out.add("""pull-filter ignore "dhcp-option DNS"""")
            out.add("""pull-filter ignore "dhcp-option DNS6"""")
        }
        if (blockIpv6) {
            out.add("""pull-filter ignore "route-ipv6"""")
            out.add("""pull-filter ignore "ifconfig-ipv6"""")
        }
        out.add("connect-timeout $connectTimeoutSec")
        if (useProxy) {
            when (proxy!!.type) {
                com.urraihanx.onevpn.data.ProxyType.HTTP -> {
                    out.add("http-proxy ${proxy.host} ${proxy.port}")
                    if (proxy.user.isNotEmpty()) {
                        out.add("<http-proxy-user-pass>")
                        out.add(proxy.user)
                        out.add(proxy.password)
                        out.add("</http-proxy-user-pass>")
                    }
                }
                // OpenVPN's SOCKS support has no username or password.
                com.urraihanx.onevpn.data.ProxyType.SOCKS5 -> out.add("socks-proxy ${proxy.host} ${proxy.port}")
                com.urraihanx.onevpn.data.ProxyType.NONE -> Unit
            }
        }
        return out.joinToString("\n").trimEnd() + "\n"
    }

    private val privateRanges = listOf("10.0.0.0/8", "169.254.0.0/16", "172.16.0.0/12", "192.168.0.0/16")

    /** 0.0.0.0/0 minus private and link-local ranges, as the smallest list of CIDR blocks. */
    internal fun ipv4WithoutPrivate(): List<String> {
        var blocks = listOf(0L to 0)
        for (range in privateRanges) {
            val (addr, len) = range.split('/').let { parseV4(it[0]) to it[1].toInt() }
            blocks = blocks.flatMap { subtract(it, addr, len) }
        }
        return blocks.sortedBy { it.first }.map { (a, l) -> "${formatV4(a)}/$l" }
    }

    private fun parseV4(ip: String): Long =
        ip.split('.').fold(0L) { acc, part -> (acc shl 8) or part.toLong() }

    private fun formatV4(v: Long): String =
        "${(v shr 24) and 255}.${(v shr 16) and 255}.${(v shr 8) and 255}.${v and 255}"

    /** Removes [exAddr]/[exLen] from [block]. Returns the blocks that remain. */
    private fun subtract(block: Pair<Long, Int>, exAddr: Long, exLen: Int): List<Pair<Long, Int>> {
        val (addr, len) = block
        val size = 1L shl (32 - len)
        val exSize = 1L shl (32 - exLen)
        val end = addr + size
        val exEnd = exAddr + exSize
        if (exEnd <= addr || exAddr >= end) return listOf(block)          // disjoint
        if (exAddr <= addr && exEnd >= end) return emptyList()            // block fully removed
        val half = size / 2                                               // block contains part of ex
        val lower = addr to len + 1
        val upper = (addr + half) to len + 1
        return subtract(lower, exAddr, exLen) + subtract(upper, exAddr, exLen)
    }

    /**
     * Adds MTU, LAN bypass and IPv6 handling to a WireGuard profile, on top of
     * [applyWireGuardOptions] (DNS and split tunneling).
     *
     * LAN bypass rewrites a full-tunnel `0.0.0.0/0` (or `0.0.0.0/1, 128.0.0.0/1`) into
     * the same space minus private/link-local ranges. IPv6 blocking adds `::/0` to a
     * full-tunnel peer so IPv6 enters the tunnel instead of leaving through the normal network.
     */
    fun applyWireGuardTunnel(conf: String, o: TunnelOptions): String {
        val base = applyWireGuardOptions(conf, o.dns, o.splitMode, o.splitApps)
        val lanBlocks = if (o.allowLan) ipv4WithoutPrivate() else emptyList()
        val out = ArrayList<String>()
        var inInterface = false
        var inPeer = false
        var keepaliveAdded = false
        for (line in base.split('\n')) {
            val t = line.trim()
            if (t.startsWith("[") && t.endsWith("]")) {
                if (inPeer && !keepaliveAdded && o.wireGuardKeepaliveSec > 0) {
                    out.add("PersistentKeepalive = ${o.wireGuardKeepaliveSec}")
                    keepaliveAdded = true
                }
                inInterface = t.equals("[Interface]", ignoreCase = true)
                inPeer = t.equals("[Peer]", ignoreCase = true)
                out.add(line)
                if (inInterface && o.mtu != 0) out.add("MTU = ${o.mtu}")
                continue
            }
            val key = t.substringBefore('=').trim().lowercase()
            if (inInterface && o.mtu != 0 && key == "mtu") continue
            if (inPeer && key == "persistentkeepalive") keepaliveAdded = true
            if (inPeer && key == "allowedips") {
                val items = t.substringAfter('=').split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val hasZeroRoute = "0.0.0.0/0" in items
                val hasSplitDefault = "0.0.0.0/1" in items && "128.0.0.0/1" in items
                val full = hasZeroRoute || hasSplitDefault
                val hasIpv6Full = "::/0" in items || ("::/1" in items && "8000::/1" in items)
                val next = ArrayList<String>()
                var lanInserted = false
                for (item in items) {
                    val isFullV4Part = item == "0.0.0.0/0" || (hasSplitDefault && (item == "0.0.0.0/1" || item == "128.0.0.0/1"))
                    if (isFullV4Part && o.allowLan) {
                        if (!lanInserted) {
                            next.addAll(lanBlocks)
                            lanInserted = true
                        }
                    } else {
                        next.add(item)
                    }
                }
                if (full && o.blockIpv6 && !hasIpv6Full) next.add("::/0")
                out.add("AllowedIPs = " + next.joinToString(", "))
                continue
            }
            out.add(line)
        }
        if (inPeer && !keepaliveAdded && o.wireGuardKeepaliveSec > 0) {
            out.add("PersistentKeepalive = ${o.wireGuardKeepaliveSec}")
        }
        return out.joinToString("\n")
    }
}
