package io.github.noctis.model

import io.github.noctis.config.ConfigCodec
import org.json.JSONArray
import org.json.JSONObject

/**
 * Curated one-click optimization presets and AI-friendly declarative JSON template codec.
 * Supports:
 * 1. Built-in curated presets matched dynamically against actually installed packages
 * 2. Human / AI editable `noctis_template_v1` JSON (with automatic markdown fence stripping + merge/replace)
 * 3. Full NoctisConfig JSON backup/restore interoperability
 */
data class OptimizationPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val tags: List<String>,
    val defaultActions: Set<TemplateRuleAction>,
    val defaultFreezeMethod: FreezeMethod? = null,
    val buildTemplate: (installed: Collection<UserPkg>) -> OptimizationTemplate
)

data class OptimizationTemplate(
    val name: String = "自定义优化方案",
    val mode: String = "merge", // "merge" or "replace"
    val freezeMethod: FreezeMethod? = null,
    val smartFreezeScreenOffEnabled: Boolean? = null,
    val smartFreezeDelaySeconds: Int? = null,
    val bgRestrictScreenOffEnabled: Boolean? = null,
    val startBlockerEnabled: Boolean? = null,
    val cleanOnTaskRemovedEnabled: Boolean? = null,
    val smartStandbyEnabled: Boolean? = null,
    val sensorOffEnabled: Boolean? = null,
    val launchOtherAppEnabled: Boolean? = null,
    val taskBlurEnabled: Boolean? = null,
    val opsReminderEnabled: Boolean? = null,
    val imRelayEnabled: Boolean? = null,
    val imRelayWakeAppOnPush: Boolean? = null,
    val imRelayShowContent: Boolean? = null,
    val imRelaySkipIfRunning: Boolean? = null,
    val imRelayWakeOnCall: Boolean? = null,
    val memAutoCleanChildOnScreenOff: Boolean? = null,
    val smartFreeze: Set<UserPkg> = emptySet(),
    val bgRestrict: Set<UserPkg> = emptySet(),
    val startBlock: Set<UserPkg> = emptySet(),
    val taskClean: Set<UserPkg> = emptySet(),
    val smartStandby: Set<UserPkg> = emptySet(),
    val resident: Set<UserPkg> = emptySet(),
    val sensorOffOnStart: Set<UserPkg> = emptySet(),
    val sensorOffAlways: Set<UserPkg> = emptySet(),
    val launchOtherAsk: Set<UserPkg> = emptySet(),
    val launchOtherBlock: Set<UserPkg> = emptySet(),
    val taskBlur: Set<UserPkg> = emptySet(),
    val appLock: Set<UserPkg> = emptySet(),
    val imRelay: Set<UserPkg> = emptySet(),
    val dependencies: Map<UserPkg, Set<UserPkg>> = emptyMap(),
    val freezeGroups: List<FreezeGroup> = emptyList()
) {
    val totalRuleEntries: Int
        get() = smartFreeze.size + bgRestrict.size + startBlock.size + taskClean.size +
            smartStandby.size + resident.size + sensorOffOnStart.size + sensorOffAlways.size +
            launchOtherAsk.size + launchOtherBlock.size + taskBlur.size + appLock.size +
            imRelay.size + dependencies.size + freezeGroups.size

    fun allReferencedPackages(): Set<UserPkg> = linkedSetOf<UserPkg>().apply {
        addAll(smartFreeze)
        addAll(bgRestrict)
        addAll(startBlock)
        addAll(taskClean)
        addAll(smartStandby)
        addAll(resident)
        addAll(sensorOffOnStart)
        addAll(sensorOffAlways)
        addAll(launchOtherAsk)
        addAll(launchOtherBlock)
        addAll(taskBlur)
        addAll(appLock)
        addAll(imRelay)
        addAll(dependencies.keys)
        dependencies.values.forEach { addAll(it) }
        freezeGroups.forEach { addAll(it.packages) }
    }
}

sealed class ParsedImportPlan {
    data class FromTemplate(val template: OptimizationTemplate) : ParsedImportPlan()
    data class FromFullConfig(val config: NoctisConfig) : ParsedImportPlan()
}

object OptimizationPresets {

    private val CN_SHOPPING_LIFESTYLE = setOf(
        "com.taobao.taobao",
        "com.tmall.wireless",
        "com.taobao.idlefish",
        "com.jingdong.app.mall",
        "com.xunmeng.pinduoduo",
        "com.sankuai.meituan",
        "me.ele",
        "com.dianping.v1",
        "com.shizhuang.duapp",
        "com.achievo.vipshop",
        "com.suning.mobile.ebuy",
        "ctrip.android.view",
        "com.Qunar",
        "com.taobao.trip",
        "com.sdu.didi.psnger",
        "com.didapinche.booking",
        "com.autonavi.minimap",
        "com.baidu.BaiduMap",
        "com.baidu.searchbox",
        "com.baidu.netdisk",
        "com.cainiao.wireless",
        "com.sf.activity"
    )

    private val CN_MEDIA_CONTENT = setOf(
        "com.ss.android.ugc.aweme",
        "com.ss.android.ugc.aweme.lite",
        "com.smile.gifmaker",
        "com.kuaishou.nebula",
        "com.xingin.xhs",
        "com.zhihu.android",
        "com.sina.weibo",
        "com.weico.international",
        "tv.danmaku.bili",
        "com.bilibili.app.in",
        "com.qiyi.video",
        "com.youku.phone",
        "com.tencent.qqlive",
        "com.hunantv.imgo.activity",
        "com.netease.cloudmusic",
        "com.tencent.qqmusic",
        "com.kugou.android",
        "com.ximalaya.ting.android",
        "com.ss.android.article.news",
        "com.dragon.read",
        "com.qidian.QDReader",
        "com.coolapk.market",
        "com.douban.frodo",
        "com.hupu.games"
    )

