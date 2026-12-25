package io.github.noctis.model

data class NoctisConfig(
    // 0. One-Key Boost (一键加速)
    val oneKeyBoostFreezeAppEnabled: Boolean = false,

    // 1. Smart Freeze (智能冻结)
    val smartFreezeScreenOffEnabled: Boolean = true,
    val smartFreezeDelaySeconds: Int = 0,
    val freezeMethod: FreezeMethod = FreezeMethod.DISABLE,
    val enableOnLaunchEnabled: Boolean = true,
    val enableOnLaunchByDefault: Boolean = true,
    val smartFreezeShowTips: Boolean = false,
    val smartFreezeSkipForeground: Boolean = true,
    val smartFreezeSkipAudio: Boolean = true,
    val smartFreezeSkipNotification: Boolean = false,
    val smartFreezeOnTaskRemovedEnabled: Boolean = false,
    val smartFreezePkgs: Set<UserPkg> = emptySet(),
    val enableOnLaunchPkgs: Set<UserPkg> = emptySet(),

    // 2. BG Restrict (后台运行 - 4 skip conditions)
    val bgRestrictScreenOffEnabled: Boolean = true,
    val bgRestrictDelaySeconds: Int = 0,
    val bgSkipForeground: Boolean = true,
    val bgSkipAudioFocus: Boolean = true,
    val bgSkipNotification: Boolean = false,
    val bgSkipRecentTask: Boolean = false,
    val bgRestrictPkgs: Set<UserPkg> = emptySet(),

    // 3. Task Clean (任务清理 - independent pkg list + 3 skip flags + recents hide/show)
    val cleanOnTaskRemovedEnabled: Boolean = false,
    val taskRemovalCleanPkgs: Set<UserPkg> = emptySet(),
    val taskRemovalSkipNotification: Boolean = true,
    val taskRemovalSkipAudio: Boolean = true,
    val taskRemovalSkipVpn: Boolean = true,
    val recentForceExcludePkgs: Set<UserPkg> = emptySet(),
    val recentForceIncludePkgs: Set<UserPkg> = emptySet(),

    // 4. Start Blocker (后台启动 + 自定义规则)
    val startBlockerEnabled: Boolean = false,
    val startBlockPkgs: Set<UserPkg> = emptySet(),
    val startRules: List<String> = emptyList(), // "ALLOW pkg/comp" or "BLOCK pkg/comp"

    // 5. Resident & Protection (后台保护)
    val protectAudioFocus: Boolean = true,
    val protectForeground: Boolean = true,
    val residentPkgs: Set<UserPkg> = emptySet(),

    // 6. Smart Standby (乖巧模式 - 6 sub-switches)
    val smartStandbyEnabled: Boolean = false,
    val standbyStopService: Boolean = true,
    val standbyUnbindService: Boolean = false,
    val standbySetInactive: Boolean = true,
    val standbyBlockBgServiceStart: Boolean = true,
    val standbyBypassNotification: Boolean = true,
    val standbyBypassVisibleWindow: Boolean = true,
    val smartStandbyPkgs: Set<UserPkg> = emptySet(),

    // 7. Privacy: App Lock (应用锁 - 3 re-verify triggers + 3 lock methods)
    val appLockEnabled: Boolean = false,
    val appLockMethod: AppLockMethod = AppLockMethod.PIN,
    val appLockPinHash: String = "",
    val appLockCustomHint: String = "",
    val appLockTimeoutSeconds: Int = 180,
    val appLockOnScreenOff: Boolean = true,
    val appLockOnAppSwitch: Boolean = false,
    val appLockOnTaskRemoved: Boolean = true,
    val appLockWhitelistComponents: Set<String> = emptySet(),
    val appLockPkgs: Set<UserPkg> = emptySet(),

    // 8. Privacy: Recent Task Blur (卡片模糊 - BLUR / MASK)
    val taskBlurEnabled: Boolean = false,
    val taskBlurMode: BlurMode = BlurMode.MASK,
    val taskBlurPkgs: Set<UserPkg> = emptySet(),

    // 9. Privacy: Ops Reminder (隐私提醒 + 实时 Toast)
    val opsReminderEnabled: Boolean = false,
    val opsReminderToastEnabled: Boolean = true,
    val opsReminderCodes: Set<Int> = setOf(
        SensitiveOps.OP_CAMERA,
        SensitiveOps.OP_RECORD_AUDIO,
        SensitiveOps.OP_FINE_LOCATION,
        SensitiveOps.OP_READ_CLIPBOARD
    ),
    val opsReminderPkgs: Set<UserPkg> = emptySet(),

    // 10. Privacy: Sensor Off (关闭传感器 - 3 modes: DEFAULT / ON_START / ALWAYS)
    val sensorOffEnabled: Boolean = false,
    val globalSensorOff: Boolean = false,
    val sensorOffModes: Map<UserPkg, SensorOffMode> = emptyMap(),

    // 11. Privacy: Prevent Uninstall / Clear Data / Update
    val preventUninstallPkgs: Set<UserPkg> = emptySet(),
    val preventClearDataPkgs: Set<UserPkg> = emptySet(),
    val preventUpdatePkgs: Set<UserPkg> = emptySet(),

    // 12. Privacy: Data Cheat / Hide (隐匿)
    val privacyCheatEnabled: Boolean = false,
    val privacyCheats: Map<UserPkg, PrivacyCheatEntry> = emptyMap(),

    // 13. Privacy: Custom System AppOps Overrides
    val customAppOps: Map<String, Int> = emptyMap(),

    // 14. Extensions: Activity Trampoline (移花接木)
    val trampolineEnabled: Boolean = false,
    val trampolineRules: List<TrampolineRule> = emptyList(),

    // 15. Extensions: Profile Automation (情景模式)
    val profileEnabled: Boolean = false,
    val profileRules: List<ProfileRule> = emptyList(),

    // 16. Extensions: WakeLock Blocker (唤醒锁拦截)
    val wakelockBlockerEnabled: Boolean = false,
    val blockedWakelocks: Set<String> = emptySet(),

    // 17. Extensions: Launch Other App Blocker (打开其他应用 - 4 modes)
    val launchOtherAppEnabled: Boolean = false,
    val launchOtherAppRules: Map<UserPkg, LaunchOtherAppRule> = emptyMap(),

    // 18. Extensions: Shortcut Cleaner (净化快捷方式)
    val shortcutCleanerEnabled: Boolean = false,
    val hiddenShortcuts: Set<String> = emptySet(),

    // 19. Notification Center (通知中心)
    val notificationRecorderEnabled: Boolean = false,
    val lightOnNotificationEnabled: Boolean = false,
    val lightOnNotificationPkgs: Set<UserPkg> = emptySet(),
    val audioFocusHistoryEnabled: Boolean = true,

    val updatedAtMs: Long = 0L
) {
    fun effectiveEnableOnLaunchPkgs(): Set<UserPkg> = enableOnLaunchPkgs + smartFreezePkgs

    /** Backwards-compatible view for any caller checking sensor-off packages */
    fun sensorOffPkgSet(): Set<UserPkg> =
        sensorOffModes.filterValues { it != SensorOffMode.DEFAULT }.keys
}

