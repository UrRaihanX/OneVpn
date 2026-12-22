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

    @Test fun trustedReleaseUrlAndCanDownloadInAppRequireShaAndRepoPrefix() {
        val validUrl = "https://github.com/UrRaihanX/OneVpn/releases/download/v2.0.3/OneVPN.apk"
        val pageUrl = "https://github.com/UrRaihanX/OneVpn/releases/tag/v2.0.3"
        val evilUrl = "https://evil.example/releases/download/v2.0.3/OneVPN.apk"
        assertTrue(UpdateManager.isTrustedReleaseDownloadUrl(validUrl))
        assertFalse(UpdateManager.isTrustedReleaseDownloadUrl(pageUrl))
        assertFalse(UpdateManager.isTrustedReleaseDownloadUrl(evilUrl))
        assertTrue(UpdateResult.Available("2.0.3", "", validUrl, pageUrl, "a".repeat(64)).canDownloadInApp)
        assertFalse(UpdateResult.Available("2.0.3", "", pageUrl, pageUrl, null).canDownloadInApp)
        assertFalse(UpdateResult.Available("2.0.3", "", evilUrl, pageUrl, "a".repeat(64)).canDownloadInApp)
    }
}
