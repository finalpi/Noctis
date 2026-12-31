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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import io.github.noctis.model.ArtAppStatus
import io.github.noctis.model.ArtCompileMode
import io.github.noctis.model.ArtCompileResult
import io.github.noctis.model.MemoryOptPolicy
import io.github.noctis.model.ParasiticChildEntry
import io.github.noctis.model.UserPkg
import io.github.noctis.model.ZramTuningPreset
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.NoctisFirstTimeGuide
import io.github.noctis.ui.RouteHelpRegistry
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisUniformChipGrid
import io.github.noctis.ui.theme.NoctisUniformTagGrid
import io.github.noctis.ui.theme.UniformChipItem

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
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
    val artStatuses = state.artAppStatuses
    val tuning = state.systemTuning
    val storageRes = state.lastStorageMaintenance

    val selectedArtMode = state.artSelectedMode
    val forceRecompile = state.artForceCompile
    val rememberedPkgs = state.artSelectedPackages
    var showAppPicker by remember { mutableStateOf(false) }
    var expandSelectedApps by remember { mutableStateOf(false) }
    val appLabelByPkg = remember(state.apps) {
        state.apps.associate { it.userPkg.packageName to it.label }
    }

    LaunchedEffect(state.hasBackend) {
        if (state.hasBackend) {
            vm.refreshMemoryOptSnapshot()
        }
    }
    LaunchedEffect(state.hasBackend, state.apps.isNotEmpty()) {
        if (state.hasBackend && state.apps.isNotEmpty() && state.artAppStatuses.isEmpty()) {
            vm.refreshArtStatuses()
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

        // 4. Intuitive 3-Step ART Optimization: ① Pick Apps (with live status) -> ② Pick Mode & Force -> ③ Run & Live Feedback
        item {
            NoctisSectionHeader("应用编译瘦身（ART）")
        }
        item {
            val modeOptions = listOf(
                Triple(ArtCompileMode.SPEED_PROFILE, "常用加速", "按热点编译 · 推荐主力应用"),
                Triple(ArtCompileMode.SPEED, "全量提速", "全量机器码 · 刚更新的大应用提速最明显"),
                Triple(ArtCompileMode.SPACE_PROFILE, "低频瘦身", "紧凑编译 · 适合低频与冻结应用"),
                Triple(ArtCompileMode.VERIFY, "极致省空间", "清除机器码 · 释放最多闪存占用")
            )
            val activeOption = modeOptions.firstOrNull { it.first == selectedArtMode } ?: modeOptions.first()
            val sortedSelectedPkgs = remember(rememberedPkgs, appLabelByPkg) {
                rememberedPkgs.sortedBy { (appLabelByPkg[it] ?: it).lowercase() }
            }

            NoctisCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // STEP 1: Pick Apps + Live Optimization Status Inspection
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "① 选择应用（${rememberedPkgs.size}）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (state.loadingArtStatuses) {
                                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.8.dp)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (cfg.smartFreezePkgs.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        val freezeSet = cfg.smartFreezePkgs.map { it.packageName }.toSet()
                                        vm.setArtSelectedPackages(freezeSet)
                                        vm.refreshArtStatuses(freezeSet)
                                    },
                                    enabled = !dex.running,
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text("选冻结名单", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            if (rememberedPkgs.isNotEmpty()) {
                                TextButton(
                                    onClick = { vm.setArtSelectedPackages(emptySet()) },
                                    enabled = !dex.running,
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text("清空", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                                }
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (artStatuses.isEmpty()) vm.refreshArtStatuses()
                                    showAppPicker = true
                                },
                                enabled = !dex.running,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(if (rememberedPkgs.isEmpty()) "选择应用" else "增减应用", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    if (sortedSelectedPkgs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(cs.surfaceVariant.copy(alpha = 0.4f))
                                .clickable(enabled = !dex.running) {
                                    if (artStatuses.isEmpty()) vm.refreshArtStatuses()
                                    showAppPicker = true
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = "点击「选择应用」—— 列表内直接标出每个 App 是否已优化与编译产物大小",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    } else {
                        val visiblePkgs = if (expandSelectedApps) sortedSelectedPkgs else sortedSelectedPkgs.take(5)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            visiblePkgs.forEach { pkg ->
                                val st = artStatuses[pkg]
                                val label = appLabelByPkg[pkg] ?: pkg
                                SelectedArtAppStatusRow(
                                    packageName = pkg,
                                    appLabel = label,
                                    status = st,
                                    onRemove = if (!dex.running) {
                                        { vm.setArtSelectedPackages(rememberedPkgs - pkg) }
                                    } else null
                                )
                            }
                            if (sortedSelectedPkgs.size > 5) {
                                TextButton(
                                    onClick = { expandSelectedApps = !expandSelectedApps },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text(
                                        if (expandSelectedApps) "收起列表" else "展开全部 ${sortedSelectedPkgs.size} 个已选应用",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }

                    NoctisDivider()

                    // STEP 2: Choose Target Mode + Force Switch
                    Text(
                        text = "② 选择优化模式",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    modeOptions.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { (mode, title, _) ->
                                val selected = activeOption.first == mode
                                val subTag = when (mode) {
                                    ArtCompileMode.SPEED_PROFILE -> "speed-profile"
                                    ArtCompileMode.SPEED -> "speed · 占空间"
                                    ArtCompileMode.SPACE_PROFILE -> "space-profile"
                                    ArtCompileMode.VERIFY -> "verify · 省空间"
                                }
                                androidx.compose.material3.Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { vm.setArtSelectedMode(mode) },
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
                                            .padding(horizontal = 8.dp),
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
                                            text = subTag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = activeOption.third,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("强制重编（-f）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "开启后忽略系统缓存强制重新执行 dex2oat，避免 0.1 秒直接跳过",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = forceRecompile,
                            onCheckedChange = { vm.setArtForceCompile(it) }
                        )
                    }

                    NoctisDivider()

                    // STEP 3: Execute + Live Per-App Feedback
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                if (rememberedPkgs.isEmpty()) {
                                    if (artStatuses.isEmpty()) vm.refreshArtStatuses()
                                    showAppPicker = true
                                } else {
                                    vm.runArtCompileBatch(sortedSelectedPkgs, selectedArtMode, force = forceRecompile)
                                }
                            },
                            enabled = !dex.running && state.hasBackend,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (rememberedPkgs.isEmpty()) "请先在第 ① 步选择应用"
                                else "③ 开始${activeOption.second} (${rememberedPkgs.size})",
                                maxLines = 1
                            )
                        }
                        OutlinedButton(
                            onClick = { vm.runBackgroundDexOpt() },
                            enabled = !dex.running && state.hasBackend,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text("空闲整理", maxLines = 1)
                        }
                    }

                    if (dex.running) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "正在编译 (${dex.done}/${dex.total})：${appLabelByPkg[dex.currentPkg] ?: dex.currentPkg}",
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
                            dex.total > 0 && dex.failedCount == dex.total -> ext.rose
                            dex.total > 0 && (dex.failedCount > 0 || dex.performedCount == 0) -> ext.amber
                            else -> ext.emerald
                        }
                        Text(
                            dex.summary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = summaryColor
                        )
                    }

                    if (dex.results.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            dex.results.take(12).forEach { item ->
                                ArtCompileResultRow(
                                    item = item,
                                    appLabel = appLabelByPkg[item.packageName] ?: item.packageName
                                )
                            }
                            if (dex.results.size > 12) {
                                Text(
                                    "其余 ${dex.results.size - 12} 个应用已完成",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. System Kernel & Storage Tuning (ZRAM sysctl + Native cgroup Freezer + pm trim-caches + sm fstrim)
        item {
            NoctisSectionHeader("系统底层调优（ZRAM · Freezer · 存储）")
        }
        item {
            NoctisCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // ZRAM / VM tuning
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("ZRAM 与虚拟内存参数", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (tuning.zramAlgorithm.isNotBlank()) {
                                    NoctisPillBadge("算法 ${tuning.zramAlgorithm}", ext.frost)
                                }
                                if (state.rootAvailable) {
                                    NoctisPillBadge("Root 就绪", ext.emerald)
                                } else {
                                    NoctisPillBadge("需 Root 授权", ext.amber)
                                }
                            }
                        }
                        val vmInfo = buildString {
                            append("swappiness=")
                            append(if (tuning.swappiness >= 0) tuning.swappiness else "--")
                            append(" · page-cluster=")
                            append(if (tuning.pageCluster >= 0) tuning.pageCluster else "--")
                            if (tuning.watermarkScaleFactor >= 0) {
                                append(" · watermark=${tuning.watermarkScaleFactor}")
                            }
                        }
                        Text(
                            text = if (state.rootAvailable) {
                                "当前内核值：$vmInfo（重启自动还原，无变砖风险）"
                            } else {
                                "当前内核值：$vmInfo · 仅此项写 /proc/sys/vm 需为 Noctis 授权 Root；下方 Freezer、清缓存、TRIM 与上方 ART 均通过系统框架免 Root 运行"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = cs.onSurfaceVariant
                        )
                        NoctisUniformChipGrid(
                            items = ZramTuningPreset.entries.map { preset ->
                                val active = tuning.swappiness == preset.swappiness && tuning.pageCluster == preset.pageCluster
                                UniformChipItem(
                                    label = preset.label,
                                    selected = active,
                                    onClick = { vm.applyZramTuningPreset(preset) }
                                )
                            },
                            columns = 3
                        )
                    }

                    NoctisDivider()

                    // Native cgroup v2 Freezer
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("原生内核 Freezer", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                val (frzText, frzColor) = when {
                                    tuning.freezerSetting == "enabled" -> "已强制启用" to ext.emerald
                                    tuning.freezerSetting == "disabled" -> "已关闭" to ext.rose
                                    tuning.freezerActive -> "系统默认 · 已生效" to ext.emerald
                                    else -> "系统默认" to ext.frost
                                }
                                NoctisPillBadge(frzText, frzColor)
                            }
                            Text(
                                text = if (tuning.cgroupFreezerSupported) {
                                    "内核支持 cgroup 冻结缓存进程，切回秒开且几乎零耗电"
                                } else {
                                    "设置 cached_apps_freezer 全局开关"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = tuning.freezerSetting == "enabled",
                            enabled = !state.busy && state.hasBackend,
                            onCheckedChange = { vm.setCachedAppsFreezer(it) }
                        )
                    }

                    NoctisDivider()

                    // Safe System Cache Trim & Flash TRIM
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("存储缓存与闪存整理", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            if (tuning.dataTotalMb > 0L) {
                                val freeGb = tuning.dataFreeMb / 1024.0
                                val totalGb = tuning.dataTotalMb / 1024.0
                                Text(
                                    text = "可用 %.1f / %.0f GB".format(freeGb, totalGb),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { vm.runTrimCaches() },
                                enabled = !state.busy && state.hasBackend,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("安全清缓存", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { vm.runFsTrim() },
                                enabled = !state.busy && state.hasBackend,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Storage, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("闪存 TRIM", maxLines = 1)
                            }
                        }
                        if (storageRes != null) {
                            Text(
                                text = storageRes.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (storageRes.ok) ext.emerald else ext.rose
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAppPicker) {
        ArtAppStatusPickerSheet(
            apps = state.apps,
            statuses = artStatuses,
            loadingStatuses = state.loadingArtStatuses,
            initialSelected = rememberedPkgs,
            freezePkgs = cfg.smartFreezePkgs.map { it.packageName }.toSet(),
            onRefreshStatuses = { vm.refreshArtStatuses() },
            onSelectionChanged = { updated ->
                vm.setArtSelectedPackages(updated)
            },
            onDismiss = {
                showAppPicker = false
                if (state.artSelectedPackages.isNotEmpty()) {
                    vm.refreshArtStatuses(state.artSelectedPackages)
                }
            },
            onConfirm = { picked ->
                showAppPicker = false
                vm.setArtSelectedPackages(picked)
                vm.refreshArtStatuses(picked)
            }
        )
    }
}

@Composable
private fun SelectedArtAppStatusRow(
    packageName: String,
    appLabel: String,
    status: ArtAppStatus?,
    onRemove: (() -> Unit)?
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val (badgeText, badgeColor) = artStatusBadge(status, ext)
    val subText = buildString {
        if (status != null && status.compilerFilter.isNotBlank()) {
            append(status.compilerFilter)
        } else {
            append("等待检测")
        }
        if (status != null && status.oatBytes >= 0L) {
            append(" · 产物 ${MemoryOptPolicy.formatOatSize(status.oatBytes)}")
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(cs.surfaceVariant.copy(alpha = 0.42f))
            .padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconImage(packageName, appLabel, false, size = 32.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = appLabel,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                NoctisPillBadge(badgeText, badgeColor)
            }
            Text(
                text = subText,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = "移除", tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
        }
    }
}

private fun artStatusBadge(
    status: ArtAppStatus?,
    ext: io.github.noctis.ui.theme.NoctisExtendedColors
): Pair<String, Color> {
    if (status == null) return "检测中" to ext.frost
    return when (status.compilerFilter.lowercase()) {
        "speed", "everything" -> "全量已加速" to ext.emerald
        "speed-profile" -> "热点已加速" to ext.frost
        "space-profile", "space" -> "已瘦身" to ext.frost
        "verify" -> "仅校验" to ext.amber
        "extract", "quicken", "assume-verified", "run-from-apk", "run-from-apk-fallback" -> "未编译" to ext.amber
        "" -> "未检测" to ext.frost
        else -> status.statusLabel to ext.frost
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArtAppStatusPickerSheet(
    apps: List<ManagedAppInfo>,
    statuses: Map<String, ArtAppStatus>,
    loadingStatuses: Boolean,
    initialSelected: Set<String>,
    freezePkgs: Set<String>,
    onRefreshStatuses: () -> Unit,
    onSelectionChanged: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val snapshotBeforeEdit = remember { initialSelected }
    var selected by remember { mutableStateOf(initialSelected) }
    var query by remember { mutableStateOf("") }
    var filterTab by remember { mutableIntStateOf(0) } // 0=全部 1=未优化 2=已优化 3=大体积
    var showSystem by remember { mutableStateOf(false) }

    fun updateSelection(next: Set<String>) {
        selected = next
        onSelectionChanged(next)
    }

    val userZeroApps = remember(apps) {
        apps.filter { it.userPkg.userId == 0 }.distinctBy { it.userPkg.packageName }
    }

    val filtered = remember(userZeroApps, statuses, selected, query, filterTab, showSystem) {
        val q = query.trim().lowercase()
        userZeroApps
            .asSequence()
            .filter { app ->
                val pkg = app.userPkg.packageName
                val st = statuses[pkg]
                val passSystem = showSystem || !app.isSystem || pkg in selected
                val passQuery = q.isEmpty() || app.label.lowercase().contains(q) || pkg.lowercase().contains(q)
                val passFilter = when (filterTab) {
                    1 -> st == null || !st.isOptimized
                    2 -> st != null && st.isOptimized
                    3 -> (st?.oatBytes ?: 0L) >= 20L * 1024L * 1024L
                    else -> true
                }
                passSystem && passQuery && passFilter
            }
            .sortedWith(
                compareByDescending<ManagedAppInfo> { it.userPkg.packageName in selected }
                    .thenByDescending { if (filterTab == 3) (statuses[it.userPkg.packageName]?.oatBytes ?: 0L) else 0L }
                    .thenBy { it.label.lowercase() }
            )
            .toList()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("选择要优化的应用", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (loadingStatuses) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    } else {
                        IconButton(onClick = onRefreshStatuses, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "刷新编译状态", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            NoctisSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "搜索应用名或包名（已选 ${selected.size}）"
            )

            NoctisUniformChipGrid(
                items = listOf(
                    UniformChipItem("全部", selected = filterTab == 0) { filterTab = 0 },
                    UniformChipItem("未优化", selected = filterTab == 1, accent = ext.amber) { filterTab = 1 },
                    UniformChipItem("已优化", selected = filterTab == 2, accent = ext.emerald) { filterTab = 2 },
                    UniformChipItem("大产物≥20M", selected = filterTab == 3) { filterTab = 3 }
                ),
                columns = 4,
                itemHeight = 32.dp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = showSystem,
                        onClick = { showSystem = !showSystem },
                        label = { Text("含系统应用", style = MaterialTheme.typography.labelSmall) }
                    )
                    if (freezePkgs.isNotEmpty()) {
                        FilterChip(
                            selected = freezePkgs.all { it in selected },
                            onClick = {
                                updateSelection(
                                    if (freezePkgs.all { it in selected }) selected - freezePkgs else selected + freezePkgs
                                )
                            },
                            label = { Text("冻结名单", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                if (selected.isNotEmpty()) {
                    TextButton(
                        onClick = { updateSelection(emptySet()) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("全清", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.userPkg.packageName }) { app ->
                    val pkg = app.userPkg.packageName
                    val checked = pkg in selected
                    val st = statuses[pkg]
                    val (badgeText, badgeColor) = artStatusBadge(st, ext)
                    NoctisCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 14.dp,
                        containerColor = if (checked) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
                        onClick = {
                            updateSelection(if (checked) selected - pkg else selected + pkg)
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconImage(pkg, app.label, app.isFrozen, size = 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    NoctisPillBadge(badgeText, badgeColor)
                                }
                                val detail = buildString {
                                    if (st != null && st.oatBytes >= 0L) {
                                        append("产物 ${MemoryOptPolicy.formatOatSize(st.oatBytes)} · ")
                                    }
                                    append(pkg)
                                }
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Checkbox(checked = checked, onCheckedChange = null)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        updateSelection(snapshotBeforeEdit)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("撤销改动")
                }
                Button(
                    onClick = { onConfirm(selected) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("完成 (${selected.size})")
                }
            }
        }
    }
}

@Composable
private fun ArtCompileResultRow(
    item: ArtCompileResult,
    appLabel: String
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val (badgeText, badgeColor) = when {
        !item.ok -> "失败" to ext.rose
        item.skipped -> "已跳过" to ext.amber
        else -> "已编译" to ext.emerald
    }
    val filterLine = buildString {
        if (item.beforeFilter.isNotBlank() && item.afterFilter.isNotBlank()) {
            append("${item.beforeFilter} → ${item.afterFilter}")
        } else if (item.afterFilter.isNotBlank()) {
            append(item.afterFilter)
        } else {
            append(item.mode)
        }
        append(" · 耗时 ${MemoryOptPolicy.formatElapsedSec(item.elapsedMs)}")
        if (item.channel.isNotBlank()) {
            append(" · ${item.channel}")
        }
    }
    val sizeLine = when {
        !item.ok -> item.detail.ifBlank { "编译失败" }
        item.skipped -> item.detail.ifBlank { "系统判定已是最新（开启「强制重编」可刷新）" }
        item.beforeOatBytes >= 0L && item.afterOatBytes >= 0L -> {
            val beforeStr = MemoryOptPolicy.formatOatSize(item.beforeOatBytes)
            val afterStr = MemoryOptPolicy.formatOatSize(item.afterOatBytes)
            val deltaStr = MemoryOptPolicy.formatOatDelta(item.oatDeltaBytes)
            "编译产物：$beforeStr → $afterStr（$deltaStr）"
        }
        else -> item.detail
    }
    val extraHintLine = if (
        item.ok && !item.skipped &&
        item.afterFilter.isNotBlank() &&
        !item.afterFilter.equals(item.mode, ignoreCase = true) &&
        item.detail.isNotBlank() &&
        item.detail != sizeLine
    ) item.detail else ""
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(cs.surfaceVariant.copy(alpha = 0.42f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconImage(item.packageName, appLabel, false, size = 34.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = appLabel,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                NoctisPillBadge(badgeText, badgeColor)
            }
            Text(
                text = filterLine,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (sizeLine.isNotBlank()) {
                Text(
                    text = sizeLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = when {
                        !item.ok -> ext.rose
                        item.skipped -> ext.amber
                        item.oatDeltaBytes < -16L * 1024L -> ext.emerald
                        else -> cs.onSurfaceVariant
                    },
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (extraHintLine.isNotBlank()) {
                Text(
                    text = extraHintLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.amber,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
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
