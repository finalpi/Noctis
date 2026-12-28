package io.github.noctis

import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.NoctisRpcProtocol
import io.github.noctis.model.BehaviorInsightsEngine
import io.github.noctis.model.DailyAppTelemetry
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.TelemetryStore
import io.github.noctis.model.UserPkg
import io.github.noctis.root.ManagedAppInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class BehaviorInsightsTest {

    @Test
    fun storeCodecRoundTripsDailyStatsHoursAndCoLaunches() {
        val hours = IntArray(24).apply {
            this[9] = 4
            this[22] = 7
        }
        val orig = TelemetryStore(
            days = mapOf(
                "2026-12-28" to mapOf(
                    "com.tencent.mm" to DailyAppTelemetry(
                        launches = 12,
                        foregroundSeconds = 1800L,
                        hourBuckets = hours,
                        freezes = 3,
                        unfreezes = 4,
                        quickUnfreezes = 2,
                        bgBlocked = 9,
                        forceStops = 1,
                        childCleans = 2,
                        peakPssMb = 410,
                        lastSeenMs = 1700000000000L
                    )
                )
            ),
            coLaunches = mapOf("app.morphe.youtube->app.morphe.android.gms" to 5),
            trimSessions = 3,
            totalTrimFreedMb = 620L,
            updatedAtMs = 1700000001000L
        )

        val encoded = BehaviorInsightsEngine.encodeStore(orig)
        val decoded = BehaviorInsightsEngine.decodeStore(encoded)

        assertEquals(orig.trimSessions, decoded.trimSessions)
        assertEquals(orig.totalTrimFreedMb, decoded.totalTrimFreedMb)
        assertEquals(orig.coLaunches, decoded.coLaunches)
        val stat = decoded.days["2026-12-28"]?.get("com.tencent.mm")!!
        assertEquals(12, stat.launches)
        assertEquals(1800L, stat.foregroundSeconds)
        assertEquals(4, stat.hourBuckets[9])
        assertEquals(7, stat.hourBuckets[22])
        assertEquals(2, stat.quickUnfreezes)
        assertEquals(410, stat.peakPssMb)
    }

    @Test
    fun mergeAndPruneEnforcesRollingWindowAndDropsProtectedCore() {
        val tz = TimeZone.getTimeZone("UTC")
        val nowMs = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 28, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val existing = TelemetryStore(
            days = mapOf(
                "2026-11-15" to mapOf("com.old.app" to DailyAppTelemetry(launches = 5)), // 43 days old -> pruned in 30d window
                "2026-12-20" to mapOf("com.recent.app" to DailyAppTelemetry(launches = 3)),
                "2026-12-28" to mapOf("com.recent.app" to DailyAppTelemetry(launches = 2))
            )
        )
        val delta = TelemetryStore(
            days = mapOf(
                "2026-12-28" to mapOf(
                    "com.recent.app" to DailyAppTelemetry(launches = 4, bgBlocked = 6),
                    "com.android.systemui" to DailyAppTelemetry(launches = 99) // must be dropped
                )
            ),
            coLaunches = mapOf("com.a->com.b" to 3),
            trimSessions = 1,
            totalTrimFreedMb = 180L
        )

        val merged30 = BehaviorInsightsEngine.mergeAndPrune(existing, delta, retentionDays = 30, nowMs = nowMs, tz = tz)
        assertFalse("2026-11-15" in merged30.days)
        assertTrue("2026-12-20" in merged30.days)
        assertEquals(6, merged30.days["2026-12-28"]?.get("com.recent.app")?.launches)
        assertEquals(6, merged30.days["2026-12-28"]?.get("com.recent.app")?.bgBlocked)
        assertFalse(merged30.days["2026-12-28"]!!.containsKey("com.android.systemui"))

        // Tightening retention to 7 days prunes 2026-12-20 (8 days old)
        val pruned7 = BehaviorInsightsEngine.mergeAndPrune(merged30, TelemetryStore(), retentionDays = 7, nowMs = nowMs, tz = tz)
        assertFalse("2026-12-20" in pruned7.days)
        assertTrue("2026-12-28" in pruned7.days)
    }

    @Test
    fun buildReportProducesFrictionFreezeAndDependencyHints() {
        val nowMs = 1_800_000_000_000L
        val fifteenDaysAgo = nowMs - 15L * 86_400_000L
        val store = TelemetryStore(
            days = mapOf(
                "2026-12-28" to mapOf(
                    "com.chat.app" to DailyAppTelemetry(
                        launches = 20, freezes = 5, unfreezes = 5, quickUnfreezes = 4, lastSeenMs = nowMs
                    ),
                    "com.heavy.shop" to DailyAppTelemetry(
                        launches = 0, bgBlocked = 22, peakPssMb = 320, lastSeenMs = fifteenDaysAgo
                    )
                )
            ),
            coLaunches = mapOf("app.morphe.youtube->app.morphe.android.gms" to 4)
        )
        val cfg = NoctisConfig(
            smartFreezePkgs = setOf(UserPkg(0, "com.chat.app")),
            telemetryRetentionDays = 30
        )
        val apps = listOf(
            ManagedAppInfo(UserPkg(0, "com.chat.app"), "聊天", false, false, true, false),
            ManagedAppInfo(UserPkg(0, "com.heavy.shop"), "重度购物", false, false, false, true)
        )

        val report = BehaviorInsightsEngine.buildReport(store, cfg, apps, nowMs = nowMs)
        val kinds = report.hints.map { it.kind }.toSet()
        assertTrue("UNFREEZE_FRICTION" in kinds)
        assertTrue("FREEZE_CANDIDATE" in kinds)
        assertTrue("DEPENDENCY_HINT" in kinds)

        val json = BehaviorInsightsEngine.encodeReportJson(report, recordingEnabled = true, storageBytes = 4096L)
        assertTrue(json.getBoolean("ok"))
        assertEquals(30, json.getInt("retentionDays"))
        assertTrue(json.getJSONArray("aiHints").length() >= 3)
    }

    @Test
    fun configCodecRoundTripsTelemetryFields() {
        val orig = NoctisConfig(telemetryEnabled = false, telemetryRetentionDays = 60)
        val decoded = ConfigCodec.decodeConfig(ConfigCodec.encodeConfig(orig))
        assertFalse(decoded.telemetryEnabled)
        assertEquals(60, decoded.telemetryRetentionDays)
        assertEquals("drain_telemetry", NoctisRpcProtocol.CMD_DRAIN_TELEMETRY)
    }
}
