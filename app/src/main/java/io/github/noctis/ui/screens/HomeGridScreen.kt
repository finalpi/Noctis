package io.github.noctis.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.noctis.BuildConfig
import io.github.noctis.model.HomeWidgetId
import io.github.noctis.model.TrafficStatsFormatter
import io.github.noctis.root.RootProcessController
import io.github.noctis.service.LanConfigServer
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.FreezeDrawerActivity
import io.github.noctis.ui.IconPackManager
import io.github.noctis.ui.InstalledIconPack
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.AnimatedBentoMetricBar
import io.github.noctis.ui.theme.AuroraGlassCard
import io.github.noctis.ui.theme.FlagshipOrbitalGauge
import io.github.noctis.ui.theme.LiveTelemetrySparkline
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisActionRow
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisFlipCardEntrance
import io.github.noctis.ui.theme.NoctisMotion
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.noctisCardGesture
import kotlinx.coroutines.delay

/**
 * Editable, FlClash-inspired Noctis Home Dashboard:
 * - No cluttered kernel status banner at top (clean larger Hero Telemetry card)
 * - Uniform calm card surfaces (no misleading "selected" highlight on One-Key Boost)
 * - Consistent interaction: Single Tap = direct action/navigation, Long Press = secondary settings sheet
 * - Unified nonlinear 3D flip entrance & trigger impulse across every card
 * - Edit Mode: add/remove/reorder widgets with smooth grid item spring animations
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeGridScreen(
    state: MainUiState,
    vm: MainViewModel,
    onNavigate: (FeatureRoute) -> Unit,
    editMode: Boolean = false,
    showAddWidgetSheet: Boolean = false,
    onDismissAddWidgetSheet: () -> Unit = {},
    showSettingsSheet: Boolean = false,
    onSetShowSettingsSheet: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val cfg = state.config
    val lanState by LanConfigServer.state.collectAsState()

    var showIconPackDialog by remember { mutableStateOf(false) }
    var showPreUninstallDialog by remember { mutableStateOf(false) }
    var installedIconPacks by remember { mutableStateOf<List<InstalledIconPack>>(emptyList()) }
    val selectedIconPackPkg by IconPackManager.selectedPack.collectAsState()
    var isPullRefreshing by remember { mutableStateOf(false) }
    var longPressWidget by remember { mutableStateOf<HomeWidgetId?>(null) }

    // Per-card nonlinear 3D flip trigger counters
    var boostFlipSeed by remember { mutableIntStateOf(0) }
    var freezeFlipSeed by remember { mutableIntStateOf(0) }
    var editToggleSeed by remember { mutableIntStateOf(0) }

    LaunchedEffect(editMode) {
        if (editMode) {
            longPressWidget = null
        }
        editToggleSeed++
    }

    val widgets = remember(cfg.homeWidgets) { HomeWidgetId.sanitize(cfg.homeWidgets) }

    val cpuHistory = remember { mutableStateListOf<Float>() }
    val ov = state.systemOverview
    LaunchedEffect(ov.cpuPercent, ov.memUsedMb) {
        val sample = (ov.cpuPercent / 100f).coerceIn(0.04f, 1f)
        if (cpuHistory.isEmpty()) {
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

    LaunchedEffect(state.hasBackend, widgets) {
        if (!state.hasBackend) return@LaunchedEffect
        while (true) {
            delay(4000)
            vm.refreshHomeOverviewOnly()
            if (HomeWidgetId.STAT_TRAFFIC in widgets) {
                vm.refreshTrafficSnapshot()
            }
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
        animationSpec = tween(420, easing = NoctisMotion.NonlinearEasing),
        label = "hero_cpu_num"
    )
    val animatedFrozen by animateIntAsState(
        targetValue = frozenCount,
        animationSpec = tween(380, easing = NoctisMotion.NonlinearEasing),
        label = "bento_frozen"
    )
    val animatedRunning by animateIntAsState(
        targetValue = runningThirdPartyCount,
        animationSpec = tween(380, easing = NoctisMotion.NonlinearEasing),
        label = "bento_running"
    )
    val animatedBgRestrict by animateIntAsState(
        targetValue = cfg.bgRestrictPkgs.size,
        animationSpec = tween(380, easing = NoctisMotion.NonlinearEasing),
        label = "bento_bg"
    )

    val heroAccent = when {
        ov.memUsedPercent >= 85 -> ext.rose
        ov.memUsedPercent >= 70 -> ext.amber
        else -> ext.frost
    }

    fun moveWidget(index: Int, delta: Int) {
        val target = index + delta
        if (target !in widgets.indices) return
        val mutable = widgets.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(target, item)
        vm.updateHomeWidgets(mutable)
    }

    fun removeWidget(id: HomeWidgetId) {
        if (widgets.size <= 1) return
        vm.updateHomeWidgets(widgets.filterNot { it == id })
    }

    fun addWidget(id: HomeWidgetId) {
        if (id in widgets) return
        vm.updateHomeWidgets(widgets + id)
    }

    PullToRefreshBox(
        isRefreshing = isPullRefreshing,
        onRefresh = {
            if (!editMode) {
                isPullRefreshing = true
                vm.refreshAll()
            }
        },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (editMode) {
                item(key = "home_edit_banner", span = { GridItemSpan(2) }) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "编辑首页卡片 · 点击箭头调序或右上角移除",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "${widgets.size} 项",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            itemsIndexed(
                items = widgets,
                key = { _, widgetId -> widgetId.name },
                span = { _, widgetId -> GridItemSpan(if (widgetId.fullWidth) 2 else 1) }
            ) { index, widgetId ->
                val pulseSeed = when (widgetId) {
                    HomeWidgetId.QUICK_BOOST -> boostFlipSeed + editToggleSeed
                    HomeWidgetId.QUICK_FREEZE -> freezeFlipSeed + editToggleSeed
                    else -> editToggleSeed
                }

                NoctisFlipCardEntrance(
                    index = index,
                    flipPulse = pulseSeed,
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(220, easing = NoctisMotion.NonlinearEasing),
                        fadeOutSpec = tween(180, easing = NoctisMotion.NonlinearEasing),
                        placementSpec = NoctisMotion.pressSpring()
                    )
                ) {
                    EditableWidgetFrame(
                        editMode = editMode,
                        canMoveBack = index > 0,
                        canMoveForward = index < widgets.lastIndex,
                        canRemove = widgets.size > 1,
                        onMoveBack = { moveWidget(index, -1) },
                        onMoveForward = { moveWidget(index, +1) },
                        onRemove = { removeWidget(widgetId) }
                    ) {
                        when (widgetId) {
                            HomeWidgetId.SYSTEM_TELEMETRY -> {
                                HeroTelemetryCard(
                                    ov = ov,
                                    animatedCpu = animatedCpu,
                                    cpuHistory = cpuHistory.toList(),
                                    heroAccent = heroAccent,
                                    busy = state.busy,
                                    enabled = !editMode,
                                    onClick = { onNavigate(FeatureRoute.PROCESS_MANAGE) },
                                    onLongClick = { longPressWidget = HomeWidgetId.SYSTEM_TELEMETRY }
                                )
                            }

                            HomeWidgetId.QUICK_BOOST -> {
                                UniformQuickActionCard(
                                    title = if (state.busy) "正在加速..." else "一键加速",
                                    subtitle = if (ov.memAvailMb > 0) {
                                        "可用 ${RootProcessController.formatMemMb(ov.memAvailMb)}"
                                    } else "释放后台内存",
                                    icon = Icons.Outlined.RocketLaunch,
                                    iconTint = ext.frost,
                                    enabled = !editMode && !state.busy,
                                    onClick = {
                                        boostFlipSeed++
                                        vm.runOneKeyBoost()
                                    },
                                    onLongClick = { longPressWidget = HomeWidgetId.QUICK_BOOST }
                                )
                            }

                            HomeWidgetId.QUICK_FREEZE -> {
                                val hasTargets = activeFreezeCount > 0
                                val crystalAngle = if (hasTargets || state.busy) {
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
                                    targetValue = if (hasTargets) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                                    animationSpec = tween(260),
                                    label = "freeze_tint"
                                )
                                UniformQuickActionCard(
                                    title = if (hasTargets) "冻结 $activeFreezeCount 个" else "均已冻结",
                                    subtitle = if (cfg.smartFreezePkgs.isNotEmpty()) {
                                        "名单共 ${cfg.smartFreezePkgs.size} 个"
                                    } else "暂未添加冻结",
                                    icon = Icons.Outlined.AcUnit,
                                    iconTint = tintColor,
                                    iconRotation = crystalAngle,
                                    enabled = !editMode && !state.busy,
                                    onClick = {
                                        freezeFlipSeed++
                                        vm.freezeAllSmartFreeze()
                                    },
                                    onLongClick = { longPressWidget = HomeWidgetId.QUICK_FREEZE }
                                )
                            }

                            HomeWidgetId.QUICK_DRAWER -> {
                                UniformQuickActionCard(
                                    title = "冻结抽屉",
                                    subtitle = "${cfg.smartFreezePkgs.size} 个受管应用",
                                    icon = Icons.Outlined.Apps,
                                    iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    enabled = !editMode,
                                    onClick = {
                                        context.startActivity(Intent(context, FreezeDrawerActivity::class.java))
                                    },
                                    onLongClick = { longPressWidget = HomeWidgetId.QUICK_DRAWER }
                                )
                            }

                            HomeWidgetId.QUICK_PRESETS -> {
                                UniformQuickActionCard(
                                    title = "优化预设",
                                    subtitle = "${6 + cfg.customTemplates.size} 套模板方案",
                                    icon = Icons.Outlined.AutoAwesome,
                                    iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    enabled = !editMode,
                                    onClick = { onNavigate(FeatureRoute.OPTIMIZE_PRESETS) },
                                    onLongClick = { longPressWidget = HomeWidgetId.QUICK_PRESETS }
                                )
                            }

                            HomeWidgetId.STAT_FREEZE -> {
                                val freezeTotal = cfg.smartFreezePkgs.size.coerceAtLeast(1)
                                val freezeRatio = if (cfg.smartFreezePkgs.isEmpty()) 0f else (frozenCount.toFloat() / freezeTotal)
                                BentoMetricCard(
                                    title = "智能冻结",
                                    primaryText = "$animatedFrozen / ${cfg.smartFreezePkgs.size}",
                                    subtitle = if (activeFreezeCount > 0) "$activeFreezeCount 个运行待冻" else "名单已全部休眠",
                                    icon = Icons.Outlined.AcUnit,
                                    accent = ext.frost,
                                    enabled = !editMode,
                                    onClick = { onNavigate(FeatureRoute.SMART_FREEZE) },
                                    onLongClick = { longPressWidget = HomeWidgetId.STAT_FREEZE }
                                ) {
                                    AnimatedBentoMetricBar(
                                        primaryFraction = freezeRatio,
                                        primaryColor = ext.frost,
                                        height = 5.5.dp
                                    )
                                }
                            }

                            HomeWidgetId.STAT_PROCESS -> {
                                val activeProcs = state.runningApps.size
                                val cachedProcs = state.cachedApps.size
                                val totalProcs = (activeProcs + cachedProcs).coerceAtLeast(1)
                                BentoMetricCard(
                                    title = "运行进程",
                                    primaryText = "$animatedRunning",
                                    subtitle = "活跃 $activeProcs · 缓存 $cachedProcs",
                                    icon = Icons.Outlined.Memory,
                                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                                    enabled = !editMode,
                                    onClick = { onNavigate(FeatureRoute.PROCESS_MANAGE) },
                                    onLongClick = { longPressWidget = HomeWidgetId.STAT_PROCESS }
                                ) {
                                    AnimatedBentoMetricBar(
                                        primaryFraction = activeProcs.toFloat() / totalProcs,
                                        primaryColor = ext.frost,
                                        secondaryFraction = cachedProcs.toFloat() / totalProcs,
                                        secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                        height = 5.5.dp
                                    )
                                }
                            }

                            HomeWidgetId.STAT_BG_CONTROL -> {
                                val totalRules = (cfg.bgRestrictPkgs.size + cfg.startBlockPkgs.size + cfg.residentPkgs.size).coerceAtLeast(1)
                                BentoMetricCard(
                                    title = "后台治理",
                                    primaryText = "$animatedBgRestrict",
                                    subtitle = "自启 ${cfg.startBlockPkgs.size} · 常驻 ${cfg.residentPkgs.size}",
                                    icon = Icons.Outlined.PauseCircleOutline,
                                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                                    enabled = !editMode,
                                    onClick = { onNavigate(FeatureRoute.BG_CONTROL_HUB) },
                                    onLongClick = { longPressWidget = HomeWidgetId.STAT_BG_CONTROL }
                                ) {
                                    AnimatedBentoMetricBar(
                                        primaryFraction = cfg.bgRestrictPkgs.size.toFloat() / totalRules,
                                        primaryColor = ext.frost,
                                        secondaryFraction = cfg.startBlockPkgs.size.toFloat() / totalRules,
                                        secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                        height = 5.5.dp
                                    )
                                }
                            }

                            HomeWidgetId.STAT_VIRTUAL_GALLERY -> {
                                val activeTempCount = remember(cfg.virtualGalleryTempItems) {
                                    cfg.virtualGalleryTempItems.count { it.isActive() }
                                }
                                BentoMetricCard(
                                    title = "虚拟相册",
                                    primaryText = if (cfg.virtualGalleryEnabled) "守护中" else "未开启",
                                    primaryTextColor = if (cfg.virtualGalleryEnabled) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    subtitle = "${cfg.virtualGalleryAllowedFolders.size} 目录 · $activeTempCount 临时放行",
                                    icon = Icons.Outlined.Shield,
                                    accent = if (cfg.virtualGalleryEnabled) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                                    enabled = !editMode,
                                    onClick = { onNavigate(FeatureRoute.VIRTUAL_GALLERY) },
                                    onLongClick = { longPressWidget = HomeWidgetId.STAT_VIRTUAL_GALLERY }
                                ) {
                                    AnimatedBentoMetricBar(
                                        primaryFraction = if (cfg.virtualGalleryEnabled) 1f else 0f,
                                        primaryColor = ext.emerald,
                                        height = 5.5.dp
                                    )
                                }
                            }

                            HomeWidgetId.STAT_TRAFFIC -> {
                                val snap = state.trafficSnapshot
                                val down = snap?.rxBytesPerSec ?: 0L
                                val up = snap?.txBytesPerSec ?: 0L
                                BentoMetricCard(
                                    title = "流量悬浮窗",
                                    primaryText = if (cfg.trafficOverlay.enabled) {
                                        TrafficStatsFormatter.formatSpeed(down + up, compact = true)
                                    } else "已关闭",
                                    primaryTextColor = if (cfg.trafficOverlay.enabled) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                                    subtitle = if (snap != null) {
                                        "今日 ${TrafficStatsFormatter.formatBytes(snap.todayTotalBytes)}"
                                    } else "实时网速与流量榜",
                                    icon = Icons.Outlined.Speed,
                                    accent = if (cfg.trafficOverlay.enabled) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                                    enabled = !editMode,
                                    onClick = { onNavigate(FeatureRoute.TRAFFIC_MONITOR) },
                                    onLongClick = { longPressWidget = HomeWidgetId.STAT_TRAFFIC }
                                ) {
                                    AnimatedBentoMetricBar(
                                        primaryFraction = if (cfg.trafficOverlay.enabled) 1f else 0f,
                                        primaryColor = ext.frost,
                                        height = 5.5.dp
                                    )
                                }
                            }

                            HomeWidgetId.STAT_MEMORY_OPT -> {
                                val autoOn = cfg.memAutoTrimOnScreenOff || cfg.memAutoCleanChildOnScreenOff
                                BentoMetricCard(
                                    title = "内存深度优化",
                                    primaryText = if (autoOn) "自动" else "手动",
                                    primaryTextColor = if (autoOn) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    subtitle = "ZRAM · 子进程 · ART",
                                    icon = Icons.Outlined.Memory,
                                    accent = if (autoOn) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                                    enabled = !editMode,
                                    onClick = { onNavigate(FeatureRoute.MEMORY_OPTIMIZER) },
                                    onLongClick = { longPressWidget = HomeWidgetId.STAT_MEMORY_OPT }
                                ) {
                                    AnimatedBentoMetricBar(
                                        primaryFraction = if (autoOn) 1f else 0.25f,
                                        primaryColor = if (autoOn) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                        height = 5.5.dp
                                    )
                                }
                            }

                            HomeWidgetId.STAT_INSIGHTS -> {
                                BentoMetricCard(
                                    title = "行为洞察",
                                    primaryText = if (cfg.telemetryEnabled) "${cfg.telemetryRetentionDays}天" else "暂停",
                                    primaryTextColor = if (cfg.telemetryEnabled) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                                    subtitle = "本地习惯与掉电溯源",
                                    icon = Icons.Outlined.Insights,
                                    accent = if (cfg.telemetryEnabled) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                                    enabled = !editMode,
                                    onClick = { onNavigate(FeatureRoute.BEHAVIOR_INSIGHTS) },
                                    onLongClick = { longPressWidget = HomeWidgetId.STAT_INSIGHTS }
                                ) {
                                    AnimatedBentoMetricBar(
                                        primaryFraction = if (cfg.telemetryEnabled) 1f else 0f,
                                        primaryColor = ext.frost,
                                        height = 5.5.dp
                                    )
                                }
                            }

                            HomeWidgetId.STAT_LAN_SYNC -> {
                                BentoMetricCard(
                                    title = "局域网服务",
                                    primaryText = if (lanState.running) "运行中" else "未启动",
                                    primaryTextColor = if (lanState.running) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    subtitle = if (lanState.running) {
                                        lanState.urls.firstOrNull()?.removePrefix("http://") ?: "端口 ${lanState.port}"
                                    } else "供 AI 读写配置",
                                    icon = Icons.Outlined.Lan,
                                    accent = if (lanState.running) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                                    enabled = !editMode,
                                    onClick = { onNavigate(FeatureRoute.LAN_SYNC) },
                                    onLongClick = { longPressWidget = HomeWidgetId.STAT_LAN_SYNC }
                                ) {
                                    AnimatedBentoMetricBar(
                                        primaryFraction = if (lanState.running) 1f else 0f,
                                        primaryColor = ext.emerald,
                                        height = 5.5.dp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "home_bottom_spacer", span = { GridItemSpan(2) }) {
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Add Widget BottomSheet (FlClash-style catalog of hidden widgets)
    if (showAddWidgetSheet) {
        val available = HomeWidgetId.entries.filterNot { it in widgets }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissAddWidgetSheet,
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
                Text("添加首页卡片", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (available.isEmpty()) {
                    NoctisEmptyState(
                        title = "全部卡片已添加到首页",
                        subtitle = "你可以在编辑模式下移除不需要的卡片"
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        available.forEach { item ->
                            NoctisCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 15.dp,
                                onClick = {
                                    addWidget(item)
                                    if (available.size == 1) onDismissAddWidgetSheet()
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = widgetIconFor(item),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(item.title, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            item.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        Icons.Outlined.Add,
                                        contentDescription = "添加",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Unified Long-Press Secondary Settings BottomSheet for EVERY Home card!
    longPressWidget?.let { target ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { longPressWidget = null },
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
                Text("${target.title} · 快捷设置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                when (target) {
                    HomeWidgetId.QUICK_BOOST -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "加速时同步冻结应用",
                                subtitle = "同时冻结智能冻结名单中已激活的应用",
                                checked = cfg.oneKeyBoostFreezeAppEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(oneKeyBoostFreezeAppEnabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "固定桌面一键加速图标",
                                icon = Icons.Outlined.PushPin,
                                onClick = {
                                    longPressWidget = null
                                    vm.pinOneKeyBoostShortcut()
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "管理加速清理名单（后台治理）",
                                icon = Icons.Outlined.PauseCircleOutline,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.BG_CONTROL_HUB)
                                }
                            )
                        }
                        state.lastBoostResult?.let { last ->
                            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "上次加速：释放 +${last.freedMb} MB",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = ext.emerald
                                    )
                                    Text(
                                        "强停 ${last.stoppedCount} 个 · 冻结 ${last.frozenCount} 个 · 保护 ${last.protectedCount} 项活跃服务",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    HomeWidgetId.QUICK_FREEZE, HomeWidgetId.STAT_FREEZE -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "熄屏自动冻结",
                                checked = cfg.smartFreezeScreenOffEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(smartFreezeScreenOffEnabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开冻结与休眠管理",
                                icon = Icons.Outlined.AcUnit,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.SMART_FREEZE)
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开冻结抽屉",
                                icon = Icons.Outlined.Apps,
                                onClick = {
                                    longPressWidget = null
                                    context.startActivity(Intent(context, FreezeDrawerActivity::class.java))
                                }
                            )
                        }
                    }

                    HomeWidgetId.QUICK_DRAWER -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisActionRow(
                                title = "打开冻结抽屉",
                                icon = Icons.Outlined.Apps,
                                onClick = {
                                    longPressWidget = null
                                    context.startActivity(Intent(context, FreezeDrawerActivity::class.java))
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "进入智能冻结管理",
                                icon = Icons.Outlined.AcUnit,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.SMART_FREEZE)
                                }
                            )
                        }
                    }

                    HomeWidgetId.QUICK_PRESETS -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisActionRow(
                                title = "打开一键优化模板",
                                icon = Icons.Outlined.AutoAwesome,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.OPTIMIZE_PRESETS)
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "扫描导入旧配置",
                                icon = Icons.Outlined.Download,
                                onClick = {
                                    longPressWidget = null
                                    vm.scanLegacyConfig()
                                }
                            )
                        }
                    }

                    HomeWidgetId.SYSTEM_TELEMETRY, HomeWidgetId.STAT_PROCESS -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisActionRow(
                                title = "进入进程管理",
                                icon = Icons.Outlined.Memory,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.PROCESS_MANAGE)
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "内存深度优化",
                                icon = Icons.Outlined.Speed,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.MEMORY_OPTIMIZER)
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "内核日志与诊断",
                                icon = Icons.AutoMirrored.Outlined.Article,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.LOGS)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_BG_CONTROL -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "息屏自动强停受限应用",
                                checked = cfg.bgRestrictScreenOffEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(bgRestrictScreenOffEnabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisSwitchRow(
                                title = "拦截后台链式自启",
                                checked = cfg.startBlockerEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(startBlockerEnabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开后台综合治理",
                                icon = Icons.Outlined.PauseCircleOutline,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.BG_CONTROL_HUB)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_VIRTUAL_GALLERY -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "启用全局虚拟相册",
                                checked = cfg.virtualGalleryEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(virtualGalleryEnabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "固定桌面虚拟相册快捷方式",
                                icon = Icons.Outlined.PushPin,
                                onClick = {
                                    longPressWidget = null
                                    vm.pinVirtualGalleryShortcut()
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开虚拟相册配置",
                                icon = Icons.Outlined.Shield,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.VIRTUAL_GALLERY)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_TRAFFIC -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "开启流量悬浮窗",
                                checked = cfg.trafficOverlay.enabled,
                                onCheckedChange = { v -> vm.updateTrafficOverlay { it.copy(enabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisSwitchRow(
                                title = "锁定当前位置（点击穿透）",
                                checked = cfg.trafficOverlay.touchThrough,
                                onCheckedChange = { v -> vm.setTrafficOverlayLocked(v) }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开流量悬浮窗设置",
                                icon = Icons.Outlined.Speed,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.TRAFFIC_MONITOR)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_MEMORY_OPT -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "息屏自动温和瘦身",
                                checked = cfg.memAutoTrimOnScreenOff,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(memAutoTrimOnScreenOff = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisSwitchRow(
                                title = "息屏清理寄生子进程",
                                checked = cfg.memAutoCleanChildOnScreenOff,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(memAutoCleanChildOnScreenOff = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开内存深度优化",
                                icon = Icons.Outlined.Memory,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.MEMORY_OPTIMIZER)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_INSIGHTS -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "开启纯本地行为统计",
                                checked = cfg.telemetryEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(telemetryEnabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开行为洞察统计",
                                icon = Icons.Outlined.Insights,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.BEHAVIOR_INSIGHTS)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_LAN_SYNC -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisActionRow(
                                title = "打开局域网配置服务",
                                icon = Icons.Outlined.Lan,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.LAN_SYNC)
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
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
        val okHooks = state.runtimeStatus?.hooks?.values?.count { it.startsWith("OK") } ?: 0
        val totalHooks = state.runtimeStatus?.hooks?.size ?: 0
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
                        title = "内核日志与诊断",
                        subtitle = if (totalHooks > 0) "已挂载 $okHooks/$totalHooks Hook" else "查看系统框架连接状态",
                        icon = Icons.AutoMirrored.Outlined.Article,
                        iconTint = ext.frost,
                        onClick = {
                            onSetShowSettingsSheet(false)
                            onNavigate(FeatureRoute.LOGS)
                        }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisActionRow(
                        title = "应用图标包",
                        subtitle = "支持 ADW / Nova / Lawnchair 第三方图标包",
                        trailingText = currentPackLabel,
                        icon = Icons.Outlined.Palette,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    NoctisDivider(insetStart = 16.dp)
                    NoctisActionRow(
                        title = "卸载前一键恢复",
                        subtitle = "解冻全部应用、还原传感器与保护",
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

private fun widgetIconFor(id: HomeWidgetId): ImageVector = when (id) {
    HomeWidgetId.SYSTEM_TELEMETRY -> Icons.Outlined.Memory
    HomeWidgetId.QUICK_BOOST -> Icons.Outlined.RocketLaunch
    HomeWidgetId.QUICK_FREEZE -> Icons.Outlined.AcUnit
    HomeWidgetId.QUICK_DRAWER -> Icons.Outlined.Apps
    HomeWidgetId.QUICK_PRESETS -> Icons.Outlined.AutoAwesome
    HomeWidgetId.STAT_FREEZE -> Icons.Outlined.AcUnit
    HomeWidgetId.STAT_PROCESS -> Icons.Outlined.Memory
    HomeWidgetId.STAT_BG_CONTROL -> Icons.Outlined.PauseCircleOutline
    HomeWidgetId.STAT_VIRTUAL_GALLERY -> Icons.Outlined.Shield
    HomeWidgetId.STAT_TRAFFIC -> Icons.Outlined.Speed
    HomeWidgetId.STAT_MEMORY_OPT -> Icons.Outlined.Memory
    HomeWidgetId.STAT_INSIGHTS -> Icons.Outlined.Insights
    HomeWidgetId.STAT_LAN_SYNC -> Icons.Outlined.Lan
}

/**
 * FlClash-style editable card wrapper:
 * Gently scales down in edit mode, highlights border, and surfaces crisp corner remove & reorder controls.
 */
