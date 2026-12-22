package com.urraihanx.onevpn.data

import com.urraihanx.onevpn.vpn.ProxyConfig
import com.urraihanx.onevpn.vpn.TunnelOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigToolsTest {

    @Test fun detectTypeRecognizesWireGuardAndOpenVpn() {
        val wg = "[Interface]\nPrivateKey = abc\n[Peer]\nPublicKey = def"
        val ovpn = "client\nremote vpn.example.com 1194\nproto udp"
        assertEquals(VpnType.WIREGUARD, ConfigTools.detectType(wg))
        assertEquals(VpnType.OPENVPN, ConfigTools.detectType(ovpn))
        assertNull(ConfigTools.detectType("just random text"))
    }

    @Test fun extractRemoteAndProtocol() {
        val ovpn = "client\nproto tcp\nremote 203.0.113.10 443\n"
        assertEquals("203.0.113.10" to 443, ConfigTools.extractRemote(ovpn))
        assertEquals("TCP", ConfigTools.extractProtocol(ovpn, "UDP"))
        assertNull(ConfigTools.extractRemote("remote 203.0.113.10 99999"))
    }

    @Test fun sanitizeOvpnStripsDangerousDirectivesAndEnforcesSafeCiphers() {
        val raw = """
            client
            dev tun
            proto udp
            remote 198.51.100.5 1194
            script-security 2
            up /system/bin/sh
            down /system/bin/sh
            plugin /tmp/evil.so
            cipher BF-CBC
            auth none
            ca /etc/passwd
            <ca>
            -----BEGIN CERTIFICATE-----
            TEST
            -----END CERTIFICATE-----
            </ca>
        """.trimIndent()
        val clean = ConfigTools.sanitizeOvpn(raw)
        assertFalse(clean.contains("script-security"))
        assertFalse(clean.contains("up /system/bin/sh"))
        assertFalse(clean.contains("plugin /tmp/evil.so"))
        assertFalse(clean.contains("BF-CBC"))
        assertFalse(clean.contains("auth none"))
        assertFalse(clean.contains("ca /etc/passwd"))
        assertTrue(clean.contains("<ca>"))
        assertTrue(clean.contains("data-ciphers AES-256-GCM:"))
        assertTrue(clean.contains("data-ciphers-fallback AES-256-GCM"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun sanitizeOvpnRejectsMissingRemote() {
        ConfigTools.sanitizeOvpn("client\ndev tun\n")
    }

    @Test fun sanitizeWireGuardStripsHookLines() {
        val raw = """
            [Interface]
            PrivateKey = secret
            PostUp = iptables -A FORWARD
            PreDown = echo bye
            [Peer]
            PublicKey = pub
            Endpoint = 198.51.100.7:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()
        val clean = ConfigTools.sanitizeWireGuard(raw)
        assertFalse(clean.contains("PostUp"))
        assertFalse(clean.contains("PreDown"))
        assertEquals("198.51.100.7" to 51820, ConfigTools.extractWireGuardEndpoint(clean))
    }

    @Test(expected = IllegalArgumentException::class)
    fun sanitizeWireGuardRejectsMissingPrivateKey() {
        ConfigTools.sanitizeWireGuard("[Interface]\n[Peer]\nPublicKey = abc")
    }

    @Test fun dnsAndProxyHostValidation() {
        assertTrue(ConfigTools.isValidDns("1.1.1.1"))
        assertTrue(ConfigTools.isValidDns("2606:4700:4700::1111"))
        assertFalse(ConfigTools.isValidDns("0.0.0.0"))
        assertFalse(ConfigTools.isValidDns("dns.google"))
        assertTrue(ConfigTools.isValidProxyHost("proxy.example.com"))
        assertTrue(ConfigTools.isValidProxyHost("192.0.2.1"))
        assertFalse(ConfigTools.isValidProxyHost("bad host name"))
    }

    @Test fun applyWireGuardTunnelHandlesSplitHalfIpv6AndKeepalive() {
        val base = """
            [Interface]
            PrivateKey = key
            [Peer]
            PublicKey = pub
            Endpoint = 198.51.100.9:51820
            AllowedIPs = 0.0.0.0/1, 128.0.0.0/1
        """.trimIndent()
        val out = ConfigTools.applyWireGuardTunnel(
            base,
            TunnelOptions(
                dns = listOf("1.1.1.1"),
                blockIpv6 = true,
                mtu = 1280,
                wireGuardKeepaliveSec = 25,
            ),
        )
        assertTrue(out.contains("DNS = 1.1.1.1"))
        assertTrue(out.contains("MTU = 1280"))
        assertTrue(out.contains("::/0"))
        assertTrue(out.contains("PersistentKeepalive = 25"))
    }

    @Test fun applyOpenVpnOptionsAddsTimeoutAndTcpProxyOnly() {
        val tcp = "client\nproto tcp\nremote 198.51.100.1 443\n"
        val udp = "client\nproto udp\nremote 198.51.100.1 1194\n"
        val proxy = ProxyConfig(ProxyType.SOCKS5, "127.0.0.1", 1080)
        val tcpOut = ConfigTools.applyOpenVpnOptions(tcp, proxy, 20)
        val udpOut = ConfigTools.applyOpenVpnOptions(udp, proxy, 20)
        assertTrue(tcpOut.contains("connect-timeout 20"))
        assertTrue(tcpOut.contains("socks-proxy 127.0.0.1 1080"))
        assertTrue(udpOut.contains("connect-timeout 20"))
        assertFalse(udpOut.contains("socks-proxy"))
    }

    @Test fun sanitizeOvpnStrictAllowlistBlocksFileWriteProxyDashPrefixAndConnectionBlocks() {
        val raw = """
            client
            dev tun
            proto tcp
            remote 93.184.216.34 443
            log /data/data/com.urraihanx.onevpn/files/imported_servers.json
            log-append /tmp/a
            status /tmp/status 1
            writepid /tmp/pid
            management-client
            management-hold
            daemon
            http-proxy evil.example 8080
            socks-proxy evil.example 1080
            --script-security 2
            --up /system/bin/sh
            tls-version-min 1.0
            compress lzo
            push-peer-info
            auth-user-pass /etc/passwd
            <connection>
            remote 127.0.0.1 80
            http-proxy evil.example 8080
            </connection>
            <evil>
            remote 10.0.0.1 1194
            </evil>
            <ca>
            -----BEGIN CERTIFICATE-----
            TEST-CERT
            -----END CERTIFICATE-----
            </ca>
            <tls-auth>
            -----BEGIN OpenVPN Static key V1-----
            0123456789abcdef0123456789abcdef
            -----END OpenVPN Static key V1-----
            </tls-auth>
        """.trimIndent()
        val clean = ConfigTools.sanitizeOvpn(raw)
        for (forbidden in listOf(
            "log ", "log-append", "status ", "writepid", "management", "daemon",
            "http-proxy", "socks-proxy", "script-security", "/system/bin/sh",
            "tls-version-min 1.0", "compress", "push-peer-info", "/etc/passwd",
            "<connection>", "127.0.0.1", "10.0.0.1", "evil.example",
        )) {
            assertFalse("Should strip '$forbidden':\n$clean", clean.contains(forbidden))
        }
        assertTrue(clean.contains("remote 93.184.216.34 443"))
        assertTrue(clean.contains("<ca>"))
        assertTrue(clean.contains("<tls-auth>"))
        assertTrue(clean.contains("0123456789abcdef0123456789abcdef"))
    }

    @Test fun openVpnDnsPullFilterOnlyBlocksServerDnsWhenOverrideActive() {
        val published = """
            client
            dev tun
            proto tcp
            remote 93.184.216.34 443
            pull-filter ignore "dhcp-option DNS"
            dhcp-option DNS 1.1.1.2
        """.trimIndent()
        val sanitized = ConfigTools.sanitizeOvpn(published)
        assertFalse(sanitized.contains("dhcp-option"))

        val withoutOverride = ConfigTools.applyOpenVpnOptions(sanitized, null, 25, overrideDns = false)
        assertFalse(withoutOverride.contains("""pull-filter ignore "dhcp-option DNS""""))

        val withOverride = ConfigTools.applyOpenVpnOptions(sanitized, null, 25, overrideDns = true)
        assertTrue(withOverride.contains("""pull-filter ignore "dhcp-option DNS""""))
        assertTrue(withOverride.contains("""pull-filter ignore "dhcp-option DNS6""""))
    }

    @Test fun replaceInlineCertAndKeySwapsEmbeddedCredentialsCleanly() {
        val base = """
            client
            dev tun
            remote 199.58.83.11 53
            <ca>
            OLD-CA
            </ca>
            <cert>
            OLD-CERT
            </cert>
            <key>
            OLD-KEY
            </key>
        """.trimIndent()
        val updated = ConfigTools.replaceInlineCertAndKey(base, "NEW-CERT", "NEW-KEY")
        assertTrue(updated.contains("OLD-CA"))
        assertFalse(updated.contains("OLD-CERT"))
        assertFalse(updated.contains("OLD-KEY"))
        assertTrue(updated.contains("<cert>\nNEW-CERT\n</cert>"))
        assertTrue(updated.contains("<key>\nNEW-KEY\n</key>"))
    }

    @Test fun sanitizeWireGuardStripsEmbeddedSplitTunnelBypassAndSupportsSplitHalfLanBypass() {
        val raw = """
            [Interface]
            PrivateKey = secret
            ExcludedApplications = com.android.chrome
            IncludedApplications = com.example.only
            [Peer]
            PublicKey = pub
            Endpoint = 93.184.216.34:51820
            AllowedIPs = 0.0.0.0/1, 128.0.0.0/1
        """.trimIndent()
        val clean = ConfigTools.sanitizeWireGuard(raw)
        assertFalse(clean.contains("ExcludedApplications"))
        assertFalse(clean.contains("IncludedApplications"))

        val tunneled = ConfigTools.applyWireGuardTunnel(
            clean,
            TunnelOptions(allowLan = true, blockIpv6 = true),
        )
        assertFalse(tunneled.contains("0.0.0.0/1"))
        assertFalse(tunneled.contains("128.0.0.0/1"))
        assertTrue(tunneled.contains("::/0"))
        assertFalse(tunneled.contains("169.254.0.0/16"))
    }

    @Test fun openVpnIpv6PullFilterFollowsBlockIpv6Setting() {
        val base = "client\ndev tun\nproto udp\nremote 93.184.216.34 1194\n"
        val blocked = ConfigTools.applyOpenVpnOptions(base, null, 25, overrideDns = false, blockIpv6 = true)
        assertTrue(blocked.contains("""pull-filter ignore "route-ipv6""""))
        assertTrue(blocked.contains("""pull-filter ignore "ifconfig-ipv6""""))

        val allowed = ConfigTools.applyOpenVpnOptions(blocked, null, 25, overrideDns = false, blockIpv6 = false)
        assertFalse(allowed.contains("route-ipv6"))
        assertFalse(allowed.contains("ifconfig-ipv6"))
    }
}
