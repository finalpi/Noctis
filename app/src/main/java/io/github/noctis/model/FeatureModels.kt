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
    val hideInstalledApps: Boolean = false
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
            hideInstalledApps
}

/** 冻结分组: 支持一键冻结/解冻整组，以及组内任一应用启动时联动自动解冻 */
data class FreezeGroup(
    val id: String,
    val name: String,
    val packages: Set<UserPkg> = emptySet(),
    val autoUnfreezeTogether: Boolean = true
)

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