@Composable
private fun EditableWidgetFrame(
    editMode: Boolean,
    canMoveBack: Boolean,
    canMoveForward: Boolean,
    canRemove: Boolean,
    onMoveBack: () -> Unit,
    onMoveForward: () -> Unit,
    onRemove: () -> Unit,
    content: @Composable () -> Unit
) {
    val editScale by animateFloatAsState(
        targetValue = if (editMode) 0.965f else 1f,
        animationSpec = NoctisMotion.pressSpring(),
        label = "edit_card_scale"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = editScale
                scaleY = editScale
            }
    ) {
        content()

        if (editMode) {
            // Subtle edit border overlay
            Surface(
                modifier = Modifier.matchParentSize(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f))
            ) {}

            // Top-right remove badge
            if (canRemove) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onRemove)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "移除卡片",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // Bottom-center reorder pill (move earlier / later smoothly via animateItem)
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                border = BorderStroke(0.7.dp, LocalNoctisColors.current.cardBorder),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable(enabled = canMoveBack, onClick = onMoveBack),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                            contentDescription = "前移",
                            tint = if (canMoveBack) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable(enabled = canMoveForward, onClick = onMoveForward),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "后移",
                            tint = if (canMoveForward) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean, enlarged Hero Telemetry Card (no "系统引擎运行中" status strip clutter).
 */
