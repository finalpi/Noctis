package io.github.noctis

import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.LanConfigPatcher
import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.UserPkg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanConfigPatcherTest {

    @Test
    fun partialPatchMergesFieldsAndPreservesUntouchedSettings() {
        val current = NoctisConfig(
            freezeMethod = FreezeMethod.SUSPEND,
            smartFreezePkgs = setOf(UserPkg(0, "com.keep.one"), UserPkg(0, "com.remove.me")),
            virtualGalleryEnabled = true,
            appLockEnabled = true
        )
        val patchJson = """
            {
              "memAutoTrimOnScreenOff": true,
              "memAutoTrimDelaySeconds": 8,
              "add": {
                "smartFreezePkgs": ["com.taobao.taobao", "0:com.jd.app", "com.android.systemui"],
                "bgRestrictPkgs": ["com.eg.android.AlipayGphone"]
              },
              "remove": {
                "smartFreezePkgs": ["com.remove.me"]
              }
            }
        """.trimIndent()

        val res = LanConfigPatcher.applySmartPatch(current, patchJson, nowMs = 12345L).getOrThrow()
        assertEquals("partial_patch", res.mode)
        assertTrue(res.config.memAutoTrimOnScreenOff)
        assertEquals(8, res.config.memAutoTrimDelaySeconds)
        // Untouched settings preserved
        assertTrue(res.config.virtualGalleryEnabled)
        assertTrue(res.config.appLockEnabled)
        assertEquals(FreezeMethod.SUSPEND, res.config.freezeMethod)
        // Incremental add/remove applied and protected system package rejected
        assertTrue(UserPkg(0, "com.keep.one") in res.config.smartFreezePkgs)
        assertTrue(UserPkg(0, "com.taobao.taobao") in res.config.smartFreezePkgs)
        assertTrue(UserPkg(0, "com.jd.app") in res.config.smartFreezePkgs)
        assertFalse(UserPkg(0, "com.remove.me") in res.config.smartFreezePkgs)
        assertFalse(UserPkg(0, "com.android.systemui") in res.config.smartFreezePkgs)
        assertTrue(UserPkg(0, "com.eg.android.AlipayGphone") in res.config.bgRestrictPkgs)
        assertEquals(12345L, res.config.updatedAtMs)
    }

    @Test
    fun smartPatchAutoDetectsNoctisTemplateFormat() {
        val current = NoctisConfig(
            smartFreezePkgs = setOf(UserPkg(0, "com.existing.app"))
        )
        val templateJson = """
            {
              "format": "noctis_template_v1",
              "name": "AI 推荐模板",
              "mode": "merge",
              "smartFreeze": ["com.new.heavy"],
              "bgRestrict": ["com.new.bg"]
            }
        """.trimIndent()

        val res = LanConfigPatcher.applySmartPatch(current, templateJson, nowMs = 999L).getOrThrow()
        assertTrue(res.mode.startsWith("template_"))
        assertTrue(UserPkg(0, "com.existing.app") in res.config.smartFreezePkgs)
        assertTrue(UserPkg(0, "com.new.heavy") in res.config.smartFreezePkgs)
        assertTrue(UserPkg(0, "com.new.bg") in res.config.bgRestrictPkgs)
    }

    @Test
    fun replaceFullValidatesAndReplacesConfig() {
        val target = NoctisConfig(
            smartFreezePkgs = setOf(UserPkg(0, "com.alpha.app")),
            memAutoCleanChildOnScreenOff = true
        )
        val raw = ConfigCodec.encodeConfig(target)
        val res = LanConfigPatcher.replaceFull(raw, nowMs = 5555L).getOrThrow()
        assertEquals("full_replace", res.mode)
        assertEquals(setOf(UserPkg(0, "com.alpha.app")), res.config.smartFreezePkgs)
        assertTrue(res.config.memAutoCleanChildOnScreenOff)
        assertEquals(5555L, res.config.updatedAtMs)

        assertTrue(LanConfigPatcher.replaceFull("{}").isFailure)
        assertTrue(LanConfigPatcher.applySmartPatch(target, "not-json").isFailure)
    }
}
