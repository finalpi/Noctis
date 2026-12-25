package io.github.noctis

import io.github.noctis.config.LegacyConfigImporter
import io.github.noctis.config.LegacyImportResult
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.UserPkg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyConfigImporterTest {

    @Test
    fun parsesLegacyXmlSetAndSettings() {
        val pkgXml = """
            <?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
            <set>
              <string>com.tencent.mm</string>
              <string>com.ss.android.lark</string>
              <string>com.taobao.taobao</string>
            </set>
        """.trimIndent()

        val pkgs = LegacyConfigImporter.parseXmlStringSet(pkgXml)
        assertEquals(setOf("com.tencent.mm", "com.ss.android.lark", "com.taobao.taobao"), pkgs)

        val settingsXml = """
            <?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
            <settings version="-1">
              <setting id="13" name="PREF_OPS_ENABLED" value="false" package="android" />
              <setting id="10" name="PREF_BG_RESTRICT_ENABLED" value="true" package="android" />
              <setting id="4" name="PREF_SMART_FREEZE_SCREEN_OFF_CHECK_ENABLED" value="true" package="android" />
            </settings>
        """.trimIndent()

        val settings = LegacyConfigImporter.parseLegacySettings(settingsXml)
        assertEquals("false", settings["PREF_OPS_ENABLED"])
        assertEquals("true", settings["PREF_BG_RESTRICT_ENABLED"])
        assertEquals("true", settings["PREF_SMART_FREEZE_SCREEN_OFF_CHECK_ENABLED"])
    }

    @Test
    fun mergeIntoPreservesDualUsersAndExistingRules() {
        val existing = NoctisConfig(
            smartFreezePkgs = setOf(UserPkg(0, "com.existing.app")),
            bgRestrictScreenOffEnabled = false
        )
        val imported = LegacyImportResult(
            sourceDir = "/data/system/legacy_test",
            detectedUsers = listOf(0, 999),
            smartFreezePkgs = setOf(UserPkg(0, "com.tencent.mm"), UserPkg(999, "com.tencent.mm")),
            enableOnLaunchPkgs = setOf(UserPkg(0, "com.alibaba.android.rimet")),
            bgRestrictPkgs = setOf(UserPkg(0, "com.taobao.taobao")),
            residentPkgs = setOf(UserPkg(0, "keepass2android.keepass2android")),
            bgRestrictEnabled = true,
            smartFreezeScreenOffEnabled = true
        )

        val merged = imported.mergeInto(existing)
        assertTrue(merged.bgRestrictScreenOffEnabled)
        assertTrue(merged.smartFreezeScreenOffEnabled)
        assertTrue(merged.enableOnLaunchEnabled)
        assertEquals(3, merged.smartFreezePkgs.size)
        assertTrue(UserPkg(999, "com.tencent.mm") in merged.smartFreezePkgs)
        assertTrue(UserPkg(0, "keepass2android.keepass2android") in merged.residentPkgs)
        assertFalse(merged.startBlockerEnabled)
    }
}
