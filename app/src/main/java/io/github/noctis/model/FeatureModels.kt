package io.github.noctis.model

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class FreezeMethod {
    DISABLE,
    SUSPEND;

    companion object {
        fun fromName(name: String?): FreezeMethod =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: SUSPEND
    }
}

enum class BlurMode(val label: String) {
    BLUR("高斯模糊"),
    MASK("纯遮罩隐藏");

    companion object {
        fun fromName(name: String?): BlurMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: MASK
    }
}

enum class SensorOffMode(val label: String) {
    DEFAULT("默认"),
    ON_START("启动时关闭"),
    ALWAYS("始终关闭");

    companion object {
        fun fromName(name: String?): SensorOffMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DEFAULT
    }
}

enum class AppLockMethod(val label: String) {
    PIN("PIN 密码"),
    SYSTEM("系统指纹/锁屏"),
    TIME_HHMM("当前时间密码 (HHmm)");

    companion object {
        fun fromName(name: String?): AppLockMethod =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: PIN
    }
}

enum class LaunchOtherAppMode(val label: String) {
    ALLOW("允许"),
    ASK("每次询问"),
    ALLOW_WHITELIST("仅白名单"),
    BLOCK_ALL("静默禁止");

    companion object {
        fun fromName(name: String?): LaunchOtherAppMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: ALLOW
    }
}

enum class ClipboardPrivacyMode(val label: String, val summary: String) {
    WHITELIST_ONLY("白名单放行", "仅放行白名单后台/锁屏读写，其余走系统默认"),
    BLOCK_BLACKLIST("拦截禁止名单", "白名单享后台/锁屏放行，禁止名单彻底无法读剪贴板"),
    STRICT_WHITELIST("严格仅白名单", "除白名单、系统与默认输入法外，拦截所有其他应用读取");

    companion object {
        fun fromName(name: String?): ClipboardPrivacyMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: BLOCK_BLACKLIST
    }
}

enum class ProfileTrigger(val label: String) {
    SCREEN_OFF("熄屏时"),
    SCREEN_ON("亮屏时"),
    APP_LAUNCHED("应用启动时"),
    APP_STOPPED("应用切后台时"),
    TASK_REMOVED("划掉最近任务时"),
    CHARGING_ON("开始充电时"),
    CHARGING_OFF("断开充电时"),
    WIFI_CONNECTED("连接 Wi-Fi 时"),
    WIFI_DISCONNECTED("断开 Wi-Fi 时"),
    BATTERY_LOW("低电量时");

    companion object {
        fun fromName(name: String?): ProfileTrigger =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: SCREEN_OFF
    }
}

enum class ProfileAction(val label: String) {
    FREEZE_APP("冻结指定应用"),
    UNFREEZE_APP("解冻指定应用"),
    FREEZE_ALL("冻结全部智能冻结应用"),
    FORCE_STOP("强停指定应用"),
    FORCE_STOP_ALL_BG("强停全部后台限制应用"),
    STANDBY_IDLE("置为乖巧闲置"),
    SHOW_TOAST("弹出 Toast 提示"),
    LOG_ONLY("仅记录日志");

    companion object {
        fun fromName(name: String?): ProfileAction =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: LOG_ONLY
    }
}

/** 移花接木: Activity 替换/跳转改写规则 */
data class TrampolineRule(
    val id: String,
    val fromPackage: String,
    val fromActivity: String,
    val toPackage: String,
    val toActivity: String,
    val enabled: Boolean = true,
    val note: String = ""
)

/** 情景模式: 事件触发自动化规则 */
data class ProfileRule(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val trigger: ProfileTrigger = ProfileTrigger.SCREEN_OFF,
    val matchPackage: String = "*",
    val delaySeconds: Int = 0,
    val action: ProfileAction = ProfileAction.LOG_ONLY,
    val actionTarget: String = ""
)

