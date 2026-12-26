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
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MarkChatUnread
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.SensorsOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader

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
    var query by remember { mutableStateOf("") }

    val sensorCount = cfg.sensorOffPkgSet().size

    val sections = listOf(
        ToolSection(
            title = "后台与应用管理",
            tint = ext.frost,
            tiles = listOf(
                ToolTile(
                    title = "一键优化模板",
                    subtitle = "预设方案与 AI 配置导入",
                    keywords = "一键 优化 模板 名单 ai json 导入 导出 preset template",
                    icon = Icons.Outlined.AutoAwesome
                ) { onNavigate(FeatureRoute.OPTIMIZE_PRESETS) },
                ToolTile(
                    title = "后台运行",
                    subtitle = if (cfg.bgRestrictPkgs.isNotEmpty()) "${cfg.bgRestrictPkgs.size} 个受限" else "熄屏自动强停",
                    keywords = "息屏 强停 bg restrict",
                    icon = Icons.Outlined.PauseCircleOutline
                ) { onNavigate(FeatureRoute.BG_RESTRICT) },
                ToolTile(
                    title = "后台启动",
                    subtitle = if (cfg.startBlockPkgs.isNotEmpty()) "${cfg.startBlockPkgs.size} 个拦截" else "拦截关联唤醒",
                    keywords = "自启 拦截 链式 start block",
                    icon = Icons.Outlined.Block
                ) { onNavigate(FeatureRoute.START_BLOCK) },
                ToolTile(
                    title = "任务清理",
                    subtitle = if (cfg.taskRemovalCleanPkgs.size + cfg.recentForceExcludePkgs.size > 0) "${cfg.taskRemovalCleanPkgs.size + cfg.recentForceExcludePkgs.size} 项规则" else "划卡即清与卡片",
                    keywords = "划卡 最近任务 隐藏 卡片 task",
                    icon = Icons.Outlined.CleaningServices
                ) { onNavigate(FeatureRoute.TASK_CLEAN) },
                ToolTile(
                    title = "后台保护",
                    subtitle = if (cfg.residentPkgs.isNotEmpty()) "${cfg.residentPkgs.size} 个常驻" else "清理豁免白名单",
                    keywords = "常驻 白名单 电池优化 resident",
                    icon = Icons.Outlined.Shield
                ) { onNavigate(FeatureRoute.RESIDENT) },
                ToolTile(
                    title = "最近打开",
                    subtitle = "使用时间统计",
                    keywords = "使用记录 历史 usage",
                    icon = Icons.Outlined.History
                ) {
                    vm.loadRecentUsage()
                    onNavigate(FeatureRoute.RECENT_APPS)
                },
                ToolTile(
                    title = "全部应用",
                    subtitle = if (state.apps.isNotEmpty()) "共 ${state.apps.size} 项" else "组件与策略详情",
                    keywords = "组件 禁用 缓存 all apps",
                    icon = Icons.Outlined.Apps
                ) { onNavigate(FeatureRoute.ALL_APPS) }
            )
        ),
        ToolSection(
            title = "隐私与权限保护",
            tint = ext.emerald,
            tiles = listOf(
                ToolTile(
                    title = "虚拟相册",
                    subtitle = if (cfg.virtualGalleryEnabled) "${cfg.virtualGalleryAllowedFolders.size} 目录 · ${cfg.virtualGalleryTempItems.count { it.isActive() }} 临时" else "隔离相册与临时放行",
                    keywords = "虚拟相册 截图 照片 隐私 相册隔离 gallery photo",
                    icon = Icons.Outlined.PhotoLibrary
                ) { onNavigate(FeatureRoute.VIRTUAL_GALLERY) },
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
                    title = "隐匿伪装",
                    subtitle = if (cfg.privacyCheats.isNotEmpty()) "${cfg.privacyCheats.size} 个档案" else "伪装 ID 与应用列表",
                    keywords = "imei android id 隐藏列表 cheat",
                    icon = Icons.Outlined.VisibilityOff
                ) { onNavigate(FeatureRoute.PRIVACY_CHEAT) },
                ToolTile(
                    title = "关闭传感器",
                    subtitle = if (cfg.globalSensorOff) "全局已开启" else if (sensorCount > 0) "$sensorCount 个限制" else "拦截摇一摇广告",
                    keywords = "摇一摇 开屏广告 陀螺仪 sensor",
                    icon = Icons.Outlined.SensorsOff
                ) { onNavigate(FeatureRoute.SENSOR_OFF) },
                ToolTile(
                    title = "卡片模糊",
                    subtitle = if (cfg.taskBlurPkgs.isNotEmpty()) "${cfg.taskBlurPkgs.size} 个保护" else "多任务防窥遮罩",
                    keywords = "后台 遮罩 隐私 blur",
                    icon = Icons.Outlined.BlurOn
                ) { onNavigate(FeatureRoute.TASK_BLUR) },
                ToolTile(
                    title = "隐私提醒",
                    subtitle = if ((runtimeStatus?.privacyEvents?.size ?: 0) > 0) "${runtimeStatus?.privacyEvents?.size} 条记录" else "敏感调用监测",
                    keywords = "监控 相机 麦克风 剪贴板",
                    icon = Icons.Outlined.NotificationsActive
                ) { onNavigate(FeatureRoute.OPS_REMINDER) },
                ToolTile(
                    title = "阻止卸载",
                    subtitle = if (cfg.preventUninstallPkgs.isNotEmpty()) "${cfg.preventUninstallPkgs.size} 个保护" else "防误删应用",
                    keywords = "保护 防误删 uninstall",
                    icon = Icons.Outlined.PhonelinkLock
                ) { onNavigate(FeatureRoute.PREVENT_UNINSTALL) },
                ToolTile(
                    title = "阻止清数据",
                    subtitle = if (cfg.preventClearDataPkgs.isNotEmpty()) "${cfg.preventClearDataPkgs.size} 个保护" else "防清除用户数据",
                    keywords = "保护 清除数据 clear",
                    icon = Icons.Outlined.DeleteForever
                ) { onNavigate(FeatureRoute.PREVENT_CLEAR_DATA) },
                ToolTile(
                    title = "阻止更新",
                    subtitle = if (cfg.preventUpdatePkgs.isNotEmpty()) "${cfg.preventUpdatePkgs.size} 个保护" else "防商店覆盖安装",
                    keywords = "商店 覆盖安装 update",
                    icon = Icons.Outlined.SystemUpdateAlt
                ) { onNavigate(FeatureRoute.PREVENT_UPDATE) }
            )
        ),
        ToolSection(
            title = "拓展与自动化",
            tint = ext.violet,
            tiles = listOf(
                ToolTile(
                    title = "乖巧模式",
                    subtitle = if (cfg.smartStandbyPkgs.isNotEmpty()) "${cfg.smartStandbyPkgs.size} 个配置" else "优雅休眠不藏图标",
                    keywords = "待机 闲置 省电 standby",
                    icon = Icons.Outlined.Layers
                ) { onNavigate(FeatureRoute.SMART_STANDBY) },
                ToolTile(
                    title = "情景模式",
                    subtitle = if (cfg.profileRules.isNotEmpty()) "${cfg.profileRules.count { it.enabled }} 条启用" else "自动化条件规则",
                    keywords = "自动化 规则 触发器 profile",
                    icon = Icons.Outlined.AutoAwesome
                ) { onNavigate(FeatureRoute.PROFILES) },
                ToolTile(
                    title = "跳其他应用",
                    subtitle = if (cfg.launchOtherAppRules.isNotEmpty()) "${cfg.launchOtherAppRules.size} 个规则" else "拦截或询问跳转",
                    keywords = "拦截 跳转 询问 launch",
                    icon = Icons.AutoMirrored.Outlined.Launch
                ) { onNavigate(FeatureRoute.LAUNCH_OTHER_APP) },
                ToolTile(
                    title = "移花接木",
                    subtitle = if (cfg.trampolineRules.isNotEmpty()) "${cfg.trampolineRules.size} 条规则" else "页面重定向替换",
                    keywords = "跳广告 重定向 trampoline",
                    icon = Icons.AutoMirrored.Outlined.AltRoute
                ) { onNavigate(FeatureRoute.TRAMPOLINE) },
                ToolTile(
                    title = "唤醒锁拦截",
                    subtitle = if (cfg.blockedWakelocks.isNotEmpty()) "${cfg.blockedWakelocks.size} 项拦截" else "治理息屏耗电",
                    keywords = "省电 息屏耗电 wakelock",
                    icon = Icons.Outlined.ContentCut
                ) { onNavigate(FeatureRoute.WAKELOCK_BLOCKER) },
                ToolTile(
                    title = "经典双开",
                    subtitle = if (state.users.count { it.id != 0 } > 0) "${state.users.count { it.id != 0 }} 个分身空间" else "系统多用户分身",
                    keywords = "分身 多开 dual clone",
                    icon = Icons.Outlined.WorkOutline
                ) { onNavigate(FeatureRoute.DUAL_APPS) },
                ToolTile(
                    title = "净化快捷方式",
                    subtitle = if (cfg.hiddenShortcuts.isNotEmpty()) "${cfg.hiddenShortcuts.size} 项隐藏" else "过滤长按冗余菜单",
                    keywords = "长按 菜单 隐藏 shortcut",
                    icon = Icons.Outlined.ContentCut
                ) { onNavigate(FeatureRoute.SHORTCUT_CLEANER) }
            )
        ),
        ToolSection(
            title = "通知与系统诊断",
            tint = ext.amber,
            tiles = listOf(
                ToolTile(
                    title = "国内 IM 代收（实验）",
                    subtitle = if (cfg.imRelayEnabled && cfg.imRelayPkgs.isNotEmpty()) "${cfg.imRelayPkgs.size} 个代收中 · 可能丢消息" else "实验性功能，可能丢消息",
                    keywords = "微信 qq 钉钉 飞书 企业微信 im 代收 推送 push relay",
                    icon = Icons.Outlined.MarkChatUnread
                ) { onNavigate(FeatureRoute.IM_RELAY) },
                ToolTile(
                    title = "通知亮屏",
                    subtitle = if (cfg.lightOnNotificationPkgs.isNotEmpty()) "${cfg.lightOnNotificationPkgs.size} 个应用" else "息屏来通知亮屏",
                    keywords = "息屏 唤醒 提醒 light",
                    icon = Icons.Outlined.LightMode
                ) { onNavigate(FeatureRoute.LIGHT_ON_NOTIFICATION) },
                ToolTile(
                    title = "通知记录",
                    subtitle = if ((runtimeStatus?.notifications?.size ?: 0) > 0) "${runtimeStatus?.notifications?.size} 条留存" else "查看历史与撤回",
                    keywords = "历史 撤回 消息 notification",
                    icon = Icons.Outlined.NotificationsNone
                ) { onNavigate(FeatureRoute.NOTIFICATION_RECORDER) },
                ToolTile(
                    title = "音频焦点",
                    subtitle = if ((runtimeStatus?.audioFocusHistory?.size ?: 0) > 0) "${runtimeStatus?.audioFocusHistory?.size} 条记录" else "排查打断播音应用",
                    keywords = "音乐 打断 历史 audio",
                    icon = Icons.Outlined.GraphicEq
                ) { onNavigate(FeatureRoute.AUDIO_FOCUS_HISTORY) },
                ToolTile(
                    title = "内核日志",
                    subtitle = if (runtimeStatus != null) "${runtimeStatus.hooks.values.count { it.startsWith("OK") }} Hook 正常" else "诊断与配置导出",
                    keywords = "hook 状态 诊断 ipc logs",
                    icon = Icons.AutoMirrored.Outlined.Article
                ) { onNavigate(FeatureRoute.LOGS) },
                ToolTile(
                    title = "导入旧配置",
                    subtitle = "扫描迁移配置",
                    keywords = "迁移 xml 恢复 legacy",
                    icon = Icons.Outlined.Download
                ) { vm.scanLegacyConfig() }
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
}

@Composable
private fun ToolboxTileCard(
    tile: ToolTile,
    tint: Color,
    modifier: Modifier = Modifier
) {
    NoctisCard(
        modifier = modifier,
        cornerRadius = 16.dp,
        onClick = tile.onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tile.icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(19.dp)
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
