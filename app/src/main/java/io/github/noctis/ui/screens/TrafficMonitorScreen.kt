package io.github.noctis.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.noctis.model.AppTrafficItem
import io.github.noctis.model.TrafficOverlayLayout
import io.github.noctis.model.TrafficOverlayStyle
import io.github.noctis.model.TrafficSnapshot
import io.github.noctis.model.TrafficStatsFormatter
import io.github.noctis.model.TrafficStatusBarSlot
import io.github.noctis.model.UserPkg
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.NoctisFirstTimeGuide
import io.github.noctis.ui.RouteHelpRegistry
import io.github.noctis.ui.theme.AuroraGlassCard
import io.github.noctis.ui.theme.BreathingStatusDot
import io.github.noctis.ui.theme.LiveTelemetrySparkline
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisInlineOptionRow
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSwitchRow
import kotlinx.coroutines.delay
import kotlin.math.ln
import kotlin.math.roundToInt

@Composable
fun TrafficMonitorScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val cfg = state.config.trafficOverlay
    val snap = state.trafficSnapshot ?: TrafficSnapshot()
    val screenConf = LocalConfiguration.current
    val maxScreenW = screenConf.screenWidthDp.coerceAtLeast(320)
    val maxScreenH = screenConf.screenHeightDp.coerceAtLeast(640)
    val statusBarHeightDp = snap.statusBarHeightDp.takeIf { it > 0 }
        ?: WindowInsets.statusBars.asPaddingValues().calculateTopPadding().value.roundToInt().coerceIn(24, 64)
    val isNativeStatusBar = cfg.enabled && cfg.style == TrafficOverlayStyle.STATUS_BAR && snap.systemUiNativeActive
    val guide = remember { RouteHelpRegistry.guideFor(FeatureRoute.TRAFFIC_MONITOR) }

    // Rolling log-scaled speed waveform for visual feedback on this page
    val speedHistory = remember { mutableStateListOf(0.06f, 0.06f, 0.06f, 0.06f, 0.06f, 0.06f) }

    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshTrafficSnapshot()
            delay(if (state.lspEngineActive || state.trafficSnapshot != null) 1300L else 2500L)
        }
    }

    LaunchedEffect(snap.rxBytesPerSec, snap.txBytesPerSec) {
        val total = (snap.rxBytesPerSec + snap.txBytesPerSec).coerceAtLeast(0L)
        // Logarithmic normalization: 0 B/s -> 0.05, 100 KB/s -> ~0.48, 10 MB/s -> ~0.95
        val normalized = if (total <= 64L) {
            0.05f
        } else {
            (ln(total.toDouble()) / ln(20.0 * 1024.0 * 1024.0)).toFloat().coerceIn(0.08f, 1f)
        }
        speedHistory.add(normalized)
        if (speedHistory.size > 18) speedHistory.removeAt(0)
    }

    val appByKey = remember(state.apps) { state.apps.associateBy { it.userPkg } }
    val (netLabel, netIcon, netTint) = when (snap.networkType) {
        "WIFI" -> Triple("Wi-Fi", Icons.Outlined.Wifi, ext.frost)
        "CELLULAR" -> Triple("移动数据", Icons.Outlined.CellTower, ext.emerald)
        "ETHERNET" -> Triple("以太网", Icons.Outlined.Speed, ext.violet)
        else -> Triple("未联网", Icons.Outlined.WifiOff, MaterialTheme.colorScheme.onSurfaceVariant)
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
        if (guide != null) {
            item(key = "traffic_guide") {
                NoctisFirstTimeGuide(guide = guide)
            }
        }

        // 1. Hero Live Speed Telemetry Card
        item(key = "traffic_hero") {
            AuroraGlassCard(
                primaryGlow = if (cfg.enabled && snap.overlayAttached) ext.frost else ext.violet,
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
                                inactiveColor = if (cfg.enabled) ext.amber else MaterialTheme.colorScheme.outline
                            )
                            val serviceOnline = state.lspEngineActive || state.trafficSnapshot != null
                            Text(
                                text = when {
                                    !serviceOnline -> "系统服务未连接"
                                    isNativeStatusBar -> "状态栏原生排版（自动挤让 · 0 重叠）"
                                    cfg.enabled && snap.overlayAttached -> "系统浮窗运行中（层 ${snap.overlayWindowType}）"
                                    cfg.enabled && snap.overlayError.isNotBlank() -> "浮窗挂载异常"
                                    cfg.enabled -> "正在同步浮窗..."
                                    else -> "悬浮窗已关闭"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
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
                            .height(38.dp)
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
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "↓ ${TrafficStatsFormatter.formatBytes(snap.todayRxBytes)}  ·  ↑ ${TrafficStatsFormatter.formatBytes(snap.todayTxBytes)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (snap.overlayError.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = "浮窗提示：${snap.overlayError}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. Master Switch & One-Tap Position Presets
        item(key = "traffic_master") {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                NoctisSwitchRow(
                    title = "开启流量悬浮窗",
                    subtitle = "系统级原生渲染，无需悬浮窗权限与常驻通知",
                    icon = Icons.Outlined.Speed,
                    iconTint = ext.frost,
                    checked = cfg.enabled,
                    onCheckedChange = { v ->
                        vm.updateTrafficOverlay { it.copy(enabled = v) }
                    }
                )
                NoctisDivider(insetStart = 16.dp)
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "一键位置预设",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PresetPositionChip("状态栏左", Modifier.weight(1f)) {
                            val (smartX, smartY) = TrafficStatsFormatter.computeSmartCutoutPosition(
                                screenWidthDp = maxScreenW,
                                statusBarHeightDp = statusBarHeightDp,
                                cutoutLeftDp = snap.cutoutLeftDp,
                                cutoutRightDp = snap.cutoutRightDp,
                                alignRightSide = false
                            )
                            vm.updateTrafficOverlay {
                                it.copy(
                                    enabled = true,
                                    style = TrafficOverlayStyle.STATUS_BAR,
                                    layout = TrafficOverlayLayout.DUAL_LINE,
                                    statusBarSlot = TrafficStatusBarSlot.RIGHT_OF_CLOCK,
                                    touchThrough = true,
                                    fontSizeSp = 9,
                                    posXDp = smartX,
                                    posYDp = smartY
                                )
                            }
                        }
                        PresetPositionChip("状态栏右", Modifier.weight(1f)) {
                            val (smartX, smartY) = TrafficStatsFormatter.computeSmartCutoutPosition(
                                screenWidthDp = maxScreenW,
                                statusBarHeightDp = statusBarHeightDp,
                                cutoutLeftDp = snap.cutoutLeftDp,
                                cutoutRightDp = snap.cutoutRightDp,
                                alignRightSide = true
                            )
                            vm.updateTrafficOverlay {
                                it.copy(
                                    enabled = true,
                                    style = TrafficOverlayStyle.STATUS_BAR,
                                    layout = TrafficOverlayLayout.DUAL_LINE,
                                    statusBarSlot = TrafficStatusBarSlot.LEFT_OF_ICONS,
                                    touchThrough = true,
                                    fontSizeSp = 9,
                                    posXDp = smartX,
                                    posYDp = smartY
                                )
                            }
                        }
                        PresetPositionChip("左上胶囊", Modifier.weight(1f)) {
                            vm.updateTrafficOverlay {
                                it.copy(
                                    enabled = true,
                                    style = TrafficOverlayStyle.CAPSULE,
                                    layout = TrafficOverlayLayout.DUAL_LINE,
                                    touchThrough = false,
                                    fontSizeSp = 11,
                                    posXDp = 14,
                                    posYDp = statusBarHeightDp + 10
                                )
                            }
                        }
                        PresetPositionChip("右上胶囊", Modifier.weight(1f)) {
                            vm.updateTrafficOverlay {
                                it.copy(
                                    enabled = true,
                                    style = TrafficOverlayStyle.CAPSULE,
                                    layout = TrafficOverlayLayout.DUAL_LINE,
                                    touchThrough = false,
                                    fontSizeSp = 11,
                                    posXDp = (maxScreenW - 118).coerceAtLeast(180),
                                    posYDp = statusBarHeightDp + 10
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Appearance & Interaction Settings
        item(key = "traffic_style_header") {
            NoctisSectionHeader("外观与交互")
        }

        item(key = "traffic_style_card") {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("悬浮窗样式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    NoctisInlineOptionRow(
                        options = listOf("胶囊悬浮", "状态栏极简"),
                        selectedIndex = if (cfg.style == TrafficOverlayStyle.CAPSULE) 0 else 1,
                        onSelect = { idx ->
                            val nextStyle = if (idx == 0) TrafficOverlayStyle.CAPSULE else TrafficOverlayStyle.STATUS_BAR
                            vm.updateTrafficOverlay {
                                it.copy(
                                    style = nextStyle,
                                    fontSizeSp = if (nextStyle == TrafficOverlayStyle.STATUS_BAR) it.fontSizeSp.coerceAtMost(10) else it.fontSizeSp.coerceAtLeast(10)
                                )
                            }
                        }
                    )

                    Text("数据排布", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

                    if (cfg.style == TrafficOverlayStyle.STATUS_BAR) {
                        Text(
                            text = if (snap.systemUiNativeActive) "状态栏原生插槽（已激活自动挤让）" else "状态栏插槽（勾选系统界面作用域后生效）",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                                val (smartX, smartY) = TrafficStatsFormatter.computeSmartCutoutPosition(
                                    screenWidthDp = maxScreenW,
                                    statusBarHeightDp = statusBarHeightDp,
                                    cutoutLeftDp = snap.cutoutLeftDp,
                                    cutoutRightDp = snap.cutoutRightDp,
                                    alignRightSide = nextSlot == TrafficStatusBarSlot.LEFT_OF_ICONS
                                )
                                vm.updateTrafficOverlay {
                                    it.copy(
                                        statusBarSlot = nextSlot,
                                        posXDp = smartX,
                                        posYDp = smartY
                                    )
                                }
                            }
                        )
                        if (!snap.systemUiNativeActive) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ext.frost.copy(alpha = 0.10f),
                                border = BorderStroke(0.6.dp, ext.frost.copy(alpha = 0.28f))
                            ) {
                                Text(
                                    text = "提示：在 LSPosed 中为 Noctis 额外勾选「系统界面 (com.android.systemui)」并重启一次，状态栏网速将直接融入系统原生排版，图标增减自动挤让、明暗背景自动变色且永不重叠；未勾选时自动使用避孔悬浮窗模式。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }

                if (!isNativeStatusBar) {
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow(
                        title = "触摸穿透（锁定位置）",
                        subtitle = "开启后点击穿透不挡操作，适合停靠状态栏；关闭后可自由拖动并单击打开流量榜",
                        checked = cfg.touchThrough,
                        onCheckedChange = { v -> vm.updateTrafficOverlay { it.copy(touchThrough = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow(
                        title = "显示当前高耗流应用名",
                        subtitle = "高网速时在悬浮窗附带当前消耗最高的应用名称",
                        checked = cfg.showTopApp,
                        onCheckedChange = { v -> vm.updateTrafficOverlay { it.copy(showTopApp = v) } }
                    )
                }
                NoctisDivider(insetStart = 16.dp)
                NoctisSwitchRow(
                    title = "零流量自动淡隐",
                    subtitle = "总网速低于 1 KB/s 持续 3 秒自动隐藏，有流量瞬间恢复",
                    checked = cfg.hideWhenIdle,
                    onCheckedChange = { v -> vm.updateTrafficOverlay { it.copy(hideWhenIdle = v) } }
                )
                if (!isNativeStatusBar) {
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow(
                        title = "横屏全屏自动隐藏",
                        subtitle = "横屏看视频或玩游戏时自动隐藏不挡画面",
                        checked = cfg.hideInLandscape,
                        onCheckedChange = { v -> vm.updateTrafficOverlay { it.copy(hideInLandscape = v) } }
                    )
                    if (!cfg.touchThrough) {
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "拖动靠边自动吸附",
                            subtitle = "拖到屏幕左右边缘附近松手时自动贴边对齐",
                            checked = cfg.snapToEdge,
                            onCheckedChange = { v -> vm.updateTrafficOverlay { it.copy(snapToEdge = v) } }
                        )
                    }
                }
            }
        }

        // 4. Fine-Grained Sliders (Live Preview)
        item(key = "traffic_sliders") {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TrafficSliderRow(
                        label = "字体大小",
                        valueText = "${cfg.fontSizeSp} sp",
                        value = cfg.fontSizeSp.toFloat(),
                        valueRange = 8f..16f,
                        steps = 7
                    ) { v ->
                        val next = v.roundToInt().coerceIn(8, 16)
                        if (next != cfg.fontSizeSp) vm.updateTrafficOverlay { it.copy(fontSizeSp = next) }
                    }

                    TrafficSliderRow(
                        label = "透明度",
                        valueText = "${cfg.opacityPercent}%",
                        value = cfg.opacityPercent.toFloat(),
                        valueRange = 25f..100f,
                        steps = 14
                    ) { v ->
                        val next = v.roundToInt().coerceIn(25, 100)
                        if (next != cfg.opacityPercent) vm.updateTrafficOverlay { it.copy(opacityPercent = next) }
                    }

                    TrafficSliderRow(
                        label = "刷新频率",
                        valueText = String.format("%.1fs", cfg.refreshIntervalMs / 1000f),
                        value = cfg.refreshIntervalMs.toFloat(),
                        valueRange = 500f..2500f,
                        steps = 3
                    ) { v ->
                        val next = ((v / 500f).roundToInt() * 500).coerceIn(500, 2500)
                        if (next != cfg.refreshIntervalMs) vm.updateTrafficOverlay { it.copy(refreshIntervalMs = next) }
                    }

                    if (!isNativeStatusBar) {
                        TrafficSliderRow(
                            label = "水平坐标 X",
                            valueText = "${cfg.posXDp} dp",
                            value = cfg.posXDp.coerceIn(0, maxScreenW).toFloat(),
                            valueRange = 0f..maxScreenW.toFloat()
                        ) { v ->
                            val next = v.roundToInt().coerceIn(0, maxScreenW)
                            if (next != cfg.posXDp) vm.updateTrafficOverlay { it.copy(posXDp = next) }
                        }

                        TrafficSliderRow(
                            label = "垂直坐标 Y",
                            valueText = "${cfg.posYDp} dp",
                            value = cfg.posYDp.coerceIn(0, maxScreenH).toFloat(),
                            valueRange = 0f..maxScreenH.toFloat()
                        ) { v ->
                            val next = v.roundToInt().coerceIn(0, maxScreenH)
                            if (next != cfg.posYDp) vm.updateTrafficOverlay { it.copy(posYDp = next) }
                        }
                    }
                }
            }
        }

        // 5. Real-Time Per-App Traffic Ranking
        item(key = "traffic_rank_header") {
            NoctisSectionHeader(
                title = "实时应用流量榜 (${snap.topApps.size})",
                trailingText = "立即刷新",
                onTrailingClick = { vm.refreshTrafficSnapshot() }
            )
        }

        if (snap.topApps.isEmpty()) {
            item(key = "traffic_rank_empty") {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    NoctisEmptyState(
                        title = if (state.lspEngineActive) "暂无活跃耗流应用" else "系统服务未连接",
                        subtitle = if (state.lspEngineActive) {
                            "当有应用产生上下行流量时，会按实时速率自动排在最上方"
                        } else {
                            "请在 LSPosed 启用 Noctis 并重启后查看逐应用实时流量榜"
                        },
                        icon = Icons.Outlined.DataUsage
                    )
                }
            }
        } else {
            items(snap.topApps, key = { "${it.uid}_${it.packageName}" }) { item ->
                val userPkg = UserPkg(item.userId, item.packageName)
                val managed = appByKey[userPkg]
                AppTrafficRowCard(
                    item = item,
                    isFrozen = managed?.isFrozen ?: false,
                    onForceStop = { vm.forceStopRunningApp(userPkg, item.label) },
                    onFreeze = {
                        val targetApp = managed ?: ManagedAppInfo(
                            userPkg = userPkg,
                            label = item.label,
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
private fun PresetPositionChip(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val ext = LocalNoctisColors.current
    Surface(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, ext.cardBorder)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TrafficSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps
        )
    }
}

@Composable
private fun AppTrafficRowCard(
    item: AppTrafficItem,
    isFrozen: Boolean,
    onForceStop: () -> Unit,
    onFreeze: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val isLive = item.totalBytesPerSec > 0L

    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            AppIconImage(
                packageName = item.packageName,
                label = item.label,
                isFrozen = isFrozen,
                size = 40.dp
            )

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (item.userId != 0) "${item.label} (双开)" else item.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isLive) {
                        NoctisPillBadge(
                            text = "↓ ${TrafficStatsFormatter.formatSpeed(item.rxBytesPerSec, compact = true)} · ↑ ${TrafficStatsFormatter.formatSpeed(item.txBytesPerSec, compact = true)}",
                            tint = if (item.rxBytesPerSec >= 1024L * 1024L) ext.amber else ext.frost
                        )
                    }
                }
                Text(
                    text = "本次会话 ${TrafficStatsFormatter.formatBytes(item.sessionTotalBytes)}（↓ ${TrafficStatsFormatter.formatBytes(item.sessionRxBytes)} / ↑ ${TrafficStatsFormatter.formatBytes(item.sessionTxBytes)}）",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalIconButton(
                    onClick = onForceStop,
                    modifier = Modifier.size(34.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = ext.rose.copy(alpha = 0.14f),
                        contentColor = ext.rose
                    )
                ) {
                    Icon(Icons.Outlined.StopCircle, contentDescription = "强停", modifier = Modifier.size(18.dp))
                }
                FilledTonalIconButton(
                    onClick = onFreeze,
                    modifier = Modifier.size(34.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = ext.frost.copy(alpha = 0.14f),
                        contentColor = ext.frost
                    )
                ) {
                    Icon(Icons.Outlined.AcUnit, contentDescription = "冻结", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
