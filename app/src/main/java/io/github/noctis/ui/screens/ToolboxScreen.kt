package io.github.noctis.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MarkChatUnread
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.SensorsOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.BuildConfig
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.CardLaunchOrigin
import io.github.noctis.ui.theme.LocalActiveExpandingCardKeyState
import io.github.noctis.ui.theme.LocalCardLaunchReporter
import io.github.noctis.ui.theme.LocalLayer1TransformActive
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.recordToGraphicsLayer

private data class ToolTile(
    val title: String,
    val subtitle: String,
    val keywords: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

private data class ToolSection(
    val title: String,
    val tint: Color,
    val tiles: List<ToolTile>
)

/**
 * Organized, searchable 2-column Bento Toolbox:
 * - One cohesive calm accent per category (no neon rainbow noise)
 * - Every tool shows a concise 1-line subtitle or live count
 * - No primary-tab duplicates cluttering the top
 */
@Composable
fun ToolboxScreen(
    state: MainUiState,
    vm: MainViewModel,
    onNavigate: (FeatureRoute) -> Unit
) {
    val ext = LocalNoctisColors.current
    val cfg = state.config
    val runtimeStatus = state.runtimeStatus
    val lanState by io.github.noctis.service.LanConfigServer.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var showPreUninstallDialog by remember { mutableStateOf(false) }

    val sensorCount = cfg.sensorOffPkgSet().size
    val bgRuleTotal = cfg.bgRestrictPkgs.size + cfg.startBlockPkgs.size + cfg.taskRemovalCleanPkgs.size + cfg.residentPkgs.size
    val protectTotal = cfg.preventUninstallPkgs.size + cfg.preventClearDataPkgs.size + cfg.preventUpdatePkgs.size
    val privacyShieldTotal = cfg.privacyCheats.size + cfg.taskBlurPkgs.size
    val jumpTotal = cfg.launchOtherAppRules.size + cfg.trampolineRules.size + cfg.hiddenShortcuts.size

    val sections = listOf(
        ToolSection(
            title = "后台与优化",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            tiles = listOf(
                ToolTile(
                    title = "内存深度优化",
                    subtitle = if (cfg.memAutoTrimOnScreenOff || cfg.memAutoCleanChildOnScreenOff) {
                        "锁屏自动瘦身已开启 · ZRAM / ART"
                    } else {
                        "温和瘦身 · 子进程清理 · ART 编译"
                    },
                    keywords = "内存 优化 瘦身 trim zram 压缩 子进程 小程序 预编译 dexopt art speed-profile space-profile memory",
                    icon = Icons.Outlined.Memory
                ) { onNavigate(FeatureRoute.MEMORY_OPTIMIZER) },
                ToolTile(
                    title = "局域网配置服务",
                    subtitle = if (lanState.running) {
                        "运行中 · ${lanState.urls.firstOrNull() ?: "端口 ${lanState.port}"}"
                    } else {
                        "让电脑 / AI 通过局域网读写配置"
                    },
                    keywords = "局域网 lan wifi http api ai 远程 配置 同步 助手 claude codex openclaw",
                    icon = Icons.Outlined.Lan
                ) { onNavigate(FeatureRoute.LAN_SYNC) },
                ToolTile(
                    title = "行为洞察统计",
                    subtitle = if (cfg.telemetryEnabled) {
                        "纯本地 ${cfg.telemetryRetentionDays} 天滚动 · 供 AI 分析"
                    } else {
                        "已暂停本地记录"
                    },
                    keywords = "习惯 行为 统计 洞察 画像 学习 进化 ai 隐私 本地 insights telemetry",
                    icon = Icons.Outlined.Insights
                ) { onNavigate(FeatureRoute.BEHAVIOR_INSIGHTS) },
                ToolTile(
                    title = "一键优化模板",
                    subtitle = "预设方案与 AI 配置导入",
                    keywords = "一键 优化 模板 名单 ai json 导入 导出 preset template",
                    icon = Icons.Outlined.AutoAwesome
                ) { onNavigate(FeatureRoute.OPTIMIZE_PRESETS) },
                ToolTile(
                    title = "后台综合治理",
                    subtitle = if (bgRuleTotal > 0) "强停/自启/划卡/常驻 $bgRuleTotal 项" else "息屏强停 · 拦自启 · 划卡清 · 常驻",
                    keywords = "后台 息屏 强停 自启 拦截 链式 划卡 任务清理 常驻 白名单 乖巧 bg restrict start block task resident",
                    icon = Icons.Outlined.PauseCircleOutline
                ) { onNavigate(FeatureRoute.BG_CONTROL_HUB) },
                ToolTile(
                    title = "全部应用与最近",
                    subtitle = if (state.apps.isNotEmpty()) "共 ${state.apps.size} 项 · 组件与使用统计" else "组件管理与使用时间",
                    keywords = "应用 组件 禁用 缓存 最近打开 使用记录 历史 all apps usage",
                    icon = Icons.Outlined.Apps
                ) { onNavigate(FeatureRoute.APPS_HUB) },
                ToolTile(
                    title = "流量悬浮窗",
                    subtitle = if (cfg.trafficOverlay.enabled) "已开启 · 实时网速与流量榜" else "系统级网速浮窗与偷跑监控",
                    keywords = "流量 网速 悬浮窗 状态栏 实时 监控 带宽 上行 下行 traffic speed network overlay",
                    icon = Icons.Outlined.Speed
                ) { onNavigate(FeatureRoute.TRAFFIC_MONITOR) }
            )
        ),
        ToolSection(
            title = "隐私与权限保护",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            tiles = listOf(
                ToolTile(
                    title = "虚拟相册",
                    subtitle = if (cfg.virtualGalleryEnabled) "${cfg.virtualGalleryAllowedFolders.size} 目录 · ${cfg.virtualGalleryTempItems.count { it.isActive() }} 临时" else "隔离相册与临时放行",
                    keywords = "虚拟相册 截图 照片 隐私 相册隔离 gallery photo",
                    icon = Icons.Outlined.PhotoLibrary
                ) { onNavigate(FeatureRoute.VIRTUAL_GALLERY) },
                ToolTile(
                    title = "剪贴板隐私",
                    subtitle = if (cfg.clipboardGuardEnabled) {
                        "白名单 ${cfg.clipboardWhitelistPkgs.size} · ${cfg.clipboardPrivacyMode.label}"
                    } else {
                        "白名单锁屏放行 · 隐私拦截 · 定时清空"
                    },
                    keywords = "剪贴板 剪切板 白名单 锁屏 验证码 截图 同步 隐私 自动清空 审计 clipboard whitelist privacy",
                    icon = Icons.Outlined.ContentPaste
                ) { onNavigate(FeatureRoute.CLIPBOARD_PRIVACY) },
                ToolTile(
                    title = "应用锁",
                    subtitle = if (cfg.appLockPkgs.isNotEmpty()) "${cfg.appLockPkgs.size} 个已加锁" else "指纹 / PIN 验证",
                    keywords = "密码 指纹 时间 lock",
                    icon = Icons.Outlined.Lock
                ) { onNavigate(FeatureRoute.APP_LOCK) },
                ToolTile(
                    title = "权限管理",
                    subtitle = "35 项 AppOps",
                    keywords = "appops 剪贴板 定位 相机",
                    icon = Icons.Outlined.AdminPanelSettings
                ) { onNavigate(FeatureRoute.APP_OPS) },
                ToolTile(
                    title = "关闭传感器",
                    subtitle = if (cfg.globalSensorOff) "全局已开启" else if (sensorCount > 0) "$sensorCount 个限制" else "拦截摇一摇广告",
                    keywords = "摇一摇 开屏广告 陀螺仪 sensor",
                    icon = Icons.Outlined.SensorsOff
                ) { onNavigate(FeatureRoute.SENSOR_OFF) },
                ToolTile(
                    title = "隐匿与卡片防窥",
                    subtitle = if (privacyShieldTotal > 0) "$privacyShieldTotal 项配置 · 含隐私提醒" else "伪装 ID · 卡片模糊 · 敏感提醒",
                    keywords = "imei android id 隐藏列表 卡片模糊 遮罩 隐私提醒 剪贴板 cheat blur",
                    icon = Icons.Outlined.VisibilityOff
                ) { onNavigate(FeatureRoute.PRIVACY_SHIELD_HUB) },
                ToolTile(
                    title = "防误操作保护",
                    subtitle = if (protectTotal > 0) "$protectTotal 项保护" else "防卸载 · 防清数据 · 防更新",
                    keywords = "阻止卸载 清除数据 阻止更新 保护 防误删 uninstall clear update",
                    icon = Icons.Outlined.PhonelinkLock
                ) { onNavigate(FeatureRoute.APP_PROTECT_HUB) }
            )
        ),
        ToolSection(
            title = "自动化与拓展",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            tiles = listOf(
                ToolTile(
                    title = "情景模式",
                    subtitle = if (cfg.profileRules.isNotEmpty()) "${cfg.profileRules.count { it.enabled }} 条启用" else "自动化条件规则",
                    keywords = "自动化 规则 触发器 profile",
                    icon = Icons.Outlined.AutoAwesome
                ) { onNavigate(FeatureRoute.PROFILES) },
                ToolTile(
                    title = "跳转与快捷净化",
                    subtitle = if (jumpTotal > 0) "$jumpTotal 项规则" else "防互跳 · 移花接木 · 快捷菜单",
                    keywords = "跳其他应用 拦截 跳转 询问 移花接木 跳广告 净化快捷方式 launch trampoline shortcut",
                    icon = Icons.AutoMirrored.Outlined.Launch
                ) { onNavigate(FeatureRoute.JUMP_CONTROL_HUB) },
                ToolTile(
                    title = "唤醒与省电治理",
                    subtitle = if (cfg.blockedWakelocks.isNotEmpty() || cfg.blockedAlarms.isNotEmpty()) {
                        "唤醒锁 ${cfg.blockedWakelocks.size} · Alarm ${cfg.blockedAlarms.size} · 掉电溯源"
                    } else {
                        "WakeLock · Alarm 定时 · 息屏掉电溯源"
                    },
                    keywords = "省电 息屏耗电 掉电 溯源 续航 闹钟 定时 wakelock alarm battery drain",
                    icon = Icons.Outlined.ContentCut
                ) { onNavigate(FeatureRoute.WAKELOCK_BLOCKER) },
                ToolTile(
                    title = "经典双开",
                    subtitle = if (state.users.count { it.id != 0 } > 0) "${state.users.count { it.id != 0 }} 个分身空间" else "系统多用户分身",
                    keywords = "分身 多开 dual clone",
                    icon = Icons.Outlined.WorkOutline
                ) { onNavigate(FeatureRoute.DUAL_APPS) }
            )
        ),
        ToolSection(
            title = "通知与系统",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            tiles = listOf(
                ToolTile(
                    title = "推送代收（实验）",
                    subtitle = if (cfg.imRelayEnabled && cfg.imRelayPkgs.isNotEmpty()) "${cfg.imRelayPkgs.size} 个代收中 · 可能丢消息" else "实验性功能，可能丢消息",
                    keywords = "微信 qq 钉钉 飞书 企业微信 im 代收 推送 push relay",
                    icon = Icons.Outlined.MarkChatUnread
                ) { onNavigate(FeatureRoute.IM_RELAY) },
                ToolTile(
                    title = "通知与音频中心",
                    subtitle = "通知记录 · 息屏亮屏 · 音频焦点",
                    keywords = "通知记录 历史 撤回 息屏 亮屏 音频焦点 音乐 打断 notification light audio",
                    icon = Icons.Outlined.NotificationsNone
                ) { onNavigate(FeatureRoute.NOTIFY_HUB) },
                ToolTile(
                    title = "内核日志与诊断",
                    subtitle = if (runtimeStatus != null) "${runtimeStatus.hooks.values.count { it.startsWith("OK") }} Hook 正常" else "诊断与配置导出",
                    keywords = "hook 状态 诊断 ipc logs",
                    icon = Icons.AutoMirrored.Outlined.Article
                ) { onNavigate(FeatureRoute.LOGS) },
                ToolTile(
                    title = "检查更新",
                    subtitle = when {
                        state.checkingUpdate -> "正在检测新版本..."
                        state.updateInfo?.hasUpdate == true -> "发现新版本 ${state.updateInfo.tagName}"
                        else -> "当前 v${BuildConfig.VERSION_NAME} · GitHub"
                    },
                    keywords = "更新 版本 检查 github release update version",
                    icon = Icons.Outlined.SystemUpdateAlt
                ) { vm.checkForUpdates(silent = false) },
                ToolTile(
                    title = "导入旧配置",
                    subtitle = "扫描迁移旧版配置",
                    keywords = "迁移 xml 恢复 legacy",
                    icon = Icons.Outlined.Download
                ) { vm.scanLegacyConfig() },
                ToolTile(
                    title = "卸载前一键恢复",
                    subtitle = "解冻全部应用并还原限制",
                    keywords = "卸载 恢复 解冻 重置 退出 安全 uninstall restore reset",
                    icon = Icons.Outlined.Restore
                ) { showPreUninstallDialog = true }
            )
        )
    )

    val q = query.trim().lowercase()
    val filteredSections = remember(sections, q) {
        if (q.isEmpty()) sections
        else sections.mapNotNull { sec ->
            val matched = sec.tiles.filter {
                it.title.lowercase().contains(q) ||
                    it.subtitle.lowercase().contains(q) ||
                    it.keywords.lowercase().contains(q)
            }
            if (matched.isEmpty()) null else sec.copy(tiles = matched)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "toolbox_search") {
            NoctisSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "搜索功能（如：摇一摇、应用锁、双开、日志）"
            )
        }

        if (filteredSections.isEmpty()) {
            item(key = "toolbox_empty") {
                NoctisEmptyState(
                    title = "未找到匹配「$query」的功能",
                    subtitle = "试试输入更简短的关键词",
                    icon = Icons.Outlined.SearchOff
                )
            }
        } else {
            filteredSections.forEach { section ->
                item(key = "hdr_${section.title}") {
                    NoctisSectionHeader(
                        title = section.title,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                item(key = "grid_${section.title}") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        section.tiles.chunked(2).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.forEach { tile ->
                                    ToolboxTileCard(
                                        tile = tile,
                                        tint = section.tint,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (row.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(6.dp)) }
    }

    if (showPreUninstallDialog) {
        PreUninstallRestoreDialog(
            state = state,
            vm = vm,
            onDismiss = { showPreUninstallDialog = false }
        )
    }
}

@Composable
private fun ToolboxTileCard(
    tile: ToolTile,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val reportLaunchOrigin = LocalCardLaunchReporter.current
    val activeExpandingKeyState = LocalActiveExpandingCardKeyState.current
    val layer1ScaledState = LocalLayer1TransformActive.current
    val tileContentLayer = rememberGraphicsLayer()
    val tileContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
    val tileKey = "tool_${tile.title}"
    var tileBounds by remember { mutableStateOf<Rect?>(null) }

    NoctisCard(
        modifier = modifier
            .height(64.dp)
            .onGloballyPositioned { coords ->
                if (!layer1ScaledState.value) {
                    tileBounds = coords.boundsInRoot()
                }
            }
            .graphicsLayer {
                alpha = if (activeExpandingKeyState.value == tileKey) 0f else 1f
            },
        cornerRadius = 15.dp,
        onClick = {
            tileBounds?.let { rect ->
                reportLaunchOrigin?.invoke(
                    CardLaunchOrigin(
                        key = tileKey,
                        rect = rect,
                        cornerRadius = 15.dp,
                        containerColor = tileContainerColor,
                        contentLayer = tileContentLayer,
                        title = tile.title,
                        subtitle = tile.subtitle,
                        icon = tile.icon,
                        iconTint = tint
                    )
                )
            }
            tile.onClick()
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .recordToGraphicsLayer(tileContentLayer)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tile.icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tile.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = tile.subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
