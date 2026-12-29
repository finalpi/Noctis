package io.github.noctis

import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.HomeWidgetId
import io.github.noctis.model.NoctisConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeDashboardTest {

    @Test
    fun configCodecRoundTripsCustomHomeWidgetOrderAndFallsBackOnLegacyJson() {
        val customOrder = listOf(
            HomeWidgetId.SYSTEM_TELEMETRY,
            HomeWidgetId.STAT_TRAFFIC,
            HomeWidgetId.QUICK_BOOST,
            HomeWidgetId.STAT_VIRTUAL_GALLERY
        )
        val encoded = ConfigCodec.encodeConfig(NoctisConfig(homeWidgets = customOrder))
        val decoded = ConfigCodec.decodeConfig(encoded)
        assertEquals(customOrder, decoded.homeWidgets)

        // Legacy JSON without homeWidgets falls back cleanly to defaults
        val legacy = ConfigCodec.decodeConfig("""{"schemaVersion":3}""")
        assertEquals(HomeWidgetId.DEFAULT_ORDER, legacy.homeWidgets)

        // Unknown / duplicate IDs are filtered and deduplicated
        val noisy = ConfigCodec.decodeConfig(
            """{"schemaVersion":3,"homeWidgets":["QUICK_BOOST","UNKNOWN_CARD","QUICK_BOOST","STAT_TRAFFIC"]}"""
        )
        assertEquals(listOf(HomeWidgetId.QUICK_BOOST, HomeWidgetId.STAT_TRAFFIC), noisy.homeWidgets)
    }

    @Test
    fun sanitizeNeverReturnsEmptyWidgetList() {
        assertEquals(HomeWidgetId.DEFAULT_ORDER, HomeWidgetId.sanitize(emptyList()))
    }
}
