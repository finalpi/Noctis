package io.github.noctis

import io.github.noctis.model.AppLockMethod
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.LaunchOtherAppMode
import io.github.noctis.model.LaunchOtherAppRule
import io.github.noctis.model.PinHasher
import io.github.noctis.model.PolicyEngine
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
    fun taskRemovalCleanUsesDedicatedListAndThreeSkipFlags() {
        val cfg = NoctisConfig(
            cleanOnTaskRemovedEnabled = true,
            taskRemovalCleanPkgs = setOf(taobao, zhihu, fladder),
            bgRestrictPkgs = setOf(wechat999),
            taskRemovalSkipNotification = true,
            taskRemovalSkipAudio = true,
            taskRemovalSkipVpn = true
        )
        // Dedicated list overrides bgRestrictPkgs
        assertFalse(PolicyEngine.shouldForceStopOnTaskRemoved(cfg, wechat999, emptySet()))
        assertTrue(PolicyEngine.shouldForceStopOnTaskRemoved(cfg, taobao, emptySet()))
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
        // Deep links (payment/login schemes), share sheets, and explicit non-launcher probes MUST see frozen apps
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
}
