package io.github.noctis.ui.screens

import android.view.WindowInsets as AndroidWindowInsets
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.SignalCellular4Bar
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.noctis.model.AppTrafficItem
import io.github.noctis.model.TrafficFontStyle
import io.github.noctis.model.TrafficOverlayConfig
import io.github.noctis.model.TrafficOverlayLayout
import io.github.noctis.model.TrafficOverlayStyle
import io.github.noctis.model.TrafficSnapshot
import io.github.noctis.model.TrafficStatsFormatter
import io.github.noctis.model.TrafficStatusBarSlot
import io.github.noctis.model.UserPkg
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.AuroraGlassCard
import io.github.noctis.ui.theme.BreathingStatusDot
import io.github.noctis.ui.theme.LiveTelemetrySparkline
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisActionRow
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisInlineOptionRow
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSegmentedControl
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.NoctisUniformChipGrid
import io.github.noctis.ui.theme.UniformChipItem
import kotlinx.coroutines.delay
import kotlin.math.ln
import kotlin.math.roundToInt

private data class RealStatusBarGeometry(
    val screenWidthDp: Int,
    val screenHeightDp: Int,
    val statusBarHeightDp: Int,
    val cutoutLeftDp: Int,
    val cutoutRightDp: Int,
    val cutoutHeightDp: Int
) {
    val hasCutout: Boolean
        get() = cutoutRightDp > cutoutLeftDp && cutoutRightDp <= screenWidthDp
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TrafficMonitorScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val bottomInset = LocalNoctisBottomInset.current
    val cfg = state.config.trafficOverlay
    val snap = state.trafficSnapshot ?: TrafficSnapshot()

    // Read REAL hardware status bar height & camera cutout directly from Activity WindowInsets (zero permission required!)
    val view = LocalView.current
    val density = LocalDensity.current.density.coerceAtLeast(1f)
    val screenConf = LocalConfiguration.current
    val fallbackSbDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().value.roundToInt()
    val realGeo = remember(view, screenConf.screenWidthDp, screenConf.screenHeightDp, fallbackSbDp, snap.statusBarHeightDp, snap.cutoutLeftDp, snap.cutoutRightDp) {
        val sw = screenConf.screenWidthDp.coerceAtLeast(320)
        val sh = screenConf.screenHeightDp.coerceAtLeast(640)
        val rootInsets = view.rootWindowInsets
        val insetSbPx = rootInsets?.getInsetsIgnoringVisibility(AndroidWindowInsets.Type.statusBars())?.top ?: 0
        val cutTop = rootInsets?.displayCutout?.boundingRectTop
        val sbDp = when {
            insetSbPx > 0 -> (insetSbPx / density).roundToInt()
            fallbackSbDp > 0 -> fallbackSbDp
            snap.statusBarHeightDp > 0 -> snap.statusBarHeightDp
            else -> 32
        }.coerceIn(22, 68)
        val cutL = if (cutTop != null && cutTop.width() > 0) (cutTop.left / density).roundToInt() else snap.cutoutLeftDp
        val cutR = if (cutTop != null && cutTop.width() > 0) (cutTop.right / density).roundToInt() else snap.cutoutRightDp
        val cutH = if (cutTop != null && cutTop.height() > 0) (cutTop.height() / density).roundToInt() else (sbDp - 6).coerceAtLeast(18)
        RealStatusBarGeometry(sw, sh, sbDp, cutL, cutR, cutH)
    }

    val isNativeStatusBar = cfg.enabled && cfg.style == TrafficOverlayStyle.STATUS_BAR && snap.systemUiNativeActive
    var activeTab by remember { mutableIntStateOf(0) } // 0 = 实时监控, 1 = 历史统计
    var fineStepDp by remember { mutableIntStateOf(1) } // 1dp or 5dp fine nudge
    var simLightBg by remember { mutableStateOf(false) }
    var showCustomThresholdDialog by remember { mutableStateOf(false) }
    var rankByLiveSpeed by remember { mutableStateOf(false) } // false = 按累计流量（稳定）, true = 按实时网速
    var actionTargetApp by remember { mutableStateOf<AppTrafficItem?>(null) }

    val speedHistory = remember { mutableStateListOf(0.06f, 0.06f, 0.06f, 0.06f, 0.06f, 0.06f) }

    LaunchedEffect(activeTab) {
        if (activeTab != 0) return@LaunchedEffect
        while (true) {
            vm.refreshTrafficSnapshot()
            delay(if (state.lspEngineActive || state.trafficSnapshot != null) 1300L else 2500L)
        }
    }

    if (activeTab == 1) {
        TrafficHistoryTabContent(
            state = state,
            vm = vm,
            headerSlot = {
                NoctisSegmentedControl(
                    items = listOf("实时监控", "历史统计"),
                    selectedIndex = activeTab,
                    onSelect = { activeTab = it }
                )
            }
        )
        return
    }

    LaunchedEffect(snap.rxBytesPerSec, snap.txBytesPerSec) {
        val total = (snap.rxBytesPerSec + snap.txBytesPerSec).coerceAtLeast(0L)
        val normalized = if (total <= 64L) {
            0.05f
        } else {
            (ln(total.toDouble()) / ln(20.0 * 1024.0 * 1024.0)).toFloat().coerceIn(0.08f, 1f)
        }
        speedHistory.add(normalized)
        if (speedHistory.size > 18) speedHistory.removeAt(0)
    }

    val appByKey = remember(state.apps) { state.apps.associateBy { it.userPkg } }
    val rankedApps = remember(snap.topApps, rankByLiveSpeed) {
        if (rankByLiveSpeed) {
            snap.topApps.sortedWith(
                compareByDescending<AppTrafficItem> { it.totalBytesPerSec }
                    .thenByDescending { it.sessionTotalBytes }
            )
        } else {
            snap.topApps.sortedWith(
                compareByDescending<AppTrafficItem> { it.sessionTotalBytes }
                    .thenByDescending { it.totalBytesPerSec }
            )
        }
    }
    val totalRankedBytes = remember(rankedApps) {
        rankedApps.sumOf { it.sessionTotalBytes }.coerceAtLeast(1L)
    }
    val (netLabel, netIcon, netTint) = when (snap.networkType) {
        "WIFI" -> Triple("Wi-Fi", Icons.Outlined.Wifi, ext.frost)
        "CELLULAR" -> Triple("移动数据", Icons.Outlined.CellTower, ext.emerald)
        "ETHERNET" -> Triple("以太网", Icons.Outlined.Speed, ext.violet)
        else -> Triple("未联网", Icons.Outlined.WifiOff, cs.onSurfaceVariant)
    }

    val currentX = cfg.posXDp.coerceIn(0, (realGeo.screenWidthDp - 20).coerceAtLeast(0))
    val currentY = cfg.posYDp.coerceIn(0, (realGeo.screenHeightDp - 20).coerceAtLeast(0))

    fun nudgePosition(dx: Int, dy: Int) {
        val nextX = (currentX + dx).coerceIn(0, (realGeo.screenWidthDp - 20).coerceAtLeast(0))
        val nextY = (currentY + dy).coerceIn(0, (realGeo.screenHeightDp - 20).coerceAtLeast(0))
        vm.updateTrafficOverlay { it.copy(posXDp = nextX, posYDp = nextY) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 10.dp,
            bottom = bottomInset + 22.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "traffic_top_switcher") {
            NoctisSegmentedControl(
                items = listOf("实时监控", "历史统计"),
                selectedIndex = activeTab,
                onSelect = { activeTab = it }
            )
        }

        // 1. Hero Live Speed Telemetry Card
        item(key = "traffic_hero") {
            AuroraGlassCard(
                primaryGlow = if (cfg.enabled && (snap.overlayAttached || isNativeStatusBar)) ext.frost else ext.violet,
                secondaryGlow = ext.emerald,
                cornerRadius = 24.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BreathingStatusDot(
                                active = cfg.enabled && (snap.overlayAttached || isNativeStatusBar),
                                activeColor = ext.emerald,
                                inactiveColor = if (cfg.enabled) ext.amber else cs.outline
                            )
                            val serviceOnline = state.lspEngineActive || state.trafficSnapshot != null
                            Text(
                                text = when {
                                    !serviceOnline -> "系统服务未连接"
                                    isNativeStatusBar -> "状态栏原生排版（自动挤让）"
                                    cfg.enabled && snap.overlayAttached -> "系统浮窗运行中 · ${if (cfg.touchThrough) "已锁定" else "可拖动"}"
                                    cfg.enabled && snap.overlayError.isNotBlank() -> "浮窗挂载异常"
                                    cfg.enabled -> "正在同步浮窗..."
                                    else -> "流量计已关闭"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurface
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = netTint.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(netIcon, null, tint = netTint, modifier = Modifier.size(13.dp))
                                Text(
                                    text = netLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = netTint
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SpeedMetricTile(
                            label = "实时下行",
                            speedText = TrafficStatsFormatter.formatSpeed(snap.rxBytesPerSec),
                            icon = Icons.Outlined.ArrowDownward,
                            accent = ext.frost,
                            modifier = Modifier.weight(1f)
                        )
                        SpeedMetricTile(
                            label = "实时上行",
                            speedText = TrafficStatsFormatter.formatSpeed(snap.txBytesPerSec),
                            icon = Icons.Outlined.ArrowUpward,
                            accent = ext.emerald,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    LiveTelemetrySparkline(
                        samples = speedHistory.toList(),
                        accentColor = ext.frost,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "今日累计 ${TrafficStatsFormatter.formatBytes(snap.todayTotalBytes)}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = cs.onSurface
                        )
                        Text(
                            text = "↓ ${TrafficStatsFormatter.formatBytes(snap.todayRxBytes)} · ↑ ${TrafficStatsFormatter.formatBytes(snap.todayTxBytes)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = cs.onSurfaceVariant
                        )
                    }

                    if (snap.overlayError.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cs.errorContainer
                        ) {
                            Text(
                                text = "浮窗提示：${snap.overlayError}",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. Master Switch + Style + Layout
        item(key = "traffic_master") {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                NoctisSwitchRow(
                    title = "开启流量计",
                    icon = Icons.Outlined.Speed,
                    iconTint = ext.frost,
                    checked = cfg.enabled,
                    onCheckedChange = { v -> vm.updateTrafficOverlay { it.copy(enabled = v) } }
                )
                NoctisDivider(insetStart = 16.dp)
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("显示形态", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    NoctisInlineOptionRow(
                        options = listOf("状态栏极简", "胶囊悬浮"),
                        selectedIndex = if (cfg.style == TrafficOverlayStyle.STATUS_BAR) 0 else 1,
                        onSelect = { idx ->
                            val nextStyle = if (idx == 0) TrafficOverlayStyle.STATUS_BAR else TrafficOverlayStyle.CAPSULE
                            vm.updateTrafficOverlay {
                                val nextY = if (nextStyle == TrafficOverlayStyle.STATUS_BAR && it.posYDp > realGeo.statusBarHeightDp) {
                                    ((realGeo.statusBarHeightDp - 20) / 2).coerceAtLeast(2)
                                } else if (nextStyle == TrafficOverlayStyle.CAPSULE && it.posYDp < realGeo.statusBarHeightDp) {
                                    realGeo.statusBarHeightDp + 10
                                } else it.posYDp
                                it.copy(
                                    style = nextStyle,
                                    posYDp = nextY,
                                    fontSizeSp = if (nextStyle == TrafficOverlayStyle.STATUS_BAR) it.fontSizeSp.coerceAtMost(11) else it.fontSizeSp.coerceAtLeast(10)
                                )
                            }
                        }
                    )

                    Text("数据排布", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    NoctisInlineOptionRow(
                        options = listOf("双行上下", "单行双向", "仅下行"),
                        selectedIndex = when (cfg.layout) {
                            TrafficOverlayLayout.DUAL_LINE -> 0
                            TrafficOverlayLayout.SINGLE_BOTH -> 1
                            TrafficOverlayLayout.SINGLE_DOWN -> 2
                        },
                        onSelect = { idx ->
                            val nextLayout = when (idx) {
                                0 -> TrafficOverlayLayout.DUAL_LINE
                                1 -> TrafficOverlayLayout.SINGLE_BOTH
                                else -> TrafficOverlayLayout.SINGLE_DOWN
                            }
                            vm.updateTrafficOverlay { it.copy(layout = nextLayout) }
                        }
                    )

                    if (isNativeStatusBar) {
                        Text("状态栏原生插槽（已激活自动挤让）", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                        NoctisInlineOptionRow(
                            options = listOf("图标左侧", "时钟右侧", "时钟左侧"),
                            selectedIndex = when (cfg.statusBarSlot) {
                                TrafficStatusBarSlot.LEFT_OF_ICONS -> 0
                                TrafficStatusBarSlot.RIGHT_OF_CLOCK -> 1
                                TrafficStatusBarSlot.LEFT_OF_CLOCK -> 2
                            },
                            onSelect = { idx ->
                                val nextSlot = when (idx) {
                                    0 -> TrafficStatusBarSlot.LEFT_OF_ICONS
                                    1 -> TrafficStatusBarSlot.RIGHT_OF_CLOCK
                                    else -> TrafficStatusBarSlot.LEFT_OF_CLOCK
                                }
                                vm.updateTrafficOverlay { it.copy(statusBarSlot = nextSlot) }
                            }
                        )
                    }
                }
            }
        }

        // 3. Real Status Bar Simulator + Precision Fine-Tuning + Lock Current Position (NO edge sliders!)
        if (!isNativeStatusBar) {
            item(key = "traffic_pos_header") {
                NoctisSectionHeader(
                    title = "状态栏模拟定位与精调",
                    trailingText = "X:${currentX} · Y:${currentY} dp"
                )
            }

            item(key = "traffic_simulator_card") {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Detected real hardware metrics header + Light/Dark preview switch
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (realGeo.hasCutout) {
                                    "状态栏 高 ${realGeo.statusBarHeightDp}dp · 挖孔 ${realGeo.cutoutLeftDp}~${realGeo.cutoutRightDp}dp"
                                } else {
                                    "状态栏 高 ${realGeo.statusBarHeightDp}dp · 无挖孔"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.frost,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalIconButton(
                                onClick = { simLightBg = !simLightBg },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = if (simLightBg) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                    contentDescription = "切换模拟浅/深背景",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        // Interactive 1:1 Proportional Status Bar Simulator (safely padded away from screen edges!)
                        StatusBarPositionSimulator(
                            geo = realGeo,
                            cfg = cfg,
                            posXDp = currentX,
                            posYDp = currentY,
                            lightPreview = simLightBg,
                            onDragPosition = { newX, newY ->
                                vm.updateTrafficOverlay { it.copy(posXDp = newX, posYDp = newY) }
                            }
                        )

                        // Cutout-aware 1-tap smart snap grid (strictly equal-width cells!)
                        val sbCenterY = ((realGeo.statusBarHeightDp - 19) / 2).coerceAtLeast(2)
                        val snapItems = buildList {
                            add(UniformChipItem("时钟旁") {
                                vm.updateTrafficOverlay { it.copy(enabled = true, posXDp = 62, posYDp = sbCenterY) }
                            })
                            if (realGeo.hasCutout) {
                                add(UniformChipItem("挖孔左侧") {
                                    val x = (realGeo.cutoutLeftDp - 42).coerceAtLeast(52)
                                    vm.updateTrafficOverlay { it.copy(enabled = true, posXDp = x, posYDp = sbCenterY) }
                                })
                                add(UniformChipItem("挖孔右侧") {
                                    val x = (realGeo.cutoutRightDp + 6).coerceAtMost(realGeo.screenWidthDp - 46)
                                    vm.updateTrafficOverlay { it.copy(enabled = true, posXDp = x, posYDp = sbCenterY) }
                                })
                            }
                            add(UniformChipItem("图标左侧") {
                                val x = (realGeo.screenWidthDp - 146).coerceAtLeast(120)
                                vm.updateTrafficOverlay { it.copy(enabled = true, posXDp = x, posYDp = sbCenterY) }
                            })
                            add(UniformChipItem("状态栏下方") {
                                vm.updateTrafficOverlay { it.copy(enabled = true, posXDp = 14, posYDp = realGeo.statusBarHeightDp + 8) }
                            })
                        }
                        NoctisUniformChipGrid(items = snapItems, columns = 3, itemHeight = 34.dp, spacing = 6.dp)

                        NoctisDivider()

                        // Precision Nudge Controls (1dp / 5dp D-Pad — zero back-gesture conflict!)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("像素级精调", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = fineStepDp == 1,
                                        onClick = { fineStepDp = 1 },
                                        label = { Text("1 dp") }
                                    )
                                    FilterChip(
                                        selected = fineStepDp == 5,
                                        onClick = { fineStepDp = 5 },
                                        label = { Text("5 dp") }
                                    )
                                }
                            }

                            // Compact ergonomic D-Pad
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = { nudgePosition(0, -fineStepDp) },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Outlined.KeyboardArrowUp, "上移", Modifier.size(22.dp))
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilledTonalIconButton(
                                        onClick = { nudgePosition(-fineStepDp, 0) },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "左移", Modifier.size(22.dp))
                                    }
                                    FilledTonalIconButton(
                                        onClick = { nudgePosition(0, fineStepDp) },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(Icons.Outlined.KeyboardArrowDown, "下移", Modifier.size(22.dp))
                                    }
                                    FilledTonalIconButton(
                                        onClick = { nudgePosition(fineStepDp, 0) },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "右移", Modifier.size(22.dp))
                                    }
                                }
                            }
                        }

                        NoctisDivider()

                        // Lock CURRENT position button/switch
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (cfg.touchThrough) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                    contentDescription = null,
                                    tint = if (cfg.touchThrough) ext.emerald else ext.amber,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        if (cfg.touchThrough) "已锁定位置（点击穿透）" else "位置未锁定（可拖动）",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        "当前位置 X:${currentX} · Y:${currentY} dp",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = cs.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = { vm.setTrafficOverlayLocked(!cfg.touchThrough) },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(if (cfg.touchThrough) "解锁" else "锁定当前")
                            }
                        }
                    }
                }
            }
        }

        // 4. Quick Font, Color & Threshold Card (Zero sliders, zero redundant switches!)
        item(key = "traffic_appearance_header") {
            NoctisSectionHeader("字体、配色与显示阈值")
        }

        item(key = "traffic_appearance_card") {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Quick Font Size: - / + stepper + 1-tap presets
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("字体大小", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    val next = (cfg.fontSizeSp - 1).coerceAtLeast(7)
                                    vm.updateTrafficOverlay { it.copy(fontSizeSp = next) }
                                },
                                enabled = cfg.fontSizeSp > 7,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Outlined.Remove, "减小字号", Modifier.size(16.dp))
                            }
                            Text(
                                "${cfg.fontSizeSp} sp",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = ext.frost
                            )
                            FilledTonalIconButton(
                                onClick = {
                                    val next = (cfg.fontSizeSp + 1).coerceAtMost(18)
                                    vm.updateTrafficOverlay { it.copy(fontSizeSp = next) }
                                },
                                enabled = cfg.fontSizeSp < 18,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Outlined.Add, "增大字号", Modifier.size(16.dp))
                            }
                        }
                    }

                    NoctisUniformChipGrid(
                        items = listOf(8, 9, 10, 11, 12, 14).map { sp ->
                            UniformChipItem(
                                label = "${sp}sp",
                                selected = cfg.fontSizeSp == sp,
                                onClick = { vm.updateTrafficOverlay { it.copy(fontSizeSp = sp) } }
                            )
                        },
                        columns = 6,
                        itemHeight = 34.dp,
                        spacing = 6.dp
                    )

                    // Font Style selector
                    Text("字体风格", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    NoctisInlineOptionRow(
                        options = TrafficFontStyle.entries.map { it.label },
                        selectedIndex = TrafficFontStyle.entries.indexOf(cfg.fontStyle).coerceAtLeast(0),
                        onSelect = { idx ->
                            vm.updateTrafficOverlay { it.copy(fontStyle = TrafficFontStyle.entries[idx]) }
                        }
                    )

                    NoctisDivider()

                    // Show / Hide Speed Threshold
                    val curThreshold = cfg.hideThresholdKBps
                    val presetThresholds = listOf(0 to "始终显示", 1 to ">1K", 5 to ">5K", 10 to ">10K", 50 to ">50K", 100 to ">100K")
                    val isCustomThreshold = curThreshold > 0 && presetThresholds.none { it.first == curThreshold }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("隐藏阈值", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                if (curThreshold == 0) "始终显示" else "低于 ${curThreshold} KB/s 自动隐藏",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.frost
                            )
                        }
                        val thresholdItems = presetThresholds.map { (kb, label) ->
                            UniformChipItem(
                                label = label,
                                selected = curThreshold == kb,
                                onClick = {
                                    vm.updateTrafficOverlay {
                                        it.copy(hideThresholdKBps = kb, hideWhenIdle = kb > 0)
                                    }
                                }
                            )
                        } + UniformChipItem(
                            label = if (isCustomThreshold) "${curThreshold}K" else "自定义",
                            selected = isCustomThreshold,
                            onClick = { showCustomThresholdDialog = true }
                        )
                        NoctisUniformChipGrid(items = thresholdItems, columns = 4, itemHeight = 34.dp, spacing = 6.dp)
                    }

                    NoctisDivider()

                    // Compact 4-step Opacity selector (replaces slider!)
                    Text("不透明度", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    val opacitySteps = listOf(60, 80, 90, 100)
                    val opIdx = opacitySteps.indices.minByOrNull { kotlin.math.abs(opacitySteps[it] - cfg.opacityPercent) } ?: 2
                    NoctisInlineOptionRow(
                        options = opacitySteps.map { "$it%" },
                        selectedIndex = opIdx,
                        onSelect = { idx ->
                            vm.updateTrafficOverlay { it.copy(opacityPercent = opacitySteps[idx]) }
                        }
                    )
                }

                NoctisDivider(insetStart = 16.dp)
                NoctisSwitchRow(
                    title = "自动适配状态栏颜色",
                    subtitle = if (cfg.autoStatusBarColor) {
                        if (snap.isLightStatusBar) "当前：浅色状态栏 → 黑字" else "当前：深色状态栏 → 白字"
                    } else null,
                    checked = cfg.autoStatusBarColor,
                    onCheckedChange = { v -> vm.updateTrafficOverlay { it.copy(autoStatusBarColor = v) } }
                )

                NoctisDivider(insetStart = 16.dp)
                NoctisSwitchRow(
                    title = "横屏全屏自动隐藏",
                    subtitle = "系统状态栏隐藏时也会自动隐藏网速",
                    checked = cfg.hideInLandscape,
                    onCheckedChange = { v -> vm.updateTrafficOverlay { it.copy(hideInLandscape = v) } }
                )
            }
        }

        // 5. Clean Per-App Traffic Ranking (explicit sort: Total vs Live, rank #, share %, clean action sheet)
        item(key = "traffic_rank_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = 4.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "应用流量榜 (${rankedApps.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !rankByLiveSpeed,
                        onClick = { rankByLiveSpeed = false },
                        label = { Text("按累计", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = rankByLiveSpeed,
                        onClick = { rankByLiveSpeed = true },
                        label = { Text("按实时", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }

        if (rankedApps.isEmpty()) {
            item(key = "traffic_rank_empty") {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    NoctisEmptyState(
                        title = if (state.lspEngineActive) "暂无流量记录" else "系统服务未连接",
                        subtitle = if (state.lspEngineActive) {
                            "应用产生网络流量后会自动按累计消耗或实时网速排行"
                        } else {
                            "请在 LSPosed 启用 Noctis 并重启后查看应用流量榜"
                        },
                        icon = Icons.Outlined.DataUsage
                    )
                }
            }
        } else {
            items(rankedApps.size, key = { idx ->
                val it = rankedApps[idx]
                "${it.uid}_${it.packageName}"
            }) { idx ->
                val item = rankedApps[idx]
                val userPkg = UserPkg(item.userId, item.packageName)
                val managed = appByKey[userPkg]
                val sharePct = ((item.sessionTotalBytes * 100L) / totalRankedBytes).toInt().coerceIn(0, 100)
                AppTrafficRowCard(
                    rank = idx + 1,
                    item = item,
                    sharePct = sharePct,
                    rankByLiveSpeed = rankByLiveSpeed,
                    isFrozen = managed?.isFrozen ?: false,
                    onClickActions = { actionTargetApp = item }
                )
            }
        }
    }

    actionTargetApp?.let { target ->
        val userPkg = UserPkg(target.userId, target.packageName)
        val managed = appByKey[userPkg]
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { actionTargetApp = null },
            sheetState = sheetState,
            containerColor = cs.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppIconImage(target.packageName, target.label, managed?.isFrozen == true, size = 40.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (target.userId != 0) "${target.label} (双开)" else target.label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "累计 ${TrafficStatsFormatter.formatBytes(target.sessionTotalBytes)} · ↓ ${TrafficStatsFormatter.formatBytes(target.sessionRxBytes)} / ↑ ${TrafficStatsFormatter.formatBytes(target.sessionTxBytes)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = cs.onSurfaceVariant
                        )
                    }
                }
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    NoctisActionRow(
                        title = "强行停止该应用",
                        subtitle = "立即终止后台网络与进程",
                        icon = Icons.Outlined.StopCircle,
                        iconTint = ext.rose,
                        onClick = {
                            actionTargetApp = null
                            vm.forceStopRunningApp(userPkg, target.label)
                        }
                    )
                    NoctisDivider(insetStart = 56.dp)
                    NoctisActionRow(
                        title = "立即冻结该应用",
                        subtitle = "阻止后台偷跑流量，下次打开自动解冻",
                        icon = Icons.Outlined.AcUnit,
                        iconTint = ext.frost,
                        onClick = {
                            actionTargetApp = null
                            val targetApp = managed ?: ManagedAppInfo(
                                userPkg = userPkg,
                                label = target.label,
                                isSystem = false,
                                isDisabled = false,
                                isSuspended = false,
                                isRunning = true
                            )
                            vm.freezeSingle(targetApp)
                        }
                    )
                }
            }
        }
    }

    if (showCustomThresholdDialog) {
        var input by remember { mutableStateOf(if (cfg.hideThresholdKBps > 0) cfg.hideThresholdKBps.toString() else "20") }
        AlertDialog(
            onDismissRequest = { showCustomThresholdDialog = false },
            title = { Text("自定义隐藏阈值 (KB/s)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "总网速低于该阈值持续约 2.5 秒时自动隐藏，设为 0 表示始终显示。",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = input,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) input = it },
                        label = { Text("阈值（单位 KB/s）") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val kb = (input.toIntOrNull() ?: 0).coerceIn(0, 100_000)
                        vm.updateTrafficOverlay { it.copy(hideThresholdKBps = kb, hideWhenIdle = kb > 0) }
                        showCustomThresholdDialog = false
                    }
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomThresholdDialog = false }) { Text("取消") }
            }
        )
    }
}

