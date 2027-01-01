package io.github.noctis

import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.HistoricalAppTraffic
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.TrafficFontStyle
import io.github.noctis.model.TrafficHistoryPolicy
import io.github.noctis.model.TrafficHistoryRange
import io.github.noctis.model.TrafficHistorySort
import io.github.noctis.model.TrafficLayoutPolicy
import io.github.noctis.model.TrafficNetworkFilter
import io.github.noctis.model.TrafficOverlayConfig
import io.github.noctis.model.TrafficOverlayLayout
import io.github.noctis.model.TrafficOverlayStyle
import io.github.noctis.model.TrafficStatsFormatter
import io.github.noctis.model.TrafficStatusBarSlot
import io.github.noctis.model.TrafficTrendBucket
import io.github.noctis.model.TrafficUidLedger
import java.util.TimeZone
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

    @Test
    fun systemUiHeartbeatGracePreventsDuplicateOverlayAfterSleepWake() {
        // Fresh heartbeat within 15s is active
        assertTrue(
            TrafficLayoutPolicy.isSystemUiHeartbeatValid(
                attached = true,
                lastHeartbeatMs = 10_000L,
                nowMs = 20_000L,
                screenOnAtMs = 0L
            )
        )
        // After 60s screen-off sleep, right at screen-on (within 5s wake grace), stay delegated to SystemUI
        assertTrue(
            TrafficLayoutPolicy.isSystemUiHeartbeatValid(
                attached = true,
                lastHeartbeatMs = 10_000L,
                nowMs = 70_200L,
                screenOnAtMs = 70_000L
            )
        )
        // Once wake grace expires (>5s) without a fresh heartbeat, fallback overlay may safely take over
        assertFalse(
            TrafficLayoutPolicy.isSystemUiHeartbeatValid(
                attached = true,
                lastHeartbeatMs = 10_000L,
                nowMs = 75_500L,
                screenOnAtMs = 70_000L
            )
        )
        // If SystemUI was never attached, never block fallback overlay even right after wake
        assertFalse(
            TrafficLayoutPolicy.isSystemUiHeartbeatValid(
                attached = false,
                lastHeartbeatMs = 10_000L,
                nowMs = 70_100L,
                screenOnAtMs = 70_000L
            )
        )
        assertFalse(
            TrafficLayoutPolicy.isSystemUiHeartbeatValid(
                attached = true,
                lastHeartbeatMs = 0L,
                nowMs = 70_100L,
                screenOnAtMs = 70_000L
            )
        )
    }

    @Test
    fun trafficHistoryPolicyBuildsExactTimeSlotsAndSortsBackgroundHogs() {
        val tz = TimeZone.getTimeZone("Asia/Shanghai")
        // 2026-12-31 15:30:00 CST
        val nowMs = 1798702200000L

        val todaySlots = TrafficHistoryPolicy.buildTimeSlots(TrafficHistoryRange.TODAY, nowMs, tz)
        assertEquals(12, todaySlots.size)
        assertEquals("00", todaySlots.first().label)
        assertEquals("22", todaySlots.last().label)
        assertEquals(2L * 3600_000L, todaySlots[0].endMs - todaySlots[0].startMs)

        val slots7 = TrafficHistoryPolicy.buildTimeSlots(TrafficHistoryRange.DAYS_7, nowMs, tz)
        assertEquals(7, slots7.size)
        assertEquals("今天", slots7.last().label)
        assertEquals(24L * 3600_000L, slots7[0].endMs - slots7[0].startMs)

        val slots30 = TrafficHistoryPolicy.buildTimeSlots(TrafficHistoryRange.DAYS_30, nowMs, tz)
        assertEquals(30, slots30.size)
        assertEquals("今天", slots30.last().label)

        // Bucket network filter projections
        val bucket = TrafficTrendBucket(
            label = "今天",
            startMs = 0L,
            endMs = 1000L,
            wifiRxBytes = 100L,
            wifiTxBytes = 50L,
            mobileRxBytes = 40L,
            mobileTxBytes = 10L
        )
        assertEquals(200L, bucket.totalFor(TrafficNetworkFilter.ALL))
        assertEquals(150L, bucket.totalFor(TrafficNetworkFilter.WIFI))
        assertEquals(50L, bucket.totalFor(TrafficNetworkFilter.MOBILE))

        // Background-hog sort brings highest bgBytes app to the top cleanly
        val videoApp = HistoricalAppTraffic(
            uid = 10100, userId = 0, packageName = "com.video", label = "Video", isSystem = false,
            wifiRxBytes = 500_000_000L, fgBytes = 490_000_000L, bgBytes = 10_000_000L
        )
        val rogueBgApp = HistoricalAppTraffic(
            uid = 10101, userId = 0, packageName = "com.rogue", label = "Rogue", isSystem = false,
            wifiRxBytes = 120_000_000L, fgBytes = 5_000_000L, bgBytes = 115_000_000L
        )
        assertEquals("com.video", TrafficHistoryPolicy.sortApps(listOf(rogueBgApp, videoApp), TrafficHistorySort.TOTAL).first().packageName)
        assertEquals("com.rogue", TrafficHistoryPolicy.sortApps(listOf(videoApp, rogueBgApp), TrafficHistorySort.BACKGROUND).first().packageName)
        assertTrue(rogueBgApp.bgRatio > 0.90f)
    }

    @Test
    fun trafficUidLedgerTracksDeltasAcrossNetworksRebootsAndJsonPersistence() {
        val tz = TimeZone.getTimeZone("Asia/Shanghai")
        val day1Ms = 1798617600000L // 2026-12-30 16:00:00 CST
        val day2Ms = 1798704000000L // 2026-12-31 16:00:00 CST
        val boot1 = 1798600000L
        val boot2 = 1798700000L

        val ledger = TrafficUidLedger(maxRetentionDays = 30)
        // Checkpoint 1 on Day 1 over Wi-Fi (initial boot baseline)
        assertTrue(
            ledger.recordCheckpoint(
                nowMs = day1Ms,
                currentBootEpochSec = boot1,
                isWifi = true,
                uidTotals = mapOf(10436 to (10_000_000L to 1_000_000L), 0 to (99_000_000L to 5_000_000L)),
                timeZone = tz
            )
        )
        // Checkpoint 2 on Day 1 after switching to Mobile (+5MB rx, +500KB tx)
        assertTrue(
            ledger.recordCheckpoint(
                nowMs = day1Ms + 600_000L,
                currentBootEpochSec = boot1,
                isWifi = false,
                uidTotals = mapOf(10436 to (15_000_000L to 1_500_000L)),
                timeZone = tz
            )
        )
        // Checkpoint 3 on Day 2 after phone REBOOT (counters reset to 0, then +3MB on Mobile)
        assertTrue(
            ledger.recordCheckpoint(
                nowMs = day2Ms,
                currentBootEpochSec = boot2,
                isWifi = false,
                uidTotals = mapOf(10436 to (3_000_000L to 200_000L)),
                timeZone = tz
            )
        )

        // Round-trip through JSON
        val restored = TrafficUidLedger(maxRetentionDays = 30)
        restored.loadFromJson(ledger.encodeJson())

        // UID 0 (mihomo/root) must NOT pollute app UID ledger
        val fullRange = restored.queryRange(
            TrafficHistoryPolicy.startOfLocalDay(day1Ms, tz),
            day2Ms + 1000L,
            tz
        )
        assertFalse(0 in fullRange)
        val tg = fullRange[10436]!!
        assertEquals(10_000_000L, tg.wifiRx)
        assertEquals(1_000_000L, tg.wifiTx)
        assertEquals(8_000_000L, tg.mobileRx) // 5MB Day1 + 3MB Day2 after reboot
        assertEquals(700_000L, tg.mobileTx)

        // Querying Day 2 alone returns only post-reboot Day 2 traffic
        val day2Only = restored.queryRange(
            TrafficHistoryPolicy.startOfLocalDay(day2Ms, tz),
            day2Ms + 1000L,
            tz
        )
        assertEquals(3_000_000L, day2Only[10436]!!.mobileRx)
        assertEquals(0L, day2Only[10436]!!.wifiRx)
    }
}
