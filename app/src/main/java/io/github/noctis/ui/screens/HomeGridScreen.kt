package io.github.noctis.ui.screens

import android.content.Intent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.root.RootProcessController
import io.github.noctis.BuildConfig
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.FreezeDrawerActivity
import io.github.noctis.ui.IconPackManager
import io.github.noctis.ui.InstalledIconPack
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.AnimatedArcGauge
import io.github.noctis.ui.theme.BreathingStatusDot
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisActionRow
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.StaggeredEntrance
import kotlinx.coroutines.delay

/**
 * Calm, single-purpose Overview screen:
 * 1. Unified Kernel Status + Live System Vitals card (single source of truth)
 * 2. Two equal-width primary action buttons + clean Freeze Drawer entry
 * 3. Clean 2x2 policy summary cards (no rainbow clutter, no duplicated grids)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeGridScreen(
    state: MainUiState,
    vm: MainViewModel,
    onNavigate: (FeatureRoute) -> Unit,
    showSettingsSheet: Boolean = false,
    onSetShowSettingsSheet: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val cfg = state.config
    val runtimeStatus = state.runtimeStatus
    val runtimeActive = runtimeStatus?.active == true
    val xposedOk = state.xposedState.connected && state.xposedState.hasSystemScope

    var showIconPackDialog by remember { mutableStateOf(false) }
    var installedIconPacks by remember { mutableStateOf<List<InstalledIconPack>>(emptyList()) }
    val selectedIconPackPkg by IconPackManager.selectedPack.collectAsState()
    var isPullRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(state.loading, state.busy) {
        if (!state.loading && !state.busy && isPullRefreshing) {
            delay(220)
            isPullRefreshing = false
        }
    }

    LaunchedEffect(state.hasBackend) {
        if (!state.hasBackend) return@LaunchedEffect
        while (true) {
            delay(4000)
            vm.refreshHomeOverviewOnly()
        }
    }

    val activeFreezeCount = remember(state.apps, cfg.smartFreezePkgs) {
        state.apps.count { it.userPkg in cfg.smartFreezePkgs && !it.isFrozen }
    }
    val frozenCount = (cfg.smartFreezePkgs.size - activeFreezeCount).coerceAtLeast(0)
    val runningThirdPartyCount = remember(state.runningApps, state.cachedApps) {
        state.runningApps.count { !it.isSystem } + state.cachedApps.count { !it.isSystem }
    }
    val ov = state.systemOverview
    val animatedSwap by animateFloatAsState(
        targetValue = (ov.swapUsedPercent / 100f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 240f),
        label = "swap_progress"
    )
    val animatedCpu by animateIntAsState(
        targetValue = ov.cpuPercent.coerceIn(0, 100),
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "cpu_number"
    )

    val okHooks = runtimeStatus?.hooks?.values?.count { it.startsWith("OK") } ?: 0
    val totalHooks = runtimeStatus?.hooks?.size ?: 0
    val (statusTitle, statusColor, statusLive) = when {
        state.lspEngineActive -> Triple("纯 LSP 零 Root · $okHooks/$totalHooks Hook", ext.emerald, true)
        runtimeActive -> Triple("system_server 已激活 · $okHooks/$totalHooks Hook", ext.emerald, true)
        xposedOk -> Triple("LSPosed 已连接 · 重启后接管", ext.amber, false)
        state.rootAvailable -> Triple("Root 回退模式运行中", ext.frost, false)
        else -> Triple("待激活 · 请在 LSPosed 启用 Noctis", MaterialTheme.colorScheme.onSurfaceVariant, false)
    }

    PullToRefreshBox(
        isRefreshing = isPullRefreshing,
        onRefresh = {
            isPullRefreshing = true
            vm.refreshAll()
        },
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Unified Kernel Status & System Vitals Card
            StaggeredEntrance(index = 0) {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
                    // Kernel status strip (single source of truth -> Logs)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNavigate(FeatureRoute.LOGS) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BreathingStatusDot(
                            active = statusLive,
                            activeColor = statusColor,
                            inactiveColor = statusColor
                        )
                        Text(
                            text = statusTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "诊断",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "内核诊断",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    NoctisDivider()

                    // Live RAM / CPU / Swap telemetry (-> Process Manager)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNavigate(FeatureRoute.PROCESS_MANAGE) }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        AnimatedArcGauge(
                            progress = (ov.memUsedPercent / 100f).coerceIn(0f, 1f),
                            centerValue = "--",
                            centerLabel = "内存",
                            numericValue = if (ov.memTotalMb > 0) ov.memUsedPercent else null,
                            accentColor = when {
                                ov.memUsedPercent >= 85 -> ext.rose
                                ov.memUsedPercent >= 70 -> ext.amber
                                else -> MaterialTheme.colorScheme.primary
                            },
                            size = 88.dp,
                            strokeWidth = 8.dp
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("系统负载", style = MaterialTheme.typography.titleMedium)
                                NoctisPillBadge(
                                    text = "CPU $animatedCpu%",
                                    tint = if (animatedCpu >= 70) ext.rose else MaterialTheme.colorScheme.primary
                                )
                            }

                            Text(
                                text = if (ov.memTotalMb > 0) {
                                    "已用 ${RootProcessController.formatMemMb(ov.memUsedMb)} / ${RootProcessController.formatMemMb(ov.memTotalMb)} · 可用 ${RootProcessController.formatMemMb(ov.memAvailMb)}"
                                } else {
                                    "请在 LSPosed 启用 Noctis 并重启手机"
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (ov.swapEnabled) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "Swap",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "${RootProcessController.formatMemMb(ov.swapUsedMb)} / ${RootProcessController.formatMemMb(ov.swapTotalMb)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { animatedSwap },
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        strokeCap = StrokeCap.Round,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(50))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Primary Instant Actions (Clean 2 equal buttons + Drawer shortcut row)
            StaggeredEntrance(index = 1) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { vm.runOneKeyBoost() },
                            enabled = !state.busy,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Outlined.RocketLaunch, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Text("一键加速", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = { vm.freezeAllSmartFreeze() },
                            enabled = !state.busy,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Outlined.AcUnit, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = if (activeFreezeCount > 0) "冻结 ($activeFreezeCount)" else "均已冻结",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        NoctisActionRow(
                            title = "冻结抽屉",
                            subtitle = "快速搜索并秒醒已冻结应用",
                            trailingText = "${cfg.smartFreezePkgs.size} 个",
                            icon = Icons.Outlined.Apps,
                            iconTint = MaterialTheme.colorScheme.primary,
                            onClick = { context.startActivity(Intent(context, FreezeDrawerActivity::class.java)) }
                        )
                        NoctisDivider(insetStart = 60.dp)
                        NoctisActionRow(
                            title = "一键优化与 AI 配置模板",
                            subtitle = "内置国产毒瘤/防摇一摇/代收方案，支持导出给 AI 修改再导入",
                            trailingText = "6 套方案",
                            icon = Icons.Outlined.AutoAwesome,
                            iconTint = ext.violet,
                            onClick = { onNavigate(FeatureRoute.OPTIMIZE_PRESETS) }
                        )
                    }
                }
            }

            // 3. Clean 2x2 Strategy Summary Grid
            StaggeredEntrance(index = 2) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    NoctisSectionHeader(
                        title = "策略概览",
                        trailingText = "全部工具",
                        onTrailingClick = { onNavigate(FeatureRoute.TOOLBOX) }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HomeSummaryTile(
                            title = "智能冻结",
                            primaryMetric = "$frozenCount / ${cfg.smartFreezePkgs.size}",
                            subtitle = if (activeFreezeCount > 0) "$activeFreezeCount 个运行待冻" else "全部已休眠",
                            icon = Icons.Outlined.AcUnit,
                            accent = ext.frost,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(FeatureRoute.SMART_FREEZE) }
                        )
                        HomeSummaryTile(
                            title = "运行进程",
                            primaryMetric = "$runningThirdPartyCount",
                            subtitle = "活跃 ${state.runningApps.size} · 缓存 ${state.cachedApps.size}",
                            icon = Icons.Outlined.Memory,
                            accent = ext.emerald,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(FeatureRoute.PROCESS_MANAGE) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HomeSummaryTile(
                            title = "后台限制",
                            primaryMetric = "${cfg.bgRestrictPkgs.size}",
                            subtitle = "自启拦截 ${cfg.startBlockPkgs.size} 个",
                            icon = Icons.Outlined.PauseCircleOutline,
                            accent = ext.amber,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(FeatureRoute.BG_RESTRICT) }
                        )
                        HomeSummaryTile(
                            title = "隐私与保护",
                            primaryMetric = "${cfg.appLockPkgs.size + cfg.privacyCheats.size}",
                            subtitle = "应用锁 ${cfg.appLockPkgs.size} · 隐匿 ${cfg.privacyCheats.size}",
                            icon = Icons.Outlined.Shield,
                            accent = ext.violet,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(FeatureRoute.TOOLBOX) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
        }
    }

    // Home Quick Settings & Migration BottomSheet
    if (showSettingsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val currentPackLabel = remember(selectedIconPackPkg, context) {
            if (selectedIconPackPkg.isBlank()) "系统默认"
            else runCatching {
                val ai = context.packageManager.getApplicationInfo(selectedIconPackPkg, 0)
                context.packageManager.getApplicationLabel(ai).toString()
            }.getOrDefault(selectedIconPackPkg)
        }
        ModalBottomSheet(
            onDismissRequest = { onSetShowSettingsSheet(false) },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("设置与迁移", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "一键加速仅强停「后台运行限制」中正在运行的应用并温和回收空缓存，自动保护输入法、无障碍、前台、播音与常驻白名单。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    NoctisSwitchRow(
                        title = "加速时同步冻结应用",
                        subtitle = "同时冻结智能冻结名单中已激活的应用",
                        checked = cfg.oneKeyBoostFreezeAppEnabled,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(oneKeyBoostFreezeAppEnabled = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisActionRow(
                        title = "应用图标包",
                        subtitle = "支持 ADW / Nova / Lawnchair 第三方图标包",
                        trailingText = currentPackLabel,
                        icon = Icons.Outlined.Palette,
                        iconTint = ext.violet,
                        onClick = {
                            installedIconPacks = IconPackManager.listInstalledIconPacks(context)
                            onSetShowSettingsSheet(false)
                            showIconPackDialog = true
                        }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisActionRow(
                        title = "检查更新",
                        subtitle = state.updateInfo?.let {
                            if (it.hasUpdate) "发现新版本 ${it.tagName}" else "当前已是最新版本"
                        } ?: "从 GitHub Releases 检测新版本",
                        trailingText = if (state.checkingUpdate) "检测中..." else "v${BuildConfig.VERSION_NAME}",
                        icon = Icons.Outlined.Download,
                        iconTint = ext.frost,
                        onClick = {
                            onSetShowSettingsSheet(false)
                            vm.checkForUpdates(silent = false)
                        }
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = {
                            vm.pinOneKeyBoostShortcut()
                            onSetShowSettingsSheet(false)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.PushPin, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("固定加速图标", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            onSetShowSettingsSheet(false)
                            vm.scanLegacyConfig()
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Download, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("导入旧配置", maxLines = 1)
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showIconPackDialog) {
        AlertDialog(
            onDismissRequest = { showIconPackDialog = false },
            title = { Text("选择应用图标包") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                IconPackManager.selectIconPack(context, "")
                                showIconPackDialog = false
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedIconPackPkg.isBlank(), onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("系统默认图标", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("原生应用图标，无额外外框", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (installedIconPacks.isEmpty()) {
                        Text(
                            "未检测到已安装的第三方图标包（支持 Nova / ADW / Lawnchair 图标包）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(8.dp)
                        )
                    } else {
                        installedIconPacks.forEach { pack ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        IconPackManager.selectIconPack(context, pack.packageName)
                                        showIconPackDialog = false
                                    }
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = selectedIconPackPkg == pack.packageName, onClick = null)
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(pack.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(pack.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showIconPackDialog = false }) { Text("关闭") }
            }
        )
    }

    // One-Key Boost Result BottomSheet
    state.boostResult?.let { boost ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { vm.dismissBoostResult() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ext.emerald.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.RocketLaunch, null, tint = ext.emerald, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("一键加速完成", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "释放 +${boost.freedMb} MB · 可用 ${boost.availAfterMb} / ${boost.totalMb} MB",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = ext.emerald
                        )
                    }
                }

                NoctisDivider()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("• 已强停受限应用：${boost.stoppedCount} 个", style = MaterialTheme.typography.bodyMedium)
                    if (boost.frozenCount > 0) {
                        Text("• 已同步冻结应用：${boost.frozenCount} 个", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("• 已回收空缓存，自动保护 ${boost.protectedCount} 项活跃服务", style = MaterialTheme.typography.bodyMedium)
                    if (boost.bgListEmpty) {
                        Text(
                            "提示：当前「后台运行」名单为空，仅回收了空缓存。可在「后台运行」勾选需要清理的应用。",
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

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            vm.dismissBoostResult()
                            onSetShowSettingsSheet(true)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("加速设置") }
                    Button(
                        onClick = { vm.dismissBoostResult() },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("完成") }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Legacy Config Migration Confirmation BottomSheet
    state.legacyImportPreview?.let { preview ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { vm.dismissLegacyImportPreview() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("发现可迁移的旧配置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("来源目录：${preview.sourceDir}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("用户空间：${preview.detectedUsers.joinToString(", ") { if (it == 0) "主空间(0)" else "双开($it)" }}", style = MaterialTheme.typography.bodyMedium)
                        Text("• 智能冻结：${preview.smartFreezePkgs.size} 个", style = MaterialTheme.typography.bodySmall)
                        Text("• 按需自动解冻：${preview.enableOnLaunchPkgs.size} 个", style = MaterialTheme.typography.bodySmall)
                        Text("• 后台运行限制：${preview.bgRestrictPkgs.size} 个", style = MaterialTheme.typography.bodySmall)
                        Text("• 后台保护常驻：${preview.residentPkgs.size} 个", style = MaterialTheme.typography.bodySmall)
                        if (preview.remindingOpCodes.isNotEmpty()) {
                            Text("• 隐私提醒监控项：${preview.remindingOpCodes.size} 项", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text("只读迁移，不会改动原有配置数据。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { vm.dismissLegacyImportPreview() },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("取消") }
                    Button(
                        onClick = { vm.confirmImportLegacyConfig() },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("确认导入") }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun HomeSummaryTile(
    title: String,
    primaryMetric: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    NoctisCard(
        modifier = modifier,
        cornerRadius = 18.dp,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.13f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = primaryMetric,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
