package io.github.noctis.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.noctis.BuildConfig
import io.github.noctis.root.RootProcessController
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.FreezeDrawerActivity
import io.github.noctis.ui.IconPackManager
import io.github.noctis.ui.InstalledIconPack
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.AnimatedBentoMetricBar
import io.github.noctis.ui.theme.AuroraGlassCard
import io.github.noctis.ui.theme.BreathingStatusDot
import io.github.noctis.ui.theme.FlagshipOrbitalGauge
import io.github.noctis.ui.theme.LiveTelemetrySparkline
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisActionRow
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.StaggeredEntrance
import io.github.noctis.ui.theme.bounceClick
import kotlinx.coroutines.delay

/**
 * Flagship Noctis Overview dashboard:
 * 1. Living Aurora Telemetry Hero (Kernel Pill + Precision Orbital RAM Dial + Real-Time CPU Sparkline + Swap Bar)
 * 2. Tactile Kinetic Action Deck (Gradient Boost Card w/ Sheen & Rocket Motion + Frosted Freeze Card)
 * 3. Sleek 2-Column Quick Access Strip (Freeze Drawer + AI Optimization Templates)
 * 4. Expressive 2x2 Animated Bento Strategy Matrix with live micro-visualizers & corner ambient glow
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
    var showPreUninstallDialog by remember { mutableStateOf(false) }
    var installedIconPacks by remember { mutableStateOf<List<InstalledIconPack>>(emptyList()) }
    val selectedIconPackPkg by IconPackManager.selectedPack.collectAsState()
    var isPullRefreshing by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    // Live rolling CPU history buffer for the smooth Bezier sparkline
    val cpuHistory = remember { mutableStateListOf<Float>() }
    val ov = state.systemOverview
    LaunchedEffect(ov.cpuPercent, ov.memUsedMb) {
        val sample = (ov.cpuPercent / 100f).coerceIn(0.04f, 1f)
        if (cpuHistory.isEmpty()) {
            // Seed a calm realistic baseline curve on cold open so sparkline is immediately balanced
            val base = sample
            listOf(0.86f, 0.94f, 0.90f, 1.04f, 0.96f, 1.0f).forEach { factor ->
                cpuHistory.add((base * factor).coerceIn(0.04f, 1f))
            }
        } else {
            cpuHistory.add(sample)
            if (cpuHistory.size > 16) cpuHistory.removeAt(0)
        }
    }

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
    val animatedCpu by animateIntAsState(
        targetValue = ov.cpuPercent.coerceIn(0, 100),
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "hero_cpu_num"
    )
    val animatedFrozen by animateIntAsState(
        targetValue = frozenCount,
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "bento_frozen"
    )
    val animatedRunning by animateIntAsState(
        targetValue = runningThirdPartyCount,
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "bento_running"
    )
    val animatedBgRestrict by animateIntAsState(
        targetValue = cfg.bgRestrictPkgs.size,
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "bento_bg"
    )

    val okHooks = runtimeStatus?.hooks?.values?.count { it.startsWith("OK") } ?: 0
    val totalHooks = runtimeStatus?.hooks?.size ?: 0
    val (statusTitle, statusColor, statusLive) = when {
        state.lspEngineActive -> Triple("系统引擎运行中 · $okHooks/$totalHooks Hook", ext.emerald, true)
        runtimeActive -> Triple("system_server 已激活 · $okHooks/$totalHooks Hook", ext.emerald, true)
        xposedOk -> Triple("LSPosed 已连接 · 重启后接管", ext.amber, false)
        state.rootAvailable -> Triple("Root 模式运行中", ext.frost, false)
        else -> Triple("待激活 · 请在 LSPosed 启用 Noctis", MaterialTheme.colorScheme.onSurfaceVariant, false)
    }

    val heroAccent = when {
        ov.memUsedPercent >= 85 -> ext.rose
        ov.memUsedPercent >= 70 -> ext.amber
        else -> ext.frost
    }
    val heroSecondary = when {
        ov.memUsedPercent >= 85 -> ext.amber
        state.lspEngineActive -> ext.violet
        else -> ext.teal
    }

    // Subtle scroll-linked hero depth (smooth GPU-only translation & micro-scale)
    val scrollFactor = (scrollState.value / 420f).coerceIn(0f, 1f)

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
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Living Aurora Telemetry Hero Card
            StaggeredEntrance(index = 0) {
                AuroraGlassCard(
                    primaryGlow = heroAccent,
                    secondaryGlow = heroSecondary,
                    cornerRadius = 26.dp,
                    pulseActive = state.busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val s = 1f - (scrollFactor * 0.022f)
                            scaleX = s
                            scaleY = s
                            alpha = 1f - (scrollFactor * 0.08f)
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Top Status Pill Row + optional New Update Pill
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (ext.isDark) 0.72f else 0.88f),
                                border = BorderStroke(0.6.dp, statusColor.copy(alpha = 0.28f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .bounceClick(scaleDown = 0.98f, haptic = true) {
                                        onNavigate(FeatureRoute.LOGS)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    BreathingStatusDot(
                                        active = statusLive,
                                        activeColor = statusColor,
                                        inactiveColor = statusColor
                                    )
                                    Text(
                                        text = statusTitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                        contentDescription = "内核诊断",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            val upd = state.updateInfo
                            if (upd?.hasUpdate == true) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = ext.frost.copy(alpha = 0.16f),
                                    border = BorderStroke(0.7.dp, ext.frost.copy(alpha = 0.40f)),
                                    modifier = Modifier.bounceClick(scaleDown = 0.94f, haptic = true) {
                                        vm.openUpdateDialog()
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.SystemUpdateAlt,
                                            contentDescription = "新版本",
                                            tint = ext.frost,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = upd.tagName,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = ext.frost,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // Center Living Telemetry Row (Orbital RAM Dial + Live CPU Sparkline & Stats)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .bounceClick(scaleDown = 0.985f, haptic = true) {
                                    onNavigate(FeatureRoute.PROCESS_MANAGE)
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            FlagshipOrbitalGauge(
                                progress = (ov.memUsedPercent / 100f).coerceIn(0f, 1f),
                                numericValue = if (ov.memTotalMb > 0) ov.memUsedPercent else null,
                                centerLabel = "内存占用",
                                accentColor = heroAccent,
                                secondaryColor = heroSecondary,
                                size = 114.dp,
                                strokeWidth = 9.dp,
                                kineticPulse = state.busy
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // CPU Header + Live Sparkline
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "实时算力负载",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val cpuTint = if (animatedCpu >= 70) ext.rose else ext.emerald
                                    Text(
                                        text = "CPU $animatedCpu%",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = cpuTint
                                    )
                                }

                                LiveTelemetrySparkline(
                                    samples = cpuHistory.toList(),
                                    accentColor = if (animatedCpu >= 70) ext.rose else ext.frost,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(34.dp)
                                )

                                // RAM detail chips
                                Text(
                                    text = if (ov.memTotalMb > 0) {
                                        "已用 ${RootProcessController.formatMemMb(ov.memUsedMb)} / ${RootProcessController.formatMemMb(ov.memTotalMb)} · 剩余 ${RootProcessController.formatMemMb(ov.memAvailMb)}"
                                    } else {
                                        "请在 LSPosed 启用 Noctis 并重启手机"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                if (ov.swapEnabled) {
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                "Swap 交换分区",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                                            )
                                            Text(
                                                "${RootProcessController.formatMemMb(ov.swapUsedMb)} / ${RootProcessController.formatMemMb(ov.swapTotalMb)}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        AnimatedBentoMetricBar(
                                            primaryFraction = (ov.swapUsedPercent / 100f).coerceIn(0f, 1f),
                                            primaryColor = ext.violet,
                                            height = 4.5.dp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Tactile Kinetic Action Deck (Primary Hero Cards + Sleek 2-Column Quick Hub)
            StaggeredEntrance(index = 1) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KineticBoostCard(
                            busy = state.busy,
                            subtitle = if (ov.memAvailMb > 0) "可用 ${RootProcessController.formatMemMb(ov.memAvailMb)}" else "智能释放后台",
                            modifier = Modifier.weight(1f),
                            onClick = { vm.runOneKeyBoost() }
                        )
                        KineticFreezeCard(
                            busy = state.busy,
                            activeFreezeCount = activeFreezeCount,
                            totalFreezeCount = cfg.smartFreezePkgs.size,
                            modifier = Modifier.weight(1f),
                            onClick = { vm.freezeAllSmartFreeze() }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickAccessPillCard(
                            title = "冻结抽屉",
                            badge = "${cfg.smartFreezePkgs.size} 应用",
                            icon = Icons.Outlined.Apps,
                            accent = ext.frost,
                            modifier = Modifier.weight(1f),
                            onClick = { context.startActivity(Intent(context, FreezeDrawerActivity::class.java)) }
                        )
                        QuickAccessPillCard(
                            title = "优化预设",
                            badge = "${6 + cfg.customTemplates.size} 套模板",
                            icon = Icons.Outlined.AutoAwesome,
                            accent = ext.violet,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(FeatureRoute.OPTIMIZE_PRESETS) }
                        )
                    }
                }
            }

            // 3. Expressive 2x2 Animated Bento Strategy Matrix
            StaggeredEntrance(index = 2) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    NoctisSectionHeader(
                        title = "策略矩阵",
                        trailingText = "全部工具 ›",
                        onTrailingClick = { onNavigate(FeatureRoute.TOOLBOX) }
                    )

                    val freezeTotal = cfg.smartFreezePkgs.size.coerceAtLeast(1)
                    val freezeRatio = if (cfg.smartFreezePkgs.isEmpty()) 0f else (frozenCount.toFloat() / freezeTotal)

                    val activeProcs = state.runningApps.size
                    val cachedProcs = state.cachedApps.size
                    val totalProcs = (activeProcs + cachedProcs).coerceAtLeast(1)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BentoMetricCard(
                            title = "智能冻结",
                            primaryText = "$animatedFrozen / ${cfg.smartFreezePkgs.size}",
                            subtitle = if (activeFreezeCount > 0) "$activeFreezeCount 个运行待冻" else "名单已全部休眠",
                            icon = Icons.Outlined.AcUnit,
                            accent = ext.frost,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(FeatureRoute.SMART_FREEZE) }
                        ) {
                            AnimatedBentoMetricBar(
                                primaryFraction = freezeRatio,
                                primaryColor = ext.frost,
                                height = 5.dp
                            )
                        }

                        BentoMetricCard(
                            title = "运行进程",
                            primaryText = "$animatedRunning",
                            subtitle = "活跃 $activeProcs · 缓存 $cachedProcs",
                            icon = Icons.Outlined.Memory,
                            accent = ext.emerald,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(FeatureRoute.PROCESS_MANAGE) }
                        ) {
                            AnimatedBentoMetricBar(
                                primaryFraction = activeProcs.toFloat() / totalProcs,
                                primaryColor = ext.emerald,
                                secondaryFraction = cachedProcs.toFloat() / totalProcs,
                                secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                height = 5.dp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BentoMetricCard(
                            title = "后台治理",
                            primaryText = "$animatedBgRestrict",
                            subtitle = "自启 ${cfg.startBlockPkgs.size} · 常驻 ${cfg.residentPkgs.size}",
                            icon = Icons.Outlined.PauseCircleOutline,
                            accent = ext.amber,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(FeatureRoute.BG_CONTROL_HUB) }
                        ) {
                            val totalRules = (cfg.bgRestrictPkgs.size + cfg.startBlockPkgs.size + cfg.residentPkgs.size).coerceAtLeast(1)
                            AnimatedBentoMetricBar(
                                primaryFraction = cfg.bgRestrictPkgs.size.toFloat() / totalRules,
                                primaryColor = ext.amber,
                                secondaryFraction = cfg.startBlockPkgs.size.toFloat() / totalRules,
                                secondaryColor = ext.rose.copy(alpha = 0.72f),
                                height = 5.dp
                            )
                        }

                        val activeTempCount = remember(cfg.virtualGalleryTempItems) {
                            cfg.virtualGalleryTempItems.count { it.isActive() }
                        }
                        BentoMetricCard(
                            title = "虚拟相册",
                            primaryText = if (cfg.virtualGalleryEnabled) "守护中" else "未开启",
                            subtitle = "${cfg.virtualGalleryAllowedFolders.size} 目录 · $activeTempCount 临时放行",
                            icon = Icons.Outlined.Shield,
                            accent = ext.violet,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(FeatureRoute.VIRTUAL_GALLERY) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (cfg.virtualGalleryEnabled) ext.emerald else MaterialTheme.colorScheme.outline)
                                )
                                Text(
                                    text = if (cfg.virtualGalleryEnabled) "MediaProvider 实时沙盒隔离" else "点击配置相册访问边界",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (cfg.virtualGalleryEnabled) ext.violet else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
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
                            if (it.hasUpdate) "发现新版本 ${it.tagName}（支持应用内静默更新）" else "当前已是最新版本"
                        } ?: "从 GitHub Releases 检测新版本",
                        trailingText = if (state.checkingUpdate) "检测中..." else "v${BuildConfig.VERSION_NAME}",
                        icon = Icons.Outlined.Download,
                        iconTint = ext.frost,
                        onClick = {
                            onSetShowSettingsSheet(false)
                            vm.checkForUpdates(silent = false)
                        }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisActionRow(
                        title = "卸载前一键恢复",
                        subtitle = "解冻全部应用、还原传感器与保护，避免卸载后残留冻结",
                        icon = Icons.Outlined.Restore,
                        iconTint = ext.rose,
                        onClick = {
                            onSetShowSettingsSheet(false)
                            showPreUninstallDialog = true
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

    if (showPreUninstallDialog) {
        PreUninstallRestoreDialog(
            state = state,
            vm = vm,
            onDismiss = { showPreUninstallDialog = false }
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

/**
 * Primary kinetic action tile: luminous frost-to-indigo gradient with gentle diagonal sheen
 * and micro rocket-lift motion while executing.
 */