/**
 * Interactive 1:1 proportional Status Bar + Top-Area Simulator.
 * Renders the REAL hardware status bar height and camera cutout rect safely inside the card
 * (away from Android's screen-edge back gesture zone) and lets the user drag the speed badge directly.
 */
@Composable
private fun StatusBarPositionSimulator(
    geo: RealStatusBarGeometry,
    cfg: TrafficOverlayConfig,
    posXDp: Int,
    posYDp: Int,
    lightPreview: Boolean,
    onDragPosition: (Int, Int) -> Unit
) {
    val ext = LocalNoctisColors.current
    // Simulate top band covering the real status bar + 56dp below (for capsule/header placement)
    val simulatedAreaHeightDp = (geo.statusBarHeightDp + 56).coerceAtLeast(92)
    val bgTop = if (lightPreview) Color(0xFFF3F5F9) else Color(0xFF0E1624)
    val bgBody = if (lightPreview) Color(0xFFFFFFFF) else Color(0xFF152033)
    val iconInk = if (lightPreview) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val speedInk = if (lightPreview && cfg.autoStatusBarColor && cfg.style == TrafficOverlayStyle.STATUS_BAR) {
        Color(0xFF111827)
    } else Color.White

    var dragAccumX by remember { mutableFloatStateOf(0f) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bgBody)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
    ) {
        val simWidthDp = maxWidth.value
        val boxWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val scale = boxWidthPx / geo.screenWidthDp.toFloat() // px in simulator per real dp on phone!
        val dpRatio = simWidthDp / geo.screenWidthDp.toFloat()
        val totalHeightDp = (simulatedAreaHeightDp * dpRatio).dp
        val sbHeightUiDp = (geo.statusBarHeightDp * dpRatio).dp

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalHeightDp.coerceIn(88.dp, 132.dp))
        ) {
            // Top Status Bar Strip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(sbHeightUiDp)
                    .background(bgTop)
            ) {
                // Simulated left clock
                Text(
                    text = "16:22",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = iconInk,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 12.dp)
                )

                // Real hardware camera cutout pill (if present on device)
                if (geo.hasCutout) {
                    val cutStartUiDp = (geo.cutoutLeftDp * dpRatio).dp
                    val cutWidthUiDp = ((geo.cutoutRightDp - geo.cutoutLeftDp) * dpRatio).dp.coerceAtLeast(12.dp)
                    val cutHeightUiDp = (geo.cutoutHeightDp * dpRatio).dp.coerceIn(10.dp, sbHeightUiDp - 2.dp)
                    Box(
                        modifier = Modifier
                            .offset(x = cutStartUiDp)
                            .align(Alignment.TopStart)
                            .padding(top = 3.dp)
                            .width(cutWidthUiDp)
                            .height(cutHeightUiDp)
                            .clip(CircleShape)
                            .background(Color.Black)
                    )
                }

                // Simulated right status icons (Signal / Wi-Fi / Battery)
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Wifi, null, tint = iconInk, modifier = Modifier.size(11.dp))
                    Icon(Icons.Outlined.SignalCellular4Bar, null, tint = iconInk, modifier = Modifier.size(11.dp))
                    Icon(Icons.Outlined.BatteryFull, null, tint = iconInk, modifier = Modifier.size(12.dp))
                }
            }

            // Divider line marking the exact bottom of the real status bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = sbHeightUiDp)
                    .height(0.8.dp)
                    .background(ext.frost.copy(alpha = 0.28f))
            )

            // Live Draggable NetSpeed Preview positioned at proportional (posXDp, posYDp)
            val clampedYForSim = posYDp.coerceIn(0, simulatedAreaHeightDp - 18)
            val badgeOffsetX = (posXDp * scale).roundToInt().coerceIn(0, (boxWidthPx - 56f).roundToInt().coerceAtLeast(0))
            val badgeOffsetY = (clampedYForSim * scale).roundToInt().coerceAtLeast(0)
            val previewFontFamily = when (cfg.fontStyle) {
                TrafficFontStyle.MONOSPACE -> FontFamily.Monospace
                else -> FontFamily.SansSerif
            }
            val previewWeight = when (cfg.fontStyle) {
                TrafficFontStyle.NORMAL -> FontWeight.Normal
                else -> FontWeight.Bold
            }
            val previewText = when (cfg.layout) {
                TrafficOverlayLayout.DUAL_LINE -> "↑18K\n↓1.2M"
                TrafficOverlayLayout.SINGLE_BOTH -> "↑18K ↓1.2M"
                TrafficOverlayLayout.SINGLE_DOWN -> "↓1.2M"
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(badgeOffsetX, badgeOffsetY) }
                    .clip(RoundedCornerShape(if (cfg.style == TrafficOverlayStyle.CAPSULE) 999.dp else 5.dp))
                    .background(
                        if (cfg.style == TrafficOverlayStyle.CAPSULE) {
                            Color(0xD90A111E)
                        } else {
                            ext.frost.copy(alpha = 0.22f)
                        }
                    )
                    .border(
                        width = 0.8.dp,
                        color = ext.frost.copy(alpha = 0.75f),
                        shape = RoundedCornerShape(if (cfg.style == TrafficOverlayStyle.CAPSULE) 999.dp else 5.dp)
                    )
                    .pointerInput(geo.screenWidthDp, simulatedAreaHeightDp, scale, posXDp, posYDp) {
                        detectDragGestures(
                            onDragStart = {
                                dragAccumX = posXDp.toFloat()
                                dragAccumY = posYDp.toFloat()
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragAccumX = (dragAccumX + dragAmount.x / scale)
                                    .coerceIn(0f, (geo.screenWidthDp - 24).toFloat().coerceAtLeast(0f))
                                dragAccumY = (dragAccumY + dragAmount.y / scale)
                                    .coerceIn(0f, (simulatedAreaHeightDp - 14).toFloat().coerceAtLeast(0f))
                                onDragPosition(dragAccumX.roundToInt(), dragAccumY.roundToInt())
                            }
                        )
                    }
                    .padding(horizontal = if (cfg.style == TrafficOverlayStyle.CAPSULE) 7.dp else 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = previewText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = (cfg.fontSizeSp.coerceIn(7, 15) * 0.82f).sp,
                        lineHeight = (cfg.fontSizeSp.coerceIn(7, 15) * 0.92f).sp,
                        fontFamily = previewFontFamily,
                        fontWeight = previewWeight,
                        fontFeatureSettings = "tnum"
                    ),
                    color = speedInk
                )
            }
        }
    }
}