/** 隐藏无障碍服务列表策略（全局或按应用覆盖） */
enum class AccessibilityHideMode(
    val label: String,
    val shortLabel: String,
    val desc: String
) {
    OFF("不隐藏 / 跟随全局", "跟随全局", "不单独拦截，跟随全局无障碍隐藏策略"),
    HIDE_LIST_ONLY("仅隐藏列表", "隐藏无障碍列表", "屏蔽服务列表、系统设置与服务扫描，不影响 GKD / 自动化对该应用生效"),
    HIDE_COMPLETELY("彻底隐身", "彻底伪装关闭", "伪装无障碍总开关关闭且不派发事件，适合银行与强风控应用"),
    ALLOW_EXPLICIT("强制放行", "放行无障碍", "即使开启全局隐藏，也允许该应用读取真实无障碍状态");

    companion object {
        fun fromName(raw: String?): AccessibilityHideMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OFF
    }
}

/** 隐匿：完整设备与网络信息伪装档案 */
data class PrivacyCheatEntry(
    val spoofAndroidId: String = "",
    val spoofImei: String = "",
    val spoofMeid: String = "",
    val spoofLine1Number: String = "",
    val spoofSimSerial: String = "",
    val spoofSimCountryIso: String = "",
    val spoofSimOperatorName: String = "",
    val spoofNetCountryIso: String = "",
    val spoofNetOperatorName: String = "",
    val hideInstalledApps: Boolean = false,
    val hideAccessibilityMode: AccessibilityHideMode = AccessibilityHideMode.OFF
) {
    val isActive: Boolean
        get() = spoofAndroidId.isNotBlank() ||
            spoofImei.isNotBlank() ||
            spoofMeid.isNotBlank() ||
            spoofLine1Number.isNotBlank() ||
            spoofSimSerial.isNotBlank() ||
            spoofSimCountryIso.isNotBlank() ||
            spoofSimOperatorName.isNotBlank() ||
            spoofNetCountryIso.isNotBlank() ||
            spoofNetOperatorName.isNotBlank() ||
            hideInstalledApps ||
            hideAccessibilityMode != AccessibilityHideMode.OFF
}

/** 冻结分组: 支持一键冻结/解冻整组，以及组内任一应用启动时联动自动解冻 */
data class FreezeGroup(
    val id: String,
    val name: String,
    val packages: Set<UserPkg> = emptySet(),
    val autoUnfreezeTogether: Boolean = true
)