@Composable
private fun KineticBoostCard(
    busy: Boolean,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val infinite = rememberInfiniteTransition(label = "boost_sheen")
    val sheenShift by infinite.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "boost_sheen_pos"
    )
    val rocketLift by animateFloatAsState(
        targetValue = if (busy) -4f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 360f),
        label = "rocket_lift"
    )

    val bgBrush = if (ext.isDark) {
        Brush.linearGradient(
            colors = listOf(Color(0xFF0E6E9E), Color(0xFF22428C))
        )
    } else {
        Brush.linearGradient(
            colors = listOf(Color(0xFF0284C7), Color(0xFF3B82F6))
        )
    }

    Surface(
        modifier = modifier
            .height(72.dp)
            .bounceClick(enabled = !busy, scaleDown = 0.96f, haptic = true, onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        border = BorderStroke(0.8.dp, Color.White.copy(alpha = if (ext.isDark) 0.22f else 0.30f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush)
                .drawBehind {
                    val x = size.width * sheenShift
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = if (busy) 0.22f else 0.11f),
                                Color.Transparent
                            ),
                            start = Offset(x - size.width * 0.28f, 0f),
                            end = Offset(x + size.width * 0.12f, size.height)
                        )
                    )
                }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RocketLaunch,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer {
                                translationY = rocketLift
                                translationX = -rocketLift * 0.5f
                            }
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (busy) "正在加速..." else "一键加速",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Secondary kinetic action tile: frosted ice surface with gentle crystal rotation
 * when unfrozen targets are waiting to hibernate.
 */
