package io.github.noctis.model

/**
 * Editable Home dashboard widgets (inspired by FlClash's customizable dashboard grid).
 * Persisted in [NoctisConfig.homeWidgets] in exact user display order.
 */
enum class HomeWidgetId(
    val title: String,
    val subtitle: String,
    val fullWidth: Boolean = false
) {
    SYSTEM_TELEMETRY(
        title = "内存与算力仪表盘",
        subtitle = "实时 RAM 环形表、CPU 曲线与 Swap 分区",
        fullWidth = true
    ),
    QUICK_BOOST(
        title = "一键加速",
        subtitle = "单击释放后台内存 · 长按加速设置",
        fullWidth = false
    ),
    QUICK_FREEZE(
        title = "一键冻结",
        subtitle = "单击冻结活跃目标 · 长按冻结策略",
        fullWidth = false
    ),
    QUICK_DRAWER(
        title = "冻结抽屉",
        subtitle = "单击打开抽屉 · 长按快捷管理",
        fullWidth = false
    ),
    QUICK_PRESETS(
        title = "优化预设",
        subtitle = "单击查看模板 · 长按导入配置",
        fullWidth = false
    ),
    STAT_FREEZE(
        title = "智能冻结",
        subtitle = "冻结名单状态与一键进管理",
        fullWidth = false
    ),
    STAT_PROCESS(
        title = "运行进程",
        subtitle = "活跃与缓存进程实时计数",
        fullWidth = false
    ),
    STAT_BG_CONTROL(
        title = "后台治理",
        subtitle = "息屏强停、自启拦截与常驻统计",
        fullWidth = false
    ),
    STAT_VIRTUAL_GALLERY(
        title = "虚拟相册",
        subtitle = "相册沙盒守护状态与临时放行",
        fullWidth = false
    ),
    STAT_TRAFFIC(
        title = "流量悬浮窗",
        subtitle = "实时网速、今日用量与快捷开关",
        fullWidth = false
    ),
    STAT_MEMORY_OPT(
        title = "内存深度优化",
        subtitle = "锁屏温和瘦身、ZRAM 与子进程清理",
        fullWidth = false
    ),
    STAT_INSIGHTS(
        title = "行为洞察",
        subtitle = "本地习惯画像与省电进化建议",
        fullWidth = false
    ),
    STAT_LAN_SYNC(
        title = "局域网服务",
        subtitle = "局域网 AI 读写配置接口状态",
        fullWidth = false
    );

    companion object {
        val DEFAULT_ORDER: List<HomeWidgetId> = listOf(
            SYSTEM_TELEMETRY,
            QUICK_BOOST,
            QUICK_FREEZE,
            QUICK_DRAWER,
            QUICK_PRESETS,
            STAT_FREEZE,
            STAT_PROCESS,
            STAT_BG_CONTROL,
            STAT_VIRTUAL_GALLERY
        )

        fun fromNameOrNull(raw: String?): HomeWidgetId? =
            entries.firstOrNull { it.name == raw }

        fun sanitize(raw: List<HomeWidgetId>): List<HomeWidgetId> {
            val distinct = raw.distinct()
            return if (distinct.isEmpty()) DEFAULT_ORDER else distinct
        }
    }
}
