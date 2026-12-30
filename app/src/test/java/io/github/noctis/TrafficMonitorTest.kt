package io.github.noctis

import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.TrafficFontStyle
import io.github.noctis.model.TrafficLayoutPolicy
import io.github.noctis.model.TrafficOverlayConfig
import io.github.noctis.model.TrafficOverlayLayout
import io.github.noctis.model.TrafficOverlayStyle
import io.github.noctis.model.TrafficStatsFormatter
import io.github.noctis.model.TrafficStatusBarSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrafficMonitorTest {

    @Test
    fun procNetDevParserDeduplicatesAggregateAndTunnelInterfaces() {
        val sample = """
            Inter-|   Receive                                                |  Transmit
             face |bytes    packets errs drop fifo frame compressed multicast|bytes    packets errs drop fifo colls carrier compressed
                lo: 1716884798  701277    0    0    0     0          0         0 1716884798  701277    0    0    0     0       0          0
            dummy0:       0       0    0    0    0     0          0         0     4480      64    0    0    0     0       0          0
            rmnet_ipa0: 182148226  321143    0    0    0     0          0         0 136814986  415117    0    0    0     0       0          0
            rmnet_data0:   26000     308    0    0    0     0          0         0     6000      80    0    0    0     0       0          0
            r_rmnet_data0:  6072      69    0    0    0     0          0         0    14631     102    0    0    0     0       0          0
             wlan0:  500000    1000    0    0    0     0          0         0   200000     500    0    0    0     0       0          0
              utun:  500000    1000    0    0    0     0          0         0   200000     500    0    0    0     0       0          0
              tun0:  100000     200    0    0    0     0          0         0    50000     100    0    0    0     0       0          0
        """.trimIndent()

        assertFalse(TrafficStatsFormatter.isCountablePhysicalInterface("lo"))
        assertFalse(TrafficStatsFormatter.isCountablePhysicalInterface("rmnet_ipa0"))
        assertFalse(TrafficStatsFormatter.isCountablePhysicalInterface("r_rmnet_data0"))
        assertFalse(TrafficStatsFormatter.isCountablePhysicalInterface("utun"))
        assertFalse(TrafficStatsFormatter.isCountablePhysicalInterface("tun0"))
        assertTrue(TrafficStatsFormatter.isCountablePhysicalInterface("wlan0"))
        assertTrue(TrafficStatsFormatter.isCountablePhysicalInterface("rmnet_data0"))

        val (rx, tx) = TrafficStatsFormatter.parseProcNetDev(sample)
        assertEquals(526_000L, rx)
        assertEquals(206_000L, tx)
    }

    @Test
    fun safeRateCalculationGuardsResetsAndSleepGaps() {
        assertEquals(2048L, TrafficStatsFormatter.computeSafeRate(1000L, 3048L, 1000L))
        assertEquals(4096L, TrafficStatsFormatter.computeSafeRate(1000L, 3048L, 500L))
        // Counter wrap / reset -> 0
        assertEquals(0L, TrafficStatsFormatter.computeSafeRate(5000L, 1000L, 1000L))
        // Sleep wake-up gap (>15s) -> 0 (no fake spike)
        assertEquals(0L, TrafficStatsFormatter.computeSafeRate(1000L, 900_000L, 30_000L))
        // Too-short interval (<200ms) -> 0
        assertEquals(0L, TrafficStatsFormatter.computeSafeRate(1000L, 2000L, 50L))
    }

    @Test
    fun speedAndBytesFormattingProducesCrispUnits() {
        assertEquals("0 B/s", TrafficStatsFormatter.formatSpeed(0L))
        assertEquals("512B", TrafficStatsFormatter.formatSpeed(512L, compact = true))
        assertEquals("12.5 KB/s", TrafficStatsFormatter.formatSpeed(12_800L))
        assertEquals("12.5K", TrafficStatsFormatter.formatSpeed(12_800L, compact = true))
        assertEquals("250K", TrafficStatsFormatter.formatSpeed(250 * 1024L, compact = true))
        assertEquals("2.5 MB/s", TrafficStatsFormatter.formatSpeed((2.5 * 1024 * 1024).toLong()))
        assertEquals("2.5M", TrafficStatsFormatter.formatSpeed((2.5 * 1024 * 1024).toLong(), compact = true))

        assertEquals("500 B", TrafficStatsFormatter.formatBytes(500L))
        assertEquals("1.5 MB", TrafficStatsFormatter.formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("2.00 GB", TrafficStatsFormatter.formatBytes(2L * 1024L * 1024L * 1024L))
    }

    @Test
    fun configCodecRoundTripsTrafficOverlayConfigAndDefaultsLegacyJson() {
        val custom = NoctisConfig(
            trafficOverlay = TrafficOverlayConfig(
                enabled = true,
                style = TrafficOverlayStyle.STATUS_BAR,
                layout = TrafficOverlayLayout.SINGLE_BOTH,
                statusBarSlot = TrafficStatusBarSlot.RIGHT_OF_CLOCK,
                touchThrough = true,
                showTopApp = false,
                hideWhenIdle = true,
                hideThresholdKBps = 25,
                hideInLandscape = false,
                snapToEdge = false,
                autoStatusBarColor = false,
                fontStyle = TrafficFontStyle.MONOSPACE,
                fontSizeSp = 11,
                opacityPercent = 75,
                refreshIntervalMs = 1000,
                posXDp = 120,
                posYDp = 12
            )
        )
        val encoded = ConfigCodec.encodeConfig(custom)
        val decoded = ConfigCodec.decodeConfig(encoded)
        assertEquals(custom.trafficOverlay, decoded.trafficOverlay)
        assertEquals(25L * 1024L, decoded.trafficOverlay.effectiveHideThresholdBytes)

        // Legacy JSON with hideWhenIdle=true and no hideThresholdKBps migrates to 1 KB/s
        val legacyIdleDecoded = ConfigCodec.decodeConfig(
            """{"schemaVersion":3,"trafficOverlay":{"enabled":true,"hideWhenIdle":true}}"""
        )
        assertEquals(1, legacyIdleDecoded.trafficOverlay.hideThresholdKBps)
        assertEquals(1024L, legacyIdleDecoded.trafficOverlay.effectiveHideThresholdBytes)
        assertTrue(legacyIdleDecoded.trafficOverlay.autoStatusBarColor)
        assertEquals(TrafficFontStyle.CONDENSED_BOLD, legacyIdleDecoded.trafficOverlay.fontStyle)

        // Legacy JSON without trafficOverlay field falls back cleanly to defaults
        val legacyDecoded = ConfigCodec.decodeConfig("""{"schemaVersion":3}""")
        assertEquals(TrafficOverlayConfig(), legacyDecoded.trafficOverlay)
        assertEquals(0L, legacyDecoded.trafficOverlay.effectiveHideThresholdBytes)
    }

    @Test
    fun smartCutoutAlignmentAvoidsCenterPunchHoleAndCentersVertically() {
        // Real device geometry: 420dp width, 54dp status bar, center punch-hole at [192..228]dp
        val (rightX, rightY) = TrafficStatsFormatter.computeSmartCutoutPosition(
            screenWidthDp = 420,
            statusBarHeightDp = 54,
            cutoutLeftDp = 192,
            cutoutRightDp = 228,
            alignRightSide = true
        )
        assertEquals(234, rightX) // sits cleanly right of punch-hole, left of Wi-Fi icon
        assertEquals(16, rightY)  // vertically centered in 54dp status bar

        val (leftX, leftY) = TrafficStatsFormatter.computeSmartCutoutPosition(
            screenWidthDp = 420,
            statusBarHeightDp = 54,
            cutoutLeftDp = 192,
            cutoutRightDp = 228,
            alignRightSide = false
        )
        assertEquals(150, leftX)  // sits cleanly left of punch-hole
        assertEquals(16, leftY)
    }

    @Test
    fun trafficLayoutPolicyPreventsDualLineClippingAndHidesWhenStatusBarHidden() {
        // Real 480dpi (3px/dp) status bar system_icons height = 66px (22dp)
        val dualNormal = TrafficLayoutPolicy.computeEffectiveFontSizeDp(
            configuredSizeSp = 10,
            layout = TrafficOverlayLayout.DUAL_LINE,
            parentHeightPx = 66,
            density = 3.0f
        )
        // Two lines at effectiveDp with 0.82 lineSpacingMultiplier (~2.13 * dp) must fit strictly inside 22dp!
        assertTrue("Expected dual-line dp <= 8.5, got $dualNormal", dualNormal in 6.5f..8.5f)
        assertTrue("Expected 2-line height < 20dp", dualNormal * 2.13f < 20f)

        // Even if user cranks fontSizeSp to 16 inside a tight 54px (18dp) landscape status bar, it auto-clamps cleanly
        val dualTight = TrafficLayoutPolicy.computeEffectiveFontSizeDp(
            configuredSizeSp = 16,
            layout = TrafficOverlayLayout.DUAL_LINE,
            parentHeightPx = 54,
            density = 3.0f
        )
        assertTrue("Expected clamped height < 17dp, got ${dualTight * 2.13f}", dualTight * 2.13f < 17f)

        // Single-line keeps comfortable readability without overflow
        val singleNormal = TrafficLayoutPolicy.computeEffectiveFontSizeDp(
            configuredSizeSp = 11,
            layout = TrafficOverlayLayout.SINGLE_DOWN,
            parentHeightPx = 66,
            density = 3.0f
        )
        assertEquals(11f, singleNormal, 0.01f)

        // Visibility policy MUST hide whenever system status bar is hidden (fullscreen/immersive)
        assertFalse(
            TrafficLayoutPolicy.shouldHideTrafficView(
                enabled = true,
                screenInteractive = true,
                statusBarHidden = false,
                hideInLandscape = true,
                isLandscape = false,
                hideIdle = false
            )
        )
        assertTrue(
            TrafficLayoutPolicy.shouldHideTrafficView(
                enabled = true,
                screenInteractive = true,
                statusBarHidden = true,
                hideInLandscape = false,
                isLandscape = false,
                hideIdle = false
            )
        )
        assertTrue(
            TrafficLayoutPolicy.shouldHideTrafficView(
                enabled = true,
                screenInteractive = true,
                statusBarHidden = false,
                hideInLandscape = true,
                isLandscape = true,
                hideIdle = false
            )
        )
    }
}