@Composable
private fun KineticFreezeCard(
    busy: Boolean,
    activeFreezeCount: Int,
    totalFreezeCount: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val hasTargets = activeFreezeCount > 0
    val crystalAngle = if (hasTargets || busy) {
        val infinite = rememberInfiniteTransition(label = "frost_crystal")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 16_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "frost_spin"
        ).value
    } else 0f
    val tintColor by animateColorAsState(
        targetValue = if (hasTargets) ext.frost else ext.emerald,
        animationSpec = tween(320),
        label = "freeze_tint"
    )

    Surface(
        modifier = modifier
            .height(72.dp)
            .bounceClick(enabled = !busy, scaleDown = 0.96f, haptic = true, onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            0.85.dp,
            if (hasTargets) tintColor.copy(alpha = if (ext.isDark) 0.36f else 0.40f) else ext.cardBorder
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                tintColor.copy(alpha = if (ext.isDark) 0.16f else 0.12f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.22f, size.height * 0.5f),
                            radius = size.width * 0.65f
                        ),
                        center = Offset(size.width * 0.22f, size.height * 0.5f),
                        radius = size.width * 0.65f
                    )
                }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tintColor.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AcUnit,
                        contentDescription = null,
                        tint = tintColor,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer {
                                rotationZ = if (hasTargets || busy) crystalAngle else 0f
                            }
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AnimatedContent(
                        targetState = if (hasTargets) "冻结 $activeFreezeCount 个" else "均已冻结",
                        transitionSpec = {
                            (fadeIn(tween(180)) + slideInVertically { it / 2 })
                                .togetherWith(fadeOut(tween(140)) + slideOutVertically { -it / 2 })
                        },
                        label = "freeze_btn_label"
                    ) { labelText ->
                        Text(
                            text = labelText,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = if (totalFreezeCount > 0) "名单共 $totalFreezeCount 个" else "暂未添加冻结",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickAccessPillCard(
    title: String,
    badge: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val ext = LocalNoctisColors.current
    Surface(
        modifier = modifier.bounceClick(scaleDown = 0.965f, haptic = true, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, ext.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

/**
 * Dimensional Bento Strategy Card with subtle top-left corner ambient glow,
 * tabular hero metric, bottom live visualizer slot, and spring bounce click.
 */
@Composable
private fun BentoMetricCard(
    title: String,
    primaryText: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    visualizer: @Composable () -> Unit
) {
    val ext = LocalNoctisColors.current
    Surface(
        modifier = modifier.bounceClick(scaleDown = 0.965f, haptic = true, onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, ext.cardBorder)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = if (ext.isDark) 0.13f else 0.09f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.16f, size.height * 0.18f),
                            radius = size.width * 0.72f
                        ),
                        center = Offset(size.width * 0.16f, size.height * 0.18f),
                        radius = size.width * 0.72f
                    )
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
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
                            .clip(RoundedCornerShape(11.dp))
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
                    }
                    Text(
                        text = primaryText,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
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

                visualizer()
            }
        }
    }
}
