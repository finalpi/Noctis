package io.github.noctis

import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.CustomOptimizationTemplate
import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.LaunchOtherAppMode
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.OptimizationPresets
import io.github.noctis.model.ParsedImportPlan
import io.github.noctis.model.SensorOffMode
import io.github.noctis.model.TemplateRuleAction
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

        // ReVanced / Morphe preset auto-wires dependency + group
        val revancedPreset = OptimizationPresets.allPresets().first { it.id == "revanced_suite" }
        val revApplied = OptimizationPresets.applyTemplate(NoctisConfig(), revancedPreset.buildTemplate(installed))
        assertEquals(setOf(microG), revApplied.freezeDependencies[ytRevanced])
        assertEquals(1, revApplied.freezeGroups.size)

        val ytMorphe = UserPkg(0, "app.morphe.android.youtube")
        val microGRe = UserPkg(0, "app.morphe.android.gms")
        val morpheApplied = OptimizationPresets.applyTemplate(
            NoctisConfig(),
            revancedPreset.buildTemplate(listOf(ytMorphe, microGRe, wechat))
        )
        assertEquals(setOf(microGRe), morpheApplied.freezeDependencies[ytMorphe])
        assertTrue(ytMorphe in morpheApplied.smartFreezePkgs)
        assertTrue(microGRe in morpheApplied.smartFreezePkgs)
        assertEquals(1, morpheApplied.freezeGroups.size)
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

    @Test
    fun customTemplatesAndBuiltinCustomAppSelectionWorkAndPersist() {
        val customApp = UserPkg(0, "com.example.nicheapp")
        val dualApp = UserPkg(999, "com.example.game")
        val taobao = UserPkg(0, "com.taobao.taobao")

        // 1. User creates a custom template and applies it to their own apps
        val myTpl = CustomOptimizationTemplate(
            id = "ctpl_1",
            name = "小众应用防打扰",
            note = "防摇一摇+拦自启+挂起",
            actions = setOf(
                TemplateRuleAction.SMART_FREEZE,
                TemplateRuleAction.START_BLOCK,
                TemplateRuleAction.SENSOR_OFF_ON_START
            ),
            packages = setOf(customApp, dualApp),
            freezeMethod = FreezeMethod.SUSPEND
        )
        val appliedCustom = OptimizationPresets.applyTemplate(
            NoctisConfig(),
            OptimizationPresets.fromCustomTemplate(myTpl)
        )
        assertTrue(customApp in appliedCustom.smartFreezePkgs)
        assertTrue(dualApp in appliedCustom.startBlockPkgs)
        assertEquals(SensorOffMode.ON_START, appliedCustom.sensorOffModes[customApp])

        // 2. Built-in preset allows selecting arbitrary non-recommended apps
        val antiShake = OptimizationPresets.allPresets().first { it.id == "anti_shake_ads" }
        val customBuilt = OptimizationPresets.buildPresetWithCustomSelection(
            preset = antiShake,
            selectedPackages = setOf(customApp, taobao),
            selectedActions = setOf(TemplateRuleAction.SENSOR_OFF_ON_START, TemplateRuleAction.BG_RESTRICT),
            installed = listOf(customApp, taobao)
        )
        val appliedBuiltinCustom = OptimizationPresets.applyTemplate(NoctisConfig(), customBuilt)
        assertEquals(SensorOffMode.ON_START, appliedBuiltinCustom.sensorOffModes[customApp])
        assertTrue(customApp in appliedBuiltinCustom.bgRestrictPkgs)
        assertTrue(taobao in appliedBuiltinCustom.bgRestrictPkgs)

        // 3. ConfigCodec round-trips customTemplates cleanly
        val cfgWithTemplates = NoctisConfig(customTemplates = listOf(myTpl))
        val decoded = ConfigCodec.decodeConfig(ConfigCodec.encodeConfig(cfgWithTemplates))
        assertEquals(1, decoded.customTemplates.size)
        assertEquals("小众应用防打扰", decoded.customTemplates[0].name)
        assertEquals(myTpl.actions, decoded.customTemplates[0].actions)
        assertEquals(myTpl.packages, decoded.customTemplates[0].packages)

        // 4. Single custom template exports as noctis_template_v1 JSON and re-imports
        val exportedJson = OptimizationPresets.exportCustomTemplateAsJson(myTpl)
        val reParsed = OptimizationPresets.parseImportJson(exportedJson).getOrThrow() as ParsedImportPlan.FromTemplate
        assertEquals("小众应用防打扰", reParsed.template.name)
        assertEquals(setOf(customApp, dualApp), reParsed.template.smartFreeze)
    }

    @Test
    fun imKeepAlivePresetProtectsMessagingWhileStrippingAdsAndParasiticChildren() {
        val wechat = UserPkg(0, "com.tencent.mm")
        val tg = UserPkg(0, "org.telegram.messenger.web")
        val preset = OptimizationPresets.allPresets().first { it.id == "im_keepalive_clean" }
        val tpl = preset.buildTemplate(listOf(wechat, tg))

        // Start from a config where WeChat was mistakenly frozen/restricted
        val start = NoctisConfig(
            smartFreezePkgs = setOf(wechat),
            bgRestrictPkgs = setOf(wechat)
        )
        val applied = OptimizationPresets.applyTemplate(start, tpl)

        assertTrue(wechat in applied.residentPkgs)
        assertTrue(tg in applied.residentPkgs)
        // Must be automatically rescued from freeze & bgRestrict!
        assertTrue(wechat !in applied.smartFreezePkgs)
        assertTrue(wechat !in applied.bgRestrictPkgs)
        // Must still receive non-kill optimizations (anti-shake + ad-jump block + parasitic child clean)
        assertEquals(SensorOffMode.ON_START, applied.sensorOffModes[wechat])
        assertTrue(wechat in applied.launchOtherAppRules)
        assertTrue(applied.memAutoCleanChildOnScreenOff)
    }

    @Test
    fun pushPayloadParserUnpacksNestedJsonAndFlagsEncryptedPayloads() {
        val nestedJsonExtras = mapOf(
            "payload" to """{"aps":{"alert":{"title":"张三","body":"今晚一起吃饭吗？"},"badge":3}}"""
        )
        val parsedNested = io.github.noctis.model.PolicyEngine.parsePushPayload("com.tencent.mobileqq", nestedJsonExtras)
        assertEquals("张三", parsedNested.title)
        assertEquals("今晚一起吃饭吗？", parsedNested.content)
        assertEquals(3, parsedNested.badgeCount)
        assertTrue(!parsedNested.isEncryptedPayload)

        val encryptedTg = io.github.noctis.model.PolicyEngine.parsePushPayload(
            "org.telegram.messenger.web",
            mapOf("p" to "eyJhbGciOiJBMjU2R0NNIn0...")
        )
        assertTrue(encryptedTg.isEncryptedPayload)
        assertTrue(encryptedTg.content.contains("已加密"))
    }
}