@Composable
private fun HeroTelemetryCard(
    ov: io.github.noctis.root.SystemOverviewStats,
    animatedCpu: Int,
    cpuHistory: List<Float>,
    heroAccent: Color,
    busy: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val ext = LocalNoctisColors.current
    AuroraGlassCard(
        primaryGlow = heroAccent,
        secondaryGlow = heroAccent,
        cornerRadius = 24.dp,
        pulseActive = busy,
        modifier = Modifier
            .fillMaxWidth()
            .noctisCardGesture(enabled = enabled, scaleDown = 0.98f, onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            FlagshipOrbitalGauge(
                progress = (ov.memUsedPercent / 100f).coerceIn(0f, 1f),
                numericValue = if (ov.memTotalMb > 0) ov.memUsedPercent else null,
                centerLabel = "内存占用",
                accentColor = heroAccent,
                secondaryColor = heroAccent,
                size = 128.dp,
                strokeWidth = 9.5.dp,
                kineticPulse = busy
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "实时算力负载",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val cpuTint = if (animatedCpu >= 70) ext.rose else ext.emerald
                    Text(
                        text = "CPU $animatedCpu%",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = cpuTint
                    )
                }

                LiveTelemetrySparkline(
                    samples = cpuHistory,
                    accentColor = if (animatedCpu >= 70) ext.rose else ext.frost,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                )

                Text(
                    text = if (ov.memTotalMb > 0) {
                        "已用 ${RootProcessController.formatMemMb(ov.memUsedMb)} / ${RootProcessController.formatMemMb(ov.memTotalMb)} · 剩余 ${RootProcessController.formatMemMb(ov.memAvailMb)}"
                    } else {
                        "请在 LSPosed 启用 Noctis 并重启手机"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (ov.swapEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                            primaryColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            height = 5.dp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Uniform enlarged quick action card (84.dp height):
 * All 4 action tiles share the exact same calm dark surface — no misleading "selected" blue background.
 * Tap = immediate action/open, Long-press = secondary settings menu.
 */
@Composable
private fun UniformQuickActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    enabled: Boolean,
    iconRotation: Float = 0f,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val ext = LocalNoctisColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(84.dp)
            .noctisCardGesture(enabled = enabled, onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, ext.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 15.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier
                        .size(21.dp)
                        .graphicsLayer { rotationZ = iconRotation }
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                AnimatedContent(
                    targetState = title,
                    transitionSpec = {
                        (fadeIn(tween(180)) + slideInVertically { it / 2 })
                            .togetherWith(fadeOut(tween(140)) + slideOutVertically { -it / 2 })
                    },
                    label = "quick_card_title"
                ) { labelText ->
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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

/**
 * Uniform enlarged equal-height Bento Strategy Card (136.dp height).
 */
@Composable
private fun BentoMetricCard(
    title: String,
    primaryText: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    primaryTextColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    visualizer: @Composable () -> Unit
) {
    val ext = LocalNoctisColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(136.dp)
            .noctisCardGesture(enabled = enabled, onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, ext.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = accent, modifier = Modifier.size(19.dp))
                }
                Text(
                    text = primaryText,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = primaryTextColor,
                    maxLines = 1
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    ),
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

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                visualizer()
            }
        }
    }
}