    private val CN_FINANCE_PRIVACY = setOf(
        "com.eg.android.AlipayGphone",
        "com.unionpay",
        "cmb.pb",
        "com.icbc",
        "com.chinamworld.main",
        "com.android.bankabc",
        "com.chinamworld.bocmbci",
        "com.bankcomm.Bankcomm",
        "com.pingan.paces.ccms",
        "com.tencent.mm",
        "com.tencent.mobileqq",
        "keepass2android.keepass2android",
        "com.x8bit.bitwarden",
        "com.kunzisoft.keepass.free"
    )

    private val SHAKE_AD_OFFENDERS: Set<String> =
        CN_SHOPPING_LIFESTYLE + CN_MEDIA_CONTENT + setOf(
            "com.eg.android.AlipayGphone",
            "com.unionpay",
            "com.tencent.news",
            "com.netease.newsreader.activity",
            "com.sina.news",
            "com.moji.mjweather",
            "com.umetrip.android.msky.app",
            "com.MobileTicket"
        )

    private val HEAVY_SUSPEND_CANDIDATES: Set<String> =
        CN_SHOPPING_LIFESTYLE + setOf(
            "com.qiyi.video",
            "com.youku.phone",
            "com.tencent.qqlive",
            "com.hunantv.imgo.activity",
            "com.baidu.netdisk",
            "com.ximalaya.ting.android",
            "com.dragon.read",
            "com.MobileTicket",
            "com.umetrip.android.msky.app"
        )

    private val CORE_MESSAGING_IM: Set<String> = setOf(
        "com.tencent.mm",
        "com.tencent.mobileqq",
        "com.tencent.tim",
        "com.tencent.wework",
        "com.alibaba.android.rimet",
        "com.ss.android.lark",
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "com.whatsapp",
        "com.discord"
    )

    private val BLOAT_TAME_CANDIDATES: Set<String> =
        CN_SHOPPING_LIFESTYLE + CN_MEDIA_CONTENT