@Composable
private fun SmartSnapChip(label: String, onClick: () -> Unit) {
    val ext = LocalNoctisColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, ext.cardBorder),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun SpeedMetricTile(
    label: String,
    speedText: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
        border = BorderStroke(0.6.dp, accent.copy(alpha = 0.24f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(14.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = speedText,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AppTrafficRowCard(
    rank: Int,
    item: AppTrafficItem,
    sharePct: Int,
    rankByLiveSpeed: Boolean,
    isFrozen: Boolean,
    onClickActions: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val isLive = item.totalBytesPerSec > 0L
    val rankColor = when (rank) {
        1 -> ext.amber
        2 -> ext.frost
        3 -> ext.emerald
        else -> cs.onSurfaceVariant
    }

    NoctisCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        onClick = onClickActions
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "$rank",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = rankColor,
                modifier = Modifier.width(20.dp)
            )

            AppIconImage(
                packageName = item.packageName,
                label = item.label,
                isFrozen = isFrozen,
                size = 38.dp
            )

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (item.userId != 0) "${item.label} (双开)" else item.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subLine = buildString {
                    append("↓ ${TrafficStatsFormatter.formatBytes(item.sessionRxBytes)}")
                    append(" · ↑ ${TrafficStatsFormatter.formatBytes(item.sessionTxBytes)}")
                    if (sharePct > 0) append(" · ${sharePct}%")
                }
                Text(
                    text = subLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (rankByLiveSpeed) {
                    Text(
                        text = if (isLive) TrafficStatsFormatter.formatSpeed(item.totalBytesPerSec, compact = true) else "空闲",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (isLive) ext.frost else cs.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        text = TrafficStatsFormatter.formatBytes(item.sessionTotalBytes),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = cs.onSurfaceVariant,
                        maxLines = 1
                    )
                } else {
                    Text(
                        text = TrafficStatsFormatter.formatBytes(item.sessionTotalBytes),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = cs.onSurface,
                        maxLines = 1
                    )
                    if (isLive) {
                        Text(
                            text = "↓${TrafficStatsFormatter.formatSpeed(item.rxBytesPerSec, compact = true)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = if (item.rxBytesPerSec >= 1024L * 1024L) ext.amber else ext.frost,
                            maxLines = 1
                        )
                    }
                }
            }

            IconButton(
                onClick = onClickActions,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    Icons.Outlined.MoreVert,
                    contentDescription = "应用操作",
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
