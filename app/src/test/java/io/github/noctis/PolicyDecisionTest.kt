package io.github.noctis

import io.github.noctis.model.AccessibilityHideMode
import io.github.noctis.model.AppLockMethod
import io.github.noctis.model.FreezeGroup
import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.LaunchOtherAppMode
import io.github.noctis.model.LaunchOtherAppRule
import io.github.noctis.model.PinHasher
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.PrivacyCheatEntry
import io.github.noctis.model.ProfileAction
import io.github.noctis.model.ProfileRule
import io.github.noctis.model.ProfileTrigger
import io.github.noctis.model.SensitiveOps
import io.github.noctis.model.SensorOffMode
import io.github.noctis.model.TrampolineRule
import io.github.noctis.model.UserPkg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyDecisionTest {

    private val wechat0 = UserPkg(0, "com.tencent.mm")
    private val wechat999 = UserPkg(999, "com.tencent.mm")
    private val fladder = UserPkg(0, "nl.jknaapen.fladder")
    private val keepass = UserPkg(0, "keepass2android.keepass2android")
    private val taobao = UserPkg(0, "com.taobao.taobao")
    private val zhihu = UserPkg(0, "com.zhihu.android")
    private val systemUi = UserPkg(0, "com.android.systemui")

    @Test
    fun screenOffFreezeRespectsResidentForegroundAudioNotificationAndCoreProtection() {
        val cfg = NoctisConfig(
            smartFreezeScreenOffEnabled = true,
            smartFreezeSkipForeground = true,
            smartFreezeSkipAudio = true,
            smartFreezeSkipNotification = true,
            smartFreezePkgs = setOf(wechat0, wechat999, fladder, keepass, taobao, zhihu, systemUi),
            residentPkgs = setOf(keepass)
        )
        assertEquals(
            listOf(taobao, wechat999),
            PolicyEngine.packagesToFreezeOnScreenOff(cfg, wechat0, setOf(fladder), setOf(zhihu))
        )
        // When smartFreezeSkipForeground is false, foreground app is included
        val allowFg = cfg.copy(smartFreezeSkipForeground = false)
        assertTrue(wechat0 in PolicyEngine.packagesToFreezeOnScreenOff(allowFg, wechat0, setOf(fladder), setOf(zhihu)))
    }

    @Test
    fun taskRemovalSmartFreezeRespectsAudioAndNotificationSkipFlags() {
        val cfg = NoctisConfig(
            smartFreezeOnTaskRemovedEnabled = true,
            smartFreezeSkipAudio = true,
            smartFreezeSkipNotification = true,
            smartFreezePkgs = setOf(taobao, fladder, zhihu, keepass),
            residentPkgs = setOf(keepass)
        )
        assertTrue(PolicyEngine.shouldFreezeOnTaskRemoved(cfg, taobao, emptySet()))
        assertFalse(PolicyEngine.shouldFreezeOnTaskRemoved(cfg, fladder, audioFocusPkgs = setOf(fladder)))
        assertFalse(PolicyEngine.shouldFreezeOnTaskRemoved(cfg, zhihu, emptySet(), activeNotificationPkgs = setOf(zhihu)))
        assertFalse(PolicyEngine.shouldFreezeOnTaskRemoved(cfg, keepass, emptySet()))
    }

    @Test
    fun bgRestrictRespectsAllFourSkipFlags() {
        val cfg = NoctisConfig(
            bgRestrictScreenOffEnabled = true,
            bgSkipForeground = true,
            bgSkipAudioFocus = true,
            bgSkipNotification = true,
            bgSkipRecentTask = true,
            bgRestrictPkgs = setOf(wechat0, fladder, taobao, zhihu, wechat999)
        )
        val targets = PolicyEngine.packagesToForceStopOnScreenOff(
            config = cfg,
            runningPkgs = null,
            foreground = wechat0,
            audioFocusPkgs = setOf(fladder),
            activeNotificationPkgs = setOf(taobao),
            recentTaskPkgs = setOf(zhihu)
        )
        assertEquals(listOf(wechat999), targets)
    }

    @Test
    fun taskRemovalCleanUsesStrictIndependentListSkipFlagsAndMultiTaskGuards() {
        val cfg = NoctisConfig(
            cleanOnTaskRemovedEnabled = true,
            taskRemovalCleanPkgs = setOf(taobao, zhihu, fladder, wechat0),
            bgRestrictPkgs = setOf(wechat999),
            taskRemovalSkipNotification = true,
            taskRemovalSkipAudio = true,
            taskRemovalSkipVpn = true
        )
        // Strictly independent list: wechat999 in bgRestrictPkgs is NOT cleaned
        assertFalse(PolicyEngine.shouldForceStopOnTaskRemoved(cfg, wechat999, emptySet()))
        // Even if taskRemovalCleanPkgs is empty, NEVER falls back to bgRestrictPkgs
        val emptyTaskCfg = cfg.copy(taskRemovalCleanPkgs = emptySet())
        assertFalse(PolicyEngine.shouldForceStopOnTaskRemoved(emptyTaskCfg, wechat999, emptySet()))

        assertTrue(PolicyEngine.shouldForceStopOnTaskRemoved(cfg, taobao, emptySet()))
        // Protects foreground & remaining multi-task cards (e.g. swiping Mini Program does not kill main WeChat)
        assertFalse(PolicyEngine.shouldForceStopOnTaskRemoved(cfg, wechat0, emptySet(), foreground = wechat0))
        assertFalse(PolicyEngine.shouldForceStopOnTaskRemoved(cfg, wechat0, emptySet(), remainingTaskPkgs = setOf(wechat0)))
        // Skips audio, notification, VPN
        assertFalse(PolicyEngine.shouldForceStopOnTaskRemoved(cfg, fladder, audioFocusPkgs = setOf(fladder)))
        assertFalse(PolicyEngine.shouldForceStopOnTaskRemoved(cfg, zhihu, emptySet(), activeNotificationPkgs = setOf(zhihu)))
        assertFalse(PolicyEngine.shouldForceStopOnTaskRemoved(cfg, taobao, emptySet(), emptySet(), activeVpnPkgs = setOf(taobao.packageName)))
    }

    @Test
    fun enableOnLaunchMatchesSmartFreezeAndExplicitList() {
        val cfg = NoctisConfig(
            enableOnLaunchEnabled = true,
            smartFreezePkgs = setOf(wechat999),
            enableOnLaunchPkgs = setOf(taobao)
        )
        assertTrue(PolicyEngine.shouldUnfreezeOnLaunch(cfg, wechat999))
        assertTrue(PolicyEngine.shouldUnfreezeOnLaunch(cfg, taobao))
        assertFalse(PolicyEngine.shouldUnfreezeOnLaunch(cfg, wechat0))
    }

    @Test
    fun startBlockerGuardsSelfCallPushForegroundCustomRulesAndSmartStandby() {
        val cfg = NoctisConfig(
            startBlockerEnabled = true,
            startBlockPkgs = setOf(taobao, keepass),
            startRules = listOf("ALLOW com.taobao.taobao/.PushService", "BLOCK com.zhihu.android/*"),
            residentPkgs = setOf(keepass),
            smartStandbyEnabled = true,
            standbyBlockBgServiceStart = true,
            smartStandbyPkgs = setOf(fladder)
        )
        assertTrue(PolicyEngine.shouldBlockBackgroundStart(cfg, taobao, 10200, 10300, wechat0, "com.taobao.WAKE"))
        assertFalse(PolicyEngine.shouldBlockBackgroundStart(cfg, taobao, 10200, 10300, wechat0, null, componentName = ".PushService", isService = true))
        assertTrue(PolicyEngine.shouldBlockBackgroundStart(cfg, zhihu, 10200, 10301, wechat0, "WAKE", isService = false))
        // SmartStandby blocks background service starts even if not in startBlockPkgs
        assertTrue(PolicyEngine.shouldBlockBackgroundStart(cfg, fladder, 10200, 10302, wechat0, null, isService = true))
        assertFalse(PolicyEngine.shouldBlockBackgroundStart(cfg, taobao, 10300, 10300, wechat0, "com.taobao.WAKE"))
        assertFalse(PolicyEngine.shouldBlockBackgroundStart(cfg, taobao, 10100, 10300, wechat0, "com.google.android.c2dm.intent.RECEIVE"))
        assertFalse(PolicyEngine.shouldBlockBackgroundStart(cfg, keepass, 10200, 10400, wechat0, "android.intent.action.BOOT_COMPLETED"))
    }

    @Test
    fun appLockSupportsPinSystemTimeAndWhitelistComponents() {
        val hash = PinHasher.hashPin("2468")
        assertTrue(PinHasher.verify("2468", hash))
        assertFalse(PinHasher.verify("1111", hash))
        assertEquals(4, PinHasher.currentTimePassword().length)

        val cfg = NoctisConfig(
            appLockEnabled = true,
            appLockMethod = AppLockMethod.PIN,
            appLockPinHash = hash,
            appLockWhitelistComponents = setOf("com.tencent.mm/.ScanUI"),
            appLockPkgs = setOf(wechat0)
        )
        assertTrue(PolicyEngine.shouldRequireAppLock(cfg, wechat0, ".MainUI", unlockedUntilMs = 1000L, nowMs = 2000L))
        assertFalse(PolicyEngine.shouldRequireAppLock(cfg, wechat0, ".ScanUI", unlockedUntilMs = 0L, nowMs = 2000L))
        assertFalse(PolicyEngine.shouldRequireAppLock(cfg, wechat0, ".MainUI", unlockedUntilMs = 5000L, nowMs = 2000L))
        assertFalse(PolicyEngine.shouldRequireAppLock(cfg, taobao, ".MainUI", unlockedUntilMs = 0L, nowMs = 2000L))

        // SYSTEM method works without a PIN hash
        val sysCfg = NoctisConfig(appLockEnabled = true, appLockMethod = AppLockMethod.SYSTEM, appLockPinHash = "", appLockPkgs = setOf(wechat0))
        assertTrue(PolicyEngine.shouldRequireAppLock(sysCfg, wechat0, ".MainUI", unlockedUntilMs = 0L, nowMs = 2000L))
    }

    @Test
    fun launchOtherAppFourModesAndSensorOffThreeModesWorkAsExpected() {
        val cfg = NoctisConfig(
            trampolineEnabled = true,
            trampolineRules = listOf(TrampolineRule("1", "com.zhihu.android", ".SplashActivity", "com.zhihu.android", "com.zhihu.android.MainActivity", true)),
            launchOtherAppEnabled = true,
            launchOtherAppRules = mapOf(
                zhihu to LaunchOtherAppRule(LaunchOtherAppMode.ASK, setOf("com.tencent.mm")),
                taobao to LaunchOtherAppRule(LaunchOtherAppMode.ALLOW_WHITELIST, setOf("com.eg.android.AlipayGphone")),
                fladder to LaunchOtherAppRule(LaunchOtherAppMode.BLOCK_ALL)
            ),
            wakelockBlockerEnabled = true,
            blockedWakelocks = setOf("com.taobao.taobao|PushLock", "com.zhihu.android|*"),
            shortcutCleanerEnabled = true,
            hiddenShortcuts = setOf("com.taobao.taobao|ad_scan"),
            sensorOffEnabled = true,
            sensorOffModes = mapOf(
                zhihu to SensorOffMode.ON_START,
                taobao to SensorOffMode.ALWAYS
            ),
            profileEnabled = true,
            profileRules = listOf(ProfileRule("p1", "StopTaobao", true, ProfileTrigger.TASK_REMOVED, "com.taobao.taobao", 0, ProfileAction.FORCE_STOP, "0:com.taobao.taobao"))
        )

        assertNotNull(PolicyEngine.findTrampolineTarget(cfg, "com.zhihu.android", "com.zhihu.android.SplashActivity"))
        assertNull(PolicyEngine.findTrampolineTarget(cfg, "com.taobao.taobao", "com.taobao.Main"))

        // LaunchOtherApp 4 modes
        assertEquals(PolicyEngine.LaunchOtherDecision.ASK, PolicyEngine.evaluateLaunchOtherApp(cfg, zhihu, "com.taobao.taobao"))
        assertEquals(PolicyEngine.LaunchOtherDecision.ALLOW, PolicyEngine.evaluateLaunchOtherApp(cfg, zhihu, "com.tencent.mm"))
        assertEquals(PolicyEngine.LaunchOtherDecision.ALLOW, PolicyEngine.evaluateLaunchOtherApp(cfg, taobao, "com.eg.android.AlipayGphone"))
        assertEquals(PolicyEngine.LaunchOtherDecision.BLOCK, PolicyEngine.evaluateLaunchOtherApp(cfg, taobao, "com.zhihu.android"))
        assertEquals(PolicyEngine.LaunchOtherDecision.BLOCK, PolicyEngine.evaluateLaunchOtherApp(cfg, fladder, "com.taobao.taobao"))
        assertEquals(PolicyEngine.LaunchOtherDecision.ALLOW, PolicyEngine.evaluateLaunchOtherApp(cfg, zhihu, "com.zhihu.android"))

        // WakeLock & Shortcut
        assertTrue(PolicyEngine.shouldBlockWakeLock(cfg, "com.taobao.taobao", "PushLock"))
        assertTrue(PolicyEngine.shouldBlockWakeLock(cfg, "com.zhihu.android", "AnyTag"))
        assertFalse(PolicyEngine.shouldBlockWakeLock(cfg, "com.taobao.taobao", "OtherLock"))
        assertTrue(PolicyEngine.shouldHideShortcut(cfg, "com.taobao.taobao", "ad_scan"))
        assertFalse(PolicyEngine.shouldHideShortcut(cfg, "com.taobao.taobao", "normal"))

        // SensorOff 3 modes
        assertTrue(PolicyEngine.shouldBlockSensorOp(cfg, taobao, SensitiveOps.OP_CAMERA, foreground = wechat0))
        assertTrue(PolicyEngine.shouldBlockSensorOp(cfg, zhihu, SensitiveOps.OP_CAMERA, foreground = zhihu))
        assertFalse(PolicyEngine.shouldBlockSensorOp(cfg, zhihu, SensitiveOps.OP_CAMERA, foreground = wechat0))
        assertFalse(PolicyEngine.shouldBlockSensorOp(cfg, zhihu, SensitiveOps.OP_READ_CLIPBOARD, foreground = zhihu))

        assertEquals(1, PolicyEngine.matchingProfileRules(cfg, ProfileTrigger.TASK_REMOVED, "com.taobao.taobao").size)
        assertEquals(0, PolicyEngine.matchingProfileRules(cfg, ProfileTrigger.TASK_REMOVED, "com.zhihu.android").size)
    }

    @Test
    fun oneKeyBoostOnlyTargetsBgRestrictAndProtectsCriticalActiveServices() {
        val termux = UserPkg(0, "com.termux")
        val clash = UserPkg(0, "com.finalpi.clashformagisk")
        val gkd = UserPkg(0, "li.songe.gkd")
        val cfg = NoctisConfig(
            bgRestrictPkgs = setOf(taobao, zhihu, keepass, termux),
            residentPkgs = setOf(keepass)
        )
        val running = setOf(taobao, zhihu, keepass, termux, clash, gkd)
        val activeProtected = setOf("com.zhihu.android", "li.songe.gkd")

        val targets = PolicyEngine.packagesForOneKeyBoost(cfg, running, activeProtected)
        assertEquals(listOf(taobao), targets)
    }

    @Test
    fun bgRestrictRespectsSmartFreezeForegroundProtectionAndRunningFilter() {
        val cfg = NoctisConfig(
            smartFreezeScreenOffEnabled = true,
            smartFreezeSkipForeground = true,
            smartFreezePkgs = setOf(wechat0, taobao),
            bgRestrictScreenOffEnabled = true,
            bgSkipForeground = false,
            protectForeground = false,
            bgRestrictPkgs = setOf(wechat0, taobao, zhihu)
        )
        // Even if bgSkipForeground=false, foreground WeChat protected by smartFreezeSkipForeground must NOT be force-stopped,
        // and non-running zhihu must NOT be force-stopped when runningPkgs is provided.
        val targets = PolicyEngine.packagesToForceStopOnScreenOff(
            config = cfg,
            runningPkgs = setOf(wechat0, taobao),
            foreground = wechat0,
            audioFocusPkgs = emptySet()
        )
        assertEquals(listOf(taobao), targets)
    }

    @Test
    fun filterActiveToFreezeSkipsAlreadyFrozenAndProtectedPackages() {
        val candidates = listOf(wechat0, wechat999, taobao, zhihu, systemUi)
        val alreadyFrozen = setOf(wechat0, wechat999, zhihu)
        val activeOnly = PolicyEngine.filterActiveToFreeze(candidates, alreadyFrozen)
        assertEquals(listOf(taobao), activeOnly)
    }

    @Test
    fun smartWakeExposesBusinessIntentsButNeverLauncherIcons() {
        val cfg = NoctisConfig(
            enableOnLaunchEnabled = true,
            smartFreezePkgs = setOf(wechat0, taobao)
        )
        // Launcher icon enumeration MUST NEVER see frozen apps
        assertFalse(
            PolicyEngine.shouldExposeDisabledForIntentQuery(
                config = cfg,
                action = "android.intent.action.MAIN",
                categories = setOf("android.intent.category.LAUNCHER"),
                scheme = null,
                explicitPkg = null
            )
        )
        assertFalse(
            PolicyEngine.shouldExposeDisabledForIntentQuery(
                config = cfg,
                action = "android.intent.action.MAIN",
                categories = setOf("android.intent.category.LAUNCHER"),
                scheme = null,
                explicitPkg = "com.tencent.mm"
            )
        )
        assertFalse(
            PolicyEngine.shouldExposeDisabledForIntentQuery(
                config = cfg,
                action = "android.intent.action.MAIN",
                categories = setOf("android.intent.category.INFO"),
                scheme = null,
                explicitPkg = "com.tencent.mm"
            )
        )
        // LauncherAppsService.getHiddenAppActivityInfo synthetic placeholder MUST NEVER be exposed
        assertFalse(
            PolicyEngine.shouldExposeDisabledForIntentQuery(
                config = cfg,
                action = null,
                categories = null,
                scheme = null,
                explicitPkg = "com.tencent.mm",
                componentClass = "android.app.AppDetailsActivity"
            )
        )
        // Bare package-only probe without action/component/scheme MUST NOT leak disabled activities
        assertFalse(
            PolicyEngine.shouldExposeDisabledForIntentQuery(
                config = cfg,
                action = null,
                categories = null,
                scheme = null,
                explicitPkg = "com.tencent.mm",
                componentClass = null
            )
        )
        // Deep links (payment/login schemes), share sheets, and explicit business probes MUST see frozen apps
        assertTrue(
            PolicyEngine.shouldExposeDisabledForIntentQuery(
                config = cfg,
                action = "android.intent.action.VIEW",
                categories = null,
                scheme = "weixin",
                explicitPkg = null
            )
        )
        assertTrue(
            PolicyEngine.shouldExposeDisabledForIntentQuery(
                config = cfg,
                action = "android.intent.action.SEND",
                categories = null,
                scheme = null,
                explicitPkg = null
            )
        )
        assertTrue(
            PolicyEngine.shouldExposeDisabledForIntentQuery(
                config = cfg,
                action = "android.intent.action.VIEW",
                categories = null,
                scheme = null,
                explicitPkg = "com.tencent.mm"
            )
        )
        assertTrue(
            PolicyEngine.shouldExposeDisabledForIntentQuery(
                config = cfg,
                action = null,
                categories = null,
                scheme = null,
                explicitPkg = "com.tencent.mm",
                componentClass = "com.tencent.mm.plugin.base.stub.WXPayEntryActivity"
            )
        )
        // Disabled master switch returns false for everything
        val disabledCfg = cfg.copy(enableOnLaunchEnabled = false)
        assertFalse(
            PolicyEngine.shouldExposeDisabledForIntentQuery(
                config = disabledCfg,
                action = "android.intent.action.VIEW",
                categories = null,
                scheme = "weixin",
                explicitPkg = null
            )
        )
    }

    @Test
    fun defaultFreezeMethodIsSuspendAndDependenciesAutoUnfreezeAndStayProtected() {
        assertEquals(FreezeMethod.SUSPEND, NoctisConfig().freezeMethod)

        val ytRevanced = UserPkg(0, "app.revanced.android.youtube")
        val microG = UserPkg(0, "app.revanced.android.gms")
        val ytMusic = UserPkg(0, "app.revanced.android.apps.youtube.music")
        val ytMorphe = UserPkg(0, "app.morphe.android.youtube")
        val ytMusicMorphe = UserPkg(0, "app.morphe.android.apps.youtube.music")
        val morpheMicroG = UserPkg(0, "app.morphe.android.gms")
        val morpheManager = UserPkg(0, "app.morphe.manager")

        // Auto-detect ReVanced -> microG pairs
        val detected = PolicyEngine.autoDetectFreezeDependencies(listOf(ytRevanced, ytMusic, microG, wechat0))
        assertEquals(setOf(microG), detected[ytRevanced])
        assertEquals(setOf(microG), detected[ytMusic])
        assertNull(detected[wechat0])

        // Auto-detect YouTube Morphe + MicroG RE v8+ (app.morphe.android.gms)
        val detectedMorpheV8 = PolicyEngine.autoDetectFreezeDependencies(
            listOf(ytMorphe, ytMusicMorphe, morpheMicroG, morpheManager, wechat0)
        )
        assertEquals(setOf(morpheMicroG), detectedMorpheV8[ytMorphe])
        assertEquals(setOf(morpheMicroG), detectedMorpheV8[ytMusicMorphe])
        assertNull(detectedMorpheV8[morpheMicroG])
        assertNull(detectedMorpheV8[morpheManager])

        // Auto-detect YouTube Morphe + MicroG RE v7.x (app.revanced.android.gms)
        val detectedMorpheV7 = PolicyEngine.autoDetectFreezeDependencies(listOf(ytMorphe, microG, wechat0))
        assertEquals(setOf(microG), detectedMorpheV7[ytMorphe])
        assertNull(detectedMorpheV7[microG])

        // Both installed: Morphe prefers app.morphe.android.gms, ReVanced prefers app.revanced.android.gms
        val detectedBoth = PolicyEngine.autoDetectFreezeDependencies(
            listOf(ytMorphe, ytRevanced, morpheMicroG, microG)
        )
        assertEquals(setOf(morpheMicroG), detectedBoth[ytMorphe])
        assertEquals(setOf(microG), detectedBoth[ytRevanced])

        val cfg = NoctisConfig(
            smartFreezeScreenOffEnabled = true,
            smartFreezeSkipAudio = true,
            smartFreezePkgs = setOf(ytRevanced, microG, taobao),
            freezeDependencies = mapOf(ytRevanced to setOf(microG)),
            freezeGroups = listOf(FreezeGroup("g1", "影音", setOf(ytRevanced, ytMusic), autoUnfreezeTogether = true))
        )

        // Transitive dependencies + group siblings resolve without cycles
        val deps = PolicyEngine.dependenciesToUnfreezeWith(cfg, ytRevanced)
        assertTrue(microG in deps)
        assertTrue(ytMusic in deps)
        assertFalse(ytRevanced in deps)

        // While ytRevanced is playing audio, microG must NOT be frozen on screen off
        val screenOffTargets = PolicyEngine.packagesToFreezeOnScreenOff(
            config = cfg,
            foreground = null,
            audioFocusPkgs = setOf(ytRevanced)
        )
        assertEquals(listOf(taobao), screenOffTargets)

        // Managed freeze package & background process hosting guard for SUSPEND zero-RAM enforcement
        assertTrue(PolicyEngine.isManagedFreezePackage(cfg, ytRevanced))
        assertTrue(PolicyEngine.isManagedFreezePackage(cfg, microG))
        assertFalse(PolicyEngine.isManagedFreezePackage(cfg, systemUi))
        assertFalse(PolicyEngine.isManagedFreezePackage(cfg.copy(residentPkgs = setOf(taobao)), taobao))

        assertFalse(PolicyEngine.isBackgroundProcessHostingType("activity"))
        assertFalse(PolicyEngine.isBackgroundProcessHostingType("top-activity"))
        assertFalse(PolicyEngine.isBackgroundProcessHostingType("next-top-activity"))
        assertFalse(PolicyEngine.isBackgroundProcessHostingType(null))
        assertTrue(PolicyEngine.isBackgroundProcessHostingType("broadcast"))
        assertTrue(PolicyEngine.isBackgroundProcessHostingType("service"))
        assertTrue(PolicyEngine.isBackgroundProcessHostingType("content provider"))
        assertTrue(PolicyEngine.isBackgroundProcessHostingType("restart"))
        assertTrue(PolicyEngine.isBackgroundProcessHostingType("backup"))
    }

    @Test
    fun domesticImRelayExemptsVendorPushAndTriggersPushWake() {
        val qq = UserPkg(0, "com.tencent.mobileqq")
        val cfg = NoctisConfig(
            startBlockerEnabled = true,
            startBlockPkgs = setOf(wechat0, qq),
            imRelayEnabled = true,
            imRelayPushWakeEnabled = true,
            imRelayPkgs = setOf(wechat0)
        )

        // MiPush / HMS / Heytap / PushService for WeChat are exempted from StartBlock & trigger wake
        assertTrue(PolicyEngine.shouldWakeForImRelayPush(cfg, wechat0, "com.xiaomi.mipush.RECEIVE_MESSAGE", null))
        assertTrue(PolicyEngine.shouldWakeForImRelayPush(cfg, wechat0, null, "com.huawei.hms.push.HmsMessageService"))
        assertFalse(PolicyEngine.shouldBlockBackgroundStart(cfg, wechat0, 10100, 10200, taobao, "com.xiaomi.mipush.RECEIVE_MESSAGE"))

        // Non-push random wakeup for WeChat is still blocked
        assertFalse(PolicyEngine.shouldWakeForImRelayPush(cfg, wechat0, "com.tencent.mm.RANDOM_AD_WAKE", ".AdService"))
        assertTrue(PolicyEngine.shouldBlockBackgroundStart(cfg, wechat0, 10100, 10200, taobao, "com.tencent.mm.RANDOM_AD_WAKE"))

        // Non-relay app (QQ not in imRelayPkgs) does NOT wake
        assertFalse(PolicyEngine.shouldWakeForImRelayPush(cfg, qq, "com.xiaomi.mipush.RECEIVE_MESSAGE", null))

        // Thanox-style broadcast action matching & payload parsing
        assertTrue(PolicyEngine.isPushDelegateBroadcastAction("com.google.android.c2dm.intent.RECEIVE"))
        assertTrue(PolicyEngine.isPushDelegateBroadcastAction("com.xiaomi.mipush.RECEIVE_MESSAGE"))
        assertFalse(PolicyEngine.isPushDelegateBroadcastAction("android.intent.action.SCREEN_OFF"))

        // WeChat FCM payload parsing ("Sender: Message")
        val wxParsed = PolicyEngine.parsePushPayload("com.tencent.mm", mapOf("alert" to "张三: 今晚一起吃饭吗", "badge" to "2"))
        assertEquals("微信 · 张三", wxParsed.title)
        assertEquals("今晚一起吃饭吗", wxParsed.content)
        assertEquals(2, wxParsed.badgeCount)
        assertFalse(wxParsed.isCallSignal)

        // WeChat incoming voice/video call detection
        val wxCall = PolicyEngine.parsePushPayload("com.tencent.mm", mapOf("alert" to "李四邀请你语音通话"))
        assertTrue(wxCall.isCallSignal)

        // Encrypted / empty FCM payload fallback
        val emptyParsed = PolicyEngine.parsePushPayload("com.tencent.mobileqq", emptyMap())
        assertEquals("QQ", emptyParsed.title)
        assertEquals("收到一条新消息", emptyParsed.content)
    }

    @Test
    fun smartStandbyRespectsVisibleWindowsKeepRulesAndSelfBackgroundServices() {
        val cfg = NoctisConfig(
            smartStandbyEnabled = true,
            standbyBlockBgServiceStart = true,
            standbyBypassNotification = true,
            standbyBypassVisibleWindow = true,
            standbyOnScreenOff = true,
            standbyRules = listOf("KEEP com.taobao.taobao/.PushService", "KEEP nl.jknaapen.fladder/*"),
            smartStandbyPkgs = setOf(taobao, zhihu, fladder)
        )
        // Visible floating window / PiP bypasses standby
        assertFalse(
            PolicyEngine.shouldStandbyPackage(
                config = cfg,
                target = zhihu,
                foreground = wechat0,
                audioFocusPkgs = emptySet(),
                activeNotificationPkgs = emptySet(),
                visibleWindowPkgs = setOf(zhihu)
            )
        )
        // Without visible window/notif/audio/fg, standby triggers
        assertTrue(
            PolicyEngine.shouldStandbyPackage(
                config = cfg,
                target = taobao,
                foreground = wechat0,
                audioFocusPkgs = emptySet(),
                activeNotificationPkgs = emptySet(),
                visibleWindowPkgs = setOf(zhihu)
            )
        )
        // Screen-off sweep respects standbyOnScreenOff toggle (sorted lexicographically by userId:packageName)
        assertEquals(listOf(taobao, fladder), PolicyEngine.packagesToStandby(cfg, wechat0, emptySet(), emptySet(), setOf(zhihu)))
        assertEquals(emptyList<UserPkg>(), PolicyEngine.packagesToStandby(cfg.copy(standbyOnScreenOff = false), wechat0, emptySet()))

        // Self-restarted background services ARE blocked when app is NOT foreground, unless matched by KEEP rule
        assertTrue(PolicyEngine.shouldBlockStandbyBgServiceStart(cfg, taobao, foreground = wechat0, action = null, componentName = "com.taobao.taobao.AdKeepAliveService"))
        assertFalse(PolicyEngine.shouldBlockStandbyBgServiceStart(cfg, taobao, foreground = wechat0, action = null, componentName = "com.taobao.taobao.PushService"))
        assertFalse(PolicyEngine.shouldBlockStandbyBgServiceStart(cfg, fladder, foreground = wechat0, action = null, componentName = "nl.jknaapen.fladder.MediaService"))
        // Foreground app is NEVER blocked from starting its own services
        assertFalse(PolicyEngine.shouldBlockStandbyBgServiceStart(cfg, taobao, foreground = taobao, action = null, componentName = "com.taobao.taobao.AdKeepAliveService"))
    }

    @Test
    fun recentTaskModeIsThreeStateMutuallyExclusive() {
        var cfg = NoctisConfig()
        assertEquals(PolicyEngine.RecentTaskExcludeMode.DEFAULT, PolicyEngine.getRecentTaskMode(cfg, wechat0))

        cfg = PolicyEngine.withRecentTaskMode(cfg, wechat0, PolicyEngine.RecentTaskExcludeMode.EXCLUDE)
        assertEquals(PolicyEngine.RecentTaskExcludeMode.EXCLUDE, PolicyEngine.getRecentTaskMode(cfg, wechat0))
        assertTrue(wechat0 in cfg.recentForceExcludePkgs)
        assertFalse(wechat0 in cfg.recentForceIncludePkgs)

        // Switching directly to INCLUDE automatically clears EXCLUDE
        cfg = PolicyEngine.withRecentTaskMode(cfg, wechat0, PolicyEngine.RecentTaskExcludeMode.INCLUDE)
        assertEquals(PolicyEngine.RecentTaskExcludeMode.INCLUDE, PolicyEngine.getRecentTaskMode(cfg, wechat0))
        assertFalse(wechat0 in cfg.recentForceExcludePkgs)
        assertTrue(wechat0 in cfg.recentForceIncludePkgs)

        cfg = PolicyEngine.withRecentTaskMode(cfg, wechat0, PolicyEngine.RecentTaskExcludeMode.DEFAULT)
        assertFalse(wechat0 in cfg.recentForceExcludePkgs)
        assertFalse(wechat0 in cfg.recentForceIncludePkgs)
    }

    @Test
    fun accessibilityHidePolicyExemptsProvidersAndSupportsPerAppOverrides() {
        val raw = "com.carriez.flutter_hbb/com.carriez.flutter_hbb.InputService:" +
            "li.songe.gkd/com.google.android.accessibility.selecttospeak.SelectToSpeakServiceCompanion:" +
            "net.dinglisch.android.taskerm/net.dinglisch.android.taskerm.MyAccessibilityService:" +
            "org.autojs.autojs6/org.autojs.autojs.core.accessibility.AccessibilityServiceUsher"
        val enabledPkgs = PolicyEngine.parseEnabledAccessibilityPackages(raw)
        assertEquals(
            setOf("com.carriez.flutter_hbb", "li.songe.gkd", "net.dinglisch.android.taskerm", "org.autojs.autojs6"),
            enabledPkgs
        )

        val bankApp = UserPkg(0, "cmb.pb")
        val gkdApp = UserPkg(0, "li.songe.gkd")
        val allowApp = UserPkg(0, "com.tools.helper")
        val cfg = NoctisConfig(
            privacyCheatEnabled = true,
            globalAccessibilityHideMode = AccessibilityHideMode.HIDE_LIST_ONLY,
            privacyCheats = mapOf(
                bankApp to PrivacyCheatEntry(hideAccessibilityMode = AccessibilityHideMode.HIDE_COMPLETELY),
                allowApp to PrivacyCheatEntry(hideAccessibilityMode = AccessibilityHideMode.ALLOW_EXPLICIT)
            )
        )

        // Ordinary third-party app inherits global HIDE_LIST_ONLY
        assertEquals(
            AccessibilityHideMode.HIDE_LIST_ONLY,
            PolicyEngine.resolveAccessibilityHideMode(cfg, taobao, isCallerSystemApp = false, enabledA11yServicePkgs = enabledPkgs)
        )
        // Per-app HIDE_COMPLETELY overrides global HIDE_LIST_ONLY
        assertEquals(
            AccessibilityHideMode.HIDE_COMPLETELY,
            PolicyEngine.resolveAccessibilityHideMode(cfg, bankApp, isCallerSystemApp = false, enabledA11yServicePkgs = enabledPkgs)
        )
        // Per-app ALLOW_EXPLICIT bypasses global hiding cleanly
        assertEquals(
            AccessibilityHideMode.OFF,
            PolicyEngine.resolveAccessibilityHideMode(cfg, allowApp, isCallerSystemApp = false, enabledA11yServicePkgs = enabledPkgs)
        )
        // Enabled accessibility service owners (e.g. GKD) are automatically exempted from global hiding
        assertEquals(
            AccessibilityHideMode.OFF,
            PolicyEngine.resolveAccessibilityHideMode(cfg, gkdApp, isCallerSystemApp = false, enabledA11yServicePkgs = enabledPkgs)
        )
        // System apps and core packages are automatically exempted from global hiding
        assertEquals(
            AccessibilityHideMode.OFF,
            PolicyEngine.resolveAccessibilityHideMode(cfg, UserPkg(0, "com.google.android.gms"), isCallerSystemApp = true, enabledA11yServicePkgs = enabledPkgs)
        )
        assertEquals(
            AccessibilityHideMode.OFF,
            PolicyEngine.resolveAccessibilityHideMode(cfg, systemUi, isCallerSystemApp = false, enabledA11yServicePkgs = enabledPkgs)
        )
        // Turning off master privacyCheatEnabled disables all hiding immediately
        assertEquals(
            AccessibilityHideMode.OFF,
            PolicyEngine.resolveAccessibilityHideMode(cfg.copy(privacyCheatEnabled = false), bankApp, isCallerSystemApp = false, enabledA11yServicePkgs = enabledPkgs)
        )
    }

    @Test
    fun suspendKeepIconColorMasksOnlyManagedPackagesForLaunchers() {
        val cfgOff = NoctisConfig(
            suspendKeepIconColorEnabled = false,
            smartFreezePkgs = setOf(taobao)
        )
        assertFalse(PolicyEngine.shouldMaskSuspendedForLauncher(cfgOff, taobao, "com.teslacoilsw.launcher"))

        val cfgOn = NoctisConfig(
            suspendKeepIconColorEnabled = true,
            smartFreezePkgs = setOf(taobao),
            freezeDependencies = mapOf(taobao to setOf(zhihu)),
            residentPkgs = setOf(wechat0)
        )
        // Third-party launcher (Nova) & system launcher see full color for managed freeze apps & dependencies
        assertTrue(PolicyEngine.shouldMaskSuspendedForLauncher(cfgOn, taobao, "com.teslacoilsw.launcher"))
        assertTrue(PolicyEngine.shouldMaskSuspendedForLauncher(cfgOn, zhihu, "com.google.android.apps.nexuslauncher"))
        assertTrue(PolicyEngine.shouldMaskSuspendedForLauncher(cfgOn, taobao, null))

        // Unmanaged app (e.g. Digital Wellbeing suspended) and resident/core apps are never masked
        assertFalse(PolicyEngine.shouldMaskSuspendedForLauncher(cfgOn, fladder, "com.teslacoilsw.launcher"))
        assertFalse(PolicyEngine.shouldMaskSuspendedForLauncher(cfgOn, wechat0, "com.teslacoilsw.launcher"))

        // Noctis itself, Android Settings, and android always observe real suspended state
        assertFalse(PolicyEngine.shouldMaskSuspendedForLauncher(cfgOn, taobao, PolicyEngine.SELF_PACKAGE))
        assertFalse(PolicyEngine.shouldMaskSuspendedForLauncher(cfgOn, taobao, "com.android.settings"))
        assertFalse(PolicyEngine.shouldMaskSuspendedForLauncher(cfgOn, taobao, "android"))
    }
}
