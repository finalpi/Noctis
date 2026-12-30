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
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.NoctisFirstTimeGuide
import io.github.noctis.ui.NoctisMultiAppPickerSheet
import io.github.noctis.ui.RouteHelpRegistry
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisUniformTagGrid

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
    val appLabelByPkg = remember(state.apps) {
        state.apps.associate { it.userPkg.packageName to it.label }
    }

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

                    val memTags = buildList {
                        add(
                            (if (snap.cachedCompactorAvailable) "内核 ZRAM 压缩就绪" else "trimMemory 通道") to
                                (if (snap.cachedCompactorAvailable) ext.emerald else ext.frost)
                        )
                        if (snap.parasiticChildren.isNotEmpty()) {
                            add("闲置子进程 ${snap.parasiticChildren.size} 个 · ${snap.parasiticTotalMb} MB" to ext.amber)
                        }
                    }
                    NoctisUniformTagGrid(tags = memTags, columns = if (memTags.size == 1) 1 else 2)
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
                                    appLabel = appLabelByPkg[entry.packageName] ?: entry.packageName,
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

        // 4. Simplified Human-Friendly ART Optimization (no raw dex2oat jargon!)
        item {
            NoctisSectionHeader("应用编译瘦身（ART）")
        }
        item {
            val simpleModes = listOf(
                Triple(ArtCompileMode.SPEED_PROFILE, "常用加速", "主力应用打开更快，不额外涨内存"),
                Triple(ArtCompileMode.SPACE_PROFILE, "低频瘦身", "压缩不常用或冻结应用体积，省内存省空间"),
                Triple(ArtCompileMode.VERIFY, "极致省空间", "只保留基础校验，最大限度释放占用")
            )
            val activeSimple = simpleModes.firstOrNull { it.first == selectedArtMode } ?: simpleModes.first()
            NoctisCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        simpleModes.forEach { (mode, title, _) ->
                            val selected = activeSimple.first == mode
                            androidx.compose.material3.Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedArtMode = mode },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = androidx.compose.foundation.BorderStroke(
                                    width = if (selected) 1.dp else 0.6.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else ext.cardBorder
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.primary else cs.onSurface,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = when (mode) {
                                            ArtCompileMode.SPEED_PROFILE -> "推荐主力"
                                            ArtCompileMode.SPACE_PROFILE -> "推荐冻结"
                                            else -> "最省空间"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = activeSimple.third,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )

                    if (dex.running) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "正在优化 (${dex.done}/${dex.total})：${appLabelByPkg[dex.currentPkg] ?: dex.currentPkg}",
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
                        val summaryColor = when {
                            dex.total > 0 && dex.okCount == 0 -> ext.rose
                            dex.total > 0 && dex.okCount < dex.total -> ext.amber
                            else -> ext.emerald
                        }
                        Text(
                            dex.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = summaryColor
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showAppPicker = true },
                            enabled = !dex.running && state.hasBackend,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("选应用优化", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = {
                                val freezePkgs = cfg.smartFreezePkgs.map { it.packageName }.distinct()
                                if (freezePkgs.isEmpty()) {
                                    vm.postMessage("智能冻结名单为空，请先用「选应用优化」")
                                } else {
                                    vm.runArtCompileBatch(freezePkgs, ArtCompileMode.SPACE_PROFILE, force = true)
                                }
                            },
                            enabled = !dex.running && state.hasBackend,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("优化冻结名单", maxLines = 1)
                        }
                    }

                    TextButton(
                        onClick = { vm.runBackgroundDexOpt() },
                        enabled = !dex.running && state.hasBackend,
                        modifier = Modifier.align(Alignment.End),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("触发系统空闲整理", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }

    if (showAppPicker) {
        val modeName = when (selectedArtMode) {
            ArtCompileMode.SPEED_PROFILE -> "常用加速"
            ArtCompileMode.SPACE_PROFILE -> "低频瘦身"
            ArtCompileMode.VERIFY -> "极致省空间"
            else -> selectedArtMode.label
        }
        val autoForce = selectedArtMode != ArtCompileMode.SPEED_PROFILE
        NoctisMultiAppPickerSheet(
            title = "选择要「$modeName」的应用",
            apps = state.apps,
            initialSelected = emptySet(),
            onlyUserZero = true,
            allowEmptyConfirm = false,
            confirmLabel = { n -> "开始优化 ($n)" },
            onDismiss = { showAppPicker = false },
            onConfirm = { picked ->
                showAppPicker = false
                val pkgs = picked.map { it.packageName }.distinct()
                if (pkgs.isNotEmpty()) {
                    vm.runArtCompileBatch(pkgs, selectedArtMode, force = autoForce)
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
    appLabel: String,
    enabled: Boolean,
    onClean: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val suffix = entry.processName.substringAfter(':', "")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(cs.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconImage(entry.packageName, appLabel, false, size = 34.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                if (suffix.isNotBlank()) "$appLabel (:$suffix)" else appLabel,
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
