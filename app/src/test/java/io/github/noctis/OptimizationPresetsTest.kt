package io.github.noctis

import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.LaunchOtherAppMode
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.OptimizationPresets
import io.github.noctis.model.ParsedImportPlan
import io.github.noctis.model.SensorOffMode
import io.github.noctis.model.UserPkg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizationPresetsTest {

    @Test
    fun curatedPresetsMatchInstalledAppsAndRespectResidentWhitelist() {
        val taobao = UserPkg(0, "com.taobao.taobao")
        val zhihu = UserPkg(0, "com.zhihu.android")
        val wechat = UserPkg(0, "com.tencent.mm")
        val termux = UserPkg(0, "com.termux")
        val ytRevanced = UserPkg(0, "app.revanced.android.youtube")
        val microG = UserPkg(0, "app.revanced.android.gms")
        val installed = listOf(taobao, zhihu, wechat, termux, ytRevanced, microG)

        val bloatPreset = OptimizationPresets.allPresets().first { it.id == "cn_bloat_tame" }
        val tpl = bloatPreset.buildTemplate(installed)
        assertTrue(taobao in tpl.bgRestrict)
        assertTrue(zhihu in tpl.sensorOffOnStart)
        assertFalse(wechat in tpl.bgRestrict)

        // Resident whitelist must be protected even if present in template
        val initial = NoctisConfig(residentPkgs = setOf(zhihu))
        val applied = OptimizationPresets.applyTemplate(initial, tpl)
        assertTrue(taobao in applied.bgRestrictPkgs)
        assertTrue(taobao in applied.startBlockPkgs)
        assertEquals(SensorOffMode.ON_START, applied.sensorOffModes[taobao])
        assertEquals(LaunchOtherAppMode.ASK, applied.launchOtherAppRules[taobao]?.mode)
        assertFalse(zhihu in applied.bgRestrictPkgs)

        // ReVanced preset auto-wires dependency + group
        val revancedPreset = OptimizationPresets.allPresets().first { it.id == "revanced_suite" }
        val revApplied = OptimizationPresets.applyTemplate(NoctisConfig(), revancedPreset.buildTemplate(installed))
        assertEquals(setOf(microG), revApplied.freezeDependencies[ytRevanced])
        assertEquals(1, revApplied.freezeGroups.size)
    }

    @Test
    fun aiMarkdownFencedJsonParsesExportsAndAppliesCleanly() {
        val aiResponse = """
            好的，这是为你定制的 Noctis 省电方案：
            ```json
            {
              "format": "noctis_template_v1",
              "name": "AI 极致省电",
              "mode": "merge",
              "settings": {
                "freezeMethod": "SUSPEND",
                "imRelayEnabled": true,
                "imRelayWakeAppOnPush": false,
                "sensorOffEnabled": true
              },
              "smartFreeze": ["com.taobao.taobao", "999:com.tencent.mm"],
              "sensorOffOnStart": ["com.taobao.taobao"],
              "imRelay": ["com.tencent.mm"],
              "dependencies": {
                "app.revanced.android.youtube": ["app.revanced.android.gms"]
              },
              "freezeGroups": [
                {
                  "name": "影音",
                  "autoUnfreeze": true,
                  "packages": ["app.revanced.android.youtube", "app.revanced.android.gms"]
                }
              ]
            }
            ```
            直接粘贴导入即可！
        """.trimIndent()

        val parsed = OptimizationPresets.parseImportJson(aiResponse).getOrThrow()
        assertTrue(parsed is ParsedImportPlan.FromTemplate)
        val tpl = (parsed as ParsedImportPlan.FromTemplate).template
        assertEquals("AI 极致省电", tpl.name)

        val applied = OptimizationPresets.applyTemplate(NoctisConfig(), tpl)
        assertEquals(FreezeMethod.SUSPEND, applied.freezeMethod)
        assertTrue(UserPkg(0, "com.taobao.taobao") in applied.smartFreezePkgs)
        assertTrue(UserPkg(999, "com.tencent.mm") in applied.smartFreezePkgs)
        assertTrue(UserPkg(0, "com.tencent.mm") in applied.imRelayPkgs)
        assertEquals(SensorOffMode.ON_START, applied.sensorOffModes[UserPkg(0, "com.taobao.taobao")])
        assertEquals(setOf(UserPkg(0, "app.revanced.android.gms")), applied.freezeDependencies[UserPkg(0, "app.revanced.android.youtube")])
        assertEquals(1, applied.freezeGroups.size)

        // Readable template export round-trips cleanly
        val exported = OptimizationPresets.exportCurrentAsReadableTemplate(applied)
        val reParsed = OptimizationPresets.parseImportJson(exported).getOrThrow() as ParsedImportPlan.FromTemplate
        val reApplied = OptimizationPresets.applyTemplate(NoctisConfig(), reParsed.template.copy(mode = "replace"))
        assertEquals(applied.smartFreezePkgs, reApplied.smartFreezePkgs)
        assertEquals(applied.imRelayPkgs, reApplied.imRelayPkgs)
        assertEquals(applied.freezeDependencies, reApplied.freezeDependencies)

        // AI prompt includes installed apps and schema
        val prompt = OptimizationPresets.buildAiCustomizationPrompt(
            listOf("淘宝" to UserPkg(0, "com.taobao.taobao"), "微信" to UserPkg(999, "com.tencent.mm")),
            applied
        )
        assertTrue(prompt.contains("noctis_template_v1"))
        assertTrue(prompt.contains("淘宝 (com.taobao.taobao)"))
        assertTrue(prompt.contains("微信 (999:com.tencent.mm)"))
    }
}
