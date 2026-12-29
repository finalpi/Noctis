package io.github.noctis

import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.GithubAssetMatcher
import io.github.noctis.model.GithubAutoUpdateConfig
import io.github.noctis.model.GithubReleaseAsset
import io.github.noctis.model.GithubRepoParser
import io.github.noctis.model.GithubUpdateSource
import io.github.noctis.model.GithubVersionComparator
import io.github.noctis.model.GithubVersionCompareState
import io.github.noctis.model.GithubWebReleaseParser
import io.github.noctis.model.KnownGithubRepos
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PolicyEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GithubAutoUpdateTest {

    @Test
    fun repoParserNormalizesUrlsAndRejectsInvalidInputs() {
        assertEquals("finalpi/Noctis", GithubRepoParser.normalize("finalpi/Noctis"))
        assertEquals("finalpi/Noctis", GithubRepoParser.normalize("https://github.com/finalpi/Noctis"))
        assertEquals("finalpi/Noctis", GithubRepoParser.normalize("https://github.com/finalpi/Noctis/releases/latest"))
        assertEquals("mihonapp/mihon", GithubRepoParser.normalize("https://www.github.com/mihonapp/mihon.git?tab=readme"))
        assertEquals("chen08209/FlClash", GithubRepoParser.normalize("github.com/chen08209/FlClash/"))

        assertNull(GithubRepoParser.normalize(""))
        assertNull(GithubRepoParser.normalize("justoneword"))
        assertNull(GithubRepoParser.normalize("https://github.com/settings/tokens"))
        assertNull(GithubRepoParser.normalize("bad owner/repo"))
    }

    @Test
    fun webReleaseParserExtractsExpandedAssetsSizesAndAtomFeed() {
        assertEquals(
            "v0.1.29",
            GithubWebReleaseParser.parseRedirectTag("https://github.com/finalpi/Noctis/releases/tag/v0.1.29")
        )
        assertEquals(
            "v0.118.1+github",
            GithubWebReleaseParser.parseRedirectTag("https://github.com/termux/termux-app/releases/tag/v0.118.1%2Bgithub")
        )

        val expandedHtml = """
            <ul>
              <li>
                <a href="/mihonapp/mihon/releases/download/v0.21.3/mihon-arm64-v8a-v0.21.3.apk">mihon-arm64-v8a-v0.21.3.apk</a>
                <span>26.5 MB</span>
              </li>
              <li>
                <a href="/mihonapp/mihon/releases/download/v0.21.3/mihon-armeabi-v7a-v0.21.3.apk">mihon-armeabi-v7a-v0.21.3.apk</a>
                <span>23.5 MB</span>
              </li>
              <li>
                <a href="/mihonapp/mihon/releases/download/v0.21.3/mihon-v0.21.3-foss.apk">mihon-v0.21.3-foss.apk</a>
                <span>64.2 MB</span>
              </li>
              <li>
                <a href="/mihonapp/mihon/releases/download/v0.21.3/mihon-v0.21.3.apk">mihon-v0.21.3.apk</a>
                <span>65 MB</span>
              </li>
              <li>
                <a href="/mihonapp/mihon/releases/download/v0.21.3/mihon-arm64-v8a-v0.21.3.apk.sha256">sha</a>
                <span>92 Bytes</span>
              </li>
            </ul>
        """.trimIndent()

        val parsedAssets = GithubWebReleaseParser.parseExpandedAssetsHtml(expandedHtml, "mihonapp/mihon")
        assertEquals(5, parsedAssets.size)
        assertEquals("mihon-arm64-v8a-v0.21.3.apk", parsedAssets[0].name)
        assertTrue(parsedAssets[0].sizeBytes in 27_000_000L..28_500_000L)
        assertEquals(92L, parsedAssets[4].sizeBytes)

        val atomXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <updated>2026-12-29T13:52:53Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/finalpi/Noctis/releases/tag/v0.1.29"/>
                <title>Noctis v0.1.29</title>
                <content type="html">&lt;h3&gt;更新内容&lt;/h3&gt;&lt;ul&gt;&lt;li&gt;修复图标白边&lt;/li&gt;&lt;/ul&gt;</content>
              </entry>
            </feed>
        """.trimIndent()

        val atomEntries = GithubWebReleaseParser.parseReleasesAtomXml(atomXml)
        assertEquals(1, atomEntries.size)
        assertEquals("v0.1.29", atomEntries[0].tagName)
        assertTrue(atomEntries[0].notes.contains("修复图标白边"))
    }

    @Test
    fun assetMatcherHandlesMainstreamNamingAndCustomRegex() {
        val mihonAssets = listOf(
            GithubReleaseAsset("mihon-arm64-v8a-v0.21.3.apk", "https://ex/arm64.apk", 26_000_000),
            GithubReleaseAsset("mihon-armeabi-v7a-v0.21.3.apk", "https://ex/v7a.apk", 23_000_000),
            GithubReleaseAsset("mihon-v0.21.3-foss.apk", "https://ex/foss.apk", 64_000_000),
            GithubReleaseAsset("mihon-v0.21.3.apk", "https://ex/univ.apk", 65_000_000),
            GithubReleaseAsset("mihon-x86_64-v0.21.3.apk", "https://ex/x86_64.apk", 28_000_000),
            GithubReleaseAsset("mihon-arm64-v8a-v0.21.3.apk.sha256", "https://ex/arm64.sha256", 92)
        )

        // 1. Default smart match on arm64 phone picks native arm64-v8a + companion sha256
        val arm64Match = GithubAssetMatcher.selectBestApk(mihonAssets, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("mihon-arm64-v8a-v0.21.3.apk", arm64Match.matchedApk?.name)
        assertEquals("mihon-arm64-v8a-v0.21.3.apk.sha256", arm64Match.companionSha256?.name)

        // 2. Custom regex selects FOSS variant cleanly
        val fossMatch = GithubAssetMatcher.selectBestApk(mihonAssets, listOf("arm64-v8a"), customRegex = "foss")
        assertEquals("mihon-v0.21.3-foss.apk", fossMatch.matchedApk?.name)

        // 3. Invalid custom regex fails safely with readable message
        val badRegex = GithubAssetMatcher.selectBestApk(mihonAssets, listOf("arm64-v8a"), customRegex = "[unclosed")
        assertNull(badRegex.matchedApk)
        assertTrue(badRegex.error.contains("正则"))

        // 4. Termux github-debug naming still selects arm64-v8a cleanly
        val termuxAssets = listOf(
            GithubReleaseAsset("termux-app_v0.118.1+github-debug_armeabi-v7a.apk", "https://ex/v7a.apk"),
            GithubReleaseAsset("termux-app_v0.118.1+github-debug_arm64-v8a.apk", "https://ex/v8a.apk"),
            GithubReleaseAsset("termux-app_v0.118.1+github-debug_universal.apk", "https://ex/univ.apk")
        )
        val termuxMatch = GithubAssetMatcher.selectBestApk(termuxAssets, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("termux-app_v0.118.1+github-debug_arm64-v8a.apk", termuxMatch.matchedApk?.name)

        // 5. Release beats debug, signed beats unsigned, phone beats TV
        val variantAssets = listOf(
            GithubReleaseAsset("app-tv-arm64-v8a-release.apk", "https://ex/tv.apk"),
            GithubReleaseAsset("app-arm64-v8a-unsigned.apk", "https://ex/unsigned.apk"),
            GithubReleaseAsset("app-arm64-v8a-debug.apk", "https://ex/debug.apk"),
            GithubReleaseAsset("app-arm64-v8a-release.apk", "https://ex/release.apk")
        )
        val variantMatch = GithubAssetMatcher.selectBestApk(variantAssets, listOf("arm64-v8a"))
        assertEquals("app-arm64-v8a-release.apk", variantMatch.matchedApk?.name)

        // 6. Incompatible-only ABI is rejected cleanly
        val x86Only = listOf(GithubReleaseAsset("tool-x86_64.apk", "https://ex/x64.apk"))
        val x86Fail = GithubAssetMatcher.selectBestApk(x86Only, listOf("arm64-v8a", "armeabi-v7a"))
        assertNull(x86Fail.matchedApk)
        assertTrue(x86Fail.error.isNotBlank())
    }

    @Test
    fun configDefaultsAuthorizationAndCodecRoundTripWork() {
        val defaultGh = GithubAutoUpdateConfig()
        assertFalse(defaultGh.enabled)
        assertTrue(defaultGh.wifiOnly)
        assertEquals(12, defaultGh.intervalHours)
        assertTrue(defaultGh.skipForeground)
        assertTrue(defaultGh.preserveFreezeState)
        assertTrue(defaultGh.includeSelfUpdate)
        // Built-in Noctis source is automatically exposed when includeSelfUpdate=true
        assertEquals(1, defaultGh.effectiveSources().size)
        assertEquals(PolicyEngine.SELF_PACKAGE, defaultGh.effectiveSources().first().packageName)

        val customCfg = NoctisConfig(
            githubAutoUpdate = GithubAutoUpdateConfig(
                enabled = true,
                wifiOnly = false,
                intervalHours = 24,
                skipForeground = true,
                preserveFreezeState = true,
                includeSelfUpdate = true,
                sources = listOf(
                    GithubUpdateSource(
                        id = "s1",
                        packageName = "app.mihon",
                        repo = "mihonapp/mihon",
                        enabled = true,
                        autoInstall = true,
                        includePrerelease = true,
                        assetRegex = "foss.*arm64",
                        displayName = "Mihon"
                    ),
                    GithubUpdateSource(
                        id = "s2",
                        packageName = "org.disabled.app",
                        repo = "foo/bar",
                        enabled = false
                    )
                )
            )
        )

        val gh = customCfg.githubAutoUpdate
        assertTrue(gh.isPackageAuthorizedForSilentUpdate(PolicyEngine.SELF_PACKAGE))
        assertTrue(gh.isPackageAuthorizedForSilentUpdate("app.mihon"))
        assertFalse(gh.isPackageAuthorizedForSilentUpdate("org.disabled.app"))
        assertFalse(gh.isPackageAuthorizedForSilentUpdate("com.untracked.evil"))
        assertFalse(gh.isPackageAuthorizedForSilentUpdate("android"))

        val encoded = ConfigCodec.encodeConfig(customCfg)
        val decoded = ConfigCodec.decodeConfig(encoded)
        assertEquals(true, decoded.githubAutoUpdate.enabled)
        assertEquals(false, decoded.githubAutoUpdate.wifiOnly)
        assertEquals(24, decoded.githubAutoUpdate.intervalHours)
        assertEquals(2, decoded.githubAutoUpdate.sources.size)
        val s1 = decoded.githubAutoUpdate.sources.first { it.id == "s1" }
        assertNotNull(s1)
        assertEquals("app.mihon", s1.packageName)
        assertEquals("mihonapp/mihon", s1.repo)
        assertEquals("foss.*arm64", s1.assetRegex)
        assertTrue(s1.includePrerelease)
    }

    @Test
    fun versionComparatorKnownReposAndSuggestedRegexWork() {
        // Known popular open-source app recognition
        assertEquals("mihonapp/mihon", KnownGithubRepos.suggestForPackage("app.mihon"))
        assertEquals("finalpi/Noctis", KnownGithubRepos.suggestForPackage(PolicyEngine.SELF_PACKAGE))
        assertNull(KnownGithubRepos.suggestForPackage("com.unknown.random"))

        // Visual Current -> Target version comparison
        val newer = GithubVersionComparator.compare("0.20.1", "v0.21.3")
        assertEquals(GithubVersionCompareState.UPDATE_AVAILABLE, newer.state)
        assertEquals("0.20.1", newer.currentVersion)
        assertEquals("0.21.3", newer.targetVersion)

        val same = GithubVersionComparator.compare("0.1.30", "v0.1.30")
        assertEquals(GithubVersionCompareState.UP_TO_DATE, same.state)

        val rolling = GithubVersionComparator.compare("0.1.30", "nightly")
        assertEquals(GithubVersionCompareState.NON_SEMVER_TAG, rolling.state)

        val notInstalled = GithubVersionComparator.compare(null, "v1.0.0")
        assertEquals(GithubVersionCompareState.NOT_INSTALLED, notInstalled.state)

        // Tap-to-pick APK generates future-proof regex that still matches next version!
        val suggested = GithubAssetMatcher.suggestRegexForAsset("mihon-v0.21.3-foss.apk")
        val regex = Regex(suggested, RegexOption.IGNORE_CASE)
        assertTrue(regex.containsMatchIn("mihon-v0.21.3-foss.apk"))
        assertTrue(regex.containsMatchIn("mihon-v0.22.0-foss.apk"))
        assertFalse(regex.containsMatchIn("mihon-arm64-v8a-v0.22.0.apk"))
    }
}
