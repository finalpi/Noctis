package io.github.noctis.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.noctis.model.HistoricalAppTraffic
import io.github.noctis.model.TrafficHistoryPolicy
import io.github.noctis.model.TrafficHistoryRange
import io.github.noctis.model.TrafficHistorySort
import io.github.noctis.model.TrafficNetworkFilter
import io.github.noctis.model.TrafficStatsFormatter
import io.github.noctis.model.TrafficTrendBucket
import io.github.noctis.model.UserPkg
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.PkgSetRuleKind
import io.github.noctis.ui.theme.AuroraGlassCard
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisActionRow
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisUniformChipGrid
import io.github.noctis.ui.theme.UniformChipItem
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrafficHistoryTabContent(
    state: MainUiState,
    vm: MainViewModel,
    headerSlot: @Composable () -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val bottomInset = LocalNoctisBottomInset.current

    var selectedRange by remember { mutableStateOf(state.trafficHistory?.range ?: TrafficHistoryRange.TODAY) }
    var selectedNet by remember { mutableStateOf(state.trafficHistory?.networkFilter ?: TrafficNetworkFilter.ALL) }
    var selectedSort by remember { mutableStateOf(TrafficHistorySort.TOTAL) }
    var selectedBucketIdx by remember { mutableStateOf(-1) }
    var hideSystemEntries by remember { mutableStateOf(false) }
    var actionTargetItem by remember { mutableStateOf<HistoricalAppTraffic?>(null) }

    val report = state.trafficHistory
    val loading = state.loadingTrafficHistory

    LaunchedEffect(selectedRange, selectedNet) {
        selectedBucketIdx = -1
        vm.loadTrafficHistory(selectedRange, selectedNet)
    }

    val sortedApps = remember(report?.apps, selectedSort, hideSystemEntries) {
        val raw = report?.apps.orEmpty()
        val filtered = if (hideSystemEntries) raw.filterNot { it.isSystem } else raw
        TrafficHistoryPolicy.sortApps(filtered, selectedSort)
    }
    val totalAppsMetricBytes = remember(sortedApps, selectedSort) {
        sortedApps.sumOf {
            when (selectedSort) {
                TrafficHistorySort.TOTAL -> it.totalBytes
                TrafficHistorySort.BACKGROUND -> it.bgBytes
            }
        }.coerceAtLeast(1L)
    }
    val appByKey = remember(state.apps) { state.apps.associateBy { it.userPkg } }
    val frozenPkgSet = state.config.smartFreezePkgs

    val selectedBucket = remember(report?.buckets, selectedBucketIdx) {
        if (selectedBucketIdx >= 0) report?.buckets?.getOrNull(selectedBucketIdx) else null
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
            headerSlot()
        }

        // 1. Time Range & Network Filter
        item(key = "hist_filters") {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NoctisUniformChipGrid(
                        items = TrafficHistoryRange.entries.map { r ->
                            UniformChipItem(
                                label = r.label,
                                selected = selectedRange == r,
                                onClick = { selectedRange = r }
                            )
                        },
                        columns = 3,
                        itemHeight = 34.dp,
                        spacing = 6.dp
                    )
                    NoctisUniformChipGrid(
                        items = TrafficNetworkFilter.entries.map { f ->
                            UniformChipItem(
                                label = f.label,
                                selected = selectedNet == f,
                                accent = when (f) {
                                    TrafficNetworkFilter.WIFI -> ext.frost
                                    TrafficNetworkFilter.MOBILE -> ext.emerald
                                    TrafficNetworkFilter.ALL -> null
                                },
                                onClick = { selectedNet = f }
                            )
                        },
                        columns = 3,
                        itemHeight = 32.dp,
                        spacing = 6.dp
                    )
                }
            }
        }

        // 2. Hero Summary + Interactive Trend Bar Chart
        item(key = "hist_summary") {
            AuroraGlassCard(
                primaryGlow = when (selectedNet) {
                    TrafficNetworkFilter.MOBILE -> ext.emerald
                    else -> ext.frost
                },
                secondaryGlow = ext.amber,
                cornerRadius = 22.dp,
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
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = selectedBucket?.let { "${it.detailLabel} · ${selectedNet.label}" }
                                    ?: "${selectedRange.label} · ${selectedNet.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                text = if (report != null && report.error.isBlank()) {
                                    TrafficStatsFormatter.formatBytes(report.totalBytes)
                                } else if (loading) {
                                    "统计中..."
                                } else {
                                    "—"
                                },
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = cs.onSurface
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (selectedBucket != null) {
                                TextButton(
                                    onClick = {
                                        selectedBucketIdx = -1
                                        vm.loadTrafficHistory(selectedRange, selectedNet)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text("看整段", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            if (loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                FilledTonalIconButton(
                                    onClick = {
                                        val b = selectedBucket
                                        vm.loadTrafficHistory(
                                            range = selectedRange,
                                            networkFilter = selectedNet,
                                            selectedBucketIndex = selectedBucketIdx,
                                            overrideStartMs = b?.startMs ?: 0L,
                                            overrideEndMs = b?.endMs ?: 0L
                                        )
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新", modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    }

                    if (report != null && report.error.isNotBlank()) {
                        Text(
                            text = "无法读取系统历史流量：${report.error}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.rose
                        )
                    } else if (report != null) {
                        // Down / Up + Wi-Fi / Mobile badges
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NoctisPillBadge(
                                text = "↓ ${TrafficStatsFormatter.formatBytes(report.totalRxBytes)}",
                                tint = ext.frost
                            )
                            NoctisPillBadge(
                                text = "↑ ${TrafficStatsFormatter.formatBytes(report.totalTxBytes)}",
                                tint = ext.emerald
                            )
                            if (report.proxyDetected) {
                                NoctisPillBadge(
                                    text = if (report.proxyRestoredCount > 0) "透明代理已还原" else "透明代理模式",
                                    tint = ext.violet
                                )
                            }
                            if (selectedNet == TrafficNetworkFilter.ALL) {
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = "Wi-Fi ${TrafficStatsFormatter.formatBytes(report.wifiTotalBytes)} · 蜂窝 ${TrafficStatsFormatter.formatBytes(report.mobileTotalBytes)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Foreground vs Background Ratio Bar (or transparent proxy accounting banner)
                        val fgBgTotal = report.fgTotalBytes + report.bgTotalBytes
                        val proxyObscuresFgBg = report.proxyDetected && report.totalBytes > 0L && (fgBgTotal * 4L < report.totalBytes)
                        if (proxyObscuresFgBg) {
                            Text(
                                text = if (report.proxyRestoredCount > 0) {
                                    "检测到透明代理（如 mihomo）：整机总量来自物理网卡 1× 实测，已通过内核 UID 账本还原 ${report.proxyRestoredCount} 个应用排行"
                                } else {
                                    "检测到透明代理（如 mihomo）：单小时下钻段暂仅统计物理网卡总量，查看整日/多日可自动还原各应用明细"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.violet
                            )
                        } else {
                            val safeFgBgTotal = fgBgTotal.coerceAtLeast(1L)
                            val bgPct = ((report.bgTotalBytes * 100.0) / safeFgBgTotal).roundToInt().coerceIn(0, 100)
                            val fgPct = (100 - bgPct).coerceIn(0, 100)
                            val bgFraction = (report.bgTotalBytes.toFloat() / safeFgBgTotal.toFloat()).coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "前台 ${TrafficStatsFormatter.formatBytes(report.fgTotalBytes)} ($fgPct%)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = ext.frost
                                    )
                                    Text(
                                        text = "后台 ${TrafficStatsFormatter.formatBytes(report.bgTotalBytes)} ($bgPct%)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = if (bgPct >= 35) ext.amber else cs.onSurfaceVariant,
                                        fontWeight = if (bgPct >= 35) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(cs.surfaceContainerHighest)
                                ) {
                                    if (1f - bgFraction > 0.01f) {
                                        Box(
                                            modifier = Modifier
                                                .weight((1f - bgFraction).coerceAtLeast(0.01f))
                                                .fillMaxHeight()
                                                .background(ext.frost)
                                        )
                                    }
                                    if (bgFraction > 0.01f) {
                                        Box(
                                            modifier = Modifier
                                                .weight(bgFraction.coerceAtLeast(0.01f))
                                                .fillMaxHeight()
                                                .background(ext.amber)
                                        )
                                    }
                                }
                            }
                        }

                        // Interactive Trend Bar Chart (tap any bar to drill into that day/slot!)
                        if (report.buckets.isNotEmpty()) {
                            TrafficTrendBarChart(
                                buckets = report.buckets,
                                filter = selectedNet,
                                selectedIndex = selectedBucketIdx,
                                onSelectBucket = { idx ->
                                    if (idx == selectedBucketIdx) {
                                        selectedBucketIdx = -1
                                        vm.loadTrafficHistory(selectedRange, selectedNet)
                                    } else {
                                        val b = report.buckets.getOrNull(idx) ?: return@TrafficTrendBarChart
                                        selectedBucketIdx = idx
                                        vm.loadTrafficHistory(
                                            range = selectedRange,
                                            networkFilter = selectedNet,
                                            selectedBucketIndex = idx,
                                            overrideStartMs = b.startMs,
                                            overrideEndMs = b.endMs
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        // 3. Sort & Filter Header for Historical App Ranking
        item(key = "hist_apps_header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NoctisSectionHeader(
                    title = "应用历史排行 (${sortedApps.size})",
                    trailingText = if (hideSystemEntries) "显示系统项" else "隐藏系统项",
                    onTrailingClick = { hideSystemEntries = !hideSystemEntries }
                )
                NoctisUniformChipGrid(
                    items = TrafficHistorySort.entries.map { s ->
                        UniformChipItem(
                            label = s.label,
                            selected = selectedSort == s,
                            accent = if (s == TrafficHistorySort.BACKGROUND) ext.amber else ext.frost,
                            onClick = { selectedSort = s }
                        )
                    },
                    columns = 2,
                    itemHeight = 34.dp,
                    spacing = 8.dp
                )
            }
        }

        if (report == null && loading) {
            item(key = "hist_loading") {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("正在读取系统内核流量历史...", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            }
        } else if (sortedApps.isEmpty()) {
            item(key = "hist_empty") {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    NoctisEmptyState(
                        title = if (state.lspEngineActive) "该时段暂无流量记录" else "系统服务未连接",
                        subtitle = if (state.lspEngineActive) {
                            "尝试切换更长的时间范围或取消单日筛选"
                        } else {
                            "需连接系统服务后按需直读系统历史流量，零后台耗电"
                        },
                        icon = Icons.Outlined.DataUsage
                    )
                }
            }
        } else {
            items(sortedApps.size, key = { idx ->
                val it = sortedApps[idx]
                "${it.uid}_${it.packageName}"
            }) { idx ->
                val item = sortedApps[idx]
                val userPkg = UserPkg(item.userId, item.packageName)
                val managed = appByKey[userPkg]
                val canManage = !item.isSystem && item.packageName != "io.github.noctis"
                val primaryMetric = if (selectedSort == TrafficHistorySort.BACKGROUND) item.bgBytes else item.totalBytes
                val sharePct = ((primaryMetric * 100L) / totalAppsMetricBytes).toInt().coerceIn(0, 100)
                HistoricalAppTrafficRowCard(
                    rank = idx + 1,
                    item = item,
                    sharePct = sharePct,
                    sort = selectedSort,
                    networkFilter = selectedNet,
                    isFrozen = managed?.isFrozen ?: false,
                    onClickActions = if (canManage) {
                        { actionTargetItem = item }
                    } else null
                )
            }
        }

        // 4. Transparent Kernel Accounting Note
        item(key = "hist_note") {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerHigh.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(16.dp).padding(top = 1.dp)
                    )
                    Text(
                        text = "整机总量与趋势直读物理网卡 NetworkStats（自动排除 utun/lo 防双倍统计）。开启透明代理（如 mihomo）时，Noctis 会在亮灭屏与查表时零轮询记录内核 UID 增量账本，自动还原多日单应用真实流量；点击柱状图任意柱条可下钻查看明细。",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }
        }
    }

    actionTargetItem?.let { target ->
        val userPkg = UserPkg(target.userId, target.packageName)
        val managed = appByKey[userPkg]
        val inFreezeList = userPkg in frozenPkgSet
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { actionTargetItem = null },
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
                            text = "总计 ${TrafficStatsFormatter.formatBytes(target.totalBytes)} · 前台 ${TrafficStatsFormatter.formatBytes(target.fgBytes)} · 后台 ${TrafficStatsFormatter.formatBytes(target.bgBytes)}",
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
                            actionTargetItem = null
                            vm.forceStopRunningApp(userPkg, target.label)
                        }
                    )
                    NoctisDivider(insetStart = 56.dp)
                    NoctisActionRow(
                        title = if (inFreezeList) "移出智能冻结名单" else "加入智能冻结名单",
                        subtitle = if (inFreezeList) "当前已在息屏自动冻结名单中" else "息屏自动冻结，避免后台持续偷跑流量",
                        icon = Icons.Outlined.AcUnit,
                        iconTint = ext.frost,
                        onClick = {
                            actionTargetItem = null
                            vm.togglePkgRule(PkgSetRuleKind.SMART_FREEZE, userPkg)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TrafficTrendBarChart(
    buckets: List<TrafficTrendBucket>,
    filter: TrafficNetworkFilter,
    selectedIndex: Int,
    onSelectBucket: (Int) -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val values = remember(buckets, filter) { buckets.map { it.totalFor(filter) } }
    val peak = remember(values) { values.maxOrNull()?.coerceAtLeast(1L) ?: 1L }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (selectedIndex >= 0) "点击已选柱条可取消单段筛选" else "点击柱条可查看该时段应用明细",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )
            Text(
                text = "峰值 ${TrafficStatsFormatter.formatBytes(peak)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = ext.frost
            )
        }

        // Bar plot row (full width, clean touch targets, no text squeezed into narrow 30-day columns)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp),
            horizontalArrangement = Arrangement.spacedBy(if (buckets.size > 14) 2.dp else 5.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            buckets.forEachIndexed { idx, _ ->
                val v = values[idx]
                val frac = (v.toFloat() / peak.toFloat()).coerceIn(if (v > 0L) 0.08f else 0.03f, 1f)
                val isSelected = idx == selectedIndex
                val dimmed = selectedIndex >= 0 && !isSelected
                val barColor = when {
                    isSelected -> ext.amber
                    filter == TrafficNetworkFilter.MOBILE -> ext.emerald.copy(alpha = if (dimmed) 0.25f else 0.85f)
                    else -> ext.frost.copy(alpha = if (dimmed) 0.25f else 0.85f)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (isSelected) ext.amber.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { onSelectBucket(idx) },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (buckets.size > 14) 0.84f else 0.68f)
                            .fillMaxHeight(frac)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(barColor)
                    )
                }
            }
        }

        // Dedicated X-axis label row so 7-day, 12-slot, and 30-day labels never clip or wrap
        if (buckets.size <= 7) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                buckets.forEachIndexed { idx, bucket ->
                    val isSelected = idx == selectedIndex
                    Text(
                        text = bucket.label,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (isSelected) ext.amber else cs.onSurfaceVariant,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            val tickIndices = remember(buckets.size) {
                if (buckets.size == 12) {
                    listOf(0, 3, 6, 9, 11)
                } else {
                    val last = buckets.lastIndex
                    listOf(0, last / 4, last / 2, (last * 3) / 4, last).distinct()
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                tickIndices.forEach { idx ->
                    val label = buckets.getOrNull(idx)?.label.orEmpty()
                    val isSelected = idx == selectedIndex
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (isSelected) ext.amber else cs.onSurfaceVariant,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoricalAppTrafficRowCard(
    rank: Int,
    item: HistoricalAppTraffic,
    sharePct: Int,
    sort: TrafficHistorySort,
    networkFilter: TrafficNetworkFilter,
    isFrozen: Boolean,
    onClickActions: (() -> Unit)?
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val primaryMetric = if (sort == TrafficHistorySort.BACKGROUND) item.bgBytes else item.totalBytes
    val bgPct = (item.bgRatio * 100f).roundToInt().coerceIn(0, 100)
    val highBgAlert = !item.isSystem && item.bgBytes >= 5L * 1024L * 1024L && bgPct >= 40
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
                .padding(start = 12.dp, end = if (onClickActions != null) 6.dp else 13.dp, top = 10.dp, bottom = 10.dp),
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

            if (item.isSystem) {
                val sysIcon = when (item.packageName) {
                    "android.proxy" -> Icons.Outlined.VpnKey
                    "android.tethering" -> Icons.Outlined.WifiTethering
                    "android.removed" -> Icons.Outlined.DeleteOutline
                    else -> Icons.Outlined.Android
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (item.packageName == "android.proxy") ext.violet.copy(alpha = 0.14f) else cs.surfaceContainerHighest),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        sysIcon,
                        contentDescription = null,
                        tint = if (item.packageName == "android.proxy") ext.violet else cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                AppIconImage(
                    packageName = item.packageName,
                    label = item.label,
                    isFrozen = isFrozen,
                    size = 38.dp
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (item.userId != 0) "${item.label} (双开)" else item.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (highBgAlert) {
                        NoctisPillBadge(text = "后台 $bgPct%", tint = ext.amber)
                    } else if (item.fromProxyLedger) {
                        NoctisPillBadge(text = "代理还原", tint = ext.violet)
                    }
                }
                Text(
                    text = when {
                        item.packageName == "android.proxy" ->
                            "代理出口 · ↓ ${TrafficStatsFormatter.formatBytes(item.rxBytes)} · ↑ ${TrafficStatsFormatter.formatBytes(item.txBytes)}"
                        item.fromProxyLedger && (item.fgBytes + item.bgBytes) < (item.totalBytes / 4L) ->
                            buildString {
                                append("↓ ${TrafficStatsFormatter.formatBytes(item.rxBytes)} · ↑ ${TrafficStatsFormatter.formatBytes(item.txBytes)}")
                                if (networkFilter == TrafficNetworkFilter.ALL && item.wifiTotalBytes > 0L && item.mobileTotalBytes > 0L) {
                                    append(" · Wi-Fi ${TrafficStatsFormatter.formatBytes(item.wifiTotalBytes)}")
                                }
                            }
                        else ->
                            buildString {
                                append("前台 ${TrafficStatsFormatter.formatBytes(item.fgBytes)} · 后台 ${TrafficStatsFormatter.formatBytes(item.bgBytes)}")
                                if (networkFilter == TrafficNetworkFilter.ALL && item.wifiTotalBytes > 0L && item.mobileTotalBytes > 0L) {
                                    append(" · Wi-Fi ${TrafficStatsFormatter.formatBytes(item.wifiTotalBytes)}")
                                }
                            }
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = TrafficStatsFormatter.formatBytes(primaryMetric),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (sort == TrafficHistorySort.BACKGROUND || highBgAlert) ext.amber else cs.onSurface,
                    maxLines = 1
                )
                Text(
                    text = if (sort == TrafficHistorySort.BACKGROUND && item.totalBytes != item.bgBytes) {
                        "总 ${TrafficStatsFormatter.formatBytes(item.totalBytes)}"
                    } else if (sharePct > 0) {
                        "占比 $sharePct%"
                    } else {
                        "<1%"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                    maxLines = 1
                )
            }

            if (onClickActions != null) {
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
}
