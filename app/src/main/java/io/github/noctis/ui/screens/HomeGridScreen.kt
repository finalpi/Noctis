package io.github.noctis.ui.screens

import android.content.Intent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.root.RootProcessController
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.FreezeDrawerActivity
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.AnimatedArcGauge
import io.github.noctis.ui.theme.BreathingStatusDot
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.StaggeredEntrance
import io.github.noctis.ui.theme.bounceClick
import kotlinx.coroutines.delay

private data class QuickTileSpec(
    val label: String,
    val icon: ImageVector,
    val tint: Color,
    val badge: String? = null,
    val onClick: () -> Unit
)

/**
 * Noctis Single-Screen Steady Cockpit Overview:
 * - Budgeted cleanly to fit inside one modern phone viewport (~604dp) with zero micro-scroll wobble
 * - Retains overflow-safe verticalScroll for small screens / large fonts + Material 3 Pull-to-Refresh
 * - Glowing 240° Arc Gauge, rolling live metrics, staggered Bento reveal, and thumb-friendly BottomSheets
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeGridScreen(
    state: MainUiState,
    vm: MainViewModel,
    onNavigate: (FeatureRoute) -> Unit,
    openSettingsTrigger: Int = 0
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val cfg = state.config
    val runtimeStatus = state.runtimeStatus
    val runtimeActive = runtimeStatus?.active == true
    val xposedOk = state.xposedState.connected && state.xposedState.hasSystemScope

    var showSettingsSheet by remember { mutableStateOf(false) }
    var isPullRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(openSettingsTrigger) {
        if (openSettingsTrigger > 0) showSettingsSheet = true
    }

    LaunchedEffect(state.loading, state.busy) {
        if (!state.loading && !state.busy && isPullRefreshing) {
            delay(240)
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

    val runningThirdParty = remember(state.runningApps, state.cachedApps) {
        (state.runningApps.filterNot { it.isSystem } + state.cachedApps.filterNot { it.isSystem })
    }
    val activeFreezeCount = remember(state.apps, cfg.smartFreezePkgs) {
        state.apps.count { it.userPkg in cfg.smartFreezePkgs && !it.isFrozen }
    }
    val totalRunningCount = state.runningApps.size + state.cachedApps.size
    val ov = state.systemOverview
    val animatedSwap by animateFloatAsState(
        targetValue = (ov.swapUsedPercent / 100f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 240f),
        label = "swap_progress"
    )
    val animatedCpu by animateIntAsState(
        targetValue = ov.cpuPercent.coerceIn(0, 100),
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "cpu_number"
    )

    val quickTiles = listOf(
        QuickTileSpec(
            "后台运行",
            Icons.Outlined.PauseCircleOutline,
            ext.teal,
            cfg.bgRestrictPkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.BG_RESTRICT) },
        QuickTileSpec(
            "后台启动",
            Icons.Outlined.Block,
            ext.rose,
            cfg.startBlockPkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.START_BLOCK) },
        QuickTileSpec(
            "任务清理",
            Icons.Outlined.CleaningServices,
            ext.violet,
            (cfg.taskRemovalCleanPkgs.size + cfg.recentForceExcludePkgs.size).takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.TASK_CLEAN) },
        QuickTileSpec(
            "应用锁",
            Icons.Outlined.Lock,
            ext.emerald,
            cfg.appLockPkgs.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.APP_LOCK) },
        QuickTileSpec(
            "权限管理",
            Icons.Outlined.AdminPanelSettings,
            ext.frost
        ) { onNavigate(FeatureRoute.APP_OPS) },
        QuickTileSpec(
            "隐匿防护",
            Icons.Outlined.VisibilityOff,
            ext.violet,
            cfg.privacyCheats.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.PRIVACY_CHEAT) },
        QuickTileSpec(
            "经典双开",
            Icons.Outlined.WorkOutline,
            ext.teal,
            state.users.count { it.id != 0 }.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.DUAL_APPS) },
        QuickTileSpec(
            "全部应用",
            Icons.Outlined.Apps,
            ext.amber,
            state.apps.size.takeIf { it > 0 }?.toString()
        ) { onNavigate(FeatureRoute.ALL_APPS) }
    )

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
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Hero System Vitals & Instant Actions Card
            StaggeredEntrance(index = 0) {
                NoctisCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 26.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.linearGradient(listOf(ext.heroStart, ext.heroEnd)))
                            .padding(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bounceClick(scaleDown = 0.985f) { onNavigate(FeatureRoute.PROCESS_MANAGE) },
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
                                        else -> ext.frost
                                    },
                                    size = 90.dp,
                                    strokeWidth = 8.5.dp
                                )

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("实时负载", style = MaterialTheme.typography.titleMedium)
                                        NoctisPillBadge(
                                            text = "CPU $animatedCpu%",
                                            tint = if (animatedCpu >= 70) ext.rose else ext.frost
                                        )
                                    }

                                    Text(
                                        text = if (ov.memTotalMb > 0) {
                                            "已用 ${RootProcessController.formatMemMb(ov.memUsedMb)} / ${RootProcessController.formatMemMb(ov.memTotalMb)}\n可用 ${RootProcessController.formatMemMb(ov.memAvailMb)}"
                                        } else {
                                            "请在 LSPosed 启用 Noctis 并重启"
                                        },
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    if (ov.swapEnabled) {
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("Swap", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(
                                                    "${RootProcessController.formatMemMb(ov.swapUsedMb)} / ${RootProcessController.formatMemMb(ov.swapTotalMb)}",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            LinearProgressIndicator(
                                                progress = { animatedSwap },
                                                color = ext.violet,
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

                            // Thumb-reach Quick Action Pills
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HeroActionPill(
                                    label = "一键加速",
                                    icon = Icons.Outlined.RocketLaunch,
                                    tint = ext.emerald,
                                    modifier = Modifier.weight(1f),
                                    onClick = { vm.runOneKeyBoost() }
                                )
                                HeroActionPill(
                                    label = if (activeFreezeCount > 0) "冻结 ($activeFreezeCount)" else "已全冻",
                                    icon = Icons.Outlined.AcUnit,
                                    tint = ext.frost,
                                    modifier = Modifier.weight(1f),
                                    onClick = { vm.freezeAllSmartFreeze() }
                                )
                                HeroActionPill(
                                    label = "冻结抽屉",
                                    icon = Icons.Outlined.Apps,
                                    tint = ext.violet,
                                    modifier = Modifier.weight(1f),
                                    onClick = { context.startActivity(Intent(context, FreezeDrawerActivity::class.java)) }
                                )
                            }
                        }
                    }
                }
            }

            // 2. Live Kernel Status Pill (click -> Logs)
            StaggeredEntrance(index = 1) {
                NoctisCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    onClick = { onNavigate(FeatureRoute.LOGS) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 15.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BreathingStatusDot(
                            active = state.lspEngineActive || runtimeActive,
                            activeColor = ext.emerald,
                            inactiveColor = ext.amber
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            val ok = runtimeStatus?.hooks?.values?.count { it.startsWith("OK") } ?: 0
                            val total = runtimeStatus?.hooks?.size ?: 0
                            Text(
                                text = when {
                                    state.lspEngineActive -> "纯 LSP 内核运行中 · $ok/$total Hook"
                                    runtimeActive -> "system_server 已激活 · $ok/$total Hook"
                                    xposedOk -> "LSPosed 已连接 · 重启后零 Root 接管"
                                    state.rootAvailable -> "Root 回退模式"
                                    else -> "请在 LSPosed 启用 Noctis（system）"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "冻结名单 ${cfg.smartFreezePkgs.size} · 后台限制 ${cfg.bgRestrictPkgs.size} · 代理图标 ${state.installedProxyApps.size}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "内核诊断",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 3. Running Third-Party Apps Preview Strip
            StaggeredEntrance(index = 2) {
                NoctisCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                    onClick = { onNavigate(FeatureRoute.PROCESS_MANAGE) }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "正在运行 · ${runningThirdParty.size} 个第三方应用",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "活跃 ${state.runningApps.size} · 缓存 ${state.cachedApps.size}（共 $totalRunningCount 项）",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = "进入进程管理",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (runningThirdParty.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                runningThirdParty.take(7).forEach { app ->
                                    AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 35.dp)
                                }
                                if (runningThirdParty.size > 7) {
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                        Text(
                                            text = "+${runningThirdParty.size - 7}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Quick Access Bento Hub
            StaggeredEntrance(index = 3) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSectionHeader(
                        title = "常用功能",
                        trailingText = "全部 29 项 →",
                        onTrailingClick = { onNavigate(FeatureRoute.TOOLBOX) }
                    )

                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            quickTiles.chunked(4).forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    row.forEach { item ->
                                        BentoQuickTile(item = item, modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Thumb-friendly Home Quick Settings & Migration BottomSheet
    if (showSettingsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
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
                Text("快捷设置与迁移", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "安全加速只强停「后台运行限制」中真正在运行的应用，并温和回收空缓存（自动保护输入法、无障碍、壁纸、前台、音乐与常驻白名单）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("加速时同步冻结应用", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("同时冻结「智能冻结」中已激活的应用", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = cfg.oneKeyBoostFreezeAppEnabled,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(oneKeyBoostFreezeAppEnabled = v) } }
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = {
                            vm.pinOneKeyBoostShortcut()
                            showSettingsSheet = false
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.PushPin, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("固定加速图标", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            showSettingsSheet = false
                            vm.scanLegacyConfig()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Download, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("导入旧配置", maxLines = 1)
                    }
                }

                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // One-key Boost result BottomSheet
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
                            .background(ext.emerald.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.RocketLaunch, null, tint = ext.emerald, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("一键加速完成", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "释放可用内存 +${boost.freedMb} MB · 当前可用 ${boost.availAfterMb} / ${boost.totalMb} MB",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = ext.emerald
                        )
                    }
                }

                HorizontalDivider(color = ext.subtleDivider)

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("• 已强停活跃受限应用：${boost.stoppedCount} 个", style = MaterialTheme.typography.bodyMedium)
                    if (boost.frozenCount > 0) {
                        Text("• 已同步冻结应用：${boost.frozenCount} 个", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("• 已温和回收空缓存，自动保护 ${boost.protectedCount} 项活跃服务", style = MaterialTheme.typography.bodyMedium)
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
                            showSettingsSheet = true
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("加速设置") }
                    Button(
                        onClick = { vm.dismissBoostResult() },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("完成") }
                }

                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Legacy config migration confirmation BottomSheet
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("发现可迁移的旧配置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("来源目录：${preview.sourceDir}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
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
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("取消") }
                    Button(
                        onClick = { vm.confirmImportLegacyConfig() },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("确认导入") }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun HeroActionPill(
    label: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .bounceClick(scaleDown = 0.94f, haptic = true, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(0.6.dp, tint.copy(alpha = 0.30f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BentoQuickTile(
    item: QuickTileSpec,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .bounceClick(scaleDown = 0.94f, haptic = true, onClick = item.onClick)
            .padding(vertical = 5.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(item.tint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = item.tint,
                    modifier = Modifier.size(23.dp)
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
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = item.label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
