package io.github.noctis.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.model.ArtAppStatus
import io.github.noctis.model.ArtCompileMode
import io.github.noctis.model.ArtCompileResult
import io.github.noctis.model.MemoryOptPolicy
import io.github.noctis.model.ParasiticChildEntry
import io.github.noctis.model.ZramTuningPreset
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisActionRow
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisMotion
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.NoctisUniformChipGrid
import io.github.noctis.ui.theme.UniformChipItem
import kotlinx.coroutines.delay

private enum class ArtFilterTab {
    ALL,
    SELECTED,
    UNOPTIMIZED,
    OPTIMIZED,
    LARGE_OAT,
    FREEZE_LIST
}

/**
 * Streamlined App-List-First Memory & ART Optimizer workspace (matches FreezeScreen conventions):
 * - Top bar switches directly between 「编译」(ART App List) and 「内存」(Live RAM / Trim / Parasitic Children)
 * - Secondary automation toggles, Freezer, ZRAM sysctl & storage maintenance sit cleanly in the top-right ⚙️ sheet
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryOptimizerScreen(
    state: MainUiState,
    vm: MainViewModel,
    activeTab: Int = 0,
    showToolsSheet: Boolean = false,
    onDismissToolsSheet: () -> Unit = {}
) {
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

    AnimatedContent(
        targetState = activeTab,
        transitionSpec = {
            val dur = NoctisMotion.TAB_SLIDE_MS
            val ease = NoctisMotion.NonlinearEasing
            val movingRight = targetState >= initialState
            val enterSign = if (movingRight) 1 else -1
            (fadeIn(tween(dur, easing = ease)) +
                slideInHorizontally(tween(dur, easing = ease)) { (it / 5) * enterSign })
                .togetherWith(
                    fadeOut(tween(dur, easing = ease)) +
                        slideOutHorizontally(tween(dur, easing = ease)) { -(it / 5) * enterSign }
                )
        },
        label = "memory_hub_tab_transition"
    ) { tab ->
        if (tab == 0) {
            ArtCompileAppListTab(state = state, vm = vm)
        } else {
            LiveMemoryAndChildrenTab(state = state, vm = vm)
        }
    }

    if (showToolsSheet) {
        MemoryToolsAndTuningSheet(
            state = state,
            vm = vm,
            onDismiss = onDismissToolsSheet
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ArtCompileAppListTab(
    state: MainUiState,
    vm: MainViewModel
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val bottomInset = LocalNoctisBottomInset.current
    val cfg = state.config
    val dex = state.artCompileProgress
    val artStatuses = state.artAppStatuses
    val selectedPkgs = state.artSelectedPackages
    val selectedMode = state.artSelectedMode
    val forceRecompile = state.artForceCompile

    var query by remember { mutableStateOf("") }
    var filterTab by remember { mutableStateOf(ArtFilterTab.ALL) }
    var showSystem by remember { mutableStateOf(false) }
    var showFilterMenu by remember { mutableStateOf(false) }
    var isPullRefreshing by remember { mutableStateOf(false) }
    var singleActionApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
    var dismissBannerSummary by remember(dex.summary) { mutableStateOf(false) }

    LaunchedEffect(state.loadingArtStatuses, state.loadingMemOpt) {
        if (!state.loadingArtStatuses && !state.loadingMemOpt && isPullRefreshing) {
            delay(180)
            isPullRefreshing = false
        }
    }

    val freezePkgSet = remember(cfg.smartFreezePkgs) {
        cfg.smartFreezePkgs.map { it.packageName }.toSet()
    }
    val userZeroApps = remember(state.apps) {
        state.apps.filter { it.userPkg.userId == 0 }.distinctBy { it.userPkg.packageName }
    }
    val appLabelByPkg = remember(userZeroApps) {
        userZeroApps.associate { it.userPkg.packageName to it.label }
    }
    val latestResultByPkg = remember(dex.results) {
        dex.results.associateBy { it.packageName }
    }

    // Keep row order stable while tapping checkboxes so items never jump under the user's finger
    var pinnedOrderSet by remember(filterTab, showSystem) { mutableStateOf(selectedPkgs) }
    LaunchedEffect(state.loading) {
        if (!state.loading && pinnedOrderSet.isEmpty() && selectedPkgs.isNotEmpty()) {
            pinnedOrderSet = selectedPkgs
        }
    }

    val visibleBaseApps = remember(userZeroApps, showSystem, selectedPkgs, pinnedOrderSet) {
        userZeroApps.filter { app ->
            val pkg = app.userPkg.packageName
            showSystem || !app.isSystem || pkg in selectedPkgs || pkg in pinnedOrderSet
        }
    }
    val optimizedCount = remember(visibleBaseApps, artStatuses) {
        visibleBaseApps.count { artStatuses[it.userPkg.packageName]?.isOptimized == true }
    }
    val unoptimizedCount = remember(visibleBaseApps, artStatuses) {
        visibleBaseApps.count { st ->
            val s = artStatuses[st.userPkg.packageName]
            s != null && s.compilerFilter.isNotBlank() && !s.isOptimized
        }
    }

    val filtered = remember(
        visibleBaseApps,
        artStatuses,
        selectedPkgs,
        pinnedOrderSet,
        freezePkgSet,
        query,
        filterTab
    ) {
        val q = query.trim().lowercase()
        visibleBaseApps
            .asSequence()
            .filter { app ->
                val pkg = app.userPkg.packageName
                val st = artStatuses[pkg]
                when (filterTab) {
                    ArtFilterTab.ALL -> true
                    ArtFilterTab.SELECTED -> pkg in selectedPkgs
                    ArtFilterTab.UNOPTIMIZED -> st == null || !st.isOptimized
                    ArtFilterTab.OPTIMIZED -> st != null && st.isOptimized
                    ArtFilterTab.LARGE_OAT -> (st?.oatBytes ?: 0L) >= 20L * 1024L * 1024L
                    ArtFilterTab.FREEZE_LIST -> pkg in freezePkgSet
                }
            }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
            .sortedWith(
                compareByDescending<ManagedAppInfo> { it.userPkg.packageName in pinnedOrderSet }
                    .thenByDescending {
                        if (filterTab == ArtFilterTab.LARGE_OAT) (artStatuses[it.userPkg.packageName]?.oatBytes ?: 0L) else 0L
                    }
                    .thenBy { it.label.lowercase() }
            )
            .toList()
    }

    val hasActiveFilter = filterTab != ArtFilterTab.ALL || showSystem
    val sortedSelectedPkgs = remember(selectedPkgs, appLabelByPkg) {
        selectedPkgs.sortedBy { (appLabelByPkg[it] ?: it).lowercase() }
    }
    val modeOptions = remember {
        listOf(
            ArtCompileMode.SPEED_PROFILE to "常用加速",
            ArtCompileMode.SPEED to "全量提速",
            ArtCompileMode.SPACE_PROFILE to "低频瘦身",
            ArtCompileMode.VERIFY to "省空间"
        )
    }
    val activeModeLabel = modeOptions.firstOrNull { it.first == selectedMode }?.second ?: "常用加速"

    Box(modifier = Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = isPullRefreshing,
            onRefresh = {
                isPullRefreshing = true
                vm.refreshMemoryOptSnapshot()
            },
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = bottomInset + 132.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 1. Compact Search + Filter Funnel + Slim Status Line (identical to FreezeScreen)
                item(key = "art_controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NoctisSearchBar(
                                query = query,
                                onQueryChange = { query = it },
                                placeholder = "搜索应用（共 ${filtered.size}）",
                                modifier = Modifier.weight(1f)
                            )
                            Box {
                                Surface(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { showFilterMenu = true },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (hasActiveFilter) {
                                        cs.primaryContainer
                                    } else {
                                        cs.surfaceContainerHigh
                                    },
                                    border = BorderStroke(
                                        0.7.dp,
                                        if (hasActiveFilter) cs.primary.copy(alpha = 0.45f) else ext.cardBorder
                                    )
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.FilterList,
                                            contentDescription = "筛选列表",
                                            tint = if (hasActiveFilter) cs.primary else cs.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        if (hasActiveFilter) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(8.dp)
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(cs.primary)
                                            )
                                        }
                                    }
                                }

                                DropdownMenu(
                                    expanded = showFilterMenu,
                                    onDismissRequest = { showFilterMenu = false },
                                    containerColor = cs.surfaceContainerHigh,
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .width(248.dp)
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            "筛选范围",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = cs.onSurfaceVariant
                                        )
                                        NoctisUniformChipGrid(
                                            items = listOf(
                                                ArtFilterTab.ALL to "全部",
                                                ArtFilterTab.SELECTED to "已选 ${selectedPkgs.size}",
                                                ArtFilterTab.UNOPTIMIZED to "未优化",
                                                ArtFilterTab.OPTIMIZED to "已优化",
                                                ArtFilterTab.LARGE_OAT to "大产物≥20M",
                                                ArtFilterTab.FREEZE_LIST to "冻结名单"
                                            ).map { (tab, label) ->
                                                UniformChipItem(
                                                    label = label,
                                                    selected = filterTab == tab,
                                                    onClick = { filterTab = tab }
                                                )
                                            },
                                            columns = 2,
                                            itemHeight = 34.dp,
                                            spacing = 6.dp
                                        )
                                        NoctisDivider()
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { showSystem = !showSystem }
                                                .padding(vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("显示系统应用", style = MaterialTheme.typography.bodyMedium)
                                            Switch(checked = showSystem, onCheckedChange = { showSystem = it })
                                        }
                                        if (freezePkgSet.isNotEmpty() || selectedPkgs.isNotEmpty()) {
                                            NoctisDivider()
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                if (freezePkgSet.isNotEmpty()) {
                                                    TextButton(
                                                        onClick = {
                                                            vm.setArtSelectedPackages(freezePkgSet)
                                                            pinnedOrderSet = freezePkgSet
                                                            showFilterMenu = false
                                                        },
                                                        enabled = !dex.running,
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                                    ) {
                                                        Text("选中冻结名单", style = MaterialTheme.typography.labelMedium)
                                                    }
                                                }
                                                if (selectedPkgs.isNotEmpty()) {
                                                    TextButton(
                                                        onClick = {
                                                            vm.setArtSelectedPackages(emptySet())
                                                            pinnedOrderSet = emptySet()
                                                            showFilterMenu = false
                                                        },
                                                        enabled = !dex.running,
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                                    ) {
                                                        Text("清空已选", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (state.loadingArtStatuses) {
                                    CircularProgressIndicator(modifier = Modifier.size(11.dp), strokeWidth = 1.6.dp)
                                }
                                Text(
                                    text = if (state.loadingArtStatuses && artStatuses.isEmpty()) {
                                        "正在读取各应用 ART 编译状态..."
                                    } else {
                                        "已优化 $optimizedCount · 未优化 $unoptimizedCount" +
                                            if (selectedPkgs.isNotEmpty()) " · 已选 ${selectedPkgs.size}" else ""
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = cs.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (hasActiveFilter) {
                                    Text(
                                        text = "重置筛选",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                filterTab = ArtFilterTab.ALL
                                                showSystem = false
                                            }
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                                if (selectedPkgs.isNotEmpty() && !dex.running) {
                                    Text(
                                        text = "清空已选",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                vm.setArtSelectedPackages(emptySet())
                                                pinnedOrderSet = emptySet()
                                            }
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Live Progress / Result Summary Banner (only shown when active or just completed)
                if (dex.running || (dex.summary.isNotBlank() && !dismissBannerSummary)) {
                    item(key = "art_progress_banner") {
                        NoctisCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 14.dp,
                            containerColor = cs.surfaceContainerHigh
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (dex.running) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "正在编译 (${dex.done}/${dex.total})：${appLabelByPkg[dex.currentPkg] ?: dex.currentPkg}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "停止",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = ext.rose,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable { vm.cancelArtCompileBatch() }
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = {
                                            if (dex.total > 0) (dex.done.toFloat() / dex.total).coerceIn(0f, 1f) else 0f
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(3.dp)),
                                        strokeCap = StrokeCap.Round
                                    )
                                } else {
                                    val summaryColor = when {
                                        dex.total > 0 && dex.failedCount == dex.total -> ext.rose
                                        dex.total > 0 && (dex.failedCount > 0 || dex.performedCount == 0) -> ext.amber
                                        else -> ext.emerald
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = dex.summary,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = summaryColor,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { dismissBannerSummary = true },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.Close,
                                                contentDescription = "关闭提示",
                                                tint = cs.onSurfaceVariant,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Direct High-Density App List (matches FreezeScreen row ergonomics)
                if (filtered.isEmpty()) {
                    item(key = "art_empty") {
                        NoctisEmptyState(
                            title = "没有匹配的应用",
                            subtitle = "尝试清空搜索词或切换筛选范围",
                            icon = Icons.Outlined.Speed
                        )
                    }
                } else {
                    items(filtered, key = { it.userPkg.packageName }) { app ->
                        val pkg = app.userPkg.packageName
                        val isSelected = pkg in selectedPkgs
                        val status = artStatuses[pkg]
                        val compileRes = latestResultByPkg[pkg]
                        val isCurrentCompiling = dex.running && dex.currentPkg == pkg
                        ArtAppListRow(
                            app = app,
                            status = status,
                            compileResult = compileRes,
                            isSelected = isSelected,
                            isCompiling = isCurrentCompiling,
                            enabled = !dex.running,
                            onToggle = {
                                val next = if (isSelected) selectedPkgs - pkg else selectedPkgs + pkg
                                vm.setArtSelectedPackages(next)
                            },
                            onOpenSingleAction = { singleActionApp = app }
                        )
                    }
                }
            }
        }

        // 4. Docked Bottom Mode & Compile Action Bar (always reachable with one thumb)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            color = cs.surfaceContainerLow,
            tonalElevation = 3.dp,
            border = BorderStroke(0.6.dp, ext.cardBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomInset + 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NoctisUniformChipGrid(
                    items = modeOptions.map { (mode, label) ->
                        UniformChipItem(
                            label = label,
                            selected = selectedMode == mode,
                            onClick = { vm.setArtSelectedMode(mode) }
                        )
                    },
                    columns = 4,
                    itemHeight = 32.dp,
                    spacing = 6.dp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = forceRecompile,
                        enabled = !dex.running,
                        onClick = { vm.setArtForceCompile(!forceRecompile) },
                        label = {
                            Text(
                                text = "强制 -f",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    )
                    if (dex.running) {
                        FilledTonalButton(
                            onClick = { vm.cancelArtCompileBatch() },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ext.rose.copy(alpha = 0.14f),
                                contentColor = ext.rose
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        ) {
                            Text("停止编译 (${dex.done}/${dex.total})", maxLines = 1)
                        }
                    } else {
                        Button(
                            onClick = {
                                dismissBannerSummary = false
                                vm.runArtCompileBatch(sortedSelectedPkgs, selectedMode, force = forceRecompile)
                            },
                            enabled = selectedPkgs.isNotEmpty() && state.hasBackend,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        ) {
                            Text(
                                text = if (selectedPkgs.isEmpty()) {
                                    "勾选上方应用后开始编译"
                                } else {
                                    "开始$activeModeLabel (${selectedPkgs.size})"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    // Single-app quick compile sheet (tapping ⋮ on any app row)
    singleActionApp?.let { target ->
        val pkg = target.userPkg.packageName
        val st = artStatuses[pkg]
        SingleAppArtActionSheet(
            app = target,
            status = st,
            forceRecompile = forceRecompile,
            onDismiss = { singleActionApp = null },
            onRunMode = { mode ->
                singleActionApp = null
                dismissBannerSummary = false
                vm.runArtCompileBatch(listOf(pkg), mode, force = forceRecompile)
            }
        )
    }
}

@Composable
private fun ArtAppListRow(
    app: ManagedAppInfo,
    status: ArtAppStatus?,
    compileResult: ArtCompileResult?,
    isSelected: Boolean,
    isCompiling: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onOpenSingleAction: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val pkg = app.userPkg.packageName
    val (badgeText, badgeColor) = artStatusBadge(status, ext)

    NoctisCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        containerColor = if (isSelected) cs.surfaceContainer else cs.surfaceContainerLow,
        onClick = if (enabled) onToggle else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconImage(pkg, app.label, app.isFrozen, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isCompiling) {
                        CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.8.dp)
                    } else {
                        NoctisPillBadge(badgeText, badgeColor)
                    }
                }

                // Inline real-time status OR just-finished compile delta right inside the row
                if (compileResult != null) {
                    val resultLine = buildString {
                        if (!compileResult.ok) {
                            append("失败：")
                            append(compileResult.detail.ifBlank { "编译失败" })
                        } else if (compileResult.skipped) {
                            append("已跳过 · ")
                            append(compileResult.detail.ifBlank { "已是最新" })
                        } else {
                            if (compileResult.beforeFilter.isNotBlank() && compileResult.afterFilter.isNotBlank()) {
                                append("${compileResult.beforeFilter} → ${compileResult.afterFilter}")
                            } else if (compileResult.afterFilter.isNotBlank()) {
                                append(compileResult.afterFilter)
                            }
                            if (compileResult.beforeOatBytes >= 0L && compileResult.afterOatBytes >= 0L) {
                                append(" · ")
                                append(MemoryOptPolicy.formatOatSize(compileResult.afterOatBytes))
                                append("（${MemoryOptPolicy.formatOatDelta(compileResult.oatDeltaBytes)}）")
                            }
                            append(" · ${MemoryOptPolicy.formatElapsedSec(compileResult.elapsedMs)}")
                        }
                    }
                    val resultColor = when {
                        !compileResult.ok -> ext.rose
                        compileResult.skipped -> ext.amber
                        compileResult.afterFilter.isNotBlank() &&
                            !compileResult.afterFilter.equals(compileResult.mode, ignoreCase = true) -> ext.amber
                        else -> ext.emerald
                    }
                    Text(
                        text = resultLine,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = resultColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    val meta = buildString {
                        if (status != null && status.compilerFilter.isNotBlank()) {
                            append(status.compilerFilter)
                        } else {
                            append("等待检测")
                        }
                        if (status != null && status.oatBytes >= 0L) {
                            append(" · 产物 ${MemoryOptPolicy.formatOatSize(status.oatBytes)}")
                        }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = onOpenSingleAction,
                enabled = enabled,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    Icons.Outlined.MoreVert,
                    contentDescription = "单项编译",
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Checkbox(
                checked = isSelected,
                onCheckedChange = null,
                modifier = Modifier.padding(end = 4.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SingleAppArtActionSheet(
    app: ManagedAppInfo,
    status: ArtAppStatus?,
    forceRecompile: Boolean,
    onDismiss: () -> Unit,
    onRunMode: (ArtCompileMode) -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val (badgeText, badgeColor) = artStatusBadge(status, ext)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        NoctisPillBadge(badgeText, badgeColor)
                    }
                    Text(
                        text = buildString {
                            append(app.userPkg.packageName)
                            if (status != null && status.oatBytes >= 0L) {
                                append(" · ${MemoryOptPolicy.formatOatSize(status.oatBytes)}")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                Column {
                    NoctisActionRow(
                        title = "常用加速（speed-profile）",
                        subtitle = "按运行热点编译 · 推荐高频主力应用",
                        icon = Icons.Outlined.Bolt,
                        iconTint = ext.frost,
                        onClick = { onRunMode(ArtCompileMode.SPEED_PROFILE) }
                    )
                    NoctisDivider(insetStart = 56.dp)
                    NoctisActionRow(
                        title = "全量提速（speed）",
                        subtitle = "全量机器码 · 刚装或刚更新的大应用提速明显",
                        icon = Icons.Outlined.Speed,
                        iconTint = ext.emerald,
                        onClick = { onRunMode(ArtCompileMode.SPEED) }
                    )
                    NoctisDivider(insetStart = 56.dp)
                    NoctisActionRow(
                        title = "低频瘦身（space-profile）",
                        subtitle = "紧凑编译 · 减小 .odex 体积与内存映射",
                        icon = Icons.Outlined.Compress,
                        iconTint = ext.violet,
                        onClick = { onRunMode(ArtCompileMode.SPACE_PROFILE) }
                    )
                    NoctisDivider(insetStart = 56.dp)
                    NoctisActionRow(
                        title = "极致省空间（verify）",
                        subtitle = "清除机器码仅校验 · 释放最多存储与代码页占用",
                        icon = Icons.Outlined.Storage,
                        iconTint = ext.amber,
                        onClick = { onRunMode(ArtCompileMode.VERIFY) }
                    )
                }
            }

            Text(
                text = if (forceRecompile) "当前已开启强制重编 (-f)，点击后立即重新执行 dex2oat"
                else "未开启强制重编，降级模式会自动执行，同级模式可能被系统跳过",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveMemoryAndChildrenTab(
    state: MainUiState,
    vm: MainViewModel
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val bottomInset = LocalNoctisBottomInset.current
    val snap = state.memOptSnapshot
    val trimRes = state.lastGentleTrimResult
    val childRes = state.lastChildCleanResult
    val tuning = state.systemTuning
    val storageRes = state.lastStorageMaintenance

    var isPullRefreshing by remember { mutableStateOf(false) }
    val appLabelByPkg = remember(state.apps) {
        state.apps.associate { it.userPkg.packageName to it.label }
    }

    LaunchedEffect(state.loadingMemOpt, state.busy) {
        if (!state.loadingMemOpt && !state.busy && isPullRefreshing) {
            delay(180)
            isPullRefreshing = false
        }
    }

    PullToRefreshBox(
        isRefreshing = isPullRefreshing,
        onRefresh = {
            isPullRefreshing = true
            vm.refreshMemoryOptSnapshot()
        },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = bottomInset + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Compact Live RAM + ZRAM Card
            item(key = "mem_telemetry") {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.Memory, null, tint = ext.frost, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (snap.memTotalMb > 0) "可用 ${snap.memAvailMb} MB / ${snap.memTotalMb} MB" else "下拉刷新读取内存状态",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            NoctisPillBadge(
                                if (snap.cachedCompactorAvailable) "ZRAM 压缩就绪" else "trimMemory 通道",
                                if (snap.cachedCompactorAvailable) ext.emerald else ext.frost
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("物理内存", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                Text(
                                    "${snap.memUsedMb} MB (${snap.memUsedPct}%)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (snap.memUsedPct / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = if (snap.memUsedPct >= 85) ext.amber else ext.frost,
                                trackColor = ext.cardBorder,
                                strokeCap = StrokeCap.Round
                            )
                        }

                        if (snap.swapTotalMb > 0) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("ZRAM 压缩页", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                    Text(
                                        "${snap.swapUsedMb} / ${snap.swapTotalMb} MB (${snap.swapUsedPct}%)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { (snap.swapUsedPct / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = ext.violet,
                                    trackColor = ext.cardBorder,
                                    strokeCap = StrokeCap.Round
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { vm.runGentleMemoryTrim() },
                                enabled = !state.busy && state.hasBackend,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Compress, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("温和瘦身", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = { vm.cleanParasiticChildren(null) },
                                enabled = !state.busy && snap.parasiticChildren.isNotEmpty() && state.hasBackend,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.CleaningServices, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("清子进程 (${snap.parasiticChildren.size})", maxLines = 1)
                            }
                        }

                        if (trimRes != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ext.emerald.copy(alpha = 0.10f))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.CheckCircle, null, tint = ext.emerald, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    buildString {
                                        append("瘦身：整理 ${trimRes.trimmedCount} 进程")
                                        if (trimRes.compactedCount > 0) append(" · ZRAM ${trimRes.compactedCount}")
                                        append(" · 可用 +${trimRes.freedMb} MB")
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = cs.onSurface
                                )
                            }
                        }
                        if (childRes != null && childRes.killedCount > 0) {
                            Text(
                                "已清理 ${childRes.killedCount} 个寄生子进程，可用内存 +${childRes.freedMb} MB",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.emerald
                            )
                        }
                    }
                }
            }

            // 2. Quick Storage Maintenance Strip
            item(key = "mem_storage_strip") {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("存储维护", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            if (tuning.dataTotalMb > 0L) {
                                Text(
                                    text = "可用 %.1f / %.0f GB".format(tuning.dataFreeMb / 1024.0, tuning.dataTotalMb / 1024.0),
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
                                Icon(Icons.Outlined.CleaningServices, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("安全清缓存", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { vm.runFsTrim() },
                                enabled = !state.busy && state.hasBackend,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Storage, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("闪存 TRIM", maxLines = 1)
                            }
                        }
                        if (storageRes != null) {
                            Text(
                                text = storageRes.detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (storageRes.ok) ext.emerald else ext.rose
                            )
                        }
                    }
                }
            }

            // 3. Parasitic Child Processes List (App-List Style)
            item(key = "child_header") {
                NoctisSectionHeader(
                    if (snap.parasiticChildren.isEmpty()) "后台寄生子进程"
                    else "后台寄生子进程（${snap.parasiticChildren.size} 个 · 约 ${snap.parasiticTotalMb} MB）"
                )
            }

            if (snap.parasiticChildren.isEmpty()) {
                item(key = "child_empty") {
                    NoctisEmptyState(
                        title = "当前无闲置寄生子进程",
                        subtitle = "仅回收 :appbrand / :tools / :push 等闲置子进程，点击右上角 ⚙️ 可开启锁屏自动瘦身与内核调优",
                        icon = Icons.Outlined.CleaningServices
                    )
                }
            } else {
                items(snap.parasiticChildren, key = { "${it.pid}_${it.processName}" }) { entry ->
                    ParasiticChildAppRow(
                        entry = entry,
                        appLabel = appLabelByPkg[entry.packageName] ?: entry.packageName,
                        enabled = !state.busy,
                        onClean = { vm.cleanParasiticChildren(entry.processName) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ParasiticChildAppRow(
    entry: ParasiticChildEntry,
    appLabel: String,
    enabled: Boolean,
    onClean: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val suffix = entry.processName.substringAfter(':', "")

    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconImage(entry.packageName, appLabel, false, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = appLabel,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    NoctisPillBadge(entry.category, ext.amber)
                }
                Text(
                    text = (if (suffix.isNotBlank()) ":$suffix · " else "") + "约 ${entry.pssMb} MB · PID ${entry.pid}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onClean, enabled = enabled, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = "清理子进程",
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemoryToolsAndTuningSheet(
    state: MainUiState,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val cfg = state.config
    val tuning = state.systemTuning
    val dex = state.artCompileProgress
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "内存与底层调优设置",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            // 1. Screen-off Automation
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                Column {
                    NoctisSwitchRow(
                        title = "锁屏后自动温和瘦身",
                        subtitle = "息屏 ${cfg.memAutoTrimDelaySeconds} 秒后自动释放后台缓存并压入 ZRAM",
                        checked = cfg.memAutoTrimOnScreenOff,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(memAutoTrimOnScreenOff = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow(
                        title = "锁屏后自动清理寄生子进程",
                        subtitle = "仅清理非前台、非白名单的小程序与推送子进程",
                        checked = cfg.memAutoCleanChildOnScreenOff,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(memAutoCleanChildOnScreenOff = v) } }
                    )
                }
            }

            // 2. Native Kernel Freezer + Background ART Maintenance (100% system_server, no Root)
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                                text = "系统级 cgroup 冻结缓存进程，切回秒开且零耗电（免 Root）",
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

                    OutlinedButton(
                        onClick = {
                            vm.runBackgroundDexOpt()
                            onDismiss()
                        },
                        enabled = !dex.running && !state.busy && state.hasBackend,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Speed, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("立即启动系统 ART 后台整理（全机）")
                    }
                }
            }

            // 3. Kernel ZRAM / VM Tuning (honest Root badge)
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                            NoctisPillBadge(
                                if (state.rootAvailable) "Root 就绪" else "需 Root 授权",
                                if (state.rootAvailable) ext.emerald else ext.amber
                            )
                        }
                    }
                    val vmInfo = buildString {
                        append("swappiness=")
                        append(if (tuning.swappiness >= 0) tuning.swappiness else "--")
                        append(" · page-cluster=")
                        append(if (tuning.pageCluster >= 0) tuning.pageCluster else "--")
                        if (tuning.watermarkScaleFactor >= 0) append(" · watermark=${tuning.watermarkScaleFactor}")
                    }
                    Text(
                        text = if (state.rootAvailable) {
                            "当前内核值：$vmInfo（重启自动还原，无风险）"
                        } else {
                            "当前内核值：$vmInfo · 仅此项写 /proc/sys/vm 需为 Noctis 授权 Root；其余所有功能均免 Root 运行"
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
