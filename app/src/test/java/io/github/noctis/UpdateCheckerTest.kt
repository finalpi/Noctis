package io.github.noctis

import io.github.noctis.service.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun versionComparisonHandlesMultiDigitSegments() {
        assertTrue(UpdateChecker.compareVersions("0.1.11", "0.1.9") > 0)
        assertTrue(UpdateChecker.compareVersions("v0.2.0", "0.1.11") > 0)
        assertEquals(0, UpdateChecker.compareVersions("v0.1.11", "0.1.11"))
        assertTrue(UpdateChecker.compareVersions("0.1.10", "0.1.11") < 0)
    }

    @Test
    fun parseReleaseJsonExtractsApkAndDetectsUpdate() {
        val sample = """
            {
              "tag_name": "v0.1.12",
              "html_url": "https://github.com/finalpi/Noctis/releases/tag/v0.1.12",
              "body": "## 更新日志\n- 新增检查更新",
              "assets": [
                {
                  "name": "Noctis-0.1.12.apk.sha256",
                  "browser_download_url": "https://example.com/Noctis-0.1.12.apk.sha256",
                  "size": 90
                },
                {
                  "name": "Noctis-0.1.12.apk",
                  "browser_download_url": "https://example.com/Noctis-0.1.12.apk",
                  "size": 4500000
                }
              ]
            }
        """.trimIndent()

        val hasNew = UpdateChecker.parseReleaseJson(sample, "0.1.11")
        assertTrue(hasNew.hasUpdate)
        assertEquals("0.1.12", hasNew.latestVersion)
        assertEquals("https://example.com/Noctis-0.1.12.apk", hasNew.apkDownloadUrl)
        assertEquals(4500000L, hasNew.apkSizeBytes)

        val upToDate = UpdateChecker.parseReleaseJson(sample, "0.1.12")
        assertFalse(upToDate.hasUpdate)

        // 302 redirect fallback (zero GitHub API rate limit!)
        val fromRedirect = UpdateChecker.parseRedirectLocation(
            "https://github.com/finalpi/Noctis/releases/tag/v0.1.13",
            "0.1.12"
        )
        assertTrue(fromRedirect.hasUpdate)
        assertEquals("0.1.13", fromRedirect.latestVersion)
        assertEquals("https://github.com/finalpi/Noctis/releases/download/v0.1.13/Noctis-0.1.13.apk", fromRedirect.apkDownloadUrl)
    }
}
