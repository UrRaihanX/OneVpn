package com.urraihanx.onevpn.data

import org.junit.Assert.assertEquals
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
}