    fun allPresets(): List<OptimizationPreset> = listOf(
        OptimizationPreset(
            id = "cn_bloat_tame",
            title = "国产全家桶综合治理（推荐）",
            subtitle = "批量屏蔽摇一摇开屏广告、拦截后台自启链式唤醒、熄屏清理后台并拦截互跳广告",
            tags = listOf("防摇一摇", "拦自启", "限后台", "防互跳"),
            defaultActions = linkedSetOf(
                TemplateRuleAction.SENSOR_OFF_ON_START,
                TemplateRuleAction.START_BLOCK,
                TemplateRuleAction.BG_RESTRICT,
                TemplateRuleAction.LAUNCH_OTHER_ASK
            ),
            buildTemplate = { installed ->
                val matched = installed.filter { it.packageName in BLOAT_TAME_CANDIDATES }.toSet()
                val shoppingOnly = installed.filter { it.packageName in CN_SHOPPING_LIFESTYLE }.toSet()
                OptimizationTemplate(
                    name = "国产全家桶综合治理",
                    mode = "merge",
                    bgRestrictScreenOffEnabled = true,
                    startBlockerEnabled = true,
                    sensorOffEnabled = true,
                    launchOtherAppEnabled = shoppingOnly.isNotEmpty(),
                    bgRestrict = matched,
                    startBlock = matched,
                    sensorOffOnStart = matched,
                    launchOtherAsk = shoppingOnly
                )
            }
        ),
        OptimizationPreset(
            id = "anti_shake_ads",
            title = "摇一摇开屏广告一键屏蔽",
            subtitle = "为已装常见开屏广告应用开启「启动时关闭传感器」，不影响应用内正常功能",
            tags = listOf("传感器", "零副作用"),
            defaultActions = linkedSetOf(TemplateRuleAction.SENSOR_OFF_ON_START),
            buildTemplate = { installed ->
                val matched = installed.filter { it.packageName in SHAKE_AD_OFFENDERS }.toSet()
                OptimizationTemplate(
                    name = "摇一摇开屏广告一键屏蔽",
                    mode = "merge",
                    sensorOffEnabled = true,
                    sensorOffOnStart = matched
                )
            }
        ),
        OptimizationPreset(
            id = "heavy_apps_suspend",
            title = "低频重度 App 挂起冻结",
            subtitle = "将购物、出行、视频、网盘等低频毒瘤设为挂起（暗色图标），熄屏自动挂起、点开秒醒",
            tags = listOf("挂起暗色图标", "熄屏即冻"),
            defaultActions = linkedSetOf(
                TemplateRuleAction.SMART_FREEZE,
                TemplateRuleAction.BG_RESTRICT
            ),
            defaultFreezeMethod = FreezeMethod.SUSPEND,
            buildTemplate = { installed ->
                val matched = installed.filter { it.packageName in HEAVY_SUSPEND_CANDIDATES }.toSet()
                OptimizationTemplate(
                    name = "低频重度 App 挂起冻结",
                    mode = "merge",
                    freezeMethod = FreezeMethod.SUSPEND,
                    smartFreezeScreenOffEnabled = true,
                    smartFreeze = matched,
                    bgRestrict = matched
                )
            }
        ),
        OptimizationPreset(
            id = "im_keepalive_clean",
            title = "社交 IM 保活瘦身（推荐收消息）",
            subtitle = "优先保留主进程后台及时收消息（加入常驻、移出冻结/强停），仅屏蔽开屏摇一摇、拦截广告互跳，并开启锁屏自动清理小程序/WebView 寄生子进程",
            tags = listOf("保活收消息", "清寄生子进程", "防摇一摇"),
            defaultActions = linkedSetOf(
                TemplateRuleAction.RESIDENT,
                TemplateRuleAction.SENSOR_OFF_ON_START,
                TemplateRuleAction.LAUNCH_OTHER_ASK
            ),
            buildTemplate = { installed ->
                val matched = installed.filter { it.packageName in CORE_MESSAGING_IM }.toSet()
                OptimizationTemplate(
                    name = "社交 IM 保活瘦身（推荐收消息）",
                    mode = "merge",
                    sensorOffEnabled = matched.isNotEmpty(),
                    launchOtherAppEnabled = matched.isNotEmpty(),
                    memAutoCleanChildOnScreenOff = true,
                    resident = matched,
                    sensorOffOnStart = matched,
                    launchOtherAsk = matched
                )
            }
        ),
        OptimizationPreset(
            id = "domestic_im_delegate",
            title = "副号 IM 挂起 + 推送代收（实验性）",
            subtitle = "仅适合低频/副号（主力收消息请用上方「社交 IM 保活瘦身」）：熄屏挂起并由 Noctis 截获推送代发通知；端到端加密消息可能无法显示正文",
            tags = listOf("仅副号", "实验性", "推送代收"),
            defaultActions = linkedSetOf(
                TemplateRuleAction.SMART_FREEZE,
                TemplateRuleAction.IM_RELAY
            ),
            defaultFreezeMethod = FreezeMethod.SUSPEND,
            buildTemplate = { installed ->
                val matched = installed.filter { it.packageName in DomesticImPresets.IM_PACKAGES }.toSet()
                OptimizationTemplate(
                    name = "副号 IM 挂起 + 推送代收",
                    mode = "merge",
                    freezeMethod = FreezeMethod.SUSPEND,
                    smartFreezeScreenOffEnabled = true,
                    imRelayEnabled = true,
                    imRelayWakeAppOnPush = false,
                    imRelayShowContent = true,
                    imRelaySkipIfRunning = true,
                    imRelayWakeOnCall = true,
                    smartFreeze = matched,
                    imRelay = matched
                )
            }
        ),
        OptimizationPreset(
            id = "revanced_suite",
            title = "Morphe / ReVanced / Vanced 套件依赖联动",
            subtitle = "自动识别 YouTube Morphe、ReVanced 与 MicroG RE / GmsCore，建立依赖与分组，打开主应用自动解冻框架",
            tags = listOf("自动依赖", "分组联动"),
            defaultActions = linkedSetOf(TemplateRuleAction.SMART_FREEZE),
            defaultFreezeMethod = FreezeMethod.SUSPEND,
            buildTemplate = { installed ->
                val deps = PolicyEngine.autoDetectFreezeDependencies(installed)
                val allPkgs = linkedSetOf<UserPkg>().apply {
                    addAll(deps.keys)
                    deps.values.forEach { addAll(it) }
                }
                val groups = if (allPkgs.size >= 2) {
                    listOf(FreezeGroup("fg_revanced_auto", "Morphe / ReVanced 套件", allPkgs, autoUnfreezeTogether = true))
                } else emptyList()
                OptimizationTemplate(
                    name = "Morphe / ReVanced 套件依赖联动",
                    mode = "merge",
                    freezeMethod = FreezeMethod.SUSPEND,
                    smartFreeze = allPkgs,
                    dependencies = deps,
                    freezeGroups = groups
                )
            }
        ),
        OptimizationPreset(
            id = "privacy_hardening",
            title = "金融与隐私加固方案",
            subtitle = "为银行/支付/密码/聊天应用开启多任务卡片遮罩防窥，并开启相机/剪贴板敏感调用提醒",
            tags = listOf("卡片防窥", "隐私提醒"),
            defaultActions = linkedSetOf(TemplateRuleAction.TASK_BLUR),
            buildTemplate = { installed ->
                val matched = installed.filter { it.packageName in CN_FINANCE_PRIVACY }.toSet()
                OptimizationTemplate(
                    name = "金融与隐私加固方案",
                    mode = "merge",
                    taskBlurEnabled = true,
                    opsReminderEnabled = true,
                    taskBlur = matched
                )
            }
        )
    )

