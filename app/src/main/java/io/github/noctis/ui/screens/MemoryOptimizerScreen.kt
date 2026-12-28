package io.github.noctis.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.model.ArtCompileMode
import io.github.noctis.model.ParasiticChildEntry
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.NoctisFirstTimeGuide
import io.github.noctis.ui.RouteHelpRegistry
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoryOptimizerScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val cfg = state.config
    val snap = state.memOptSnapshot
    val trimRes = state.lastGentleTrimResult
    val childRes = state.lastChildCleanResult
    val dex = state.artCompileProgress

    var selectedArtMode by remember { mutableStateOf(ArtCompileMode.SPACE_PROFILE) }
    var forceRecompile by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }

    LaunchedEffect(state.hasBackend) {
        if (state.hasBackend) {
            vm.refreshMemoryOptSnapshot()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = LocalNoctisBottomInset.current + 20.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            RouteHelpRegistry.guideFor(FeatureRoute.MEMORY_OPTIMIZER)?.let { guide ->
                NoctisFirstTimeGuide(guide = guide)
            }
        }

        // 1. Live RAM + ZRAM Telemetry Card
        item {
            NoctisCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(ext.frost.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.Memory,
                                contentDescription = null,
                                tint = ext.frost,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "实时内存与 ZRAM",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                if (snap.memTotalMb > 0) {
                                    "可用 ${snap.memAvailMb} MB · 共 ${snap.memTotalMb} MB"
                                } else {
                                    "点击右上角刷新采集内存状态"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        if (state.loadingMemOpt) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            IconButton(
                                onClick = { vm.refreshMemoryOptSnapshot() },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Refresh,
                                    contentDescription = "刷新",
                                    modifier = Modifier.size(18.dp),
                                    tint = cs.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // RAM Bar
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("物理内存", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            Text(
                                "${snap.memUsedMb} / ${snap.memTotalMb} MB (${snap.memUsedPct}%)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (snap.memUsedPct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = if (snap.memUsedPct >= 85) ext.amber else ext.frost,
                            trackColor = ext.cardBorder,
                            strokeCap = StrokeCap.Round
                        )
                    }

                    // ZRAM Bar
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("ZRAM 压缩页", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            Text(
                                if (snap.swapTotalMb > 0) {
                                    "${snap.swapUsedMb} / ${snap.swapTotalMb} MB (${snap.swapUsedPct}%)"
                                } else {
                                    "系统未启用 Swap/ZRAM"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (snap.swapUsedPct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = ext.violet,
                            trackColor = ext.cardBorder,
                            strokeCap = StrokeCap.Round
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MemBadgePill(
                            text = if (snap.cachedCompactorAvailable) "内核 ZRAM 压缩就绪" else "trimMemory 通道",
                            color = if (snap.cachedCompactorAvailable) ext.emerald else ext.frost
                        )
                        if (snap.parasiticChildren.isNotEmpty()) {
                            MemBadgePill(
                                text = "闲置子进程 ${snap.parasiticChildren.size} 个 · ${snap.parasiticTotalMb} MB",
                                color = ext.amber
                            )
                        }
                    }
                }
            }
        }

        // 2. Gentle Trim + ZRAM Compaction (No-Kill)
        item {
            NoctisSectionHeader("温和内存瘦身（不杀后台）")
        }
        item {
            NoctisCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "向非前台进程发送 TRIM_MEMORY 释放图片与 WebView 缓存，并触发内核 CachedAppOptimizer 将冷页压入 ZRAM；进程不死亡、切回不重载。",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )

                    Button(
                        onClick = { vm.runGentleMemoryTrim() },
                        enabled = !state.busy && state.hasBackend,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.Compress, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("立即温和瘦身（不杀进程）")
                    }

                    if (trimRes != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(ext.emerald.copy(alpha = 0.10f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = ext.emerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                buildString {
                                    append("已整理 ${trimRes.trimmedCount} 进程")
                                    if (trimRes.compactedCount > 0) append(" · ZRAM 压缩 ${trimRes.compactedCount} 进程")
                                    append(" · 物理可用 +${trimRes.freedMb} MB")
                                    val swapDelta = trimRes.swapAfterMb - trimRes.swapBeforeMb
                                    if (swapDelta > 0) append("（ZRAM +${swapDelta} MB）")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurface
                            )
                        }
                    }

                    NoctisDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("锁屏后自动温和瘦身", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "息屏 ${cfg.memAutoTrimDelaySeconds} 秒后自动整理后台缓存，保护前台、播音与常驻白名单",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = cfg.memAutoTrimOnScreenOff,
                            onCheckedChange = { enabled ->
                                vm.updateConfig { it.copy(memAutoTrimOnScreenOff = enabled) }
                            }
                        )
                    }
                }
            }
        }

        // 3. Parasitic Child Processes Cleaner
        item {
            NoctisSectionHeader("寄生子进程清理（保留主进程）")
        }
        item {
            NoctisCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (snap.parasiticChildren.isEmpty()) {
                                    "当前无闲置寄生子进程"
                                } else {
                                    "发现 ${snap.parasiticChildren.size} 个子进程（约 ${snap.parasiticTotalMb} MB）"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "仅清理 :appbrand / :tools / :webview / :push 等非主进程，绝不关闭主界面",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = { vm.cleanParasiticChildren(null) },
                            enabled = !state.busy && snap.parasiticChildren.isNotEmpty() && state.hasBackend,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("一键清理")
                        }
                    }

                    if (childRes != null && childRes.killedCount > 0) {
                        Text(
                            "上次清理：已移除 ${childRes.killedCount} 个子进程，物理可用 +${childRes.freedMb} MB",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.emerald
                        )
                    }

                    if (snap.parasiticChildren.isNotEmpty()) {
                        NoctisDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            snap.parasiticChildren.take(12).forEach { entry ->
                                ParasiticChildRow(
                                    entry = entry,
                                    enabled = !state.busy,
                                    onClean = { vm.cleanParasiticChildren(entry.processName) }
                                )
                            }
                            if (snap.parasiticChildren.size > 12) {
                                Text(
                                    "还有 ${snap.parasiticChildren.size - 12} 个子进程，点击「一键清理」可全部回收",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }
                    }

                    NoctisDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("锁屏后自动清理闲置子进程", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "仅清理非前台、非白名单应用的小程序/WebView/推送子进程",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = cfg.memAutoCleanChildOnScreenOff,
                            onCheckedChange = { enabled ->
                                vm.updateConfig { it.copy(memAutoCleanChildOnScreenOff = enabled) }
                            }
                        )
                    }
                }
            }
        }

        // 4. ART Tiered Compilation (DexOpt)
        item {
            NoctisSectionHeader("ART 分级预编译（DexOpt）")
        }
        item {
            NoctisCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ArtCompileMode.entries.forEach { mode ->
                            FilterChip(
                                selected = selectedArtMode == mode,
                                onClick = { selectedArtMode = mode },
                                label = { Text("${mode.shortTag} · ${mode.filter}") }
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selectedArtMode.memoryFriendly) {
                                    ext.frost.copy(alpha = 0.09f)
                                } else {
                                    ext.amber.copy(alpha = 0.12f)
                                }
                            )
                            .padding(10.dp)
                    ) {
                        Text(
                            "${selectedArtMode.label}：${selectedArtMode.description}",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurface
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("强制重新编译 (-f)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "切换更省内存的编译档位（如 space-profile / verify）时建议开启",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Switch(checked = forceRecompile, onCheckedChange = { forceRecompile = it })
                    }

                    if (dex.running) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "正在优化 (${dex.done}/${dex.total})：${dex.currentPkg}",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { vm.cancelArtCompileBatch() }) {
                                    Text("停止")
                                }
                            }
                            LinearProgressIndicator(
                                progress = {
                                    if (dex.total > 0) (dex.done.toFloat() / dex.total).coerceIn(0f, 1f) else 0f
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                    } else if (dex.summary.isNotBlank()) {
                        Text(
                            dex.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.emerald
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { showAppPicker = true },
                            enabled = !dex.running && state.hasBackend,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("选应用执行")
                        }
                        OutlinedButton(
                            onClick = {
                                val freezePkgs = cfg.smartFreezePkgs.map { it.packageName }.distinct()
                                if (freezePkgs.isEmpty()) {
                                    vm.postMessage("智能冻结名单为空，请先用「选应用执行」")
                                } else {
                                    vm.runArtCompileBatch(freezePkgs, ArtCompileMode.SPACE_PROFILE, force = true)
                                }
                            },
                            enabled = !dex.running && state.hasBackend,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("冻结名单省内存")
                        }
                    }

                    OutlinedButton(
                        onClick = { vm.runBackgroundDexOpt() },
                        enabled = !dex.running && state.hasBackend,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors()
                    ) {
                        Text("触发系统后台 ART 整理（bg-dexopt）")
                    }
                }
            }
        }
    }

    if (showAppPicker) {
        ArtCompileAppPickerDialog(
            state = state,
            mode = selectedArtMode,
            onDismiss = { showAppPicker = false },
            onConfirm = { pkgs ->
                showAppPicker = false
                if (pkgs.isNotEmpty()) {
                    vm.runArtCompileBatch(pkgs, selectedArtMode, force = forceRecompile)
                }
            }
        )
    }
}

