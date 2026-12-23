package com.urraihanx.onevpn.ui

import com.urraihanx.onevpn.data.AppLog
import com.urraihanx.onevpn.data.ConfigTools
import com.urraihanx.onevpn.data.DNS_OFF
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.SplitMode
import com.urraihanx.onevpn.vpn.TunnelOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityFixesTest {

    @Test
    fun appLogRedactsSecrets() {
        AppLog.clear()
        AppLog.i("Test", "PrivateKey = SuperSecretKey123 password: MyPassword99 proxy_pass=HiddenPass")
        val line = AppLog.snapshot().last()
        assertFalse("PrivateKey leaked: $line", line.contains("SuperSecretKey123"))
        assertFalse("Password leaked: $line", line.contains("MyPassword99"))
        assertFalse("Proxy pass leaked: $line", line.contains("HiddenPass"))
        assertTrue(line.contains("PrivateKey=***"))
        assertTrue(line.contains("password=***"))
        assertTrue(line.contains("proxy_pass=***"))
    }

    @Test
    fun connectionTimeoutDefaultsToBuiltInThirtySeconds() {
        assertEquals(30, Prefs().connectTimeoutSec)
    }

    @Test
    fun effectiveDnsHonorsDnsLeakProtectionToggle() {
        val enabled = Prefs(dnsMode = DNS_OFF, dnsLeakProtection = true)
        assertEquals(listOf("1.1.1.1", "1.0.0.1"), enabled.effectiveDns())

        val disabled = Prefs(dnsMode = DNS_OFF, dnsLeakProtection = false)
        assertEquals(emptyList<String>(), disabled.effectiveDns())
    }

    @Test
    fun sanitizeOvpnStripsDangerousDirectivesAndWeakCiphers() {
        val raw = """
            client
            dev tun
            proto udp
            remote 203.0.113.10 1194
            script-security 2
            up /tmp/evil.sh
            setenv FOO bar
            management 127.0.0.1 7505
            cipher BF-CBC
            cipher DES-EDE3-CBC
            cipher none
        """.trimIndent()
        val sanitized = ConfigTools.sanitizeOvpn(raw)
        assertFalse(sanitized.contains("script-security"))
        assertFalse(sanitized.contains("/tmp/evil.sh"))
        assertFalse(sanitized.contains("setenv"))
        assertFalse(sanitized.contains("management"))
        assertFalse(sanitized.contains("BF-CBC"))
        assertFalse(sanitized.contains("DES-EDE3-CBC"))
        assertFalse(sanitized.contains("cipher none"))
        assertTrue(sanitized.contains("data-ciphers AES-256-GCM:AES-128-GCM:CHACHA20-POLY1305:AES-256-CBC:AES-128-CBC"))
    }

    @Test
    fun wireGuardTunnelAppliesIpv6AndSplitTunneling() {
        val conf = """
            [Interface]
            PrivateKey = abcdef
            Address = 10.0.0.2/32

            [Peer]
            PublicKey = xyz
            Endpoint = 203.0.113.10:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()
        val out = ConfigTools.applyWireGuardTunnel(
            conf,
            TunnelOptions(
                dns = listOf("1.1.1.1"),
                splitMode = SplitMode.ONLY,
                splitApps = setOf("com.example.browser"),
                blockIpv6 = true,
            ),
        )
        assertTrue(out.contains("DNS = 1.1.1.1"))
        assertTrue(out.contains("IncludedApplications = com.example.browser"))
        assertTrue(out.contains("::/0"))
    }
    @Test
    fun sanitizeOvpnStripsTabSeparatedAndUnknownInlineBlockPayloads() {
        val raw = listOf(
            "client",
            "dev tun",
            "proto udp",
            "remote 203.0.113.10 1194",
            "script-security\t2",
            "up\t/bin/sh",
            "<evil>",
            "script-security 2",
            "up /bin/sh",
            "</evil>",
            "route 0.0.0.0 0.0.0.0",
            "dhcp-option DNS 1.2.3.4",
            "auth none",
            "config /etc/passwd",
            "ca /data/local/tmp/ca.crt",
            "<ca>",
            "-----BEGIN CERTIFICATE-----",
            "TEST-CERT",
            "-----END CERTIFICATE-----",
            "</ca>",
            "cipher AES-256-CBC",
        ).joinToString("\n")
        val sanitized = ConfigTools.sanitizeOvpn(raw)
        assertFalse(sanitized.contains("script-security"))
        assertFalse(sanitized.contains("up\t"))
        assertFalse(sanitized.contains("up /bin/sh"))
        assertFalse(sanitized.contains("<evil>"))
        assertFalse(sanitized.contains("route 0.0.0.0"))
        assertFalse(sanitized.contains("dhcp-option"))
        assertFalse(sanitized.contains("auth none"))
        assertFalse(sanitized.contains("config /etc/passwd"))
        assertFalse(sanitized.contains("ca /data/local/tmp/ca.crt"))
        assertTrue(sanitized.contains("remote 203.0.113.10 1194"))
        assertTrue(sanitized.contains("proto udp"))
        assertTrue(sanitized.contains("<ca>"))
        assertTrue(sanitized.contains("TEST-CERT"))
        assertTrue(sanitized.contains("cipher AES-256-CBC"))
    }

    @Test
    fun wireGuardSplitHalfDefaultRouteBlocksIpv6AndHonorsKeepalive() {
        val conf = """
            [Interface]
            PrivateKey = abcdef
            Address = 10.0.0.2/32

            [Peer]
            PublicKey = xyz
            Endpoint = 203.0.113.10:51820
            AllowedIPs = 0.0.0.0/1, 128.0.0.0/1
        """.trimIndent()
        val blocked = ConfigTools.applyWireGuardTunnel(
            conf,
            TunnelOptions(blockIpv6 = true, wireGuardKeepaliveSec = 0),
        )
        assertTrue(blocked.contains("::/0"))
        assertFalse(blocked.contains("PersistentKeepalive"))

        val withKeepalive = ConfigTools.applyWireGuardTunnel(
            conf,
            TunnelOptions(blockIpv6 = true, wireGuardKeepaliveSec = 30),
        )
        assertTrue(withKeepalive.contains("PersistentKeepalive = 30"))
    }

    @Test
    fun secureStoreOnlyTreatsInvalidatedOrUnrecoverableKeyAsPermanent() {
        assertFalse(com.urraihanx.onevpn.data.SecureStore.isPermanentKeyFailure(IllegalStateException("keystore busy")))
        assertFalse(com.urraihanx.onevpn.data.SecureStore.isPermanentKeyFailure(RuntimeException("transient")))
        assertTrue(
            com.urraihanx.onevpn.data.SecureStore.isPermanentKeyFailure(
                RuntimeException(java.security.UnrecoverableKeyException("invalidated")),
            ),
        )
    }

    @Test
    fun credentialsFallbackToVpnOnlyForVpnGate() {
        val cfg = "client\ndev tun\nremote 93.184.216.34 1194\nauth-user-pass\n"
        val vpnGate = com.urraihanx.onevpn.data.Server(id = "vg1", name = "VG", host = "93.184.216.34", source = "VPNGate")
        val scraped = com.urraihanx.onevpn.data.Server(id = "sc1", name = "SC", host = "93.184.216.34", source = "fox3000foxy/OVPN-Configs-scraper")
        val imported = com.urraihanx.onevpn.data.Server(id = "im1", name = "IM", host = "93.184.216.34", source = "VPNGate", imported = true)

        assertEquals("vpn" to "vpn", com.urraihanx.onevpn.vpn.VpnController.resolveCredentials(vpnGate, cfg))
        assertEquals("" to "", com.urraihanx.onevpn.vpn.VpnController.resolveCredentials(scraped, cfg))
        assertEquals("" to "", com.urraihanx.onevpn.vpn.VpnController.resolveCredentials(imported, cfg))
    }

    @Test
    fun appLogRedactsPemKeysAndBearerTokens() {
        val raw = "Authorization: Bearer ghp_secret123 auth-token sess_xyz " +
            "-----BEGIN RSA PRIVATE KEY-----\nMIIEowIBAAKCAQEA\n-----END RSA PRIVATE KEY-----"
        val clean = AppLog.redact(raw)
        assertFalse("Bearer leaked: $clean", clean.contains("ghp_secret123"))
        assertFalse("auth-token leaked: $clean", clean.contains("sess_xyz"))
        assertFalse("PEM key leaked: $clean", clean.contains("MIIEowIBAAKCAQEA"))
        assertTrue(clean.contains("[REDACTED PRIVATE KEY]"))
    }

    @Test
    fun transientAuthFailureAppliesOnlyToSyncedPublicVpnGateRelays() {
        val vpnGate = com.urraihanx.onevpn.data.Server(
            id = "219_100_37_220_443_tcp",
            name = "219.100.37.220:443",
            host = "219.100.37.220",
            countryCode = "JP",
            source = "VPNGate",
            username = "vpn",
            password = "vpn",
        )
        val riseup = com.urraihanx.onevpn.data.Server(
            id = "riseup_1",
            name = "Riseup",
            host = "198.252.153.1",
            countryCode = "US",
            source = "RiseupVPN",
        )
        val imported = vpnGate.copy(id = "imp1", imported = true)

        assertTrue(
            com.urraihanx.onevpn.vpn.VpnController.isTransientAuthFailure(
                vpnGate,
                wasConnected = false,
                kind = com.urraihanx.onevpn.vpn.ErrorKind.AUTH,
            ),
        )
        assertFalse(
            com.urraihanx.onevpn.vpn.VpnController.isTransientAuthFailure(
                vpnGate,
                wasConnected = true,
                kind = com.urraihanx.onevpn.vpn.ErrorKind.AUTH,
            ),
        )
        assertFalse(
            com.urraihanx.onevpn.vpn.VpnController.isTransientAuthFailure(
                riseup,
                wasConnected = false,
                kind = com.urraihanx.onevpn.vpn.ErrorKind.AUTH,
            ),
        )
        assertFalse(
            com.urraihanx.onevpn.vpn.VpnController.isTransientAuthFailure(
                imported,
                wasConnected = false,
                kind = com.urraihanx.onevpn.vpn.ErrorKind.AUTH,
            ),
        )
        assertFalse(
            com.urraihanx.onevpn.vpn.VpnController.isTransientAuthFailure(
                vpnGate,
                wasConnected = false,
                kind = com.urraihanx.onevpn.vpn.ErrorKind.OTHER,
            ),
        )
    }

    @Test
    fun dnsLeakVerdictAllowsExitCountryAndConfiguredDnsButFlagsRealLeak() {
        val cloudflare = listOf("1.1.1.1", "1.0.0.1")
        val japanExitVultrDns = com.urraihanx.onevpn.data.LeakTestResult(
            location = "Tokyo, Japan",
            externalDns = listOf(
                com.urraihanx.onevpn.data.ExternalDnsServer("167.179.109.118", "The Constant Company LLC", "Japan"),
            ),
            externalDnsLeaking = true,
        )
        assertTrue(japanExitVultrDns.resolversSafeForTunnel(cloudflare))

        val cloudflareAnycast = japanExitVultrDns.copy(
            externalDns = listOf(
                com.urraihanx.onevpn.data.ExternalDnsServer("172.71.100.1", "Cloudflare, Inc.", "Singapore"),
            ),
        )
        assertTrue(cloudflareAnycast.resolversSafeForTunnel(cloudflare))

        val realIspLeak = japanExitVultrDns.copy(
            externalDns = listOf(
                com.urraihanx.onevpn.data.ExternalDnsServer("180.234.0.1", "Grameenphone Ltd", "Bangladesh"),
            ),
        )
        assertFalse(realIspLeak.resolversSafeForTunnel(cloudflare))

        val mixedLeak = japanExitVultrDns.copy(
            externalDns = listOf(
                com.urraihanx.onevpn.data.ExternalDnsServer("167.179.109.118", "The Constant Company LLC", "Japan"),
                com.urraihanx.onevpn.data.ExternalDnsServer("180.234.0.1", "Grameenphone Ltd", "Bangladesh"),
            ),
        )
        assertFalse(mixedLeak.resolversSafeForTunnel(cloudflare))

        assertFalse(japanExitVultrDns.copy(externalDns = emptyList()).resolversSafeForTunnel(cloudflare))
    }

    @Test
    fun appLogRedactsOpenVpnManagementAuthCommands() {
        val u = AppLog.redact("""MANAGEMENT: CMD 'username "Auth" alice@corp.example'""")
        val p = AppLog.redact("""MANAGEMENT: CMD 'password "Auth" S3cr3tPass!'""")
        assertFalse("Management username leaked: $u", u.contains("alice@corp.example"))
        assertFalse("Management password leaked: $p", p.contains("S3cr3tPass!"))
    }
}