    /**
     * Converts a user-defined (or customized) set of [TemplateRuleAction]s and [packages]
     * into an executable [OptimizationTemplate].
     */
    fun buildFromActions(
        name: String,
        actions: Set<TemplateRuleAction>,
        packages: Set<UserPkg>,
        freezeMethod: FreezeMethod? = null,
        mode: String = "merge",
        opsReminderEnabled: Boolean? = null,
        dependencies: Map<UserPkg, Set<UserPkg>> = emptyMap(),
        freezeGroups: List<FreezeGroup> = emptyList()
    ): OptimizationTemplate {
        val hasFreeze = TemplateRuleAction.SMART_FREEZE in actions
        val hasBg = TemplateRuleAction.BG_RESTRICT in actions
        val hasStart = TemplateRuleAction.START_BLOCK in actions
        val hasTaskClean = TemplateRuleAction.TASK_CLEAN in actions
        val hasStandby = TemplateRuleAction.SMART_STANDBY in actions
        val hasSensorStart = TemplateRuleAction.SENSOR_OFF_ON_START in actions
        val hasSensorAlways = TemplateRuleAction.SENSOR_OFF_ALWAYS in actions
        val hasLaunchAsk = TemplateRuleAction.LAUNCH_OTHER_ASK in actions
        val hasLaunchBlock = TemplateRuleAction.LAUNCH_OTHER_BLOCK in actions
        val hasTaskBlur = TemplateRuleAction.TASK_BLUR in actions
        val hasAppLock = TemplateRuleAction.APP_LOCK in actions
        val hasImRelay = TemplateRuleAction.IM_RELAY in actions
        val hasResident = TemplateRuleAction.RESIDENT in actions

        return OptimizationTemplate(
            name = name.ifBlank { "自定义优化模板" },
            mode = mode,
            freezeMethod = freezeMethod ?: if (hasFreeze) FreezeMethod.SUSPEND else null,
            smartFreezeScreenOffEnabled = if (hasFreeze) true else null,
            bgRestrictScreenOffEnabled = if (hasBg) true else null,
            startBlockerEnabled = if (hasStart) true else null,
            cleanOnTaskRemovedEnabled = if (hasTaskClean) true else null,
            smartStandbyEnabled = if (hasStandby) true else null,
            sensorOffEnabled = if (hasSensorStart || hasSensorAlways) true else null,
            launchOtherAppEnabled = if (hasLaunchAsk || hasLaunchBlock) true else null,
            taskBlurEnabled = if (hasTaskBlur) true else null,
            opsReminderEnabled = opsReminderEnabled,
            imRelayEnabled = if (hasImRelay) true else null,
            imRelayWakeAppOnPush = if (hasImRelay) false else null,
            imRelayShowContent = if (hasImRelay) true else null,
            imRelaySkipIfRunning = if (hasImRelay) true else null,
            imRelayWakeOnCall = if (hasImRelay) true else null,
            smartFreeze = if (hasFreeze) packages else emptySet(),
            bgRestrict = if (hasBg) packages else emptySet(),
            startBlock = if (hasStart) packages else emptySet(),
            taskClean = if (hasTaskClean) packages else emptySet(),
            smartStandby = if (hasStandby) packages else emptySet(),
            resident = if (hasResident) packages else emptySet(),
            sensorOffOnStart = if (hasSensorStart) packages else emptySet(),
            sensorOffAlways = if (hasSensorAlways) packages else emptySet(),
            launchOtherAsk = if (hasLaunchAsk) packages else emptySet(),
            launchOtherBlock = if (hasLaunchBlock) packages else emptySet(),
            taskBlur = if (hasTaskBlur) packages else emptySet(),
            appLock = if (hasAppLock) packages else emptySet(),
            imRelay = if (hasImRelay) packages else emptySet(),
            dependencies = dependencies,
            freezeGroups = freezeGroups
        )
    }

    fun fromCustomTemplate(
        custom: CustomOptimizationTemplate,
        overridePackages: Set<UserPkg>? = null,
        overrideActions: Set<TemplateRuleAction>? = null,
        mode: String = "merge"
    ): OptimizationTemplate = buildFromActions(
        name = custom.name,
        actions = overrideActions ?: custom.actions,
        packages = overridePackages ?: custom.packages,
        freezeMethod = custom.freezeMethod,
        mode = mode
    )

    /**
     * Builds an [OptimizationTemplate] from a built-in [preset] using the user's chosen
     * [selectedPackages] and [selectedActions], while preserving special preset features
     * (like ReVanced auto-detected dependencies/groups or privacy ops reminder).
     */
    fun buildPresetWithCustomSelection(
        preset: OptimizationPreset,
        selectedPackages: Set<UserPkg>,
        selectedActions: Set<TemplateRuleAction>,
        installed: Collection<UserPkg>,
        mode: String = "merge"
    ): OptimizationTemplate {
        val defaultTpl = preset.buildTemplate(installed)
        val defaultPkgs = defaultTpl.allReferencedPackages()
        // If the user kept defaults untouched, preserve the exact curated template (including per-category subsets)
        if (selectedPackages == defaultPkgs && selectedActions == preset.defaultActions) {
            return defaultTpl.copy(mode = mode)
        }
        val extraDeps = if (preset.id == "revanced_suite") {
            PolicyEngine.autoDetectFreezeDependencies(selectedPackages)
        } else emptyMap()
        val extraGroups = if (preset.id == "revanced_suite" && selectedPackages.size >= 2) {
            listOf(FreezeGroup("fg_revanced_auto", "Morphe / ReVanced 套件", selectedPackages, autoUnfreezeTogether = true))
        } else emptyList()
        val opsReminder = if (preset.id == "privacy_hardening") true else null

        return buildFromActions(
            name = preset.title,
            actions = selectedActions,
            packages = selectedPackages,
            freezeMethod = preset.defaultFreezeMethod,
            mode = mode,
            opsReminderEnabled = opsReminder,
            dependencies = extraDeps,
            freezeGroups = extraGroups
        )
    }

