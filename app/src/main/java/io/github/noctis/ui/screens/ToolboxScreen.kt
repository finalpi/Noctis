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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material.icons.outlined.AcUnit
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
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.SensorsOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.bounceClick

private data class ToolTile(
    val title: String,
    val keywords: String,
    val icon: ImageVector,
    val tint: Color,
    val badge: String? = null,
    val onClick: () -> Unit
)

private data class ToolSection(
    val title: String,
    val tiles: List<ToolTile>
)

/**
 * Searchable All-29-Features Toolbox Screen.
 * Lets users find any tool immediately by name or keyword (e.g. "摇一摇", "双开", "支付", "日志").
 */
@Composable
fun ToolboxScreen(
    state: MainUiState,
    vm: MainViewModel,
    onNavigate: (FeatureRoute) -> Unit
) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val cfg = state.config
    val runtimeStatus = state.runtimeStatus
    var query by remember { mutableStateOf("") }

    val runningThirdPartyCount = remember(state.runningApps, state.cachedApps) {
        state.runningApps.count { !it.isSystem } + state.cachedApps.count { !it.isSystem }
    }
    val sensorCount = cfg.sensorOffPkgSet().size

    val sections = listOf(
        ToolSection(
            title = "核心控制",
            tiles = listOf(
                ToolTile("一键加速", "清理 内存 释放 boost", Icons.Outlined.RocketLaunch, ext.emerald) { vm.runOneKeyBoost() },
                ToolTile("进程管理", "cpu 内存 运行 服务 process", Icons.Outlined.Memory, ext.frost, runningThirdPartyCount.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.PROCESS_MANAGE) },
                ToolTile("智能冻结", "冰箱 代理 唤醒 停用 freeze", Icons.Outlined.AcUnit, ext.frost, cfg.smartFreezePkgs.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.SMART_FREEZE) },
                ToolTile("后台运行", "息屏 强停 bg restrict", Icons.Outlined.PauseCircleOutline, ext.teal, cfg.bgRestrictPkgs.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.BG_RESTRICT) },
                ToolTile("后台启动", "自启 拦截 链式 start block", Icons.Outlined.Block, ext.rose, cfg.startBlockPkgs.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.START_BLOCK) },
                ToolTile("任务清理", "划卡 最近任务 隐藏 卡片 task", Icons.Outlined.CleaningServices, ext.violet, (cfg.taskRemovalCleanPkgs.size + cfg.recentForceExcludePkgs.size).takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.TASK_CLEAN) },
                ToolTile("最近打开", "使用记录 历史 usage", Icons.Outlined.History, ext.amber) {
                    vm.loadRecentUsage()
                    onNavigate(FeatureRoute.RECENT_APPS)
                },
                ToolTile("全部应用", "组件 禁用 缓存 all apps", Icons.Outlined.Apps, ext.amber, state.apps.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.ALL_APPS) }
            )
        ),
        ToolSection(
            title = "隐私防护",
            tiles = listOf(
                ToolTile("隐匿伪装", "imei android id 隐藏列表 cheat", Icons.Outlined.VisibilityOff, ext.violet, cfg.privacyCheats.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.PRIVACY_CHEAT) },
                ToolTile("权限管理", "appops 剪贴板 定位 相机", Icons.Outlined.AdminPanelSettings, ext.frost) { onNavigate(FeatureRoute.APP_OPS) },
                ToolTile("应用锁", "密码 指纹 时间 lock", Icons.Outlined.Lock, ext.emerald, cfg.appLockPkgs.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.APP_LOCK) },
                ToolTile("卡片模糊", "后台 遮罩 隐私 blur", Icons.Outlined.BlurOn, ext.rose, cfg.taskBlurPkgs.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.TASK_BLUR) },
                ToolTile("隐私提醒", "监控 相机 麦克风 剪贴板", Icons.Outlined.NotificationsActive, ext.rose, runtimeStatus?.privacyEvents?.size?.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.OPS_REMINDER) },
                ToolTile("关闭传感器", "摇一摇 开屏广告 陀螺仪 sensor", Icons.Outlined.SensorsOff, ext.violet, if (cfg.globalSensorOff) "全" else sensorCount.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.SENSOR_OFF) },
                ToolTile("阻止卸载", "保护 防误删 uninstall", Icons.Outlined.PhonelinkLock, ext.violet, cfg.preventUninstallPkgs.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.PREVENT_UNINSTALL) },
                ToolTile("阻止清数据", "保护 清除数据 clear", Icons.Outlined.DeleteForever, ext.amber, cfg.preventClearDataPkgs.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.PREVENT_CLEAR_DATA) },
                ToolTile("阻止更新", "商店 覆盖安装 update", Icons.Outlined.SystemUpdateAlt, ext.emerald, cfg.preventUpdatePkgs.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.PREVENT_UPDATE) }
            )
        ),
        ToolSection(
            title = "拓展与自动化",
            tiles = listOf(
                ToolTile("移花接木", "跳广告 重定向 trampoline", Icons.AutoMirrored.Outlined.AltRoute, ext.amber, cfg.trampolineRules.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.TRAMPOLINE) },
                ToolTile("情景模式", "自动化 规则 触发器 profile", Icons.Outlined.AutoAwesome, ext.violet, cfg.profileRules.count { it.enabled }.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.PROFILES) },
                ToolTile("乖巧模式", "待机 闲置 省电 standby", Icons.Outlined.Layers, ext.teal, cfg.smartStandbyPkgs.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.SMART_STANDBY) },
                ToolTile("唤醒锁拦截", "省电 息屏耗电 wakelock", Icons.Outlined.ContentCut, ext.rose, cfg.blockedWakelocks.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.WAKELOCK_BLOCKER) },
                ToolTile("经典双开", "分身 多开 dual clone", Icons.Outlined.WorkOutline, ext.teal, state.users.count { it.id != 0 }.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.DUAL_APPS) },
                ToolTile("跳其他应用", "拦截 跳转 询问 launch", Icons.AutoMirrored.Outlined.Launch, ext.amber, cfg.launchOtherAppRules.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.LAUNCH_OTHER_APP) },
                ToolTile("后台保护", "常驻 白名单 电池优化 resident", Icons.Outlined.Shield, ext.emerald, cfg.residentPkgs.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.RESIDENT) },
                ToolTile("净化快捷", "长按 菜单 隐藏 shortcut", Icons.Outlined.ContentCut, ext.frost, cfg.hiddenShortcuts.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.SHORTCUT_CLEANER) }
            )
        ),
        ToolSection(
            title = "通知与诊断",
            tiles = listOf(
                ToolTile("通知亮屏", "息屏 唤醒 提醒 light", Icons.Outlined.LightMode, ext.amber, cfg.lightOnNotificationPkgs.size.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.LIGHT_ON_NOTIFICATION) },
                ToolTile("通知记录", "历史 撤回 消息 notification", Icons.Outlined.NotificationsNone, ext.frost, runtimeStatus?.notifications?.size?.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.NOTIFICATION_RECORDER) },
                ToolTile("音频焦点", "音乐 打断 历史 audio", Icons.Outlined.GraphicEq, ext.frost, runtimeStatus?.audioFocusHistory?.size?.takeIf { it > 0 }?.toString()) { onNavigate(FeatureRoute.AUDIO_FOCUS_HISTORY) },
                ToolTile("内核日志", "hook 状态 诊断 ipc logs", Icons.AutoMirrored.Outlined.Article, ext.violet, runtimeStatus?.hooks?.values?.count { it.startsWith("OK") }?.toString()) { onNavigate(FeatureRoute.LOGS) },
                ToolTile("导入旧配置", "迁移 xml 恢复 legacy", Icons.Outlined.Download, ext.amber) { vm.scanLegacyConfig() }
            )
        )
    )

    val q = query.trim().lowercase()
    val filteredSections = remember(sections, q) {
        if (q.isEmpty()) sections
        else sections.mapNotNull { sec ->
            val matched = sec.tiles.filter { it.title.lowercase().contains(q) || it.keywords.lowercase().contains(q) }
            if (matched.isEmpty()) null else sec.copy(tiles = matched)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            NoctisSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "搜索 29 项功能（如：摇一摇、应用锁、双开、日志）"
            )
        }

        if (filteredSections.isEmpty()) {
            item {
                Text(
                    text = "没有找到匹配「$query」的功能",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp)
                )
            }
        } else {
            filteredSections.forEach { section ->
                item(key = "hdr_${section.title}") {
                    NoctisSectionHeader(title = section.title)
                }
                item(key = "card_${section.title}") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            section.tiles.chunked(4).forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    row.forEach { tile ->
                                        ToolboxGridItem(tile = tile, modifier = Modifier.weight(1f))
                                    }
                                    repeat(4 - row.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun ToolboxGridItem(
    tile: ToolTile,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .bounceClick(scaleDown = 0.94f, haptic = true, onClick = tile.onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tile.tint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tile.icon,
                    contentDescription = tile.title,
                    tint = tile.tint,
                    modifier = Modifier.size(23.dp)
                )
            }
            if (!tile.badge.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = tile.tint,
                    tonalElevation = 2.dp
                ) {
                    Text(
                        text = tile.badge,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = tile.title,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
