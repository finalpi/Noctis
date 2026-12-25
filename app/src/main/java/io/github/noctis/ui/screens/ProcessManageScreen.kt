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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSegmentedControl
import io.github.noctis.ui.theme.bounceClick
import kotlinx.coroutines.delay
import java.util.Locale

private enum class ProcessFilterScope(val label: String) {
    THIRD_PARTY("第三方"),
    ALL("全部"),
    SYSTEM("系统"),
    DUAL_USER("双开")
}

/**
 * Process Management Screen:
 * - Real-time CPU %, RAM, and Swap usage strip with smooth numeric & bar transitions
 * - Material 3 Pull-to-Refresh + gliding Segmented Pill scope & sort controls
 * - Collapsible 3-group list: 正在运行 / 后台缓存 / 未运行
 * - Per-app memory + live CPU % badges + quick Force-Stop + tap to inspect processes & services
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ProcessManageScreen(
    state: MainUiState,
    vm: MainViewModel,
    onOpenRunningDetail: (RunningAppGroup) -> Unit,
    onOpenAppDetail: (ManagedAppInfo) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filterScope by remember { mutableStateOf(ProcessFilterScope.THIRD_PARTY) }
    var sortByCpu by remember { mutableStateOf(false) }
    var expandRunning by remember { mutableStateOf(true) }
    var expandCached by remember { mutableStateOf(true) }
    var expandNotRunning by remember { mutableStateOf(false) }
    var isPullRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(state.loadingProcesses) {
        if (!state.loadingProcesses && isPullRefreshing) {
            delay(200)
            isPullRefreshing = false
        }
    }

    // Initial fresh snapshot + live 2s CPU % polling while screen is open
    LaunchedEffect(Unit) {
        vm.refreshProcessSnapshot(showLoading = state.runningApps.isEmpty() && state.cachedApps.isEmpty())
        delay(1200)
        while (true) {
            vm.pollLiveProcessCpu()
            delay(2000)
        }
    }

    fun matchesScope(isSystem: Boolean, userId: Int): Boolean = when (filterScope) {
        ProcessFilterScope.THIRD_PARTY -> !isSystem
        ProcessFilterScope.ALL -> true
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

    val filteredRunning = remember(state.runningApps, filterScope, q, comparator) {
        state.runningApps
            .filter { matchesScope(it.isSystem, it.userPkg.userId) }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
            .sortedWith(comparator)
    }

    val filteredCached = remember(state.cachedApps, filterScope, q, comparator) {
        state.cachedApps
            .filter { matchesScope(it.isSystem, it.userPkg.userId) }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
            .sortedWith(comparator)
    }

    val runningKeySet = remember(state.runningApps, state.cachedApps) {
        (state.runningApps.asSequence() + state.cachedApps.asSequence()).map { it.userPkg }.toSet()
    }
    val notRunningApps = remember(state.apps, runningKeySet, filterScope, q) {
        state.apps
            .filter { it.userPkg !in runningKeySet }
            .filter { matchesScope(it.isSystem, it.userPkg.userId) }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
            .sortedBy { it.label.lowercase() }
    }

    val ov = state.systemOverview
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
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

    Box(Modifier.fillMaxSize()) {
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 84.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                // Live CPU / RAM / Swap summary header
                item(key = "proc_header") {
                    NoctisCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 22.dp
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NoctisPillBadge(
                                        text = "CPU $animatedCpuNum%",
                                        tint = if (animatedCpuNum >= 70) ext.rose else ext.frost
                                    )
                                    Text(
                                        "活跃 ${filteredRunning.size} · 缓存 ${filteredCached.size}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    "$animatedRamNum%",
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = if (animatedRamNum >= 85) ext.rose else ext.frost
                                )
                            }
                            LinearProgressIndicator(
                                progress = { animatedRam },
                                color = if (ov.memUsedPercent >= 85) ext.rose else ext.frost,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50))
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "内存 ${RootProcessController.formatMemMb(ov.memUsedMb)} / ${RootProcessController.formatMemMb(ov.memTotalMb)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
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

                // Search + Gliding Segmented Scope & Sort controls
                item(key = "proc_search") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NoctisSearchBar(
                            query = query,
                            onQueryChange = { query = it },
                            placeholder = "搜索运行中的应用或包名"
                        )
                        NoctisSegmentedControl(
                            items = ProcessFilterScope.entries.map { it.label },
                            selectedIndex = filterScope.ordinal,
                            onSelect = { idx -> filterScope = ProcessFilterScope.entries[idx] }
                        )
                        NoctisSegmentedControl(
                            items = listOf("按内存占用排序", "按实时 CPU 排序"),
                            selectedIndex = if (sortByCpu) 1 else 0,
                            onSelect = { idx -> sortByCpu = idx == 1 }
                        )
                    }
                }

            // Group 1: 正在运行 (Active / Foreground / Service / Perceptible)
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
                            onStopClick = { vm.forceStopRunningApp(group.userPkg, group.label) }
                        )
                    }
                }
            }

            // Group 2: 后台缓存 (Cached)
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
                                cornerRadius = 18.dp,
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
                                        Text(app.userPkg.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }

                if (filteredRunning.isEmpty() && filteredCached.isEmpty() && !state.loadingProcesses) {
                    item {
                        Text(
                            "当前筛选范围内暂无运行中应用（请确认已在 LSPosed 启用 Noctis 并重启手机，或切换为「全部」）。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // FAB: One-Key Safe Boost (always positioned cleanly above the floating dock)
        FloatingActionButton(
            onClick = { vm.runOneKeyBoost() },
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.primary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = bottomInset + 14.dp)
        ) {
            Icon(Icons.Outlined.RocketLaunch, contentDescription = "一键加速")
        }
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
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .bounceClick(scaleDown = 0.985f, onClick = onToggle),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Icon(
                imageVector = Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开",
                modifier = Modifier.rotate(rot)
            )
        }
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
        cornerRadius = 18.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconImage(group.userPkg.packageName, group.label, group.isFrozen, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = group.label,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (group.userPkg.userId != 0) NoctisPillBadge("双开${group.userPkg.userId}", ext.amber)
                    if (group.isPlayingAudio) {
                        Icon(Icons.Outlined.MusicNote, contentDescription = "正在播放音频", tint = ext.rose, modifier = Modifier.size(16.dp))
                    }
                }
                val psSummary = if (group.serviceCount > 0) {
                    "${group.processCount} 进程 · ${group.serviceCount} 服务"
                } else {
                    "${group.processCount} 进程"
                }
                val timePart = if (group.maxRunningSeconds > 0L) {
                    " · ${RootProcessController.formatDurationSeconds(group.maxRunningSeconds)}"
                } else ""
                Text(
                    text = psSummary + timePart,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                NoctisPillBadge(RootProcessController.formatMemKb(group.totalMemKb), ext.frost)
                val cpuText = if (group.totalCpuPercent >= 0.1f) {
                    String.format(Locale.US, "CPU %.1f%%", group.totalCpuPercent)
                } else {
                    "CPU 0%"
                }
                NoctisPillBadge(
                    text = cpuText,
                    tint = if (group.totalCpuPercent >= 5f) ext.rose else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onStopClick) {
                Icon(Icons.Outlined.StopCircle, contentDescription = "强行停止", tint = ext.rose)
            }
        }
    }
}

/**
 * Running App Detail Screen:
 * Shows every child process (exact kernel PSS/SwapPss/RSS + live CPU % + Kill single process)
 * and every running Service inside each process (Stop single service / Copy component)
 * plus a full-width "强行停止" button.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RunningAppDetailScreen(
    state: MainUiState,
    vm: MainViewModel,
    onOpenAppDetail: (ManagedAppInfo) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("该应用所有进程已停止", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = onBack) { Text("返回进程管理") }
            }
        }
        return
    }

    fun copyText(label: String, value: String) {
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
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // App summary card
        item {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIconImage(group.userPkg.packageName, group.label, group.isFrozen, size = 46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(group.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("${group.userPkg.packageName} (User ${group.userPkg.userId})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (managedApp != null) {
                            IconButton(onClick = { onOpenAppDetail(managedApp) }) {
                                Icon(Icons.Outlined.Settings, contentDescription = "应用策略与组件管理")
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MiniTag("总占用 ${RootProcessController.formatMemKb(totalExactPss)}")
                        MiniTag(String.format(Locale.US, "CPU %.1f%%", group.totalCpuPercent))
                        MiniTag("${group.processCount} 进程 / ${group.serviceCount} 服务")
                    }
                }
            }
        }

        // Each process card + its nested running services
        items(group.processes, key = { it.pid }) { proc ->
            val exact = state.exactDetailMem[proc.pid]
            NoctisCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 20.dp
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Process header
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (proc.isMain) {
                            Icon(Icons.AutoMirrored.Outlined.LabelImportant, contentDescription = "主进程", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = if (proc.isMain) "主进程" else "子进程",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("PID: ${proc.pid}", style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        MiniTag(if (proc.isCached) "缓存 (${proc.procState})" else "运行中 (${proc.procState})")
                    }

                    Text(proc.processName, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (exact != null) {
                            MiniTag("PSS ${RootProcessController.formatMemKb(exact.pssKb)}")
                            if (exact.swapPssKb > 0L) MiniTag("Swap ${RootProcessController.formatMemKb(exact.swapPssKb)}")
                            MiniTag("RSS ${RootProcessController.formatMemKb(exact.rssKb)}")
                        } else {
                            MiniTag("内存 ${RootProcessController.formatMemKb(proc.memKb)}")
                        }
                        MiniTag(String.format(Locale.US, "CPU %.1f%%", proc.cpuPercent))
                        if (proc.runningSeconds > 0L) {
                            MiniTag("已运行 ${RootProcessController.formatDurationSeconds(proc.runningSeconds)}")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { copyText("Process", proc.processName) }) {
                            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("复制进程名")
                        }
                        OutlinedButton(
                            onClick = { vm.killSingleProcess(proc.pid, proc.processName) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Outlined.Close, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("结束此进程")
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    // Services inside this process
                    Text(
                        text = if (proc.services.isNotEmpty()) "正在运行的服务 (${proc.services.size})" else "无正在运行的服务",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    proc.services.forEach { svc ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            svc.className.substringAfterLast('.').ifBlank { svc.componentShort },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (svc.isForeground) MiniTag("前台服务")
                                    }
                                    Text(
                                        svc.componentShort,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (svc.createTimeText.isNotBlank()) {
                                        Text("创建于 ${svc.createTimeText}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                IconButton(onClick = { copyText("Service", svc.componentShort) }) {
                                    Icon(Icons.Outlined.ContentCopy, "复制服务名", Modifier.size(18.dp))
                                }
                                IconButton(onClick = { vm.stopSingleService(svc) }) {
                                    Icon(Icons.Outlined.StopCircle, "停止此服务", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom full-width Force-Stop button
        item {
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    vm.forceStopRunningApp(group.userPkg, group.label) { onBack() }
                },
                enabled = !state.busy,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.StopCircle, null)
                Spacer(Modifier.width(8.dp))
                Text("强行停止 ${group.label}")
            }
        }
    }
}