    /**
     * Exports a single [CustomOptimizationTemplate] as a standalone `noctis_template_v1` JSON
     * that can be shared or edited by AI and re-imported directly.
     */
    fun exportCustomTemplateAsJson(custom: CustomOptimizationTemplate): String {
        val tpl = fromCustomTemplate(custom)
        val root = JSONObject()
        root.put("format", "noctis_template_v1")
        root.put("name", custom.name)
        root.put("mode", "merge")
        val settings = JSONObject()
        tpl.freezeMethod?.let { settings.put("freezeMethod", it.name) }
        tpl.smartFreezeScreenOffEnabled?.let { settings.put("smartFreezeScreenOffEnabled", it) }
        tpl.bgRestrictScreenOffEnabled?.let { settings.put("bgRestrictScreenOffEnabled", it) }
        tpl.startBlockerEnabled?.let { settings.put("startBlockerEnabled", it) }
        tpl.cleanOnTaskRemovedEnabled?.let { settings.put("cleanOnTaskRemovedEnabled", it) }
        tpl.smartStandbyEnabled?.let { settings.put("smartStandbyEnabled", it) }
        tpl.sensorOffEnabled?.let { settings.put("sensorOffEnabled", it) }
        tpl.launchOtherAppEnabled?.let { settings.put("launchOtherAppEnabled", it) }
        tpl.taskBlurEnabled?.let { settings.put("taskBlurEnabled", it) }
        tpl.imRelayEnabled?.let { settings.put("imRelayEnabled", it) }
        tpl.imRelayWakeAppOnPush?.let { settings.put("imRelayWakeAppOnPush", it) }
        if (settings.length() > 0) root.put("settings", settings)

        fun putNonEmpty(key: String, set: Set<UserPkg>) {
            if (set.isEmpty()) return
            val arr = JSONArray()
            set.sorted().forEach { up -> arr.put(if (up.userId == 0) up.packageName else up.toKey()) }
            root.put(key, arr)
        }
        putNonEmpty("smartFreeze", tpl.smartFreeze)
        putNonEmpty("bgRestrict", tpl.bgRestrict)
        putNonEmpty("startBlock", tpl.startBlock)
        putNonEmpty("taskClean", tpl.taskClean)
        putNonEmpty("smartStandby", tpl.smartStandby)
        putNonEmpty("resident", tpl.resident)
        putNonEmpty("sensorOffOnStart", tpl.sensorOffOnStart)
        putNonEmpty("sensorOffAlways", tpl.sensorOffAlways)
        putNonEmpty("launchOtherAsk", tpl.launchOtherAsk)
        putNonEmpty("launchOtherBlock", tpl.launchOtherBlock)
        putNonEmpty("taskBlur", tpl.taskBlur)
        putNonEmpty("appLock", tpl.appLock)
        putNonEmpty("imRelay", tpl.imRelay)
        return root.toString(2)
    }

    /**
     * Applies an [OptimizationTemplate] onto [current], safely skipping core packages & resident whitelist.
     */
    fun applyTemplate(current: NoctisConfig, tpl: OptimizationTemplate): NoctisConfig {
        val replace = tpl.mode.equals("replace", ignoreCase = true)
        val resident = if (replace) tpl.resident else current.residentPkgs + tpl.resident

        fun sanitizeBgKill(set: Set<UserPkg>): Set<UserPkg> =
            set.filterNot { PolicyEngine.isProtectedCorePackage(it.packageName) || it in resident }.toSet()

        fun sanitizeNonKill(set: Set<UserPkg>): Set<UserPkg> =
            set.filterNot { PolicyEngine.isProtectedCorePackage(it.packageName) }.toSet()

        val nextSmartFreeze = sanitizeBgKill(if (replace) tpl.smartFreeze else current.smartFreezePkgs + tpl.smartFreeze)
        val nextEnableOnLaunch = if (replace) {
            nextSmartFreeze
        } else {
            (current.enableOnLaunchPkgs - resident) + sanitizeBgKill(tpl.smartFreeze)
        }
        val nextBgRestrict = sanitizeBgKill(if (replace) tpl.bgRestrict else current.bgRestrictPkgs + tpl.bgRestrict)
        val nextStartBlock = sanitizeBgKill(if (replace) tpl.startBlock else current.startBlockPkgs + tpl.startBlock)
        val nextTaskClean = sanitizeBgKill(if (replace) tpl.taskClean else current.taskRemovalCleanPkgs + tpl.taskClean)
        val nextStandby = sanitizeBgKill(if (replace) tpl.smartStandby else current.smartStandbyPkgs + tpl.smartStandby)
        val nextTaskBlur = sanitizeNonKill(if (replace) tpl.taskBlur else current.taskBlurPkgs + tpl.taskBlur)
        val nextAppLock = sanitizeNonKill(if (replace) tpl.appLock else current.appLockPkgs + tpl.appLock)
        val nextImRelay = sanitizeBgKill(if (replace) tpl.imRelay else current.imRelayPkgs + tpl.imRelay)

        val nextSensors = if (replace) linkedMapOf() else current.sensorOffModes.toMutableMap()
        sanitizeNonKill(tpl.sensorOffOnStart).forEach { nextSensors[it] = SensorOffMode.ON_START }
        sanitizeNonKill(tpl.sensorOffAlways).forEach { nextSensors[it] = SensorOffMode.ALWAYS }

        val nextLaunchOther = if (replace) linkedMapOf() else current.launchOtherAppRules.toMutableMap()
        sanitizeNonKill(tpl.launchOtherAsk).forEach { up ->
            val existingTargets = nextLaunchOther[up]?.allowedTargets.orEmpty()
            nextLaunchOther[up] = LaunchOtherAppRule(LaunchOtherAppMode.ASK, existingTargets)
        }
        sanitizeNonKill(tpl.launchOtherBlock).forEach { up ->
            nextLaunchOther[up] = LaunchOtherAppRule(LaunchOtherAppMode.BLOCK_ALL, emptySet())
        }

        val nextDeps = if (replace) linkedMapOf() else current.freezeDependencies.toMutableMap()
        tpl.dependencies.forEach { (main, deps) ->
            val clean = deps.filterNot { it == main || PolicyEngine.isProtectedCorePackage(it.packageName) }.toSet()
            if (clean.isNotEmpty()) {
                nextDeps[main] = if (replace) clean else (nextDeps[main].orEmpty() + clean)
            }
        }

        val nextGroups = if (replace) {
            tpl.freezeGroups
        } else {
            val byName = current.freezeGroups.associateBy { it.name }.toMutableMap()
            tpl.freezeGroups.forEach { incoming ->
                val existing = byName[incoming.name]
                byName[incoming.name] = if (existing != null) {
                    existing.copy(
                        packages = existing.packages + incoming.packages,
                        autoUnfreezeTogether = incoming.autoUnfreezeTogether
                    )
                } else incoming
            }
            byName.values.toList()
        }

        return current.copy(
            freezeMethod = tpl.freezeMethod ?: current.freezeMethod,
            smartFreezeScreenOffEnabled = tpl.smartFreezeScreenOffEnabled ?: current.smartFreezeScreenOffEnabled,
            smartFreezeDelaySeconds = tpl.smartFreezeDelaySeconds ?: current.smartFreezeDelaySeconds,
            smartFreezePkgs = nextSmartFreeze,
            enableOnLaunchPkgs = nextEnableOnLaunch,
            freezeDependencies = nextDeps,
            freezeGroups = nextGroups,
            bgRestrictScreenOffEnabled = tpl.bgRestrictScreenOffEnabled ?: current.bgRestrictScreenOffEnabled,
            bgRestrictPkgs = nextBgRestrict,
            cleanOnTaskRemovedEnabled = tpl.cleanOnTaskRemovedEnabled ?: current.cleanOnTaskRemovedEnabled,
            taskRemovalCleanPkgs = nextTaskClean,
            startBlockerEnabled = tpl.startBlockerEnabled ?: current.startBlockerEnabled,
            startBlockPkgs = nextStartBlock,
            residentPkgs = resident,
            smartStandbyEnabled = tpl.smartStandbyEnabled ?: current.smartStandbyEnabled,
            smartStandbyPkgs = nextStandby,
            sensorOffEnabled = tpl.sensorOffEnabled ?: current.sensorOffEnabled,
            sensorOffModes = nextSensors,
            launchOtherAppEnabled = tpl.launchOtherAppEnabled ?: current.launchOtherAppEnabled,
            launchOtherAppRules = nextLaunchOther,
            taskBlurEnabled = tpl.taskBlurEnabled ?: current.taskBlurEnabled,
            taskBlurPkgs = nextTaskBlur,
            appLockPkgs = nextAppLock,
            opsReminderEnabled = tpl.opsReminderEnabled ?: current.opsReminderEnabled,
            imRelayEnabled = tpl.imRelayEnabled ?: current.imRelayEnabled,
            imRelayWakeAppOnPush = tpl.imRelayWakeAppOnPush ?: current.imRelayWakeAppOnPush,
            imRelayShowContent = tpl.imRelayShowContent ?: current.imRelayShowContent,
            imRelaySkipIfRunning = tpl.imRelaySkipIfRunning ?: current.imRelaySkipIfRunning,
            imRelayWakeOnCall = tpl.imRelayWakeOnCall ?: current.imRelayWakeOnCall,
            imRelayPkgs = nextImRelay,
            memAutoCleanChildOnScreenOff = tpl.memAutoCleanChildOnScreenOff ?: current.memAutoCleanChildOnScreenOff
        )
    }

