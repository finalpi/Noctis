package io.github.noctis.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.delay
import java.util.Locale

private enum class ProcessFilterScope(val label: String) {
    THIRD_PARTY("第三方应用"),
    ALL("全部应用"),
    SYSTEM("系统应用"),
    DUAL_USER("双开应用")
}

/**
 * Process Management Screen:
 * - Real-time CPU %, RAM, and Swap usage strip
 * - Collapsible 3-group list: 正在运行 / 后台缓存 / 未运行
 * - Per-app memory + live CPU % badges + quick Force-Stop + tap to inspect processes & services
 * - Sort by Memory or CPU % + FAB One-Key Boost
 */
@OptIn(ExperimentalLayoutApi::class)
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

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Live CPU / RAM / Swap summary header
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "CPU ${ov.cpuPercent}%",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "活跃 ${filteredRunning.size} · 缓存 ${filteredCached.size} · 总计 ${filteredRunning.size + filteredCached.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (ov.memUsedPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "内存 ${RootProcessController.formatMemMb(ov.memUsedMb)} / ${RootProcessController.formatMemMb(ov.memTotalMb)} (${ov.memUsedPercent}%)",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (ov.swapEnabled) {
                                Text(
                                    "Swap ${RootProcessController.formatMemMb(ov.swapUsedMb)} / ${RootProcessController.formatMemMb(ov.swapTotalMb)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Search + Scope + Sort controls
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("搜索运行中的应用或包名") },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ProcessFilterScope.entries.forEach { scope ->
                            FilterChip(
                                selected = filterScope == scope,
                                onClick = { filterScope = scope },
                                label = { Text(scope.label) }
                            )
                        }
                        FilterChip(
                            selected = !sortByCpu,
                            onClick = { sortByCpu = false },
                            label = { Text("按内存排序") }
                        )
                        FilterChip(
                            selected = sortByCpu,
                            onClick = { sortByCpu = true },
                            label = { Text("按 CPU 排序") }
                        )
                    }
                }
            }

            // Group 1: 正在运行 (Active / Foreground / Service / Perceptible)
            if (filteredRunning.isNotEmpty()) {
                item {
                    CollapsibleGroupHeader(
                        title = "正在运行 - ${filteredRunning.size}",
                        expanded = expandRunning,
                        onToggle = { expandRunning = !expandRunning }
                    )
                }
                if (expandRunning) {
                    items(filteredRunning, key = { "run_${it.userPkg.toKey()}" }) { group ->
                        RunningAppRowCard(
                            group = group,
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
                item {
                    CollapsibleGroupHeader(
                        title = "后台缓存 - ${filteredCached.size}",
                        expanded = expandCached,
                        onToggle = { expandCached = !expandCached }
                    )
                }
                if (expandCached) {
                    items(filteredCached, key = { "cch_${it.userPkg.toKey()}" }) { group ->
                        RunningAppRowCard(
                            group = group,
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
                item {
                    CollapsibleGroupHeader(
                        title = "未运行 - ${notRunningApps.size}",
                        expanded = expandNotRunning,
                        onToggle = { expandNotRunning = !expandNotRunning }
                    )
                }
                if (expandNotRunning) {
                    items(notRunningApps, key = { "nr_${it.userPkg.toKey()}" }) { app ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenAppDetail(app) }
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 38.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (app.userPkg.userId != 0) MiniTag("双开${app.userPkg.userId}")
                                        if (app.isFrozen) MiniTag("已冻结")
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
                        "当前筛选范围内暂无运行中应用（请确认已在 LSPosed 启用 Noctis 并重启手机，或切换为「全部应用」）。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // FAB: One-Key Safe Boost
        FloatingActionButton(
            onClick = { vm.runOneKeyBoost() },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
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
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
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
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开"
            )
        }
    }
}

@Composable
private fun RunningAppRowCard(
    group: RunningAppGroup,
    onClick: () -> Unit,
    onStopClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconImage(group.userPkg.packageName, group.label, group.isFrozen, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = group.label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (group.userPkg.userId != 0) MiniTag("双开${group.userPkg.userId}")
                    if (group.isPlayingAudio) {
                        Icon(Icons.Outlined.MusicNote, contentDescription = "正在播放音频", tint = Color(0xFFE53935), modifier = Modifier.size(16.dp))
                    }
                }
                val psSummary = if (group.serviceCount > 0) {
                    "${group.processCount} 个进程 · ${group.serviceCount} 个服务"
                } else {
                    "${group.processCount} 个进程"
                }
                val timePart = if (group.maxRunningSeconds > 0L) {
                    " · 运行 ${RootProcessController.formatDurationSeconds(group.maxRunningSeconds)}"
                } else ""
                Text(
                    text = psSummary + timePart,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MiniTag(RootProcessController.formatMemKb(group.totalMemKb))
                val cpuText = if (group.totalCpuPercent >= 0.1f) {
                    String.format(Locale.US, "CPU %.1f%%", group.totalCpuPercent)
                } else {
                    "CPU 0%"
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (group.totalCpuPercent >= 5f) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = cpuText,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            IconButton(onClick = onStopClick) {
                Icon(Icons.Outlined.StopCircle, contentDescription = "强行停止", tint = MaterialTheme.colorScheme.error)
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
            Card(Modifier.fillMaxWidth()) {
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
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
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
