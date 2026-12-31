package io.github.noctis.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LabelImportant
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.root.RootProcessController
import io.github.noctis.root.RunningAppGroup
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisUniformTagGrid
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSegmentedControl
import io.github.noctis.ui.theme.NoctisTogglePill
import kotlinx.coroutines.delay
import java.util.Locale

private enum class ProcessFilterScope(val label: String) {
    ALL("全部"),
    THIRD_PARTY("第三方"),
    NATIVE("原生"),
    SYSTEM("系统"),
    DUAL_USER("双开")
}

/**
 * Clean Process Management Screen:
 * - Single header card with live RAM/CPU/Swap + inline Boost button (NO colliding FAB!)
 * - Single search bar + sort pill + ONE segmented scope switcher (ALL / THIRD_PARTY / NATIVE / SYSTEM / DUAL)
 * - Displays both Android app processes and native/root background daemons (e.g. mihomo, lspd, sshd)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProcessManageScreen(
    state: MainUiState,
    vm: MainViewModel,
    onOpenRunningDetail: (RunningAppGroup) -> Unit,
    onOpenAppDetail: (ManagedAppInfo) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filterScope by remember { mutableStateOf(ProcessFilterScope.ALL) }
    var sortByCpu by remember { mutableStateOf(false) }
    var expandRunning by remember { mutableStateOf(true) }
    var expandCached by remember { mutableStateOf(true) }
    var expandNotRunning by remember { mutableStateOf(false) }
    var isPullRefreshing by remember { mutableStateOf(false) }
    var pendingNativeKill by remember { mutableStateOf<RunningAppGroup?>(null) }

    LaunchedEffect(state.loadingProcesses) {
        if (!state.loadingProcesses && isPullRefreshing) {
            delay(180)
            isPullRefreshing = false
        }
    }

    LaunchedEffect(Unit) {
        vm.refreshProcessSnapshot(showLoading = state.runningApps.isEmpty() && state.cachedApps.isEmpty())
        delay(1200)
        while (true) {
            vm.pollLiveProcessCpu()
            delay(2000)
        }
    }

    fun matchesGroupScope(group: RunningAppGroup): Boolean = when (filterScope) {
        ProcessFilterScope.ALL -> true
        ProcessFilterScope.THIRD_PARTY -> !group.isSystem && !group.isNative
        ProcessFilterScope.NATIVE -> group.isNative
        ProcessFilterScope.SYSTEM -> group.isSystem && !group.isNative
        ProcessFilterScope.DUAL_USER -> group.userPkg.userId != 0
    }

    fun matchesAppScope(isSystem: Boolean, userId: Int): Boolean = when (filterScope) {
        ProcessFilterScope.ALL -> true
        ProcessFilterScope.THIRD_PARTY -> !isSystem
        ProcessFilterScope.NATIVE -> false
        ProcessFilterScope.SYSTEM -> isSystem
        ProcessFilterScope.DUAL_USER -> userId != 0
    }

    val q = query.trim().lowercase()
    val comparator = remember(sortByCpu) {
        if (sortByCpu) {
            compareByDescending<RunningAppGroup> { it.totalCpuPercent }.thenByDescending { it.totalMemKb }
        } else {
            compareByDescending<RunningAppGroup> { it.totalMemKb }.thenByDescending { it.totalCpuPercent }
        }
    }

    fun matchesQuery(group: RunningAppGroup): Boolean {
        if (q.isEmpty()) return true
        if (group.label.lowercase().contains(q) || group.userPkg.packageName.lowercase().contains(q)) return true
        return group.processes.any {
            it.processName.lowercase().contains(q) || it.cmdline.lowercase().contains(q)
        }
    }

    val filteredRunning = remember(state.runningApps, filterScope, q, comparator) {
        state.runningApps
            .filter { matchesGroupScope(it) && matchesQuery(it) }
            .sortedWith(comparator)
    }

    val filteredCached = remember(state.cachedApps, filterScope, q, comparator) {
        state.cachedApps
            .filter { matchesGroupScope(it) && matchesQuery(it) }
            .sortedWith(comparator)
    }

    val runningKeySet = remember(state.runningApps, state.cachedApps) {
        (state.runningApps.asSequence() + state.cachedApps.asSequence()).map { it.userPkg }.toSet()
    }
    val notRunningApps = remember(state.apps, runningKeySet, filterScope, q) {
        state.apps
            .filter { it.userPkg !in runningKeySet }
            .filter { matchesAppScope(it.isSystem, it.userPkg.userId) }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
            .sortedBy { it.label.lowercase() }
    }

    val ov = state.systemOverview
    val ext = LocalNoctisColors.current
    val animatedRam by animateFloatAsState(
        targetValue = (ov.memUsedPercent / 100f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 240f),
        label = "proc_ram"
    )
    val animatedCpuNum by animateIntAsState(
        targetValue = ov.cpuPercent.coerceIn(0, 100),
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "proc_cpu_num"
    )
    val animatedRamNum by animateIntAsState(
        targetValue = ov.memUsedPercent.coerceIn(0, 100),
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "proc_ram_num"
    )

    PullToRefreshBox(
        isRefreshing = isPullRefreshing,
        onRefresh = {
            isPullRefreshing = true
            vm.refreshProcessSnapshot(showLoading = true)
        },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Live System Summary + Inline Boost Button
            item(key = "proc_header") {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "内存 $animatedRamNum%",
                                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = if (animatedRamNum >= 85) ext.rose else MaterialTheme.colorScheme.onSurface
                                    )
                                    NoctisPillBadge(
                                        text = "CPU $animatedCpuNum%",
                                        tint = if (animatedCpuNum >= 70) ext.rose else MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = "活跃 ${filteredRunning.size} · 缓存 ${filteredCached.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = { vm.runOneKeyBoost() },
                                enabled = !state.busy,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Outlined.RocketLaunch, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("一键加速", maxLines = 1)
                            }
                        }

                        LinearProgressIndicator(
                            progress = { animatedRam },
                            color = if (ov.memUsedPercent >= 85) ext.rose else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                        )

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "已用 ${RootProcessController.formatMemMb(ov.memUsedMb)} / ${RootProcessController.formatMemMb(ov.memTotalMb)}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (ov.swapEnabled) {
                                Text(
                                    "Swap ${RootProcessController.formatMemMb(ov.swapUsedMb)} / ${RootProcessController.formatMemMb(ov.swapTotalMb)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 2. Search + Sort Pill + Single Scope SegmentedControl
            item(key = "proc_search") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NoctisSearchBar(
                            query = query,
                            onQueryChange = { query = it },
                            placeholder = "搜索应用、包名或原生进程（如 mihomo）",
                            modifier = Modifier.weight(1f)
                        )
                        NoctisTogglePill(
                            label = if (sortByCpu) "CPU" else "内存",
                            selected = sortByCpu,
                            icon = Icons.AutoMirrored.Outlined.Sort,
                            onClick = { sortByCpu = !sortByCpu }
                        )
                    }
                    NoctisSegmentedControl(
                        items = ProcessFilterScope.entries.map { it.label },
                        selectedIndex = filterScope.ordinal,
                        onSelect = { idx -> filterScope = ProcessFilterScope.entries[idx] }
                    )
                }
            }

            // Group 1: 正在运行
            if (filteredRunning.isNotEmpty()) {
                item(key = "hdr_running") {
                    CollapsibleGroupHeader(
                        title = "正在运行 · ${filteredRunning.size}",
                        expanded = expandRunning,
                        onToggle = { expandRunning = !expandRunning }
                    )
                }
                if (expandRunning) {
                    items(filteredRunning, key = { "run_${it.userPkg.toKey()}" }) { group ->
                        RunningAppRowCard(
                            group = group,
                            modifier = Modifier.animateItem(),
                            onClick = {
                                vm.selectRunningApp(group)
                                onOpenRunningDetail(group)
                            },
                            onStopClick = {
                                if (group.isNative) {
                                    pendingNativeKill = group
                                } else {
                                    vm.forceStopRunningApp(group.userPkg, group.label)
                                }
                            }
                        )
                    }
                }
            }

            // Group 2: 后台缓存
            if (filteredCached.isNotEmpty()) {
                item(key = "hdr_cached") {
                    CollapsibleGroupHeader(
                        title = "后台缓存 · ${filteredCached.size}",
                        expanded = expandCached,
                        onToggle = { expandCached = !expandCached }
                    )
                }
                if (expandCached) {
                    items(filteredCached, key = { "cch_${it.userPkg.toKey()}" }) { group ->
                        RunningAppRowCard(
                            group = group,
                            modifier = Modifier.animateItem(),
                            onClick = {
                                vm.selectRunningApp(group)
                                onOpenRunningDetail(group)
                            },
                            onStopClick = { vm.forceStopRunningApp(group.userPkg, group.label) }
                        )
                    }
                }
            }

            // Group 3: 未运行
            if (notRunningApps.isNotEmpty()) {
                item(key = "hdr_not_running") {
                    CollapsibleGroupHeader(
                        title = "未运行 · ${notRunningApps.size}",
                        expanded = expandNotRunning,
                        onToggle = { expandNotRunning = !expandNotRunning }
                    )
                }
                if (expandNotRunning) {
                    items(notRunningApps, key = { "nr_${it.userPkg.toKey()}" }) { app ->
                        NoctisCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                            cornerRadius = 16.dp,
                            onClick = { onOpenAppDetail(app) }
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 38.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (app.userPkg.userId != 0) NoctisPillBadge("双开${app.userPkg.userId}", ext.amber)
                                        if (app.isFrozen) NoctisPillBadge("已冻结", ext.frost)
                                    }
                                    Text(
                                        app.userPkg.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (filteredRunning.isEmpty() && filteredCached.isEmpty() && !state.loadingProcesses) {
                item(key = "proc_empty") {
                    NoctisEmptyState(
                        title = "当前筛选范围内暂无运行中进程",
                        subtitle = "请确认系统服务已激活，或切换筛选范围为「全部」",
                        icon = Icons.Outlined.Memory
                    )
                }
            }
        }
    }

    pendingNativeKill?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingNativeKill = null },
            title = { Text("终止原生后台进程？") },
            text = {
                Text(
                    "确定要终止 ${target.label}（${target.processCount} 个进程，PID ${target.processes.joinToString(", ") { it.pid.toString() }}）吗？\n\n" +
                        "终止代理核心（如 mihomo）或系统原生服务可能导致网络暂时中断或服务自动重启。"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingNativeKill = null
                        vm.forceStopRunningApp(target.userPkg, target.label)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.rose)
                ) {
                    Text("确认终止")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingNativeKill = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun CollapsibleGroupHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val rot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "grp_chevron"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Icon(
            imageVector = Icons.Outlined.ExpandMore,
            contentDescription = if (expanded) "收起" else "展开",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(20.dp)
                .rotate(rot)
        )
    }
}

@Composable
private fun RunningAppRowCard(
    group: RunningAppGroup,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onStopClick: () -> Unit
) {
    val ext = LocalNoctisColors.current
    NoctisCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (group.isNative) {
                val badgeTint = if (group.linuxUid == 0) ext.violet else ext.frost
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(badgeTint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.Terminal,
                        contentDescription = "原生进程",
                        tint = badgeTint,
                        modifier = Modifier.size(21.dp)
                    )
                }
            } else {
                AppIconImage(group.userPkg.packageName, group.label, group.isFrozen, size = 40.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = group.label,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (group.isNative) {
                        NoctisPillBadge("原生", ext.violet)
                        if (group.linuxUid == 0) {
                            NoctisPillBadge("root", ext.amber)
                        }
                    } else if (group.userPkg.userId != 0) {
                        NoctisPillBadge("双开${group.userPkg.userId}", ext.amber)
                    }
                    if (group.isPlayingAudio) {
                        Icon(Icons.Outlined.MusicNote, contentDescription = "正在播放音频", tint = ext.rose, modifier = Modifier.size(15.dp))
                    }
                }
                val parts = buildList {
                    if (group.isNative) {
                        val firstPid = group.processes.firstOrNull()?.pid
                        if (group.processCount == 1 && firstPid != null) add("PID $firstPid")
                        else add("${group.processCount} 进程")
                        if (group.linuxUid > 0) add("UID ${group.linuxUid}")
                    } else {
                        add("${group.processCount} 进程")
                        if (group.serviceCount > 0) add("${group.serviceCount} 服务")
                    }
                    if (group.totalCpuPercent >= 0.1f) {
                        add(String.format(Locale.US, "CPU %.1f%%", group.totalCpuPercent))
                    }
                    if (group.maxRunningSeconds > 0L) {
                        add(RootProcessController.formatDurationSeconds(group.maxRunningSeconds))
                    }
                }
                Text(
                    text = parts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = if (group.totalCpuPercent >= 10f) ext.rose else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = RootProcessController.formatMemKb(group.totalMemKb),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum"
                ),
                color = if (group.totalMemKb >= 300_000L) ext.amber else MaterialTheme.colorScheme.primary
            )
            IconButton(onClick = onStopClick) {
                Icon(Icons.Outlined.StopCircle, contentDescription = "强行停止", tint = ext.rose, modifier = Modifier.size(21.dp))
            }
        }
    }
}

/**
 * Running App Detail Screen:
 * Shows each child process (PSS/SwapPss/RSS + CPU % + Kill) and running Services,
 * with consistent NoctisCard styling and equal-width buttons.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun RunningAppDetailScreen(
    state: MainUiState,
    vm: MainViewModel,
    onOpenAppDetail: (ManagedAppInfo) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val key = state.selectedRunningAppKey
    val group = remember(state.runningApps, state.cachedApps, key) {
        if (key == null) null
        else state.runningApps.firstOrNull { it.userPkg == key }
            ?: state.cachedApps.firstOrNull { it.userPkg == key }
    }
    val managedApp = remember(state.apps, key) { state.apps.firstOrNull { it.userPkg == key } }

    LaunchedEffect(key) {
        while (true) {
            delay(1500)
            vm.pollLiveProcessCpu()
        }
    }

    if (group == null) {
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("该应用所有进程已停止", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = onBack, shape = RoundedCornerShape(14.dp)) { Text("返回进程管理") }
            }
        }
        return
    }

    fun copyText(label: String, value: String) {
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, "已复制 $value", Toast.LENGTH_SHORT).show()
    }

    val totalExactPss = group.processes.sumOf { p ->
        val ex = state.exactDetailMem[p.pid]
        if (ex != null) ex.pssKb + ex.swapPssKb else p.memKb
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // App summary card with high-frequency actions right at the top (long-press package name to copy)
        item {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (group.isNative) {
                            val badgeTint = if (group.linuxUid == 0) ext.violet else ext.frost
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(badgeTint.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Terminal, contentDescription = "原生进程", tint = badgeTint, modifier = Modifier.size(24.dp))
                            }
                        } else {
                            AppIconImage(group.userPkg.packageName, group.label, group.isFrozen, size = 46.dp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(group.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                if (group.isNative) {
                                    NoctisPillBadge("原生进程", ext.violet)
                                    if (group.linuxUid == 0) NoctisPillBadge("root", ext.amber)
                                }
                            }
                            Text(
                                text = if (group.isNative) "UID ${group.linuxUid} · 原生后台守护进程" else "${group.userPkg.packageName} · User ${group.userPkg.userId}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .combinedClickable(
                                        onClick = {},
                                        onLongClick = { copyText("Process", if (group.isNative) group.label else group.userPkg.packageName) }
                                    )
                            )
                        }
                    }
                    NoctisUniformTagGrid(
                        tags = listOf(
                            "总占用 ${RootProcessController.formatMemKb(totalExactPss)}" to ext.frost,
                            String.format(Locale.US, "CPU %.1f%%", group.totalCpuPercent) to (if (group.totalCpuPercent >= 5f) ext.rose else MaterialTheme.colorScheme.onSurfaceVariant),
                            "${group.processCount}进程 / ${group.serviceCount}服务" to MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        columns = 3
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                vm.forceStopRunningApp(group.userPkg, group.label) { onBack() }
                            },
                            enabled = !state.busy,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ext.rose),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.StopCircle, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (group.isNative) "终止进程" else "强行停止", maxLines = 1)
                        }
                        if (managedApp != null) {
                            FilledTonalButton(
                                onClick = { onOpenAppDetail(managedApp) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Settings, null, Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("策略与组件", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // Process cards (compact layout: inline End action, long-press process/service names to copy)
        items(group.processes, key = { it.pid }) { proc ->
            val exact = state.exactDetailMem[proc.pid]
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (proc.isMain) {
                            Icon(Icons.AutoMirrored.Outlined.LabelImportant, contentDescription = "主进程", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = when {
                                proc.isNative -> "原生进程"
                                proc.isMain -> "主进程"
                                else -> "子进程"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "PID ${proc.pid}",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(6.dp))
                        NoctisPillBadge(
                            text = if (proc.isCached) "缓存" else "运行中",
                            tint = if (proc.isCached) MaterialTheme.colorScheme.onSurfaceVariant else ext.emerald
                        )
                        Spacer(Modifier.weight(1f))
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { vm.killSingleProcess(proc.pid, proc.processName) },
                            shape = RoundedCornerShape(10.dp),
                            color = ext.rose.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "结束进程", tint = ext.rose, modifier = Modifier.size(14.dp))
                                Text("结束", style = MaterialTheme.typography.labelSmall, color = ext.rose, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    val displayCmd = proc.cmdline.ifBlank { proc.processName }
                    Text(
                        text = displayCmd,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = { copyText("Process", displayCmd) }
                            )
                            .padding(vertical = 2.dp)
                    )

                    val procTags = buildList {
                        if (exact != null) {
                            add("PSS ${RootProcessController.formatMemKb(exact.pssKb)}" to ext.frost)
                            if (exact.swapPssKb > 0L) add("Swap ${RootProcessController.formatMemKb(exact.swapPssKb)}" to ext.violet)
                            add("RSS ${RootProcessController.formatMemKb(exact.rssKb)}" to MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            add("内存 ${RootProcessController.formatMemKb(proc.memKb)}" to ext.frost)
                        }
                        add(String.format(Locale.US, "CPU %.1f%%", proc.cpuPercent) to MaterialTheme.colorScheme.onSurfaceVariant)
                        if (proc.runningSeconds > 0L) {
                            add("运行 ${RootProcessController.formatDurationSeconds(proc.runningSeconds)}" to MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    NoctisUniformTagGrid(tags = procTags, columns = 3)

                    if (proc.services.isNotEmpty()) {
                        NoctisDivider()
                        Text(
                            text = "运行中的服务 (${proc.services.size}) · 长按可复制",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        proc.services.forEach { svc ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .combinedClickable(
                                        onClick = {},
                                        onLongClick = { copyText("Service", svc.componentShort) }
                                    ),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                svc.className.substringAfterLast('.').ifBlank { svc.componentShort },
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (svc.isForeground) NoctisPillBadge("前台", ext.emerald)
                                        }
                                        Text(
                                            svc.componentShort,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { vm.stopSingleService(svc) }) {
                                        Icon(Icons.Outlined.StopCircle, "停止此服务", tint = ext.rose, modifier = Modifier.size(19.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
