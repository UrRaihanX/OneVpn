package com.urraihanx.onevpn.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerRepositoryHelpersTest {

    @Test fun normalizeConfigPathAddsPrefixAndStripsLeadingSlashes() {
        assertEquals("configs/us-01.ovpn", ServerRepository.normalizeConfigPath("us-01.ovpn"))
        assertEquals("configs/us-01.ovpn", ServerRepository.normalizeConfigPath("///configs/us-01.ovpn"))
        assertEquals("wg/sg-01.conf", ServerRepository.normalizeConfigPath("/wg/sg-01.conf"))
    }

    @Test fun rawUrlEncodesSpacesInPathSegments() {
        val url = ServerRepository.rawUrl("configs/US East 01.ovpn")
        assertEquals(
            "https://raw.githubusercontent.com/${ServerRepository.OWNER}/${ServerRepository.REPO}/${ServerRepository.BRANCH}/configs/US%20East%2001.ovpn",
            url,
        )
    }

    @Test fun transportFromPathDetectsTcpUdpAuto() {
        assertEquals("TCP", ServerRepository.transportFromPath("configs/jp_tcp_443.ovpn"))
        assertEquals("UDP", ServerRepository.transportFromPath("configs/sg_udp_1194.ovpn"))
        assertEquals("AUTO", ServerRepository.transportFromPath("configs/us_wg.conf"))
    }

    @Test fun isSafeRepoPathRejectsTraversalAndEncodedSeparators() {
        assertTrue(ServerRepository.isSafeRepoPath("configs/us_1.2.3.4_443_tcp.ovpn"))
        assertFalse(ServerRepository.isSafeRepoPath("../secrets.ovpn"))
        assertFalse(ServerRepository.isSafeRepoPath("configs/../other.ovpn"))
        assertFalse(ServerRepository.isSafeRepoPath("configs/..%2fother.ovpn"))
        assertFalse(ServerRepository.isSafeRepoPath("configs\\evil.ovpn"))
        assertFalse(ServerRepository.isSafeRepoPath("configs//double.ovpn"))
        assertFalse(ServerRepository.isSafeRepoPath("/leading/slash.ovpn"))
    }

    @Test fun verifyConfigIntegrityValidatesSha256AndAllowsLegacyEmptyChecksum() {
        val body = "client\ndev tun\nremote 93.184.216.34 443\n"
        val digest = ServerRepository.sha256Hex(body)
        assertTrue(ServerRepository.verifyConfigIntegrity(body, ""))
        assertTrue(ServerRepository.verifyConfigIntegrity(body, digest))
        assertTrue(ServerRepository.verifyConfigIntegrity(body, digest.uppercase()))
        assertFalse(ServerRepository.verifyConfigIntegrity(body + "tampered", digest))
        assertFalse(ServerRepository.verifyConfigIntegrity(body, "not-a-sha256"))
    }

    @Test fun cacheKeyPreventsCollisionsAcrossPunctuationVariants() {
        assertNotEquals(
            ServerRepository.cacheKey("configs/a/b.ovpn"),
            ServerRepository.cacheKey("configs/a_b.ovpn"),
        )
    }
}