/**
 * Pure policy evaluation shared across system_server hooks, Root controllers, and JVM unit tests.
 */
object PolicyEngine {

    const val SELF_PACKAGE = "io.github.noctis"

    private val NEVER_TOUCH_PACKAGES = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.providers.settings",
        "com.android.launcher3",
        "com.nothing.launcher",
        "com.termux",
        "me.weishu.kernelsu",
        "com.topjohnwu.magisk",
        SELF_PACKAGE
    )

    private val EXEMPT_PUSH_ACTIONS = setOf(
        "com.google.android.c2dm.intent.RECEIVE",
        "com.google.firebase.MESSAGING_EVENT",
        "android.intent.action.TIME_TICK"
    )

    fun isProtectedCorePackage(pkg: String): Boolean = pkg in NEVER_TOUCH_PACKAGES

    fun shouldUnfreezeOnLaunch(config: NoctisConfig, target: UserPkg): Boolean {
        if (!config.enableOnLaunchEnabled) return false
        if (isProtectedCorePackage(target.packageName)) return false
        return target in config.smartFreezePkgs || target in config.enableOnLaunchPkgs
    }

    /**
     * Pure decision helper for ComputerEngine.queryIntentActivitiesInternal Smart Wake:
     * Exposes disabled enableOnLaunch targets ONLY for business intents (deep links, share, pay, explicit pkg),
     * NEVER for desktop Launcher icon enumeration (ACTION_MAIN + CATEGORY_LAUNCHER) so frozen icons stay hidden.
     */
    fun shouldExposeDisabledForIntentQuery(
        config: NoctisConfig,
        action: String?,
        categories: Set<String>?,
        scheme: String?,
        explicitPkg: String?
    ): Boolean {
        if (!config.enableOnLaunchEnabled) return false
        if (config.smartFreezePkgs.isEmpty() && config.enableOnLaunchPkgs.isEmpty()) return false
        // Strictly NEVER expose frozen apps to Launcher home/drawer queries!
        val isLauncherQuery = action == "android.intent.action.MAIN" &&
            (categories == null || "android.intent.category.LAUNCHER" in categories || "android.intent.category.LEANBACK_LAUNCHER" in categories)
        if (isLauncherQuery && explicitPkg.isNullOrBlank()) return false
        if (!explicitPkg.isNullOrBlank()) {
            // Explicit query for a specific package (e.g. WeChat/Alipay SDK probe, shortcut check)
            return !isLauncherQuery || (categories != null && "android.intent.category.LAUNCHER" !in categories)
        }
        // Implicit business intents: share sheets, deep links (weixin://, alipays://, https://), pay/open intents
        if (!scheme.isNullOrBlank()) return true
        return action == "android.intent.action.SEND" ||
            action == "android.intent.action.SEND_MULTIPLE" ||
            action == "android.intent.action.VIEW" ||
            action == "android.intent.action.PROCESS_TEXT" ||
            action == "android.intent.action.CHOOSER"
    }

    fun packagesToFreezeOnScreenOff(
        config: NoctisConfig,
        foreground: UserPkg?,
        audioFocusPkgs: Set<UserPkg>,
        activeNotificationPkgs: Set<UserPkg> = emptySet()
    ): List<UserPkg> {
        if (!config.smartFreezeScreenOffEnabled) return emptyList()
        return config.smartFreezePkgs
            .asSequence()
            .filterNot { isProtectedCorePackage(it.packageName) }
            .filterNot { it in config.residentPkgs }
            .filterNot { config.smartFreezeSkipForeground && foreground != null && it == foreground }
            .filterNot { config.smartFreezeSkipAudio && it in audioFocusPkgs }
            .filterNot { config.smartFreezeSkipNotification && it in activeNotificationPkgs }
            .sorted()
            .toList()
    }

    fun shouldFreezeOnTaskRemoved(
        config: NoctisConfig,
        target: UserPkg,
        audioFocusPkgs: Set<UserPkg>,
        activeNotificationPkgs: Set<UserPkg> = emptySet()
    ): Boolean {
        if (!config.smartFreezeOnTaskRemovedEnabled) return false
        if (isProtectedCorePackage(target.packageName)) return false
        if (target !in config.smartFreezePkgs) return false
        if (target in config.residentPkgs) return false
        if (config.smartFreezeSkipAudio && target in audioFocusPkgs) return false
        if (config.smartFreezeSkipNotification && target in activeNotificationPkgs) return false
        return true
    }

    /**
     * Filters freeze targets down to ONLY currently active (not yet frozen) packages.
     */
    fun filterActiveToFreeze(
        targets: Collection<UserPkg>,
        alreadyFrozen: Set<UserPkg>
    ): List<UserPkg> = targets
        .asSequence()
        .filterNot { isProtectedCorePackage(it.packageName) }
        .filterNot { it in alreadyFrozen }
        .distinct()
        .sorted()
        .toList()

    fun packagesToForceStopOnScreenOff(
        config: NoctisConfig,
        runningPkgs: Set<UserPkg>?,
        foreground: UserPkg?,
        audioFocusPkgs: Set<UserPkg>,
        activeNotificationPkgs: Set<UserPkg> = emptySet(),
        recentTaskPkgs: Set<UserPkg> = emptySet()
    ): List<UserPkg> {
        if (!config.bgRestrictScreenOffEnabled) return emptyList()
        val base = if (runningPkgs != null) config.bgRestrictPkgs.intersect(runningPkgs) else config.bgRestrictPkgs
        return base
            .asSequence()
            .filterNot { isProtectedCorePackage(it.packageName) }
            .filterNot { it in config.residentPkgs }
            .filterNot {
                foreground != null && it == foreground && (
                    config.bgSkipForeground ||
                        config.protectForeground ||
                        (config.smartFreezeSkipForeground && it in config.smartFreezePkgs)
                    )
            }
            .filterNot { (config.bgSkipAudioFocus || config.protectAudioFocus) && it in audioFocusPkgs }
            .filterNot { config.bgSkipNotification && it in activeNotificationPkgs }
            .filterNot { config.bgSkipRecentTask && it in recentTaskPkgs }
            .sorted()
            .toList()
    }

    fun packagesForOneKeyBoost(
        config: NoctisConfig,
        runningPkgs: Set<UserPkg>,
        protectedPackages: Set<String>
    ): List<UserPkg> {
        if (config.bgRestrictPkgs.isEmpty()) return emptyList()
        return config.bgRestrictPkgs
            .asSequence()
            .filter { it in runningPkgs }
            .filterNot { isProtectedCorePackage(it.packageName) }
            .filterNot { it in config.residentPkgs }
            .filterNot { it.packageName in protectedPackages }
            .sorted()
            .toList()
    }

    fun packagesToStandby(
        config: NoctisConfig,
        foreground: UserPkg?,
        audioFocusPkgs: Set<UserPkg>,
        activeNotificationPkgs: Set<UserPkg> = emptySet()
    ): List<UserPkg> {
        if (!config.smartStandbyEnabled) return emptyList()
        return config.smartStandbyPkgs
            .asSequence()
            .filterNot { isProtectedCorePackage(it.packageName) }
            .filterNot { it in config.residentPkgs }
            .filterNot { foreground != null && it == foreground }
            .filterNot { config.protectAudioFocus && it in audioFocusPkgs }
            .filterNot { config.standbyBypassNotification && it in activeNotificationPkgs }
            .sorted()
            .toList()
    }

    fun shouldForceStopOnTaskRemoved(
        config: NoctisConfig,
        target: UserPkg,
        audioFocusPkgs: Set<UserPkg>,
        activeNotificationPkgs: Set<UserPkg> = emptySet(),
        activeVpnPkgs: Set<String> = emptySet()
    ): Boolean {
        if (!config.cleanOnTaskRemovedEnabled) return false
        if (isProtectedCorePackage(target.packageName)) return false
        // Uses dedicated taskRemovalCleanPkgs, falling back to bgRestrictPkgs if user hasn't picked a separate list
        val effectiveList = config.taskRemovalCleanPkgs.ifEmpty { config.bgRestrictPkgs }
        if (target !in effectiveList) return false
        if (target in config.residentPkgs) return false
        if (config.taskRemovalSkipAudio && target in audioFocusPkgs) return false
        if (config.taskRemovalSkipNotification && target in activeNotificationPkgs) return false
        if (config.taskRemovalSkipVpn && target.packageName in activeVpnPkgs) return false
        return true
    }

    /**
     * Evaluates Start Blocker + SmartStandby blockBgServiceStart + custom StartRules ("ALLOW ..." / "BLOCK ...").
     */
    fun shouldBlockBackgroundStart(
        config: NoctisConfig,
        target: UserPkg,
        callerUid: Int,
        receivingUid: Int,
        foreground: UserPkg?,
        action: String?,
        componentName: String? = null,
        isService: Boolean = false
    ): Boolean {
        if (isProtectedCorePackage(target.packageName)) return false
        if (target in config.residentPkgs) return false
        if (callerUid == receivingUid) return false
        if (foreground != null && target == foreground) return false
        if (action != null && action in EXEMPT_PUSH_ACTIONS) return false

        // Custom start rules take precedence (e.g. "ALLOW com.pkg/com.pkg.Service" or "BLOCK com.pkg/*")
        if (config.startRules.isNotEmpty()) {
            val compKey = if (!componentName.isNullOrBlank()) "${target.packageName}/$componentName" else target.packageName
            for (raw in config.startRules) {
                val line = raw.trim()
                if (line.startsWith("ALLOW ", ignoreCase = true)) {
                    val pat = line.substring(6).trim()
                    if (matchesRulePattern(pat, target.packageName, compKey)) return false
                } else if (line.startsWith("BLOCK ", ignoreCase = true)) {
                    val pat = line.substring(6).trim()
                    if (matchesRulePattern(pat, target.packageName, compKey)) return true
                }
            }
        }

        // Smart Standby: block background service starts for standby apps when not in foreground
        if (isService && config.smartStandbyEnabled && config.standbyBlockBgServiceStart && target in config.smartStandbyPkgs) {
            return true
        }

        if (!config.startBlockerEnabled || config.startBlockPkgs.isEmpty()) return false
        return target in config.startBlockPkgs
    }

    private fun matchesRulePattern(pattern: String, pkg: String, compKey: String): Boolean {
        if (pattern.isEmpty()) return false
        if (pattern == "*" || pattern == pkg || pattern == "$pkg/*") return true
        if (pattern.endsWith("*")) {
            val prefix = pattern.dropLast(1)
            return compKey.startsWith(prefix) || pkg.startsWith(prefix)
        }
        return compKey == pattern || compKey.endsWith(pattern)
    }

    fun shouldBlockWakeLock(config: NoctisConfig, pkg: String, tag: String): Boolean {
        if (!config.wakelockBlockerEnabled || config.blockedWakelocks.isEmpty()) return false
        if (isProtectedCorePackage(pkg)) return false
        return "$pkg|$tag" in config.blockedWakelocks || "$pkg|*" in config.blockedWakelocks
    }

    fun shouldHideShortcut(config: NoctisConfig, pkg: String, shortcutId: String): Boolean {
        if (!config.shortcutCleanerEnabled || config.hiddenShortcuts.isEmpty()) return false
        return "$pkg|$shortcutId" in config.hiddenShortcuts || "$pkg|*" in config.hiddenShortcuts
    }

    fun findTrampolineTarget(config: NoctisConfig, fromPkg: String, fromClass: String): TrampolineRule? {
        if (!config.trampolineEnabled || config.trampolineRules.isEmpty()) return null
        return config.trampolineRules.firstOrNull { rule ->
            rule.enabled &&
                rule.fromPackage == fromPkg &&
                (rule.fromActivity == "*" || rule.fromActivity == fromClass || fromClass.endsWith(rule.fromActivity))
        }
    }

    enum class LaunchOtherDecision { ALLOW, BLOCK, ASK }

    fun evaluateLaunchOtherApp(
        config: NoctisConfig,
        caller: UserPkg,
        targetPkg: String
    ): LaunchOtherDecision {
        if (!config.launchOtherAppEnabled) return LaunchOtherDecision.ALLOW
        if (caller.packageName == targetPkg) return LaunchOtherDecision.ALLOW
        if (isProtectedCorePackage(caller.packageName) || isProtectedCorePackage(targetPkg)) return LaunchOtherDecision.ALLOW
        val rule = config.launchOtherAppRules[caller] ?: return LaunchOtherDecision.ALLOW
        return when (rule.mode) {
            LaunchOtherAppMode.ALLOW -> LaunchOtherDecision.ALLOW
            LaunchOtherAppMode.BLOCK_ALL -> LaunchOtherDecision.BLOCK
            LaunchOtherAppMode.ALLOW_WHITELIST ->
                if (targetPkg in rule.allowedTargets) LaunchOtherDecision.ALLOW else LaunchOtherDecision.BLOCK
            LaunchOtherAppMode.ASK ->
                if (targetPkg in rule.allowedTargets) LaunchOtherDecision.ALLOW else LaunchOtherDecision.ASK
        }
    }

    fun shouldBlockSensorOp(config: NoctisConfig, target: UserPkg, opCode: Int, foreground: UserPkg? = null): Boolean {
        if (opCode !in SensitiveOps.SENSOR_BLOCK_OPS) return false
        if (isProtectedCorePackage(target.packageName)) return false
        if (config.globalSensorOff) return true
        if (!config.sensorOffEnabled && config.sensorOffModes.isEmpty()) return false
        return when (config.sensorOffModes[target] ?: SensorOffMode.DEFAULT) {
            SensorOffMode.DEFAULT -> false
            SensorOffMode.ALWAYS -> true
            SensorOffMode.ON_START -> foreground == null || foreground == target
        }
    }

    fun shouldRequireAppLock(
        config: NoctisConfig,
        target: UserPkg,
        componentName: String?,
        unlockedUntilMs: Long,
        nowMs: Long
    ): Boolean {
        if (!config.appLockEnabled) return false
        if (config.appLockMethod == AppLockMethod.PIN && config.appLockPinHash.isBlank()) return false
        if (isProtectedCorePackage(target.packageName)) return false
        if (target !in config.appLockPkgs) return false
        if (!componentName.isNullOrBlank()) {
            val full = "${target.packageName}/$componentName"
            if (componentName in config.appLockWhitelistComponents || full in config.appLockWhitelistComponents) {
                return false
            }
        }
        return nowMs >= unlockedUntilMs
    }

    fun matchingProfileRules(
        config: NoctisConfig,
        trigger: ProfileTrigger,
        eventPackage: String?
    ): List<ProfileRule> {
        if (!config.profileEnabled || config.profileRules.isEmpty()) return emptyList()
        return config.profileRules.filter { rule ->
            rule.enabled &&
                rule.trigger == trigger &&
                (rule.matchPackage == "*" || rule.matchPackage.isBlank() || rule.matchPackage == eventPackage)
        }
    }
}
