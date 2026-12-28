package io.github.noctis

import io.github.noctis.service.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UpdateCheckerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun versionComparisonHandlesMultiDigitSegments() {
        assertTrue(UpdateChecker.compareVersions("0.1.11", "0.1.9") > 0)
        assertTrue(UpdateChecker.compareVersions("v0.2.0", "0.1.11") > 0)
        assertEquals(0, UpdateChecker.compareVersions("v0.1.11", "0.1.11"))
        assertTrue(UpdateChecker.compareVersions("0.1.10", "0.1.11") < 0)
    }

    @Test
    fun parseReleaseJsonExtractsApkSha256AndDetectsUpdate() {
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
        assertEquals("https://example.com/Noctis-0.1.12.apk.sha256", hasNew.sha256DownloadUrl)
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
        assertEquals("https://github.com/finalpi/Noctis/releases/download/v0.1.13/Noctis-0.1.13.apk.sha256", fromRedirect.sha256DownloadUrl)
    }

    @Test
    fun parseAndVerifySha256HandlesStandardAndInvalidInputs() {
        val sampleFile: File = tempFolder.newFile("Noctis-test.apk")
        sampleFile.writeText("noctis-silent-update-payload", Charsets.UTF_8)

        val computed = UpdateChecker.computeFileSha256(sampleFile)
        assertEquals(64, computed.length)

        // Standard `sha256sum` output format (`<hex>  <filename>\n`)
        val sumFileContent = "${computed.uppercase()}  Noctis-0.1.15.apk\r\n"
        assertEquals(computed, UpdateChecker.parseSha256File(sumFileContent))
        assertTrue(UpdateChecker.verifyFileSha256(sampleFile, sumFileContent))

        // Tampered hash must fail
        val wrongHash = "0".repeat(64)
        assertFalse(UpdateChecker.verifyFileSha256(sampleFile, wrongHash))

        // Malformed / HTML error page must parse to null
        assertNull(UpdateChecker.parseSha256File("<html>404 Not Found</html>"))
    }
}
