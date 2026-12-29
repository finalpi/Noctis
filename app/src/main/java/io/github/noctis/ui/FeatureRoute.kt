package io.github.noctis.ui

enum class FeatureRoute(val title: String) {
    HOME("Noctis"),
    TOOLBOX("工具箱"),

    // 核心控制
    PROCESS_MANAGE("进程管理"),
    RUNNING_APP_DETAIL("进程与服务详情"),
    TRAFFIC_MONITOR("流量悬浮窗"),
    BG_CONTROL_HUB("后台综合治理"),
    START_BLOCK("后台启动"),
    BG_RESTRICT("后台运行"),
    TASK_CLEAN("任务清理"),
    SMART_FREEZE("冻结与休眠"),
    APPS_HUB("应用与使用记录"),
    RECENT_APPS("最近打开的应用"),
    ALL_APPS("查看全部应用"),
    APP_DETAIL("应用详情与组件管理"),

    // 隐私
    VIRTUAL_GALLERY("虚拟相册"),
    PRIVACY_SHIELD_HUB("隐匿与隐私防护"),
    PRIVACY_CHEAT("隐匿"),
    APP_OPS("权限管理"),
    APP_LOCK("应用锁"),
    TASK_BLUR("卡片模糊"),
    OPS_REMINDER("隐私提醒"),
    SENSOR_OFF("关闭传感器"),
    APP_PROTECT_HUB("防误操作保护"),
    PREVENT_UNINSTALL("阻止卸载"),
    PREVENT_CLEAR_DATA("阻止清除数据"),
    PREVENT_UPDATE("阻止更新"),

    // 拓展
    JUMP_CONTROL_HUB("跳转与快捷净化"),
    TRAMPOLINE("移花接木"),
    PROFILES("情景模式"),
    SMART_STANDBY("乖巧模式"),
    WAKELOCK_BLOCKER("唤醒与省电治理"),
    DUAL_APPS("经典双开"),
    LAUNCH_OTHER_APP("打开其他应用"),
    RESIDENT("后台保护"),
    SHORTCUT_CLEANER("净化快捷方式"),

    // 通知中心
    IM_RELAY("国内 IM 代收（实验性）"),
    NOTIFY_HUB("通知与音频中心"),
    LIGHT_ON_NOTIFICATION("息屏通知亮屏"),
    NOTIFICATION_RECORDER("通知记录"),
    AUDIO_FOCUS_HISTORY("音频焦点历史"),

    // 系统与诊断
    GITHUB_AUTO_UPDATE("GitHub 自动更新"),
    MEMORY_OPTIMIZER("内存深度优化"),
    LAN_SYNC("局域网配置与 AI 接口"),
    BEHAVIOR_INSIGHTS("行为洞察与习惯统计"),
    OPTIMIZE_PRESETS("一键优化与配置模板"),
    LOGS("内核日志与诊断")
}

enum class PkgSetRuleKind {
    SMART_FREEZE,
    ENABLE_ON_LAUNCH,
    BG_RESTRICT,
    TASK_REMOVAL_CLEAN,
    START_BLOCK,
    RESIDENT,
    SMART_STANDBY,
    APP_LOCK,
    TASK_BLUR,
    OPS_REMINDER_PKG,
    SENSOR_OFF,
    PREVENT_UNINSTALL,
    PREVENT_CLEAR_DATA,
    PREVENT_UPDATE,
    RECENT_EXCLUDE,
    RECENT_INCLUDE,
    LIGHT_ON_NOTIFICATION
}
