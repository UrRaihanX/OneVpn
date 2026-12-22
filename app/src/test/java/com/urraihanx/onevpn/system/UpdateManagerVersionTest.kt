package com.urraihanx.onevpn.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManagerVersionTest {

    @Test fun isNewerComparesDottedVersions() {
        assertTrue(UpdateManager.isNewer("v2.1.0", "2.0.2"))
        assertTrue(UpdateManager.isNewer("2.0.3", "2.0.2"))
        assertTrue(UpdateManager.isNewer("V3.0", "2.9.9"))
        assertFalse(UpdateManager.isNewer("2.0.2", "2.0.2"))
        assertFalse(UpdateManager.isNewer("2.0.1", "2.0.2"))
    }

    @Test fun isNewerIgnoresPreReleaseAndBuildMetadata() {
        assertTrue(UpdateManager.isNewer("v2.1.0-rc1+42", "2.0.9"))
        assertFalse(UpdateManager.isNewer("2.0.2-beta", "2.0.2"))
    }
}