    /**
     * Exports the current [NoctisConfig] into a clean, readable `noctis_template_v1` JSON
     * that users or AI assistants can inspect and edit directly.
     */
    fun exportCurrentAsReadableTemplate(config: NoctisConfig, name: String = "我的 Noctis 优化配置"): String {
        val root = JSONObject()
        root.put("format", "noctis_template_v1")
        root.put("name", name)
        root.put("mode", "merge")
        root.put("settings", JSONObject().apply {
            put("freezeMethod", config.freezeMethod.name)
            put("smartFreezeScreenOffEnabled", config.smartFreezeScreenOffEnabled)
            put("smartFreezeDelaySeconds", config.smartFreezeDelaySeconds)
            put("bgRestrictScreenOffEnabled", config.bgRestrictScreenOffEnabled)
            put("startBlockerEnabled", config.startBlockerEnabled)
            put("cleanOnTaskRemovedEnabled", config.cleanOnTaskRemovedEnabled)
            put("smartStandbyEnabled", config.smartStandbyEnabled)
            put("sensorOffEnabled", config.sensorOffEnabled)
            put("launchOtherAppEnabled", config.launchOtherAppEnabled)
            put("taskBlurEnabled", config.taskBlurEnabled)
            put("opsReminderEnabled", config.opsReminderEnabled)
            put("imRelayEnabled", config.imRelayEnabled)
            put("imRelayWakeAppOnPush", config.imRelayWakeAppOnPush)
            put("imRelayShowContent", config.imRelayShowContent)
            put("imRelaySkipIfRunning", config.imRelaySkipIfRunning)
            put("imRelayWakeOnCall", config.imRelayWakeOnCall)
        })
        fun putPkgs(key: String, set: Set<UserPkg>) {
            val arr = JSONArray()
            set.sorted().forEach { up ->
                arr.put(if (up.userId == 0) up.packageName else up.toKey())
            }
            root.put(key, arr)
        }
        putPkgs("smartFreeze", config.smartFreezePkgs)
        putPkgs("bgRestrict", config.bgRestrictPkgs)
        putPkgs("startBlock", config.startBlockPkgs)
        putPkgs("taskClean", config.taskRemovalCleanPkgs)
        putPkgs("smartStandby", config.smartStandbyPkgs)
        putPkgs("resident", config.residentPkgs)
        putPkgs("sensorOffOnStart", config.sensorOffModes.filterValues { it == SensorOffMode.ON_START }.keys)
        putPkgs("sensorOffAlways", config.sensorOffModes.filterValues { it == SensorOffMode.ALWAYS }.keys)
        putPkgs("launchOtherAsk", config.launchOtherAppRules.filterValues { it.mode == LaunchOtherAppMode.ASK }.keys)
        putPkgs("launchOtherBlock", config.launchOtherAppRules.filterValues { it.mode == LaunchOtherAppMode.BLOCK_ALL }.keys)
        putPkgs("taskBlur", config.taskBlurPkgs)
        putPkgs("appLock", config.appLockPkgs)
        putPkgs("imRelay", config.imRelayPkgs)

        val depObj = JSONObject()
        config.freezeDependencies.forEach { (k, deps) ->
            if (deps.isNotEmpty()) {
                val arr = JSONArray()
                deps.sorted().forEach { d -> arr.put(if (d.userId == 0) d.packageName else d.toKey()) }
                depObj.put(if (k.userId == 0) k.packageName else k.toKey(), arr)
            }
        }
        root.put("dependencies", depObj)

        val grpArr = JSONArray()
        config.freezeGroups.forEach { g ->
            grpArr.put(JSONObject().apply {
                put("name", g.name)
                put("autoUnfreeze", g.autoUnfreezeTogether)
                val arr = JSONArray()
                g.packages.sorted().forEach { p -> arr.put(if (p.userId == 0) p.packageName else p.toKey()) }
                put("packages", arr)
            })
        }
        root.put("freezeGroups", grpArr)
        return root.toString(2)
    }

