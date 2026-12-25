package io.github.noctis.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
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
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.SensorsOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.root.RootProcessController
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import kotlinx.coroutines.delay

private data class GridTileItem(
    val label: String,
    val icon: ImageVector,
    val tint: Color,
    val badge: String? = null,
    val onClick: () -> Unit
)

/**
 * Noctis Home Dashboard Screen:
 * 1. Top live CPU / RAM / Swap Dashboard Card -> tap opens 进程管理
 * 2. Live "正在运行 · N 个应用" Preview Strip Card -> tap opens 进程管理
 * 3. Compact kernel status pill -> tap opens 内核日志
 * 4. 4 feature groups (核心控制 incl. 进程管理 / 隐私 / 拓展 / 通知中心) + 系统与迁移
 */
@Composable
fun HomeGridScreen(
    state: MainUiState,
    vm: MainViewModel,
    onNavigate: (FeatureRoute) -> Unit
) {
    val cfg = state.config
    val runtimeStatus = state.runtimeStatus
    val runtimeActive = runtimeStatus?.active == true
    val xposedOk = state.xposedState.connected && state.xposedState.hasSystemScope
    var showBoostSettings by remember { mutableStateOf(false) }

    // Keep CPU/RAM/Swap live every 4s while on Home
    LaunchedEffect(state.hasBackend) {
        if (!state.hasBackend) return@LaunchedEffect
        while (true) {
            delay(4000)
            vm.refreshHomeOverviewOnly()
        }
    }

    val runningThirdParty = remember(state.runningApps, state.cachedApps) {
        (state.runningApps.filterNot { it.isSystem } + state.cachedApps.filterNot { it.isSystem })
    }
    val totalRunningCount = state.runningApps.size + state.cachedApps.size

    val coreTiles = listOf(
        GridTileItem("一键加速", Icons.Outlined.RocketLaunch, Color(0xFF66BB6A)) { vm.runOneKeyBoost() },
        GridTileItem(
            "进程管理",
            Icons.Outlined.Memory,
            Color(0xFF29B6F6),
            badge = runningThirdParty.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.PROCESS_MANAGE) },
        GridTileItem(
            "后台启动",
            Icons.Outlined.Block,
            Color(0xFFEF5350),
            badge = cfg.startBlockPkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.START_BLOCK) },
        GridTileItem(
            "后台运行",
            Icons.Outlined.PauseCircleOutline,
            Color(0xFF26C6DA),
            badge = cfg.bgRestrictPkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.BG_RESTRICT) },
        GridTileItem(
            "任务清理",
            Icons.Outlined.CleaningServices,
            Color(0xFFAB47BC),
            badge = (cfg.taskRemovalCleanPkgs.size + cfg.recentForceExcludePkgs.size + cfg.recentForceIncludePkgs.size)
                .takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.TASK_CLEAN) },
        GridTileItem(
            "智能冻结",
            Icons.Outlined.AcUnit,
            Color(0xFF42A5F5),
            badge = cfg.smartFreezePkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.SMART_FREEZE) },
        GridTileItem("最近打开的应用", Icons.Outlined.History, Color(0xFFFFA726)) {
            vm.loadRecentUsage()
            onNavigate(FeatureRoute.RECENT_APPS)
        },
        GridTileItem(
            "查看全部应用",
            Icons.Outlined.Apps,
            Color(0xFFD4A24C),
            badge = state.apps.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.ALL_APPS) }
    )

    val sensorCount = cfg.sensorOffPkgSet().size
    val privacyTiles = listOf(
        GridTileItem(
            "隐匿",
            Icons.Outlined.VisibilityOff,
            Color(0xFF7E57C2),
            badge = cfg.privacyCheats.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.PRIVACY_CHEAT) },
        GridTileItem("权限管理", Icons.Outlined.AdminPanelSettings, Color(0xFF78909C)) {
            onNavigate(FeatureRoute.APP_OPS)
        },
        GridTileItem(
            "应用锁",
            Icons.Outlined.Lock,
            Color(0xFF66BB6A),
            badge = cfg.appLockPkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.APP_LOCK) },
        GridTileItem(
            "卡片模糊",
            Icons.Outlined.BlurOn,
            Color(0xFFEC407A),
            badge = cfg.taskBlurPkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.TASK_BLUR) },
        GridTileItem(
            "隐私提醒",
            Icons.Outlined.NotificationsActive,
            Color(0xFFEF9A9A),
            badge = runtimeStatus?.privacyEvents?.size?.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.OPS_REMINDER) },
        GridTileItem(
            "关闭传感器",
            Icons.Outlined.SensorsOff,
            Color(0xFFBA68C8),
            badge = if (cfg.globalSensorOff) "全" else sensorCount.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.SENSOR_OFF) },
        GridTileItem(
            "阻止卸载",
            Icons.Outlined.PhonelinkLock,
            Color(0xFFCE93D8),
            badge = cfg.preventUninstallPkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.PREVENT_UNINSTALL) },
        GridTileItem(
            "阻止清除数据",
            Icons.Outlined.DeleteForever,
            Color(0xFFFFB74D),
            badge = cfg.preventClearDataPkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.PREVENT_CLEAR_DATA) },
        GridTileItem(
            "阻止更新",
            Icons.Outlined.SystemUpdateAlt,
            Color(0xFF81C784),
            badge = cfg.preventUpdatePkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.PREVENT_UPDATE) }
    )

    val extensionTiles = listOf(
        GridTileItem(
            "移花接木",
            Icons.AutoMirrored.Outlined.AltRoute,
            Color(0xFFFF8A65),
            badge = cfg.trampolineRules.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.TRAMPOLINE) },
        GridTileItem(
            "情景模式",
            Icons.Outlined.AutoAwesome,
            Color(0xFF7986CB),
            badge = cfg.profileRules.count { it.enabled }.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.PROFILES) },
        GridTileItem(
            "乖巧模式",
            Icons.Outlined.Layers,
            Color(0xFF90A4AE),
            badge = cfg.smartStandbyPkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.SMART_STANDBY) },
        GridTileItem(
            "唤醒锁拦截",
            Icons.Outlined.ContentCut,
            Color(0xFFF06292),
            badge = cfg.blockedWakelocks.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.WAKELOCK_BLOCKER) },
        GridTileItem(
            "经典双开",
            Icons.Outlined.WorkOutline,
            Color(0xFF4DB6AC),
            badge = state.users.count { it.id != 0 }.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.DUAL_APPS) },
        GridTileItem(
            "打开其他应用",
            Icons.AutoMirrored.Outlined.Launch,
            Color(0xFFA1887F),
            badge = cfg.launchOtherAppRules.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.LAUNCH_OTHER_APP) },
        GridTileItem(
            "后台保护",
            Icons.Outlined.Shield,
            Color(0xFF66BB6A),
            badge = cfg.residentPkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.RESIDENT) },
        GridTileItem(
            "净化快捷方式",
            Icons.Outlined.ContentCut,
            Color(0xFF29B6F6),
            badge = cfg.hiddenShortcuts.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.SHORTCUT_CLEANER) }
    )

    val notificationTiles = listOf(
        GridTileItem(
            "息屏通知亮屏",
            Icons.Outlined.LightMode,
            Color(0xFFFFCA28),
            badge = cfg.lightOnNotificationPkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.LIGHT_ON_NOTIFICATION) },
        GridTileItem(
            "通知记录",
            Icons.Outlined.NotificationsNone,
            Color(0xFF4FC3F7),
            badge = runtimeStatus?.notifications?.size?.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.NOTIFICATION_RECORDER) },
        GridTileItem(
            "音频焦点历史",
            Icons.Outlined.GraphicEq,
            Color(0xFF64B5F6),
            badge = runtimeStatus?.audioFocusHistory?.size?.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.AUDIO_FOCUS_HISTORY) }
    )

    val systemTiles = listOf(
        GridTileItem("导入旧配置", Icons.Outlined.Download, Color(0xFFFFB74D)) { vm.scanLegacyConfig() },
        GridTileItem("加速设置", Icons.Outlined.Tune, Color(0xFF66BB6A)) { showBoostSettings = true },
        GridTileItem(
            "内核日志",
            Icons.AutoMirrored.Outlined.Article,
            Color(0xFF9575CD),
            badge = runtimeStatus?.hooks?.values?.count { it.startsWith("OK") }?.toString()
        ) { onNavigate(FeatureRoute.LOGS) }
    )

    val ov = state.systemOverview

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Section 1: CPU & RAM/Swap Dashboard Card (click -> ProcessManage)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onNavigate(FeatureRoute.PROCESS_MANAGE) },
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Speed, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Text("CPU & 内存实时监控", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "CPU ${ov.cpuPercent}%",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "进入进程管理", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // RAM bar
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("内存 (RAM)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                        Text(
                            text = if (ov.memTotalMb > 0) {
                                "${RootProcessController.formatMemMb(ov.memUsedMb)} / ${RootProcessController.formatMemMb(ov.memTotalMb)} · ${ov.memUsedPercent}%（可用 ${RootProcessController.formatMemMb(ov.memAvailMb)}）"
                            } else "请在 LSPosed 启用 Noctis（system）并重启",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (ov.memUsedPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                    )
                }

                // Swap bar
                if (ov.swapEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("虚拟内存 (Swap)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${RootProcessController.formatMemMb(ov.swapUsedMb)} / ${RootProcessController.formatMemMb(ov.swapTotalMb)} · ${ov.swapUsedPercent}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (ov.swapUsedPercent / 100f).coerceIn(0f, 1f) },
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }
                }
            }
        }

        // Section 2: Running Apps Card with Icon Preview Strip (click -> ProcessManage)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onNavigate(FeatureRoute.PROCESS_MANAGE) },
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "正在运行 · ${runningThirdParty.size} 个第三方应用",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "活跃进程组 ${state.runningApps.size} · 后台缓存 ${state.cachedApps.size}（共 $totalRunningCount 项，点此查看 CPU/内存并停止）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "查看正在运行应用", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (runningThirdParty.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        runningThirdParty.take(7).forEach { app ->
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 34.dp)
                        }
                        if (runningThirdParty.size > 7) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                Text(
                                    text = "+${runningThirdParty.size - 7}",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Compact Xposed / Kernel Status Strip (click -> Logs)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onNavigate(FeatureRoute.LOGS) },
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (state.lspEngineActive || runtimeActive || xposedOk) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                }
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.VerifiedUser, null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = when {
                        state.lspEngineActive -> {
                            val ok = runtimeStatus?.hooks?.values?.count { it.startsWith("OK") } ?: 0
                            val total = runtimeStatus?.hooks?.size ?: 0
                            "纯 LSP 内核已接管 ($ok/$total Hook · 零 Root) · 冻结 ${cfg.smartFreezePkgs.size} · 后台 ${cfg.bgRestrictPkgs.size}"
                        }
                        runtimeActive -> {
                            val ok = runtimeStatus.hooks.values.count { it.startsWith("OK") }
                            val total = runtimeStatus.hooks.size
                            "system_server 已激活 ($ok/$total Hook) · 冻结 ${cfg.smartFreezePkgs.size} · 后台 ${cfg.bgRestrictPkgs.size}"
                        }
                        xposedOk -> "LSPosed 已连接 · 重启后进入纯 LSP 零 Root 模式 · 冻结 ${cfg.smartFreezePkgs.size} · 后台 ${cfg.bgRestrictPkgs.size}"
                        state.rootAvailable -> "Root 回退模式（待重启激活纯 LSP） · 冻结 ${cfg.smartFreezePkgs.size} · 后台 ${cfg.bgRestrictPkgs.size}"
                        else -> "请在 LSPosed 启用 Noctis（系统框架 system）并重启"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        TileGroupCard(title = null, tiles = coreTiles)
        TileGroupCard(title = "隐私", tiles = privacyTiles)
        TileGroupCard(title = "拓展", tiles = extensionTiles)
        TileGroupCard(title = "通知中心", tiles = notificationTiles)
        TileGroupCard(title = "系统与迁移", tiles = systemTiles)

        Spacer(Modifier.height(14.dp))
    }

    // One-Key Boost settings dialog
    if (showBoostSettings) {
        AlertDialog(
            onDismissRequest = { showBoostSettings = false },
            title = { Text("一键加速设置") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "一键加速只清理「后台运行限制」中正在运行的应用，并温和回收空缓存（自动保护输入法、无障碍、壁纸、前台、音乐、Termux、KernelSU 等）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("加速时同步冻结应用", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("勾选后一键加速同时冻结「智能冻结」名单应用", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = cfg.oneKeyBoostFreezeAppEnabled,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(oneKeyBoostFreezeAppEnabled = v) } }
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            vm.pinOneKeyBoostShortcut()
                            showBoostSettings = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.PushPin, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("固定「一键加速」快捷方式到桌面")
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showBoostSettings = false }) { Text("完成") }
            }
        )
    }

    // One-key Boost result dialog
    state.boostResult?.let { boost ->
        AlertDialog(
            onDismissRequest = { vm.dismissBoostResult() },
            title = { Text("一键加速完成（安全模式）") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("已强停「后台运行限制」中活跃应用：${boost.stoppedCount} 个")
                    if (boost.frozenCount > 0) {
                        Text("已同步冻结「智能冻结」应用：${boost.frozenCount} 个")
                    }
                    Text("已执行温和缓存回收（am kill-all），自动保护 ${boost.protectedCount} 项活跃服务/白名单")
                    Text("释放可用内存：+${boost.freedMb} MB（当前 ${boost.availAfterMb} / ${boost.totalMb} MB）")
                    if (boost.bgListEmpty) {
                        Text(
                            "提示：当前「后台运行」名单为空，仅温和回收了空缓存进程。请先点「导入旧配置」或在「后台运行」勾选需要清理的应用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (boost.stoppedPackages.isNotEmpty()) {
                        Text(
                            "本次清理：" + boost.stoppedPackages.take(12).joinToString("、") +
                                if (boost.stoppedPackages.size > 12) " 等 ${boost.stoppedPackages.size} 项" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { vm.dismissBoostResult() }) { Text("好的") }
            },
            dismissButton = {
                TextButton(onClick = {
                    vm.dismissBoostResult()
                    showBoostSettings = true
                }) { Text("加速设置") }
            }
        )
    }

    // Legacy config migration confirmation dialog
    state.legacyImportPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { vm.dismissLegacyImportPreview() },
            title = { Text("发现可迁移的旧配置") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("来源目录：${preview.sourceDir}", style = MaterialTheme.typography.bodySmall)
                    Text("用户空间：${preview.detectedUsers.joinToString(", ") { if (it == 0) "主空间(0)" else "双开($it)" }}")
                    Text("• 智能冻结：${preview.smartFreezePkgs.size} 个")
                    Text("• 按需自动解冻：${preview.enableOnLaunchPkgs.size} 个")
                    Text("• 后台运行限制：${preview.bgRestrictPkgs.size} 个")
                    Text("• 后台保护常驻：${preview.residentPkgs.size} 个")
                    if (preview.remindingOpCodes.isNotEmpty()) {
                        Text("• 隐私提醒监控项：${preview.remindingOpCodes.size} 项")
                    }
                    Text(
                        "只读迁移，不会改动原有配置数据。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { vm.confirmImportLegacyConfig() }) { Text("确认导入") }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissLegacyImportPreview() }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun TileGroupCard(
    title: String?,
    tiles: List<GridTileItem>
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
            val rows = tiles.chunked(5)
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    rowItems.forEach { item ->
                        FeatureCircleTile(item = item, modifier = Modifier.weight(1f))
                    }
                    repeat(5 - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureCircleTile(
    item: GridTileItem,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = item.onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(item.tint.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = item.tint,
                    modifier = Modifier.size(25.dp)
                )
            }
            if (!item.badge.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = item.tint,
                    tonalElevation = 2.dp
                ) {
                    Text(
                        text = item.badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = MaterialTheme.typography.labelSmall.lineHeight
        )
    }
}
