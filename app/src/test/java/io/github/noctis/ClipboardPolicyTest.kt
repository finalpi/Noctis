package io.github.noctis

import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.LanConfigPatcher
import io.github.noctis.model.ClipboardAuditRecord
import io.github.noctis.model.ClipboardPrivacyMode
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.RuntimeStatus
import io.github.noctis.model.UserPkg
import io.github.noctis.service.ClipboardScreenshotStagingProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardPolicyTest {

    private val unic = UserPkg(0, "com.example.unic")
    private val otpTool = UserPkg(0, "com.example.smscode")
    private val taobao = UserPkg(0, "com.taobao.taobao")
    private val normalApp = UserPkg(0, "com.example.reader")
    private val ime = UserPkg(0, "com.google.android.inputmethod.latin")

    @Test
    fun disabledGuardAlwaysReturnsDefault() {
        val cfg = NoctisConfig(
            clipboardGuardEnabled = false,
            clipboardPrivacyMode = ClipboardPrivacyMode.STRICT_WHITELIST,
            clipboardWhitelistPkgs = setOf(unic),
            clipboardBlockReadPkgs = setOf(taobao)
        )
        assertEquals(PolicyEngine.ClipboardDecision.DEFAULT, PolicyEngine.evaluateClipboardAccess(cfg, unic, isWrite = false))
        assertEquals(PolicyEngine.ClipboardDecision.DEFAULT, PolicyEngine.evaluateClipboardAccess(cfg, taobao, isWrite = false))
        assertFalse(PolicyEngine.shouldHideClipboardAccessToast(cfg, unic))
    }

    @Test
    fun blockBlacklistModeAllowsWhitelistReadWriteAndBlocksBlacklistReadOnly() {
        val cfg = NoctisConfig(
            clipboardGuardEnabled = true,
            clipboardPrivacyMode = ClipboardPrivacyMode.BLOCK_BLACKLIST,
            clipboardWhitelistPkgs = setOf(unic, otpTool),
            clipboardBlockReadPkgs = setOf(taobao),
            clipboardHideToastForWhitelist = true
        )
        // Whitelist gets bypass on both read and write (e.g. Unic sync & lockscreen OTP auto-copy)
        assertEquals(PolicyEngine.ClipboardDecision.ALLOW_WHITELIST, PolicyEngine.evaluateClipboardAccess(cfg, unic, isWrite = false))
        assertEquals(PolicyEngine.ClipboardDecision.ALLOW_WHITELIST, PolicyEngine.evaluateClipboardAccess(cfg, otpTool, isWrite = true))
        assertTrue(PolicyEngine.shouldHideClipboardAccessToast(cfg, unic))

        // Blacklist read is blocked, write remains system default
        assertEquals(PolicyEngine.ClipboardDecision.BLOCK_READ, PolicyEngine.evaluateClipboardAccess(cfg, taobao, isWrite = false))
        assertEquals(PolicyEngine.ClipboardDecision.DEFAULT, PolicyEngine.evaluateClipboardAccess(cfg, taobao, isWrite = true))

        // Unlisted app follows system default
        assertEquals(PolicyEngine.ClipboardDecision.DEFAULT, PolicyEngine.evaluateClipboardAccess(cfg, normalApp, isWrite = false))
        assertFalse(PolicyEngine.shouldHideClipboardAccessToast(cfg, normalApp))
    }

    @Test
    fun strictWhitelistModeProtectsDefaultImeAndCorePackages() {
        val cfg = NoctisConfig(
            clipboardGuardEnabled = true,
            clipboardPrivacyMode = ClipboardPrivacyMode.STRICT_WHITELIST,
            clipboardWhitelistPkgs = setOf(unic)
        )
        assertEquals(PolicyEngine.ClipboardDecision.ALLOW_WHITELIST, PolicyEngine.evaluateClipboardAccess(cfg, unic, isWrite = false))
        assertEquals(PolicyEngine.ClipboardDecision.DEFAULT, PolicyEngine.evaluateClipboardAccess(cfg, ime, isWrite = false, isDefaultIme = true))
        assertEquals(PolicyEngine.ClipboardDecision.BLOCK_READ, PolicyEngine.evaluateClipboardAccess(cfg, normalApp, isWrite = false, isDefaultIme = false))
        assertEquals(PolicyEngine.ClipboardDecision.DEFAULT, PolicyEngine.evaluateClipboardAccess(cfg, UserPkg(0, "com.android.systemui"), isWrite = false))
    }

    @Test
    fun configCodecAndStatusRoundTripPreservesClipboardFields() {
        val original = NoctisConfig(
            clipboardGuardEnabled = true,
            clipboardPrivacyMode = ClipboardPrivacyMode.STRICT_WHITELIST,
            clipboardAllowLockscreenForWhitelist = true,
            clipboardHideToastForWhitelist = false,
            clipboardAutoCopyScreenshots = true,
            clipboardAutoClearAfterCopySeconds = 60,
            clipboardClearOnScreenOffEnabled = true,
            clipboardClearOnScreenOffDelaySeconds = 15,
            clipboardAuditEnabled = true,
            clipboardWhitelistPkgs = setOf(unic, otpTool),
            clipboardBlockReadPkgs = setOf(taobao)
        )
        val decoded = ConfigCodec.decodeConfig(ConfigCodec.encodeConfig(original))
        assertEquals(original.clipboardGuardEnabled, decoded.clipboardGuardEnabled)
        assertEquals(original.clipboardPrivacyMode, decoded.clipboardPrivacyMode)
        assertEquals(original.clipboardAllowLockscreenForWhitelist, decoded.clipboardAllowLockscreenForWhitelist)
        assertEquals(original.clipboardHideToastForWhitelist, decoded.clipboardHideToastForWhitelist)
        assertEquals(original.clipboardAutoCopyScreenshots, decoded.clipboardAutoCopyScreenshots)
        assertEquals(original.clipboardAutoClearAfterCopySeconds, decoded.clipboardAutoClearAfterCopySeconds)
        assertEquals(original.clipboardClearOnScreenOffEnabled, decoded.clipboardClearOnScreenOffEnabled)
        assertEquals(original.clipboardClearOnScreenOffDelaySeconds, decoded.clipboardClearOnScreenOffDelaySeconds)
        assertEquals(original.clipboardAuditEnabled, decoded.clipboardAuditEnabled)
        assertEquals(original.clipboardWhitelistPkgs, decoded.clipboardWhitelistPkgs)
        assertEquals(original.clipboardBlockReadPkgs, decoded.clipboardBlockReadPkgs)

        val status = RuntimeStatus(
            active = true,
            clipboardBlockedCount = 7,
            clipboardWhitelistPassCount = 12,
            clipboardRecords = listOf(
                ClipboardAuditRecord(1700000000000L, unic.packageName, 0, "read", "whitelist_lock"),
                ClipboardAuditRecord(1700000005000L, taobao.packageName, 0, "read", "blocked_blacklist")
            )
        )
        val decodedStatus = ConfigCodec.decodeStatus(ConfigCodec.encodeStatus(status))
        assertEquals(7, decodedStatus.clipboardBlockedCount)
        assertEquals(12, decodedStatus.clipboardWhitelistPassCount)
        assertEquals(2, decodedStatus.clipboardRecords.size)
        assertEquals("whitelist_lock", decodedStatus.clipboardRecords[0].outcome)
        assertEquals("blocked_blacklist", decodedStatus.clipboardRecords[1].outcome)
    }

    @Test
    fun lanConfigPatcherSupportsIncrementalClipboardLists() {
        val base = NoctisConfig(
            clipboardGuardEnabled = true,
            clipboardWhitelistPkgs = setOf(unic)
        )
        val patch = """
            {
              "clipboardPrivacyMode": "BLOCK_BLACKLIST",
              "add": {
                "clipboardWhitelistPkgs": ["com.example.smscode"],
                "clipboardBlockReadPkgs": ["com.taobao.taobao"]
              }
            }
        """.trimIndent()
        val applied = LanConfigPatcher.applySmartPatch(base, patch).getOrThrow().config
        assertTrue(unic in applied.clipboardWhitelistPkgs)
        assertTrue(otpTool in applied.clipboardWhitelistPkgs)
        assertTrue(taobao in applied.clipboardBlockReadPkgs)
    }

    @Test
    fun freshScreenshotDetectionFiltersPendingStaleAndNonScreenshots() {
        val now = 1798623370L
        assertTrue(
            PolicyEngine.isFreshScreenshotMedia(
                relativePath = "Pictures/Screenshots/",
                displayName = "Screenshot_20261230-173606.png",
                isPending = 0,
                sizeBytes = 304107L,
                dateAddedSec = now - 3,
                dateModifiedSec = now - 2,
                nowSec = now
            )
        )
        // Still pending write -> reject
        assertFalse(
            PolicyEngine.isFreshScreenshotMedia(
                relativePath = "Pictures/Screenshots/",
                displayName = "Screenshot_20261230-173606.png",
                isPending = 1,
                sizeBytes = 304107L,
                dateAddedSec = now - 1,
                dateModifiedSec = now - 1,
                nowSec = now
            )
        )
        // Normal camera photo -> reject
        assertFalse(
            PolicyEngine.isFreshScreenshotMedia(
                relativePath = "DCIM/Camera/",
                displayName = "IMG_20261230_173606.jpg",
                isPending = 0,
                sizeBytes = 1234567L,
                dateAddedSec = now - 1,
                dateModifiedSec = now - 1,
                nowSec = now
            )
        )
        // Stale old screenshot -> reject
        assertFalse(
            PolicyEngine.isFreshScreenshotMedia(
                relativePath = "Pictures/Screenshots/",
                displayName = "Screenshot_old.png",
                isPending = 0,
                sizeBytes = 200000L,
                dateAddedSec = now - 60,
                dateModifiedSec = now - 60,
                nowSec = now
            )
        )
    }

    @Test
    fun stagedScreenshotMimeAndFileNameFollowSourceFormat() {
        assertEquals(
            "image/png",
            ClipboardScreenshotStagingProvider.normalizeMimeType("image/png", "Screenshot_1.png")
        )
        assertEquals(
            "image/jpeg",
            ClipboardScreenshotStagingProvider.normalizeMimeType("image/jpg", "Screenshot_1.jpg")
        )
        assertEquals(
            "image/webp",
            ClipboardScreenshotStagingProvider.normalizeMimeType(null, "Screenshot_1.webp")
        )
        assertEquals(
            "screenshot_25305.png",
            ClipboardScreenshotStagingProvider.resolveStagedFileName(25305L, "Screenshot_20261230.png", "image/png")
        )
        assertEquals(
            "screenshot_25306.jpg",
            ClipboardScreenshotStagingProvider.resolveStagedFileName(25306L, "Screenshot_20261230.jpg", "image/jpeg")
        )
    }
}
