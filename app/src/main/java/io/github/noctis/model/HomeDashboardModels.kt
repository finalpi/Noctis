package io.github.noctis.model

/**
 * Editable Home dashboard widgets (FlClash-style customizable grid with auto full-width tiling).
 * Persisted in [NoctisConfig.homeWidgets] and [NoctisConfig.homeWideWidgets].
 */
enum class HomeWidgetId(
    val title: String,
    val subtitle: String,
    val alwaysFullWidth: Boolean = false
) {
    SYSTEM_TELEMETRY(
        title = "内存与算力仪表盘",
        subtitle = "实时 RAM 环形表、CPU 曲线与 Swap 分区",
        alwaysFullWidth = true
    ),
    QUICK_BOOST(
        title = "一键加速",
        subtitle = "单击释放后台内存 · 长按设置"
    ),
    QUICK_FREEZE(
        title = "一键冻结",
        subtitle = "单击冻结活跃目标 · 长按策略"
    ),
    QUICK_DRAWER(
        title = "冻结抽屉",
        subtitle = "单击打开抽屉 · 长按管理"
    ),
    QUICK_PRESETS(
        title = "优化预设",
        subtitle = "单击查看模板 · 长按导入"
    ),
    STAT_FREEZE(
        title = "智能冻结",
        subtitle = "冻结名单状态与一键进管理"
    ),
    STAT_PROCESS(
        title = "运行进程",
        subtitle = "活跃与缓存进程实时计数"
    ),
    STAT_BG_CONTROL(
        title = "后台治理",
        subtitle = "息屏强停、自启拦截与常驻统计"
    ),
    STAT_VIRTUAL_GALLERY(
        title = "虚拟相册",
        subtitle = "相册沙盒守护状态与临时放行"
    ),
    STAT_CLIPBOARD(
        title = "剪贴板隐私",
        subtitle = "白名单锁屏放行、隐私拦截与自动清空"
    ),
    STAT_TRAFFIC(
        title = "流量悬浮窗",
        subtitle = "实时网速、今日用量与快捷开关"
    ),
    STAT_MEMORY_OPT(
        title = "内存深度优化",
        subtitle = "锁屏温和瘦身、ZRAM 与子进程清理"
    ),
    STAT_INSIGHTS(
        title = "行为洞察",
        subtitle = "本地习惯画像与省电进化建议"
    ),
    STAT_LAN_SYNC(
        title = "局域网服务",
        subtitle = "局域网 AI 读写配置接口状态"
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

        /**
         * Anti-orphan 2-column grid packer:
         * - [alwaysFullWidth] or user-pinned wide widgets occupy 2 columns.
         * - Consecutive half-width widgets pair 2-per-row.
         * - Whenever a run of half-width widgets has an ODD count (before a full-width widget or at list end),
         *   its trailing orphan automatically expands to FULL width (2 columns) so NO row ever has an ugly half-empty hole!
         */
        fun computeRenderedWidgets(
            widgets: List<HomeWidgetId>,
            wideIds: Set<HomeWidgetId> = emptySet()
        ): List<RenderedHomeWidget> {
            val clean = sanitize(widgets)
            val result = mutableListOf<RenderedHomeWidget>()
            var pendingHalfIndex = -1

            for (id in clean) {
                val pinnedWide = id.alwaysFullWidth || id in wideIds
                if (pinnedWide) {
                    if (pendingHalfIndex >= 0) {
                        val orphan = result[pendingHalfIndex]
                        result[pendingHalfIndex] = orphan.copy(isFullWidth = true)
                        pendingHalfIndex = -1
                    }
                    result += RenderedHomeWidget(id = id, isFullWidth = true, userPinnedWide = id in wideIds)
                } else {
                    result += RenderedHomeWidget(id = id, isFullWidth = false, userPinnedWide = false)
                    pendingHalfIndex = if (pendingHalfIndex < 0) result.lastIndex else -1
                }
            }

            if (pendingHalfIndex >= 0) {
                val orphan = result[pendingHalfIndex]
                result[pendingHalfIndex] = orphan.copy(isFullWidth = true)
            }
            return result
        }
    }
}

data class RenderedHomeWidget(
    val id: HomeWidgetId,
    val isFullWidth: Boolean,
    val userPinnedWide: Boolean
)