    /**
     * Parses either a `noctis_template_v1` AI/human template OR a full `ConfigCodec` JSON.
     * Automatically strips Markdown code fences (```json ... ```) and surrounding AI prose!
     */
    fun parseImportJson(rawText: String): Result<ParsedImportPlan> {
        val cleaned = extractJsonObject(rawText)
            ?: return Result.failure(IllegalArgumentException("未识别到有效的 JSON 对象（请检查大括号是否完整）"))
        return runCatching {
            val obj = JSONObject(cleaned)
            val isTemplate = obj.optString("format").equals("noctis_template_v1", ignoreCase = true) ||
                obj.has("smartFreeze") ||
                obj.has("bgRestrict") ||
                obj.has("startBlock") ||
                obj.has("sensorOffOnStart") ||
                obj.has("imRelay") ||
                obj.has("dependencies")

            if (!isTemplate && (obj.has("schemaVersion") || obj.has("smartFreezePkgs") || obj.has("bgRestrictPkgs"))) {
                return@runCatching ParsedImportPlan.FromFullConfig(ConfigCodec.decodeConfig(cleaned))
            }

            val s = obj.optJSONObject("settings") ?: obj
            fun optBoolOrNull(key: String): Boolean? = if (s.has(key)) s.optBoolean(key) else null
            fun optIntOrNull(key: String): Int? = if (s.has(key)) s.optInt(key) else null
            fun readPkgs(key: String): Set<UserPkg> {
                val arr = obj.optJSONArray(key) ?: return emptySet()
                val out = linkedSetOf<UserPkg>()
                for (i in 0 until arr.length()) {
                    UserPkg.parse(arr.optString(i))?.let { out += it }
                }
                return out
            }

            val deps = linkedMapOf<UserPkg, Set<UserPkg>>()
            obj.optJSONObject("dependencies")?.let { dObj ->
                val keys = dObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val main = UserPkg.parse(k) ?: continue
                    val arr = dObj.optJSONArray(k) ?: continue
                    val set = linkedSetOf<UserPkg>()
                    for (i in 0 until arr.length()) UserPkg.parse(arr.optString(i))?.let { set += it }
                    if (set.isNotEmpty()) deps[main] = set
                }
            }

            val groups = mutableListOf<FreezeGroup>()
            obj.optJSONArray("freezeGroups")?.let { gArr ->
                for (i in 0 until gArr.length()) {
                    val gObj = gArr.optJSONObject(i) ?: continue
                    val name = gObj.optString("name", "导入分组 ${i + 1}").ifBlank { "导入分组 ${i + 1}" }
                    val auto = gObj.optBoolean("autoUnfreeze", true)
                    val pArr = gObj.optJSONArray("packages") ?: gObj.optJSONArray("pkgs") ?: JSONArray()
                    val pkgs = linkedSetOf<UserPkg>()
                    for (j in 0 until pArr.length()) UserPkg.parse(pArr.optString(j))?.let { pkgs += it }
                    if (pkgs.isNotEmpty()) {
                        groups += FreezeGroup(
                            id = "fg_imp_${System.currentTimeMillis()}_$i",
                            name = name,
                            packages = pkgs,
                            autoUnfreezeTogether = auto
                        )
                    }
                }
            }

            val tpl = OptimizationTemplate(
                name = obj.optString("name", "导入的优化方案").ifBlank { "导入的优化方案" },
                mode = obj.optString("mode", "merge").ifBlank { "merge" },
                freezeMethod = if (s.has("freezeMethod")) FreezeMethod.fromName(s.optString("freezeMethod")) else null,
                smartFreezeScreenOffEnabled = optBoolOrNull("smartFreezeScreenOffEnabled"),
                smartFreezeDelaySeconds = optIntOrNull("smartFreezeDelaySeconds")?.coerceAtLeast(0),
                bgRestrictScreenOffEnabled = optBoolOrNull("bgRestrictScreenOffEnabled"),
                startBlockerEnabled = optBoolOrNull("startBlockerEnabled"),
                cleanOnTaskRemovedEnabled = optBoolOrNull("cleanOnTaskRemovedEnabled"),
                smartStandbyEnabled = optBoolOrNull("smartStandbyEnabled"),
                sensorOffEnabled = optBoolOrNull("sensorOffEnabled"),
                launchOtherAppEnabled = optBoolOrNull("launchOtherAppEnabled"),
                taskBlurEnabled = optBoolOrNull("taskBlurEnabled"),
                opsReminderEnabled = optBoolOrNull("opsReminderEnabled"),
                imRelayEnabled = optBoolOrNull("imRelayEnabled"),
                imRelayWakeAppOnPush = optBoolOrNull("imRelayWakeAppOnPush"),
                imRelayShowContent = optBoolOrNull("imRelayShowContent"),
                imRelaySkipIfRunning = optBoolOrNull("imRelaySkipIfRunning"),
                imRelayWakeOnCall = optBoolOrNull("imRelayWakeOnCall"),
                smartFreeze = readPkgs("smartFreeze"),
                bgRestrict = readPkgs("bgRestrict"),
                startBlock = readPkgs("startBlock"),
                taskClean = readPkgs("taskClean"),
                smartStandby = readPkgs("smartStandby"),
                resident = readPkgs("resident"),
                sensorOffOnStart = readPkgs("sensorOffOnStart"),
                sensorOffAlways = readPkgs("sensorOffAlways"),
                launchOtherAsk = readPkgs("launchOtherAsk"),
                launchOtherBlock = readPkgs("launchOtherBlock"),
                taskBlur = readPkgs("taskBlur"),
                appLock = readPkgs("appLock"),
                imRelay = readPkgs("imRelay"),
                dependencies = deps,
                freezeGroups = groups
            )
            ParsedImportPlan.FromTemplate(tpl)
        }
    }

    /**
     * Generates a ready-to-paste prompt for any AI (ChatGPT / Claude / Gemini) containing
     * the exact Noctis JSON template spec + the user's actually installed third-party apps.
     */
    fun buildAiCustomizationPrompt(
        installedThirdParty: List<Pair<String, UserPkg>>, // (label, userPkg)
        currentConfig: NoctisConfig
    ): String = buildString {
        appendLine("你是 Android 省电与隐私优化专家。请根据我手机上已安装的应用清单，帮我生成一份 Noctis 优化配置（严格输出纯 JSON，不要多余解释，方便我直接粘贴导入 Noctis）。")
        appendLine()
        appendLine("### JSON 格式规范（noctis_template_v1）")
        appendLine("```json")
        appendLine(
            """
            {
              "format": "noctis_template_v1",
              "name": "AI 定制省电优化方案",
              "mode": "merge",
              "settings": {
                "freezeMethod": "SUSPEND",
                "smartFreezeScreenOffEnabled": true,
                "bgRestrictScreenOffEnabled": true,
                "startBlockerEnabled": true,
                "sensorOffEnabled": true,
                "launchOtherAppEnabled": true,
                "taskBlurEnabled": true,
                "imRelayEnabled": true,
                "imRelayWakeAppOnPush": false
              },
              "smartFreeze": ["低频/耗电应用包名（双开用 999:包名）"],
              "bgRestrict": ["熄屏强停的后台限制应用包名"],
              "startBlock": ["禁止后台关联自启的应用包名"],
              "smartStandby": ["切后台优雅休眠的乖巧模式包名"],
              "resident": ["需要常驻保护的白名单（如代理/输入法/密码库）"],
              "sensorOffOnStart": ["启动时关传感器防摇一摇开屏广告的包名"],
              "launchOtherAsk": ["跳转其他应用时弹窗询问的包名"],
              "taskBlur": ["多任务卡片模糊防窥的金融/聊天包名"],
              "imRelay": ["开启推送代收（实验性，可能丢消息）的国内 IM 包名"],
              "dependencies": {
                "主应用包名(如 YouTube Morphe / ReVanced)": ["依赖框架包名(如 MicroG RE)"]
              },
              "freezeGroups": [
                { "name": "分组名", "autoUnfreeze": true, "packages": ["包名1", "包名2"] }
              ]
            }
            """.trimIndent()
        )
        appendLine("```")
        appendLine()
        appendLine("### 优化原则")
        appendLine("1. 只使用下方清单里真实存在的包名；双开应用请保留 `999:包名` 前缀。")
        appendLine("2. 代理工具、输入法、密码管理器、核心工具放 `resident`，不要放进 `smartFreeze`。")
        appendLine("3. 购物/外卖/视频/内容类国内 App 重点加入 `sensorOffOnStart`、`startBlock`、`bgRestrict`、`launchOtherAsk`。")
        appendLine("4. 国内 IM（微信/QQ/钉钉/飞书等）可放 `imRelay` + `smartFreeze`，YouTube Morphe / ReVanced 与 MicroG RE 用 `dependencies` 关联。")
        appendLine()
        appendLine("### 当前已配置概览")
        appendLine("- 智能冻结: ${currentConfig.smartFreezePkgs.size} | 后台限制: ${currentConfig.bgRestrictPkgs.size} | 自启拦截: ${currentConfig.startBlockPkgs.size} | 推送代收: ${currentConfig.imRelayPkgs.size}")
        appendLine()
        appendLine("### 我手机上已安装的第三方应用（共 ${installedThirdParty.size} 个）")
        installedThirdParty.forEach { (label, up) ->
            val key = if (up.userId == 0) up.packageName else up.toKey()
            appendLine("- $label ($key)")
        }
    }

    private fun extractJsonObject(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return trimmed.substring(start, end + 1)
    }
}
