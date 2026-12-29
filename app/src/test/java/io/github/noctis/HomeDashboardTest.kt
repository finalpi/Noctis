package io.github.noctis

import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.HomeWidgetId
import io.github.noctis.model.NoctisConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeDashboardTest {

    @Test
    fun configCodecRoundTripsCustomHomeWidgetOrderAndWidePreferences() {
        val customOrder = listOf(
            HomeWidgetId.SYSTEM_TELEMETRY,
            HomeWidgetId.STAT_TRAFFIC,
            HomeWidgetId.QUICK_BOOST,
            HomeWidgetId.STAT_VIRTUAL_GALLERY
        )
        val wide = setOf(HomeWidgetId.STAT_VIRTUAL_GALLERY)
        val encoded = ConfigCodec.encodeConfig(NoctisConfig(homeWidgets = customOrder, homeWideWidgets = wide))
        val decoded = ConfigCodec.decodeConfig(encoded)
        assertEquals(customOrder, decoded.homeWidgets)
        assertEquals(wide, decoded.homeWideWidgets)

        // Legacy JSON without homeWidgets falls back cleanly to defaults
        val legacy = ConfigCodec.decodeConfig("""{"schemaVersion":3}""")
        assertEquals(HomeWidgetId.DEFAULT_ORDER, legacy.homeWidgets)
        assertTrue(legacy.homeWideWidgets.isEmpty())

        // Unknown / duplicate IDs are filtered and deduplicated
        val noisy = ConfigCodec.decodeConfig(
            """{"schemaVersion":3,"homeWidgets":["QUICK_BOOST","UNKNOWN_CARD","QUICK_BOOST","STAT_TRAFFIC"]}"""
        )
        assertEquals(listOf(HomeWidgetId.QUICK_BOOST, HomeWidgetId.STAT_TRAFFIC), noisy.homeWidgets)
    }

    @Test
    fun computeRenderedWidgetsEliminatesAllOrphanHalfCards() {
        // 3 half-width cards after telemetry: first 2 pair cleanly, 3rd auto-expands to full width!
        val list3 = listOf(
            HomeWidgetId.SYSTEM_TELEMETRY,
            HomeWidgetId.QUICK_BOOST,
            HomeWidgetId.QUICK_FREEZE,
            HomeWidgetId.STAT_VIRTUAL_GALLERY
        )
        val packed3 = HomeWidgetId.computeRenderedWidgets(list3)
        assertTrue(packed3[0].isFullWidth)
        assertFalse(packed3[1].isFullWidth)
        assertFalse(packed3[2].isFullWidth)
        assertTrue(packed3[3].isFullWidth) // auto-promoted! No half-empty row!

        // Half-width card sandwiched before a user-pinned wide card also auto-expands to full width
        val sandwiched = listOf(
            HomeWidgetId.QUICK_BOOST,
            HomeWidgetId.STAT_TRAFFIC,
            HomeWidgetId.QUICK_FREEZE,
            HomeWidgetId.STAT_PROCESS
        )
        val packedSand = HomeWidgetId.computeRenderedWidgets(sandwiched, wideIds = setOf(HomeWidgetId.STAT_TRAFFIC))
        assertTrue(packedSand[0].isFullWidth) // orphan before wide card auto-expands!
        assertTrue(packedSand[1].isFullWidth) // pinned wide
        assertFalse(packedSand[2].isFullWidth)
        assertFalse(packedSand[3].isFullWidth)
    }

    @Test
    fun sanitizeNeverReturnsEmptyWidgetList() {
        assertEquals(HomeWidgetId.DEFAULT_ORDER, HomeWidgetId.sanitize(emptyList()))
    }
}