@Composable
private fun MemBadgePill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.13f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ParasiticChildRow(
    entry: ParasiticChildEntry,
    enabled: Boolean,
    onClean: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(cs.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.processName,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    entry.category,
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.amber
                )
                Text(
                    "约 ${entry.pssMb} MB · PID ${entry.pid}",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
            }
        }
        IconButton(
            onClick = onClean,
            enabled = enabled,
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = "清理该子进程",
                tint = cs.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ArtCompileAppPickerDialog(
    state: MainUiState,
    mode: ArtCompileMode,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    val userApps = remember(state.apps) {
        state.apps
            .filter { !it.isSystem && it.userPkg.userId == 0 }
            .distinctBy { it.userPkg.packageName }
            .sortedBy { it.label.lowercase() }
    }
    val filtered = remember(userApps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) userApps else userApps.filter {
            it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("选择应用（${mode.filter}）", style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭", modifier = Modifier.size(18.dp))
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NoctisSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "搜索第三方应用..."
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "已选 ${selected.size} 个",
                        style = MaterialTheme.typography.labelMedium,
                        color = ext.frost
                    )
                    TextButton(
                        onClick = {
                            selected = if (selected.size == filtered.size) emptySet()
                            else filtered.map { it.userPkg.packageName }.toSet()
                        }
                    ) {
                        Text(if (selected.size == filtered.size && filtered.isNotEmpty()) "取消全选" else "全选当前")
                    }
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filtered, key = { it.userPkg.packageName }) { app ->
                        val pkg = app.userPkg.packageName
                        val checked = pkg in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    selected = if (checked) selected - pkg else selected + pkg
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selected = if (it) selected + pkg else selected - pkg
                                }
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(pkg, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selected.toList()) },
                enabled = selected.isNotEmpty()
            ) {
                Text("开始优化 (${selected.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
