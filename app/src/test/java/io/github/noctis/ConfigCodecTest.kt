package io.github.noctis

import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.AccessibilityHideMode
import io.github.noctis.model.AppLockMethod
import io.github.noctis.model.AudioFocusRecord
import io.github.noctis.model.BlurMode
import io.github.noctis.model.FreezeGroup
import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.LaunchOtherAppMode
import io.github.noctis.model.LaunchOtherAppRule
import io.github.noctis.model.NotificationRecord
import io.github.noctis.model.PinHasher
import io.github.noctis.model.PrivacyCheatEntry
import io.github.noctis.model.PrivacyCheatRecord
import io.github.noctis.model.PrivacyOpEvent
import io.github.noctis.model.ProfileAction
import io.github.noctis.model.ProfileRule
import io.github.noctis.model.ProfileTrigger
import io.github.noctis.model.RuntimeEvent
import io.github.noctis.model.RuntimeStatus
import io.github.noctis.model.SensitiveOps
import io.github.noctis.model.SensorOffMode
import io.github.noctis.model.StartBlockRecord
import io.github.noctis.model.TrampolineRule
import io.github.noctis.model.UserPkg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigCodecTest {

    @Test
    fun roundTripFullNoctisConfigV3PreservesAllFeatures() {
        val original = NoctisConfig(
            oneKeyBoostFreezeAppEnabled = true,
            smartFreezeScreenOffEnabled = true,
            smartFreezeDelaySeconds = 15,
            freezeMethod = FreezeMethod.SUSPEND,
            enableOnLaunchEnabled = true,
            enableOnLaunchByDefault = false,
            smartFreezeShowTips = true,
            smartFreezeSkipForeground = true,
            smartFreezeSkipAudio = false,
            smartFreezeSkipNotification = true,
            smartFreezeOnTaskRemovedEnabled = true,
            smartFreezePkgs = setOf(UserPkg(0, "com.tencent.mm"), UserPkg(999, "com.tencent.mm")),
            enableOnLaunchPkgs = setOf(UserPkg(0, "com.alibaba.android.rimet"), UserPkg(999, "com.tencent.mm")),
            freezeGroups = listOf(
                FreezeGroup("fg1", "ReVanced套件", setOf(UserPkg(0, "app.revanced.android.youtube"), UserPkg(0, "app.revanced.android.gms")), true)
            ),
            freezeDependencies = mapOf(
                UserPkg(0, "app.revanced.android.youtube") to setOf(UserPkg(0, "app.revanced.android.gms"))
            ),
            bgRestrictScreenOffEnabled = true,
            bgRestrictDelaySeconds = 30,
            bgSkipForeground = true,
            bgSkipAudioFocus = true,
            bgSkipNotification = true,
            bgSkipRecentTask = true,
            bgRestrictPkgs = setOf(UserPkg(0, "com.taobao.taobao")),
            cleanOnTaskRemovedEnabled = true,
            taskRemovalCleanPkgs = setOf(UserPkg(0, "com.zhihu.android")),
            taskRemovalSkipNotification = true,
            taskRemovalSkipAudio = false,
            taskRemovalSkipVpn = true,
            recentForceExcludePkgs = setOf(UserPkg(0, "com.sankuai.meituan")),
            recentForceIncludePkgs = setOf(UserPkg(0, "com.termux")),
            startBlockerEnabled = true,
            startBlockPkgs = setOf(UserPkg(0, "com.sankuai.meituan")),
            startRules = listOf("ALLOW com.sankuai.meituan/.PushService", "BLOCK com.taobao.taobao/*"),
            protectAudioFocus = true,
            protectForeground = false,
            residentPkgs = setOf(UserPkg(0, "keepass2android.keepass2android")),
            smartStandbyEnabled = true,
            standbyStopService = true,
            standbyUnbindService = true,
            standbySetInactive = true,
            standbyBlockBgServiceStart = true,
            standbyBypassNotification = false,
            standbyBypassVisibleWindow = true,
            standbyOnScreenOff = false,
            standbyDelaySeconds = 10,
            standbyRules = listOf("KEEP com.bilibili.app.in/.PushService"),
            smartStandbyPkgs = setOf(UserPkg(0, "com.bilibili.app.in")),
            appLockEnabled = true,
            appLockMethod = AppLockMethod.SYSTEM,
            appLockPinHash = PinHasher.hashPin("1234"),
            appLockCustomHint = "验证指纹进入微信",
            appLockTimeoutSeconds = 300,
            appLockOnScreenOff = true,
            appLockOnAppSwitch = true,
            appLockOnTaskRemoved = false,
            appLockWhitelistComponents = setOf("com.tencent.mm/.plugin.scanner.ui.BaseScanUI"),
            appLockPkgs = setOf(UserPkg(0, "com.tencent.mm")),
            taskBlurEnabled = true,
            taskBlurMode = BlurMode.BLUR,
            taskBlurPkgs = setOf(UserPkg(0, "cmb.pb")),
            opsReminderEnabled = true,
            opsReminderToastEnabled = true,
            opsReminderCodes = setOf(SensitiveOps.OP_CAMERA, SensitiveOps.OP_READ_CLIPBOARD),
            opsReminderPkgs = setOf(UserPkg(0, "com.taobao.taobao")),
            sensorOffEnabled = true,
            globalSensorOff = false,
            sensorOffModes = mapOf(
                UserPkg(0, "com.zhihu.android") to SensorOffMode.ON_START,
                UserPkg(0, "com.taobao.taobao") to SensorOffMode.ALWAYS
            ),
            preventUninstallPkgs = setOf(UserPkg(0, "com.termux")),
            preventClearDataPkgs = setOf(UserPkg(0, "com.tencent.mm")),
            preventUpdatePkgs = setOf(UserPkg(0, "com.bilibili.app.in")),
            privacyCheatEnabled = true,
            globalAccessibilityHideMode = AccessibilityHideMode.HIDE_LIST_ONLY,
            privacyCheats = mapOf(
                UserPkg(0, "com.taobao.taobao") to PrivacyCheatEntry(
                    spoofAndroidId = "0123456789abcdef",
                    spoofImei = "861234567890123",
                    spoofMeid = "A0000012345678",
                    spoofLine1Number = "13800138000",
                    spoofSimSerial = "8986001234567890123",
                    spoofSimCountryIso = "cn",
                    spoofSimOperatorName = "CMCC",
                    spoofNetCountryIso = "cn",
                    spoofNetOperatorName = "CMCC",
                    hideInstalledApps = true,
                    hideAccessibilityMode = AccessibilityHideMode.HIDE_COMPLETELY
                )
            ),
            customAppOps = mapOf("0:com.taobao.taobao|29" to 1),
            trampolineEnabled = true,
            trampolineRules = listOf(
                TrampolineRule("tr1", "com.a", "com.a.Splash", "com.a", "com.a.Main", true, "skip splash")
            ),
            profileEnabled = true,
            profileRules = listOf(
                ProfileRule("pr1", "ScreenOffFreeze", true, ProfileTrigger.APP_STOPPED, "com.zhihu.android", 5, ProfileAction.SHOW_TOAST, "已休眠")
            ),
            wakelockBlockerEnabled = true,
            blockedWakelocks = setOf("com.taobao.taobao|*"),
            launchOtherAppEnabled = true,
            launchOtherAppRules = mapOf(
                UserPkg(0, "com.zhihu.android") to LaunchOtherAppRule(LaunchOtherAppMode.ASK, setOf("com.tencent.mm")),
                UserPkg(0, "com.taobao.taobao") to LaunchOtherAppRule(LaunchOtherAppMode.ALLOW_WHITELIST, setOf("com.eg.android.AlipayGphone"))
            ),
            shortcutCleanerEnabled = true,
            hiddenShortcuts = setOf("com.taobao.taobao|scan"),
            notificationRecorderEnabled = true,
            lightOnNotificationEnabled = true,
            lightOnNotificationPkgs = setOf(UserPkg(0, "com.tencent.mm")),
            audioFocusHistoryEnabled = true,
            imRelayEnabled = true,
            imRelayPkgs = setOf(UserPkg(0, "com.tencent.mm"), UserPkg(0, "com.tencent.mobileqq")),
            imRelayPushWakeEnabled = true,
            imRelayShowContent = false,
            imRelaySkipIfRunning = true,
            imRelayWakeAppOnPush = true,
            imRelayWakeOnCall = false,
            imRelayPulseEnabled = true,
            imRelayPulseIntervalMinutes = 10,
            imRelayWakeWindowSeconds = 30,
            imRelayPulseOnScreenOff = false,
            imRelayKeepNotification = true,
            updatedAtMs = 1777789421981L
        )

        val decoded = ConfigCodec.decodeConfig(ConfigCodec.encodeConfig(original))
        assertEquals(original, decoded)
    }

    @Test
    fun legacyV2SensorOffPkgsMigratesToSensorOffModesAlways() {
        val legacyJson = """{"sensorOffPkgs":["0:com.zhihu.android","999:com.taobao.taobao"]}"""
        val decoded = ConfigCodec.decodeConfig(legacyJson)
        assertEquals(SensorOffMode.ALWAYS, decoded.sensorOffModes[UserPkg(0, "com.zhihu.android")])
        assertEquals(SensorOffMode.ALWAYS, decoded.sensorOffModes[UserPkg(999, "com.taobao.taobao")])
    }

    @Test
    fun roundTripRuntimeStatusV3PreservesAllTelemetryLists() {
        val status = RuntimeStatus(
            active = true,
            frameworkName = "LSPosed",
            frameworkVersion = "2.2.0",
            apiVersion = 102,
            sdkInt = 36,
            bootTimeMs = 1000L,
            lastUpdatedMs = 2000L,
            configSource = "remote_prefs",
            hooks = linkedMapOf("AMS.systemReady" to "OK(1)", "ActiveServices.startBind" to "OK(4)"),
            unfreezeCount = 5,
            freezeCount = 27,
            forceStopCount = 12,
            startBlockedCount = 3,
            wakelockBlockedCount = 4,
            launchOtherBlockedCount = 2,
            appLockInterceptCount = 1,
            trampolineCount = 2,
            preventProtectCount = 1,
            privacyRemindCount = 8,
            shortcutFilterCount = 3,
            profileTriggerCount = 6,
            standbyCount = 9,
            heldWakeLocks = listOf("com.taobao.taobao|ActiveLock"),
            seenWakelocks = listOf("com.taobao.taobao|PushLock"),
            seenShortcuts = listOf("com.taobao.taobao|scan|扫一扫"),
            startRecords = listOf(StartBlockRecord(1750L, "com.taobao.taobao", 0, "com.zhihu.android", "service", ".PushService")),
            privacyEvents = listOf(PrivacyOpEvent(1800L, "com.taobao.taobao", 0, 29, "读取剪贴板", false)),
            cheatRecords = listOf(PrivacyCheatRecord(1850L, "com.taobao.taobao", "android_id", "0123456789abcdef")),
            notifications = listOf(NotificationRecord(1900L, "com.tencent.mm", 0, "微信", "你好")),
            audioFocusHistory = listOf(AudioFocusRecord(1950L, "nl.jknaapen.fladder", 0, 1)),
            events = listOf(RuntimeEvent(1999L, "UNFREEZE", "999:com.tencent.mm", "explicit_launch"))
        )

        val decoded = ConfigCodec.decodeStatus(ConfigCodec.encodeStatus(status))
        assertEquals(status, decoded)
    }

    @Test
    fun userPkgParsesLegacyAndMultiUserKeys() {
        assertEquals(UserPkg(0, "com.tencent.mm"), UserPkg.parse("com.tencent.mm"))
        assertEquals(UserPkg(999, "com.tencent.mm"), UserPkg.parse("999:com.tencent.mm"))
        assertEquals(null, UserPkg.parse("  "))
        assertTrue(ConfigCodec.decodeConfig("not-json").smartFreezePkgs.isEmpty())
    }

    @Test
    fun suspendKeepIconColorRoundTripsAndDefaultsFalse() {
        val defaultDecoded = ConfigCodec.decodeConfig("{}")
        assertFalse(defaultDecoded.suspendKeepIconColorEnabled)

        val enabled = NoctisConfig(suspendKeepIconColorEnabled = true)
        val roundTripped = ConfigCodec.decodeConfig(ConfigCodec.encodeConfig(enabled))
        assertTrue(roundTripped.suspendKeepIconColorEnabled)
    }
}
