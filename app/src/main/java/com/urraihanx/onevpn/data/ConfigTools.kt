package com.urraihanx.onevpn.data

/** Pure helpers for .ovpn and WireGuard .conf text. No Android dependencies. */
object ConfigTools {

    val dnsPresets: Map<String, List<String>> = linkedMapOf(
        "cloudflare" to listOf("1.1.1.1", "1.0.0.1"),
        "google" to listOf("8.8.8.8", "8.8.4.4"),
        "quad9" to listOf("9.9.9.9", "149.112.112.112"),
        "adguard" to listOf("94.140.14.14", "94.140.15.15"),
    )

    private val dangerousDirective = Regex(
        """^\s*(script-security|up|down|ipchange|route-up|route-pre-down|client-connect|client-disconnect|learn-address|auth-user-pass-verify|tls-verify|plugin)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val remoteLine = Regex("""^remote\s+([^\s#;]+)\s+(\d+)""", RegexOption.MULTILINE)
    private val wgScriptLine = Regex(
        """^\s*(PreUp|PostUp|PreDown|PostDown|SaveConfig|Table)\s*=.*$""",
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
     * Strips script and plugin directives, checks a `remote` exists, and adds modern
     * cipher negotiation (BF-CBC only when the profile itself asks for it).
     * @throws IllegalArgumentException when the profile has no usable remote.
     */
    fun sanitizeOvpn(raw: String): String {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        val kept = ArrayList<String>()
        var inInlineBlock = false
        for (line in normalized.split('\n')) {
            val t = line.trim()
            if (t.startsWith("<") && !t.startsWith("</") && t.endsWith(">")) {
                inInlineBlock = true
                kept.add(line)
                continue
            }
            if (t.startsWith("</") && t.endsWith(">")) {
                inInlineBlock = false
                kept.add(line)
                continue
            }
            if (!inInlineBlock && dangerousDirective.containsMatchIn(line)) continue
            kept.add(line)
        }
        var cfg = kept.joinToString("\n").trim()
        require(extractRemote(cfg) != null) { "Invalid .ovpn: missing valid remote host/port." }

        val lower = cfg.lowercase()
        if (!lower.contains("data-ciphers")) {
            val legacy = Regex("^cipher\\s+bf-cbc\\b", RegexOption.MULTILINE).containsMatchIn(lower)
            val ciphers = if (legacy) {
                "AES-256-GCM:AES-128-GCM:CHACHA20-POLY1305:AES-128-CBC:AES-256-CBC:BF-CBC"
            } else {
                "AES-256-GCM:AES-128-GCM:CHACHA20-POLY1305:AES-128-CBC:AES-256-CBC"
            }
            val fallback = if (legacy) "BF-CBC" else "AES-128-CBC"
            cfg = "$cfg\ndata-ciphers $ciphers\ndata-ciphers-fallback $fallback\n"
        }
        return cfg
    }

    /** Appends `dhcp-option DNS x` for resolvers the profile does not already declare. */
    fun applyDns(config: String, servers: List<String>): String {
        if (servers.isEmpty()) return config
        val existing = Regex(
            """^\s*dhcp-option\s+DNS6?\s+(\S+)""",
            setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE),
        ).findAll(config).map { it.groupValues[1] }.toSet()
        val sb = StringBuilder(config.trimEnd()).append('\n')
        for (s in servers) {
            if (s in existing) continue
            sb.append("dhcp-option DNS ").append(s).append('\n')
        }
        return sb.toString()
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
}
