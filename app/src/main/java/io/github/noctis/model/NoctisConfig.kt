package io.github.noctis.model

data class NoctisConfig(
    // 0. One-Key Boost (一键加速)
    val oneKeyBoostFreezeAppEnabled: Boolean = false,

    // 1. Smart Freeze (智能冻结 - 默认挂起暗色图标模式，支持分组与依赖自动解冻)
    val smartFreezeScreenOffEnabled: Boolean = true,
    val smartFreezeDelaySeconds: Int = 0,
    val freezeMethod: FreezeMethod = FreezeMethod.SUSPEND,
    val suspendKeepIconColorEnabled: Boolean = false,
    val enableOnLaunchEnabled: Boolean = true,
    val enableOnLaunchByDefault: Boolean = true,
    val smartFreezeShowTips: Boolean = false,
    val smartFreezeSkipForeground: Boolean = true,
    val smartFreezeSkipAudio: Boolean = true,
    val smartFreezeSkipNotification: Boolean = false,
    val smartFreezeOnTaskRemovedEnabled: Boolean = false,
    val smartFreezePkgs: Set<UserPkg> = emptySet(),
    val enableOnLaunchPkgs: Set<UserPkg> = emptySet(),
    val freezeGroups: List<FreezeGroup> = emptyList(),
    val freezeDependencies: Map<UserPkg, Set<UserPkg>> = emptyMap(),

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

    // 6. Smart Standby (乖巧模式 - 6 sub-switches + configurable delay + KEEP rules)
    val smartStandbyEnabled: Boolean = false,
    val standbyStopService: Boolean = true,
    val standbyUnbindService: Boolean = false,
    val standbySetInactive: Boolean = true,
    val standbyBlockBgServiceStart: Boolean = true,
    val standbyBypassNotification: Boolean = true,
    val standbyBypassVisibleWindow: Boolean = true,
    val standbyOnScreenOff: Boolean = true,
    val standbyDelaySeconds: Int = 3,
    val standbyRules: List<String> = emptyList(), // "KEEP pkg/comp" or "KEEP pkg/*"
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
    val globalAccessibilityHideMode: AccessibilityHideMode = AccessibilityHideMode.OFF,
    val privacyCheats: Map<UserPkg, PrivacyCheatEntry> = emptyMap(),

    // 13. Privacy: Custom System AppOps Overrides
    val customAppOps: Map<String, Int> = emptyMap(),

    // 14. Extensions: Activity Trampoline (移花接木)
    val trampolineEnabled: Boolean = false,
    val trampolineRules: List<TrampolineRule> = emptyList(),

    // 15. Extensions: Profile Automation (情景模式)
    val profileEnabled: Boolean = false,
    val profileRules: List<ProfileRule> = emptyList(),

    // 16. Extensions: WakeLock & Alarm Blocker (唤醒锁与定时唤醒拦截)
    val wakelockBlockerEnabled: Boolean = false,
    val blockedWakelocks: Set<String> = emptySet(),
    val alarmBlockerEnabled: Boolean = false,
    val blockedAlarms: Set<String> = emptySet(),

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

    // 20. Domestic IM Push Delegate (实验性 FCM / 厂商推送代收，可能漏推或丢消息)
    val imRelayEnabled: Boolean = false,
    val imRelayPkgs: Set<UserPkg> = emptySet(),
    val imRelayPushWakeEnabled: Boolean = true,
    val imRelayShowContent: Boolean = true,
    val imRelaySkipIfRunning: Boolean = true,
    val imRelayWakeAppOnPush: Boolean = false,
    val imRelayWakeOnCall: Boolean = true,
    val imRelayPulseEnabled: Boolean = false,
    val imRelayPulseIntervalMinutes: Int = 15,
    val imRelayWakeWindowSeconds: Int = 20,
    val imRelayPulseOnScreenOff: Boolean = true,
    val imRelayKeepNotification: Boolean = true,

    // 21. User Custom Optimization Templates (自定义优化模板)
    val customTemplates: List<CustomOptimizationTemplate> = emptyList(),

    // 22. Global Virtual Gallery (全局虚拟相册 - MediaProvider Hook)
    val virtualGalleryEnabled: Boolean = false,
    val virtualGalleryGlobalMode: Boolean = true,
    val virtualGalleryAllowSelfOwned: Boolean = true,
    val virtualGalleryAllowedFolders: Set<String> = VirtualGalleryPolicy.DEFAULT_ALLOWED_FOLDERS,
    val virtualGalleryWhitelistPkgs: Set<UserPkg> = emptySet(),
    val virtualGalleryTargetPkgs: Set<UserPkg> = emptySet(),
    val virtualGalleryTempItems: List<VirtualGalleryTempItem> = emptyList(),

    // 23. Memory Deep Optimizer (内存深度优化 - 温和 trimMemory / ZRAM 压缩 / 寄生子进程清理)
    val memAutoTrimOnScreenOff: Boolean = false,
    val memAutoTrimDelaySeconds: Int = 5,
    val memAutoCleanChildOnScreenOff: Boolean = false,

    // 24. Local Behavior Telemetry (严格本地使用习惯统计 - 仅元数据、排除云备份)
    val telemetryEnabled: Boolean = true,
    val telemetryRetentionDays: Int = BehaviorInsightsEngine.DEFAULT_RETENTION_DAYS,
    val insightLockedPkgs: Set<String> = emptySet(),
    val insightDismissedKeys: Set<String> = emptySet(),

    // 25. System Native Floating Traffic Monitor (系统原生流量悬浮窗)
    val trafficOverlay: TrafficOverlayConfig = TrafficOverlayConfig(),

    // 26. Editable Home Dashboard Widgets (可编辑首页卡片列表、顺序与全宽偏好)
    val homeWidgets: List<HomeWidgetId> = HomeWidgetId.DEFAULT_ORDER,
    val homeWideWidgets: Set<HomeWidgetId> = emptySet(),

    // 27. Clipboard Privacy & Whitelist (剪贴板白名单 / 锁屏读写放行 / 隐私拦截 / 自动清空 / 审计)
    val clipboardGuardEnabled: Boolean = false,
    val clipboardPrivacyMode: ClipboardPrivacyMode = ClipboardPrivacyMode.BLOCK_BLACKLIST,
    val clipboardAllowLockscreenForWhitelist: Boolean = true,
    val clipboardHideToastForWhitelist: Boolean = true,
    val clipboardAutoCopyScreenshots: Boolean = false,
    val clipboardAutoClearAfterCopySeconds: Int = 0,
    val clipboardClearOnScreenOffEnabled: Boolean = false,
    val clipboardClearOnScreenOffDelaySeconds: Int = 15,
    val clipboardAuditEnabled: Boolean = true,
    val clipboardWhitelistPkgs: Set<UserPkg> = emptySet(),
    val clipboardBlockReadPkgs: Set<UserPkg> = emptySet(),

    val updatedAtMs: Long = 0L
) {
    fun effectiveEnableOnLaunchPkgs(): Set<UserPkg> =
        enableOnLaunchPkgs + smartFreezePkgs + freezeDependencies.values.flatten() +
            freezeGroups.flatMap { it.packages } + imRelayPkgs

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

    private val PUSH_ACTION_KEYWORDS = listOf(
        "mipush", "xiaomi.push", "huawei.push", "hms.push", "heytap.mcs", "coloros.mcs",
        "vivo.push", "meizu.flyme.push", "c2dm", "firebase.messaging", "agoo", "accs", "push.receive"
    )

    private val PUSH_COMPONENT_KEYWORDS = listOf(
        "pushservice", "mipush", "xmpush", "hmsmessage", "mcsservice", "vivopush",
        "heytap", "agoo", "accs", "notifyservice", "messagereceiver", "fcm", "gcmlistener"
    )

    fun isProtectedCorePackage(pkg: String): Boolean = pkg in NEVER_TOUCH_PACKAGES

    fun shouldUnfreezeOnLaunch(config: NoctisConfig, target: UserPkg): Boolean {
        if (!config.enableOnLaunchEnabled) return false
        if (isProtectedCorePackage(target.packageName)) return false
        if (target in config.smartFreezePkgs || target in config.enableOnLaunchPkgs) return true
        if (target in config.freezeDependencies || config.freezeDependencies.values.any { target in it }) return true
        if (config.freezeGroups.any { target in it.packages }) return true
        if (config.imRelayEnabled && target in config.imRelayPkgs) return true
        return false
    }

    /**
     * Whether [target] is managed by Noctis's freeze list (smartFreeze / dependencies / groups / imRelay).
     * Combined with a live `isPackageSuspended` check so SUSPEND-frozen apps cannot silently respawn in the
     * background and consume RAM, without interfering with apps suspended by Digital Wellbeing.
     */
    fun isManagedFreezePackage(config: NoctisConfig, target: UserPkg): Boolean {
        if (isProtectedCorePackage(target.packageName)) return false
        if (target in config.residentPkgs) return false
        return target in config.smartFreezePkgs ||
            target in config.freezeDependencies ||
            config.freezeDependencies.values.any { target in it } ||
            config.freezeGroups.any { target in it.packages } ||
            (config.imRelayEnabled && target in config.imRelayPkgs)
    }

    /**
     * Whether Home Launchers (Nova / Pixel / Lawnchair / System Launcher) should see [target]
     * without FLAG_SUSPENDED graying when "挂起保持彩色图标" is enabled.
     * Never masks suspension from Noctis itself, Android Settings, or unmanaged packages (e.g. Digital Wellbeing).
     */
    fun shouldMaskSuspendedForLauncher(
        config: NoctisConfig,
        target: UserPkg,
        callingPackage: String? = null
    ): Boolean {
        if (!config.suspendKeepIconColorEnabled) return false
        if (!callingPackage.isNullOrBlank() && (
                callingPackage == SELF_PACKAGE ||
                    callingPackage == "com.android.settings" ||
                    callingPackage == "android"
                )
        ) {
            return false
        }
        return isManagedFreezePackage(config, target)
    }

    /**
     * Returns true ONLY for non-UI background process spawns (broadcast, service, content provider,
     * restart, backup, job). Activity / UI launches ALWAYS return false (never blocked).
     */
    fun isBackgroundProcessHostingType(hostingType: String?): Boolean {
        if (hostingType.isNullOrBlank()) return false
        val t = hostingType.lowercase()
        if (t.contains("activity")) return false
        return t == "broadcast" ||
            t == "service" ||
            t == "content provider" ||
            t == "restart" ||
            t == "backup" ||
            t.contains("job") ||
            t.contains("broadcast") ||
            t.contains("service") ||
            t.contains("provider")
    }

    /**
     * Resolves all companion packages that must be unfrozen together when [target] is launched/unfrozen:
     * 1. Directed dependencies in [NoctisConfig.freezeDependencies] (transitively up to depth 4, cycle-safe)
     * 2. Sibling members of any [FreezeGroup] containing [target] with autoUnfreezeTogether=true
     */
    fun dependenciesToUnfreezeWith(config: NoctisConfig, target: UserPkg): Set<UserPkg> {
        val result = linkedSetOf<UserPkg>()
        val queue = ArrayDeque<Pair<UserPkg, Int>>()
        queue.add(target to 0)
        val visited = hashSetOf(target)

        while (queue.isNotEmpty()) {
            val (cur, depth) = queue.removeFirst()
            if (depth >= 4) continue
            val direct = config.freezeDependencies[cur].orEmpty()
            val groupSiblings = config.freezeGroups
                .asSequence()
                .filter { it.autoUnfreezeTogether && cur in it.packages }
                .flatMap { it.packages.asSequence() }
                .filter { it != cur }
                .toList()
            for (dep in (direct + groupSiblings)) {
                if (isProtectedCorePackage(dep.packageName)) continue
                if (visited.add(dep)) {
                    result += dep
                    queue.add(dep to (depth + 1))
                }
            }
        }
        return result
    }

    /**
     * Auto-detects well-known Morphe / ReVanced / Vanced -> MicroG RE / GmsCore dependency pairs among installed apps.
     */
    fun autoDetectFreezeDependencies(installed: Collection<UserPkg>): Map<UserPkg, Set<UserPkg>> {
        val byUser = installed.groupBy { it.userId }
        val detected = linkedMapOf<UserPkg, MutableSet<UserPkg>>()
        for ((_, pkgs) in byUser) {
            val morpheGms = pkgs.firstOrNull { it.packageName == "app.morphe.android.gms" }
            val revancedGms = pkgs.firstOrNull { it.packageName == "app.revanced.android.gms" }
            val vancedMicroG = pkgs.firstOrNull { it.packageName == "com.mgoogle.android.gms" }
            val microgGeneric = pkgs.firstOrNull {
                it.packageName == "org.microg.gms" ||
                    (it.packageName != "com.google.android.gms" &&
                        (it.packageName.endsWith(".android.gms", ignoreCase = true) ||
                            it.packageName.contains("microg", ignoreCase = true)))
            }
            val preferredGms = morpheGms ?: revancedGms ?: vancedMicroG ?: microgGeneric ?: continue

            for (up in pkgs) {
                val p = up.packageName.lowercase()
                if (up == preferredGms ||
                    up == morpheGms ||
                    up == revancedGms ||
                    up == vancedMicroG ||
                    up == microgGeneric ||
                    up.packageName in DomesticImPresets.MICROG_PACKAGES ||
                    p.endsWith(".android.gms") ||
                    p.contains("microg") ||
                    p.endsWith(".manager") ||
                    p.contains(".manager.")
                ) continue
                val isMorphe = p.startsWith("app.morphe.") || p.contains(".morphe.") || p.contains("morphe")
                val isRevanced = p.startsWith("app.revanced.") || p.startsWith("app.rvx.") || p.contains("revanced")
                val isVanced = p.contains(".vanced.")
                if (isMorphe || isRevanced || isVanced) {
                    val dep = when {
                        isMorphe -> morpheGms ?: revancedGms ?: preferredGms
                        isVanced -> vancedMicroG ?: revancedGms ?: morpheGms ?: preferredGms
                        isRevanced -> revancedGms ?: morpheGms ?: preferredGms
                        else -> preferredGms
                    }
                    detected.getOrPut(up) { linkedSetOf() } += dep
                }
            }
        }
        return detected
    }

    private val PUSH_DELEGATE_BROADCAST_ACTIONS = setOf(
        "com.google.android.c2dm.intent.RECEIVE",
        "com.google.firebase.MESSAGING_EVENT",
        "com.xiaomi.mipush.RECEIVE_MESSAGE",
        "com.xiaomi.mipush.MESSAGE_ARRIVED",
        "com.huawei.push.action.MESSAGING_EVENT",
        "com.huawei.android.push.intent.RECEIVE",
        "com.heytap.mcs.action.RECEIVE_MCS_MESSAGE",
        "com.coloros.mcs.action.RECEIVE_MCS_MESSAGE",
        "com.vivo.pushclient.action.RECEIVE",
        "com.meizu.flyme.push.intent.MESSAGE",
        "org.agoo.android.intent.action.RECEIVE"
    )

    private val CALL_SIGNAL_KEYWORDS = listOf(
        "语音通话", "视频通话", "邀请你语音", "邀请你视频", "来电", "voip", "incoming call", "audio call", "video call"
    )

    data class ParsedPushMessage(
        val title: String,
        val content: String,
        val badgeCount: Int = 1,
        val isCallSignal: Boolean = false,
        val isEncryptedPayload: Boolean = false
    )

    fun isPushDelegateBroadcastAction(action: String?): Boolean {
        if (action.isNullOrEmpty()) return false
        return action in PUSH_DELEGATE_BROADCAST_ACTIONS
    }

    /**
     * Parses FCM / GCM / Vendor Push broadcast extras (flattening nested JSON payloads like
     * `aps.alert.body`, `data.content`, `payload`, `mipush_payload`, `gcm.notification.*`,
     * and WeChat `alert` / `from` / `badge`) without waking up the target app.
     */
    fun parsePushPayload(pkg: String, extras: Map<String, String>): ParsedPushMessage {
        val flat = linkedMapOf<String, String>()

        fun putIfReadable(key: String, rawValue: String) {
            val v = rawValue.trim()
            if (v.isEmpty()) return
            // Skip raw Java object toString artifacts like "[B@3a8f12" or "Bundle[...]"
            if (v.startsWith("[B@") || v.startsWith("Bundle[")) return
            val lowerKey = key.lowercase()
            if (lowerKey !in flat) flat[lowerKey] = v
        }

        fun flattenJson(obj: org.json.JSONObject, depth: Int) {
            if (depth > 3) return
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.opt(k) ?: continue
                when (v) {
                    is org.json.JSONObject -> flattenJson(v, depth + 1)
                    is String -> {
                        val trimmed = v.trim()
                        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                            val parsedSub = runCatching { org.json.JSONObject(trimmed) }.getOrNull()
                            if (parsedSub != null) {
                                flattenJson(parsedSub, depth + 1)
                                continue
                            }
                        }
                        putIfReadable(k, trimmed)
                    }
                    is Number, is Boolean -> putIfReadable(k, v.toString())
                }
            }
        }

        // 1. Insert direct top-level values and recursively unpack embedded JSON objects
        for ((k, raw) in extras) {
            val trimmed = raw.trim()
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                val parsed = runCatching { org.json.JSONObject(trimmed) }.getOrNull()
                if (parsed != null) {
                    flattenJson(parsed, 0)
                    continue
                }
            }
            putIfReadable(k, trimmed)
        }

        fun firstNonBlank(vararg keys: String): String {
            for (k in keys) {
                val v = flat[k.lowercase()]?.trim()
                if (!v.isNullOrEmpty() && !v.startsWith("{")) return v
            }
            return ""
        }

        val rawAlert = firstNonBlank(
            "alert",
            "gcm.notification.body",
            "body",
            "content",
            "msg_content",
            "message_body",
            "push_content",
            "notify_content",
            "msg",
            "message",
            "summary",
            "ticker",
            "desc",
            "description",
            "text",
            "sub_title",
            "subtitle"
        )
        val rawTitle = firstNonBlank(
            "gcm.notification.title",
            "title",
            "push_title",
            "notify_title",
            "sender",
            "sender_name",
            "sendername",
            "from_name",
            "fromname",
            "nickname",
            "nick",
            "user_name"
        )
        val badge = firstNonBlank("badge", "unread", "count", "msg_count").toIntOrNull()?.coerceIn(1, 99) ?: 1

        val defaultAppTitle = DomesticImPresets.IM_PACKAGES[pkg] ?: pkg.substringAfterLast('.')
        var title = rawTitle.ifBlank { defaultAppTitle }
        var content = rawAlert

        // WeChat / domestic IM payloads often encode "Sender: Message" inside `alert`
        if (rawTitle.isBlank() && rawAlert.isNotBlank()) {
            val colonIdx = rawAlert.indexOf(':').takeIf { it in 1..24 }
                ?: rawAlert.indexOf('：').takeIf { it in 1..24 }
            if (colonIdx != null) {
                val prefix = rawAlert.substring(0, colonIdx).trim()
                val rest = rawAlert.substring(colonIdx + 1).trim()
                if (prefix.isNotEmpty() && rest.isNotEmpty() && !prefix.contains("http", ignoreCase = true)) {
                    title = if (pkg == "com.tencent.mm") "$defaultAppTitle · $prefix" else prefix
                    content = rest
                }
            }
        }

        val hasEncryptedHint = content.isBlank() && (
            "p" in flat ||
                "enc" in flat ||
                "encrypted" in flat ||
                "cipher" in flat ||
                "ciphertext" in flat ||
                "loc_key" in flat ||
                "rawdata" in flat ||
                "push_data" in flat ||
                pkg.startsWith("org.telegram.") ||
                pkg == "com.whatsapp"
            )

        if (content.isBlank()) {
            content = when {
                hasEncryptedHint -> "收到新消息（推送正文已加密，点开查看或改用保活/唤醒模式）"
                badge > 1 -> "收到 $badge 条新消息"
                else -> "收到一条新消息"
            }
        }

        val combinedLower = (rawTitle + " " + rawAlert + " " + flat["msgtype"].orEmpty() + " " + flat["type"].orEmpty()).lowercase()
        val isCall = CALL_SIGNAL_KEYWORDS.any { it in combinedLower }

        return ParsedPushMessage(
            title = title.take(64),
            content = content.take(200),
            badgeCount = badge,
            isCallSignal = isCall,
            isEncryptedPayload = hasEncryptedHint
        )
    }

    /**
     * Identifies vendor push / FCM / domestic IM push channel broadcasts or services.
     */
    fun isPushWakeSignal(action: String?, componentName: String?): Boolean {
        val act = action?.lowercase().orEmpty()
        if (act.isNotEmpty() && PUSH_ACTION_KEYWORDS.any { it in act }) return true
        val comp = componentName?.lowercase().orEmpty()
        if (comp.isNotEmpty() && PUSH_COMPONENT_KEYWORDS.any { it in comp }) return true
        return false
    }

    fun shouldExemptForImRelay(
        config: NoctisConfig,
        target: UserPkg,
        action: String?,
        componentName: String?
    ): Boolean {
        if (!config.imRelayEnabled || !config.imRelayPushWakeEnabled) return false
        if (target !in config.imRelayPkgs) return false
        return isPushWakeSignal(action, componentName)
    }

    fun shouldWakeForImRelayPush(
        config: NoctisConfig,
        target: UserPkg,
        action: String?,
        componentName: String?
    ): Boolean = shouldExemptForImRelay(config, target, action, componentName)

    /**
     * Pure decision helper for ComputerEngine.queryIntentActivitiesInternal Smart Wake:
     * Exposes disabled enableOnLaunch targets ONLY for business intents (deep links, share, pay, explicit business target),
     * NEVER for desktop Launcher icon enumeration (ACTION_MAIN + CATEGORY_LAUNCHER / CATEGORY_INFO),
     * Android's synthetic hidden-app placeholder (android.app.AppDetailsActivity),
     * or bare package-only probes without action/component/scheme.
     */
    fun shouldExposeDisabledForIntentQuery(
        config: NoctisConfig,
        action: String?,
        categories: Set<String>?,
        scheme: String?,
        explicitPkg: String?,
        componentClass: String? = null
    ): Boolean {
        if (!config.enableOnLaunchEnabled) return false
        if (config.smartFreezePkgs.isEmpty() && config.enableOnLaunchPkgs.isEmpty()) return false
        // NEVER expose Android's synthetic hidden-app placeholder (LauncherAppsService.getHiddenAppActivityInfo)
        if (componentClass == "android.app.AppDetailsActivity") return false
        // Strictly NEVER expose frozen apps to Launcher home/drawer queries!
        val isLauncherQuery = action == "android.intent.action.MAIN" &&
            (
                categories == null ||
                    "android.intent.category.LAUNCHER" in categories ||
                    "android.intent.category.LEANBACK_LAUNCHER" in categories ||
                    "android.intent.category.INFO" in categories
                )
        if (isLauncherQuery && explicitPkg.isNullOrBlank()) return false
        if (!explicitPkg.isNullOrBlank()) {
            // Reject bare package-only probes (action == null, component == null, scheme == null)
            if (action.isNullOrBlank() && componentClass.isNullOrBlank() && scheme.isNullOrBlank()) {
                return false
            }
            // Explicit query for a specific package (e.g. WeChat/Alipay SDK probe, explicit business component)
            return !isLauncherQuery || (
                categories != null &&
                    "android.intent.category.LAUNCHER" !in categories &&
                    "android.intent.category.LEANBACK_LAUNCHER" !in categories &&
                    "android.intent.category.INFO" !in categories
                )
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
        val keptActive = linkedSetOf<UserPkg>()
        if (config.smartFreezeSkipForeground && foreground != null) keptActive += foreground
        if (config.smartFreezeSkipAudio) keptActive += audioFocusPkgs
        if (config.smartFreezeSkipNotification) keptActive += activeNotificationPkgs
        keptActive += config.residentPkgs

        // Protect transitive dependencies of any app that is staying active (e.g. microG while ReVanced plays audio)
        val protectedDeps = hashSetOf<UserPkg>()
        for (active in keptActive) {
            protectedDeps += dependenciesToUnfreezeWith(config, active)
        }

        return config.smartFreezePkgs
            .asSequence()
            .filterNot { isProtectedCorePackage(it.packageName) }
            .filterNot { it in config.residentPkgs }
            .filterNot { config.smartFreezeSkipForeground && foreground != null && it == foreground }
            .filterNot { config.smartFreezeSkipAudio && it in audioFocusPkgs }
            .filterNot { config.smartFreezeSkipNotification && it in activeNotificationPkgs }
            .filterNot { it in protectedDeps }
            .sorted()
            .toList()
    }

    fun shouldFreezeOnTaskRemoved(
        config: NoctisConfig,
        target: UserPkg,
        audioFocusPkgs: Set<UserPkg>,
        activeNotificationPkgs: Set<UserPkg> = emptySet(),
        foreground: UserPkg? = null,
        remainingTaskPkgs: Set<UserPkg> = emptySet()
    ): Boolean {
        if (!config.smartFreezeOnTaskRemovedEnabled) return false
        if (isProtectedCorePackage(target.packageName)) return false
        if (target !in config.smartFreezePkgs) return false
        if (target in config.residentPkgs) return false
        if (foreground != null && target == foreground) return false
        if (target in remainingTaskPkgs) return false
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

    /**
     * Checks whether a service component is explicitly exempted by Smart Standby KEEP rules
     * (e.g. "KEEP com.pkg/.PushService", "KEEP com.pkg/com.pkg.PushService", or package wildcard).
     */
    fun isServiceKeptByStandbyRule(
        config: NoctisConfig,
        pkg: String,
        componentName: String?
    ): Boolean {
        if (config.standbyRules.isEmpty()) return false
        val compKey = if (!componentName.isNullOrBlank()) "$pkg/$componentName" else pkg
        val shortCompKey = if (!componentName.isNullOrBlank() && componentName.startsWith("$pkg.")) {
            "$pkg/${componentName.removePrefix(pkg)}"
        } else null
        for (raw in config.standbyRules) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            val pat = if (trimmed.startsWith("KEEP ", ignoreCase = true)) {
                trimmed.substring(5).trim()
            } else {
                trimmed
            }
            if (matchesRulePattern(pat, pkg, compKey)) return true
            if (shortCompKey != null && matchesRulePattern(pat, pkg, shortCompKey)) return true
        }
        return false
    }

    /**
     * Evaluates whether a single package should enter Smart Standby right now
     * (shared by both background-switch trigger and screen-off sweep).
     */
    fun shouldStandbyPackage(
        config: NoctisConfig,
        target: UserPkg,
        foreground: UserPkg?,
        audioFocusPkgs: Set<UserPkg>,
        activeNotificationPkgs: Set<UserPkg> = emptySet(),
        visibleWindowPkgs: Set<UserPkg> = emptySet()
    ): Boolean {
        if (!config.smartStandbyEnabled) return false
        if (isProtectedCorePackage(target.packageName)) return false
        if (target !in config.smartStandbyPkgs) return false
        if (target in config.residentPkgs) return false
        if (foreground != null && target == foreground) return false
        if (config.protectAudioFocus && target in audioFocusPkgs) return false
        if (config.standbyBypassNotification && target in activeNotificationPkgs) return false
        if (config.standbyBypassVisibleWindow && target in visibleWindowPkgs) return false
        return true
    }

    fun packagesToStandby(
        config: NoctisConfig,
        foreground: UserPkg?,
        audioFocusPkgs: Set<UserPkg>,
        activeNotificationPkgs: Set<UserPkg> = emptySet(),
        visibleWindowPkgs: Set<UserPkg> = emptySet()
    ): List<UserPkg> {
        if (!config.smartStandbyEnabled || !config.standbyOnScreenOff) return emptyList()
        return config.smartStandbyPkgs
            .asSequence()
            .filter { shouldStandbyPackage(config, it, foreground, audioFocusPkgs, activeNotificationPkgs, visibleWindowPkgs) }
            .sorted()
            .toList()
    }

    /**
     * Evaluates Smart Standby background service start/bind blocking.
     * Unlike Start Blocker, this ALSO blocks self-restarted background services when the app
     * is NOT in the foreground (while respecting foreground, push actions, resident list, KEEP rules, and ALLOW rules).
     */
    fun shouldBlockStandbyBgServiceStart(
        config: NoctisConfig,
        target: UserPkg,
        foreground: UserPkg?,
        action: String?,
        componentName: String? = null
    ): Boolean {
        if (!config.smartStandbyEnabled || !config.standbyBlockBgServiceStart) return false
        if (target !in config.smartStandbyPkgs) return false
        if (isProtectedCorePackage(target.packageName)) return false
        if (target in config.residentPkgs) return false
        if (foreground != null && target == foreground) return false
        if (action != null && action in EXEMPT_PUSH_ACTIONS) return false
        if (shouldWakeForImRelayPush(config, target, action, componentName)) return false
        if (isServiceKeptByStandbyRule(config, target.packageName, componentName)) return false
        // Honor explicit ALLOW rules in startRules
        if (config.startRules.isNotEmpty()) {
            val compKey = if (!componentName.isNullOrBlank()) "${target.packageName}/$componentName" else target.packageName
            for (raw in config.startRules) {
                val line = raw.trim()
                if (line.startsWith("ALLOW ", ignoreCase = true)) {
                    if (matchesRulePattern(line.substring(6).trim(), target.packageName, compKey)) return false
                }
            }
        }
        return true
    }

    enum class RecentTaskExcludeMode(val label: String) {
        DEFAULT("默认"),
        EXCLUDE("隐藏"),
        INCLUDE("强制显示")
    }

    fun getRecentTaskMode(config: NoctisConfig, target: UserPkg): RecentTaskExcludeMode = when {
        target in config.recentForceExcludePkgs -> RecentTaskExcludeMode.EXCLUDE
        target in config.recentForceIncludePkgs -> RecentTaskExcludeMode.INCLUDE
        else -> RecentTaskExcludeMode.DEFAULT
    }

    fun withRecentTaskMode(config: NoctisConfig, target: UserPkg, mode: RecentTaskExcludeMode): NoctisConfig {
        val ex = config.recentForceExcludePkgs - target
        val inc = config.recentForceIncludePkgs - target
        return when (mode) {
            RecentTaskExcludeMode.DEFAULT -> config.copy(recentForceExcludePkgs = ex, recentForceIncludePkgs = inc)
            RecentTaskExcludeMode.EXCLUDE -> config.copy(recentForceExcludePkgs = ex + target, recentForceIncludePkgs = inc)
            RecentTaskExcludeMode.INCLUDE -> config.copy(recentForceExcludePkgs = ex, recentForceIncludePkgs = inc + target)
        }
    }

    fun shouldForceStopOnTaskRemoved(
        config: NoctisConfig,
        target: UserPkg,
        audioFocusPkgs: Set<UserPkg>,
        activeNotificationPkgs: Set<UserPkg> = emptySet(),
        activeVpnPkgs: Set<String> = emptySet(),
        foreground: UserPkg? = null,
        remainingTaskPkgs: Set<UserPkg> = emptySet()
    ): Boolean {
        if (!config.cleanOnTaskRemovedEnabled) return false
        if (isProtectedCorePackage(target.packageName)) return false
        // Strictly independent task-removal list (never silently falls back to bgRestrictPkgs)
        if (target !in config.taskRemovalCleanPkgs) return false
        if (target in config.residentPkgs) return false
        // Multi-task & foreground protection (e.g. swiping a WeChat Mini Program must never kill foreground/main WeChat)
        if (foreground != null && target == foreground) return false
        if (target in remainingTaskPkgs) return false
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
        if (shouldExemptForImRelay(config, target, action, componentName)) return false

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

        // Smart Standby: block background service starts (delegate to dedicated policy honoring KEEP rules)
        if (isService && shouldBlockStandbyBgServiceStart(config, target, foreground, action, componentName)) {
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

    fun shouldBlockAlarm(config: NoctisConfig, pkg: String, tag: String): Boolean {
        if (!config.alarmBlockerEnabled || config.blockedAlarms.isEmpty()) return false
        if (isProtectedCorePackage(pkg)) return false
        if (config.residentPkgs.any { it.packageName == pkg }) return false
        return "$pkg|$tag" in config.blockedAlarms || "$pkg|*" in config.blockedAlarms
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

    enum class ClipboardDecision {
        DEFAULT,
        ALLOW_WHITELIST,
        BLOCK_READ
    }

    fun evaluateClipboardAccess(
        config: NoctisConfig,
        target: UserPkg,
        isWrite: Boolean,
        isDefaultIme: Boolean = false
    ): ClipboardDecision {
        if (!config.clipboardGuardEnabled) return ClipboardDecision.DEFAULT
        if (isProtectedCorePackage(target.packageName)) return ClipboardDecision.DEFAULT
        val inWhitelist = target in config.clipboardWhitelistPkgs ||
            config.clipboardWhitelistPkgs.any { it.userId == 0 && it.packageName == target.packageName && target.userId == 0 }
        if (inWhitelist) return ClipboardDecision.ALLOW_WHITELIST
        if (isWrite) return ClipboardDecision.DEFAULT
        return when (config.clipboardPrivacyMode) {
            ClipboardPrivacyMode.WHITELIST_ONLY -> ClipboardDecision.DEFAULT
            ClipboardPrivacyMode.BLOCK_BLACKLIST ->
                if (target in config.clipboardBlockReadPkgs) ClipboardDecision.BLOCK_READ else ClipboardDecision.DEFAULT
            ClipboardPrivacyMode.STRICT_WHITELIST ->
                if (isDefaultIme) ClipboardDecision.DEFAULT else ClipboardDecision.BLOCK_READ
        }
    }

    fun shouldHideClipboardAccessToast(config: NoctisConfig, target: UserPkg): Boolean {
        if (!config.clipboardGuardEnabled || !config.clipboardHideToastForWhitelist) return false
        return target in config.clipboardWhitelistPkgs
    }

    val ACCESSIBILITY_SECURE_SETTING_MASKS: Map<String, String> = mapOf(
        "enabled_accessibility_services" to "",
        "accessibility_enabled" to "0",
        "touch_exploration_enabled" to "0",
        "accessibility_button_targets" to "",
        "accessibility_shortcut_target_service" to ""
    )

    /**
     * Parses `Settings.Secure.enabled_accessibility_services` (colon-separated `pkg/cls` entries)
     * into package names so global accessibility hiding automatically exempts the enabled services themselves
     * (e.g. GKD, Tasker, AutoJS6, RustDesk) and never breaks their own permission self-checks.
     */
    fun parseEnabledAccessibilityPackages(rawServices: String?): Set<String> {
        if (rawServices.isNullOrBlank()) return emptySet()
        val out = linkedSetOf<String>()
        for (token in rawServices.split(':')) {
            val pkg = token.trim().substringBefore('/').trim()
            if (pkg.isNotEmpty() && '.' in pkg) {
                out += pkg
            }
        }
        return out
    }

    /**
     * Resolves the effective accessibility-hiding mode for [target]:
     * Returns only [AccessibilityHideMode.OFF], [AccessibilityHideMode.HIDE_LIST_ONLY],
     * or [AccessibilityHideMode.HIDE_COMPLETELY].
     */
    fun resolveAccessibilityHideMode(
        config: NoctisConfig,
        target: UserPkg,
        isCallerSystemApp: Boolean = false,
        enabledA11yServicePkgs: Set<String> = emptySet()
    ): AccessibilityHideMode {
        if (!config.privacyCheatEnabled) return AccessibilityHideMode.OFF
        if (isProtectedCorePackage(target.packageName)) return AccessibilityHideMode.OFF

        val perApp = config.privacyCheats[target]?.hideAccessibilityMode
            ?: AccessibilityHideMode.OFF
        when (perApp) {
            AccessibilityHideMode.ALLOW_EXPLICIT -> return AccessibilityHideMode.OFF
            AccessibilityHideMode.HIDE_LIST_ONLY,
            AccessibilityHideMode.HIDE_COMPLETELY -> return perApp
            AccessibilityHideMode.OFF -> Unit
        }

        val global = config.globalAccessibilityHideMode
        if (global != AccessibilityHideMode.HIDE_LIST_ONLY && global != AccessibilityHideMode.HIDE_COMPLETELY) {
            return AccessibilityHideMode.OFF
        }
        if (isCallerSystemApp) return AccessibilityHideMode.OFF
        if (target.packageName in enabledA11yServicePkgs) return AccessibilityHideMode.OFF
        return global
    }

    fun isFreshScreenshotMedia(
        relativePath: String?,
        displayName: String?,
        isPending: Int,
        sizeBytes: Long,
        dateAddedSec: Long,
        dateModifiedSec: Long,
        nowSec: Long,
        maxAgeSec: Long = 15L
    ): Boolean {
        if (isPending != 0 || sizeBytes <= 0L) return false
        val rel = (relativePath ?: "").trim().replace('\\', '/').lowercase()
        val name = (displayName ?: "").trim().lowercase()
        val inScreenshotDir = rel.startsWith("pictures/screenshots") ||
            rel.startsWith("dcim/screenshots") ||
            rel.contains("/screenshots")
        val hasScreenshotName = name.startsWith("screenshot") || name.contains("screenshot")
        if (!inScreenshotDir && !hasScreenshotName) return false
        val newestTs = maxOf(dateAddedSec, dateModifiedSec)
        if (newestTs <= 0L) return false
        val age = nowSec - newestTs
        return age in -5L..maxAgeSec
    }
}