/** 优化模板中可自由组合的原子规则 */
enum class TemplateRuleAction(
    val label: String,
    val shortLabel: String,
    val desc: String
) {
    SMART_FREEZE("智能冻结", "挂起冻结", "熄屏自动冻结，点开图标秒醒"),
    BG_RESTRICT("后台运行限制", "限后台", "熄屏自动强停后台进程"),
    START_BLOCK("后台自启拦截", "拦自启", "拦截后台自启与链式唤醒"),
    TASK_CLEAN("划卡任务清理", "划卡清理", "划掉最近任务卡片后立即强停"),
    SMART_STANDBY("乖巧模式", "乖巧休眠", "切后台后优雅休眠并阻断后台服务"),
    SENSOR_OFF_ON_START("防摇一摇广告", "防摇一摇", "启动阶段关闭传感器，屏蔽摇一摇开屏广告"),
    SENSOR_OFF_ALWAYS("始终关闭传感器", "全关传感器", "全程禁用该应用的传感器访问"),
    LAUNCH_OTHER_ASK("跳转其他应用询问", "防互跳(问)", "尝试拉起其他 App 时弹窗确认"),
    LAUNCH_OTHER_BLOCK("静默禁止跳其他应用", "禁互跳", "静默拦截所有跳转其他 App 的请求"),
    TASK_BLUR("多任务卡片防窥", "卡片防窥", "后台最近任务卡片遮罩隐藏内容"),
    APP_LOCK("应用锁保护", "应用锁", "打开前需验证密码或生物识别"),
    IM_RELAY("推送代收（实验性）", "推送代收", "实验性功能：免唤醒拦截 FCM/厂商推送并代发通知，可能丢消息"),
    RESIDENT("后台保护白名单", "常驻白名单", "保护常驻，免受冻结、后台强停与自启拦截");

    companion object {
        fun fromName(name: String?): TemplateRuleAction? =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

/** 用户自定义优化模板：可自由组合优化规则并绑定自选应用 */
data class CustomOptimizationTemplate(
    val id: String,
    val name: String,
    val note: String = "",
    val actions: Set<TemplateRuleAction> = emptySet(),
    val packages: Set<UserPkg> = emptySet(),
    val freezeMethod: FreezeMethod? = null,
    val updatedAtMs: Long = 0L
)

/** 虚拟相册临时放行的单张照片/视频条目（支持零拷贝 SQL 放行 + Pictures/NoctisShare 独立相册硬链接/镜像） */
data class VirtualGalleryTempItem(
    val mediaId: Long = -1L,
    val path: String = "",
    val displayName: String = "",
    val addedAtMs: Long = 0L,
    val expiresAtMs: Long = 0L, // 0L = 手动撤销（永不自动过期）
    val targetPackage: String = "", // 空字符串 = 全局临时放行；否则仅指定包名可见
    val uriString: String = "", // 原始 content:// URI，便于在虚拟相册直接加载缩略图预览
    val mirrorUriString: String = "", // 映射到 Pictures/NoctisShare 的 MediaStore URI（撤销/到期自动删除）
    val mirrorPath: String = "", // 映射到 Pictures/NoctisShare 的物理路径（硬链接 ln 或镜像路径）
    val mirrorMode: String = "" // "ln" | "mirror" | ""
) {
    fun isActive(nowMs: Long = System.currentTimeMillis()): Boolean =
        expiresAtMs <= 0L || nowMs < expiresAtMs
}

/** 国内常用 IM 及依赖套件预设 */
object DomesticImPresets {
    val IM_PACKAGES: Map<String, String> = linkedMapOf(
        "com.tencent.mm" to "微信",
        "com.tencent.mobileqq" to "QQ",
        "com.tencent.tim" to "TIM",
        "com.tencent.wework" to "企业微信",
        "com.alibaba.android.rimet" to "钉钉",
        "com.ss.android.lark" to "飞书",
        "com.xingin.xhs" to "小红书",
        "com.sina.weibo" to "微博",
        "com.coolapk.market" to "酷安",
        "tv.danmaku.bili" to "哔哩哔哩",
        "com.bilibili.app.in" to "哔哩哔哩 (Play)",
        "com.zhihu.android" to "知乎",
        "org.telegram.messenger" to "Telegram",
        "org.telegram.messenger.web" to "Telegram Direct"
    )

    val MICROG_PACKAGES: Set<String> = setOf(
        "app.morphe.android.gms",
        "app.revanced.android.gms",
        "com.mgoogle.android.gms",
        "org.microg.gms",
        "com.google.android.gms"
    )
}

/** 打开其他应用规则 */
data class LaunchOtherAppRule(
    val mode: LaunchOtherAppMode = LaunchOtherAppMode.ALLOW,
    val allowedTargets: Set<String> = emptySet()
)

object PinHasher {
    fun hashPin(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("noctis_pin:$pin".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verify(pin: String, storedHash: String): Boolean {
        if (storedHash.isBlank()) return true
        return hashPin(pin).equals(storedHash, ignoreCase = true)
    }

    fun currentTimePassword(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("HHmm", Locale.US).format(Date(nowMs))
}

object SensitiveOps {
    const val OP_COARSE_LOCATION = 0
    const val OP_FINE_LOCATION = 1
    const val OP_READ_CONTACTS = 4
    const val OP_READ_CALL_LOG = 6
    const val OP_READ_SMS = 14
    const val OP_CAMERA = 26
    const val OP_RECORD_AUDIO = 27
    const val OP_READ_CLIPBOARD = 29
    const val OP_WRITE_CLIPBOARD = 30
    const val OP_BODY_SENSORS = 56
    const val OP_ACTIVITY_RECOGNITION = 79

    val ALL_REMINDER_OPS: Map<Int, String> = linkedMapOf(
        OP_CAMERA to "相机",
        OP_RECORD_AUDIO to "麦克风录音",
        OP_FINE_LOCATION to "精确定位",
        OP_COARSE_LOCATION to "粗略定位",
        OP_READ_CLIPBOARD to "读取剪贴板",
        OP_WRITE_CLIPBOARD to "写入剪贴板",
        OP_READ_CONTACTS to "读取通讯录",
        OP_READ_CALL_LOG to "读取通话记录",
        OP_READ_SMS to "读取短信",
        OP_BODY_SENSORS to "身体传感器",
        OP_ACTIVITY_RECOGNITION to "健身运动识别"
    )

    val SENSOR_BLOCK_OPS: Set<Int> = setOf(
        OP_CAMERA,
        OP_RECORD_AUDIO,
        OP_BODY_SENSORS,
        OP_ACTIVITY_RECOGNITION,
        OP_FINE_LOCATION,
        OP_COARSE_LOCATION
    )

    fun opLabel(code: Int): String = ALL_REMINDER_OPS[code] ?: "OP_$code"
}

object BuiltinProfileTemplates {
    fun defaults(): List<ProfileRule> = listOf(
        ProfileRule(
            id = "tpl_screen_off_freeze_all",
            name = "熄屏 5 秒冻结全部智能冻结应用",
            enabled = false,
            trigger = ProfileTrigger.SCREEN_OFF,
            matchPackage = "*",
            delaySeconds = 5,
            action = ProfileAction.FREEZE_ALL,
            actionTarget = ""
        ),
        ProfileRule(
            id = "tpl_task_remove_stop",
            name = "划掉淘宝卡片后立即强停",
            enabled = false,
            trigger = ProfileTrigger.TASK_REMOVED,
            matchPackage = "com.taobao.taobao",
            delaySeconds = 1,
            action = ProfileAction.FORCE_STOP,
            actionTarget = "0:com.taobao.taobao"
        ),
        ProfileRule(
            id = "tpl_app_bg_standby_zhihu",
            name = "知乎切到后台 3 秒后置为乖巧闲置",
            enabled = false,
            trigger = ProfileTrigger.APP_STOPPED,
            matchPackage = "com.zhihu.android",
            delaySeconds = 3,
            action = ProfileAction.STANDBY_IDLE,
            actionTarget = "0:com.zhihu.android"
        ),
        ProfileRule(
            id = "tpl_unplug_clean_bg",
            name = "拔掉充电器后清理后台受限应用",
            enabled = false,
            trigger = ProfileTrigger.CHARGING_OFF,
            matchPackage = "*",
            delaySeconds = 3,
            action = ProfileAction.FORCE_STOP_ALL_BG,
            actionTarget = ""
        ),
        ProfileRule(
            id = "tpl_wifi_off_standby_bili",
            name = "断开 Wi-Fi 时置哔哩哔哩为乖巧闲置",
            enabled = false,
            trigger = ProfileTrigger.WIFI_DISCONNECTED,
            matchPackage = "*",
            delaySeconds = 2,
            action = ProfileAction.STANDBY_IDLE,
            actionTarget = "0:com.bilibili.app.in"
        ),
        ProfileRule(
            id = "tpl_battery_low_freeze",
            name = "低电量时立即冻结全部智能冻结应用",
            enabled = false,
            trigger = ProfileTrigger.BATTERY_LOW,
            matchPackage = "*",
            delaySeconds = 0,
            action = ProfileAction.FREEZE_ALL,
            actionTarget = ""
        ),
        ProfileRule(
            id = "tpl_screen_on_toast",
            name = "亮屏时弹出欢迎提示（测试用）",
            enabled = false,
            trigger = ProfileTrigger.SCREEN_ON,
            matchPackage = "*",
            delaySeconds = 0,
            action = ProfileAction.SHOW_TOAST,
            actionTarget = "Noctis 情景模式已就绪"
        )
    )
}
