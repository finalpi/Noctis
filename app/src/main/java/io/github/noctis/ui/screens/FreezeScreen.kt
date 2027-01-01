package io.github.noctis.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import io.github.noctis.R
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.UserPkg
import io.github.noctis.proxy.ProxyApkBuilder
import io.github.noctis.proxy.ProxyBadgePosition
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.FreezeDrawerActivity
import io.github.noctis.ui.FreezeModeSwitchAction
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisActionRow
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisInlineOptionRow
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSegmentedControl
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.NoctisUniformChipGrid
import io.github.noctis.ui.theme.UniformChipItem
import kotlinx.coroutines.delay

private enum class FreezeFilterTab {
    ALL,
    SELECTED,
    WITH_PROXY,
    DUAL_USER
}

/**
 * Streamlined Smart Freeze workspace:
 * - Single clean Search + Filter Funnel row (filter tabs & system apps tucked cleanly into the funnel menu)
 * - Drawer, Batch Proxy Manager, Groups/Deps & Freeze Strategy neatly tucked into top-bar Tools sheet
 * - Immediate high-density app list right from the top of the screen
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FreezeScreen(
    state: MainUiState,
    vm: MainViewModel,
    showToolsSheet: Boolean = false,
    onDismissToolsSheet: () -> Unit = {}
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val cfg = state.config
    var query by remember { mutableStateOf("") }
    var filterTab by remember { mutableStateOf(FreezeFilterTab.ALL) }
    var showSystem by remember { mutableStateOf(false) }
    var showFilterMenu by remember { mutableStateOf(false) }
    var isPullRefreshing by remember { mutableStateOf(false) }

    var showStrategySheet by remember { mutableStateOf(false) }
    var pendingModeSwitch by remember { mutableStateOf<FreezeMethod?>(null) }
    var showProxyManagerSheet by remember { mutableStateOf(false) }
    var showGroupsDepsSheet by remember { mutableStateOf(false) }
    var depInitApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
    var actionSheetApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
    var proxyTargetApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
    var proxyBadgePos by remember { mutableStateOf(ProxyBadgePosition.BOTTOM_RIGHT) }
    var appendProxySuffix by remember { mutableStateOf(false) }

    LaunchedEffect(state.loading, state.busy) {
        if (!state.loading && !state.busy && isPullRefreshing) {
            delay(200)
            isPullRefreshing = false
        }
    }

    val freezeSet = cfg.smartFreezePkgs
    val proxyByTarget = remember(state.installedProxyApps) {
        state.installedProxyApps.associateBy { it.target }
    }
    var pinnedOrderSet by remember(filterTab, showSystem) { mutableStateOf(freezeSet) }
    LaunchedEffect(state.loading) {
        if (!state.loading && pinnedOrderSet.isEmpty() && freezeSet.isNotEmpty()) {
            pinnedOrderSet = freezeSet
        }
    }
    val activeFreezeCount = remember(state.apps, freezeSet) {
        state.apps.count { it.userPkg in freezeSet && !it.isFrozen }
    }
    val frozenCount = (freezeSet.size - activeFreezeCount).coerceAtLeast(0)
    val filtered = remember(state.apps, pinnedOrderSet, freezeSet, proxyByTarget, query, filterTab, showSystem) {
        val q = query.trim().lowercase()
        state.apps
            .asSequence()
            .filter { showSystem || !it.isSystem || it.userPkg in freezeSet || it.userPkg in pinnedOrderSet }
            .filter {
                when (filterTab) {
                    FreezeFilterTab.ALL -> true
                    FreezeFilterTab.SELECTED -> it.userPkg in freezeSet
                    FreezeFilterTab.WITH_PROXY -> it.userPkg in proxyByTarget
                    FreezeFilterTab.DUAL_USER -> it.userPkg.userId != 0
                }
            }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
            .sortedWith(
                compareByDescending<ManagedAppInfo> { it.userPkg in pinnedOrderSet }
                    .thenBy { it.isFrozen }
                    .thenBy { it.userPkg.userId }
                    .thenBy { it.label.lowercase() }
            )
            .toList()
    }

    val hasActiveFilter = filterTab != FreezeFilterTab.ALL || showSystem
    val modeTxt = if (cfg.freezeMethod == FreezeMethod.SUSPEND) "挂起" else "停用"
    val screenOffTxt = if (cfg.smartFreezeScreenOffEnabled) {
        if (cfg.smartFreezeDelaySeconds == 0) "熄屏即冻" else "熄屏 ${cfg.smartFreezeDelaySeconds}s"
    } else "手动"

    PullToRefreshBox(
        isRefreshing = isPullRefreshing,
        onRefresh = {
            isPullRefreshing = true
            vm.refreshAll()
        },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Single Compact Search + Filter Icon Row + Ultra-slim Status Line
            item(key = "freeze_controls") {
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
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = BorderStroke(
                                    0.7.dp,
                                    if (hasActiveFilter) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else ext.cardBorder
                                )
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.FilterList,
                                        contentDescription = "筛选列表",
                                        tint = if (hasActiveFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    if (hasActiveFilter) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(8.dp)
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                }
                            }

                            DropdownMenu(
                                expanded = showFilterMenu,
                                onDismissRequest = { showFilterMenu = false },
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .width(236.dp)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        "筛选范围",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    NoctisUniformChipGrid(
                                        items = listOf(
                                            FreezeFilterTab.ALL to "全部",
                                            FreezeFilterTab.SELECTED to "名单 ${freezeSet.size}",
                                            FreezeFilterTab.WITH_PROXY to "代理 ${state.installedProxyApps.size}",
                                            FreezeFilterTab.DUAL_USER to "双开"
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
                        Text(
                            text = "$screenOffTxt · $modeTxt · $frozenCount 已冻 / $activeFreezeCount 运行",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (hasActiveFilter) {
                            Text(
                                text = "重置筛选",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        filterTab = FreezeFilterTab.ALL
                                        showSystem = false
                                    }
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            // 3. Clean Single-Row App List
            if (filtered.isEmpty()) {
                item(key = "freeze_empty") {
                    NoctisEmptyState(
                        title = "没有匹配的应用",
                        subtitle = "尝试清空搜索词或切换上方筛选分类",
                        icon = Icons.Outlined.AcUnit
                    )
                }
            } else {
                items(filtered, key = { it.userPkg.toKey() }) { app ->
                    val inFreeze = app.userPkg in freezeSet
                    val installedProxy = proxyByTarget[app.userPkg]
                    NoctisCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(),
                        cornerRadius = 16.dp,
                        containerColor = if (inFreeze) {
                            MaterialTheme.colorScheme.surfaceContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        onClick = {
                            if (inFreeze || app.isFrozen) {
                                actionSheetApp = app
                            } else {
                                vm.toggleSmartFreeze(app.userPkg)
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 42.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                                    if (app.userPkg.userId != 0) NoctisPillBadge("双开${app.userPkg.userId}", ext.amber)
                                    if (app.isFrozen) {
                                        NoctisPillBadge(if (app.isSuspended) "已挂起" else "已冻结", ext.frost)
                                    } else if (app.isRunning) {
                                        NoctisPillBadge("运行中", ext.emerald)
                                    }
                                    if (installedProxy != null) NoctisPillBadge("代理", ext.violet)
                                    val depCount = cfg.freezeDependencies[app.userPkg]?.size ?: 0
                                    if (depCount > 0) NoctisPillBadge("依赖$depCount", ext.teal)
                                }
                                Text(
                                    text = if (installedProxy != null) "代理：${installedProxy.label} · ${app.userPkg.packageName}" else app.userPkg.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (inFreeze || app.isFrozen) {
                                IconButton(
                                    onClick = { actionSheetApp = app },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.MoreVert,
                                        contentDescription = "应用操作",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = inFreeze,
                                onCheckedChange = { vm.toggleSmartFreeze(app.userPkg) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Top-Bar Tools & Strategy Hub Sheet (controlled by MainActivity so switching tabs never re-opens it)
    if (showToolsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val depGrpCount = cfg.freezeDependencies.size + cfg.freezeGroups.size
        ModalBottomSheet(
            onDismissRequest = onDismissToolsSheet,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("冻结工具与策略", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    NoctisActionRow(
                        title = "打开冻结抽屉",
                        subtitle = "独立抽屉快捷解冻启动",
                        icon = Icons.Outlined.Apps,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = {
                            onDismissToolsSheet()
                            context.startActivity(Intent(context, FreezeDrawerActivity::class.java))
                        }
                    )
                    NoctisDivider(insetStart = 60.dp)
                    NoctisActionRow(
                        title = "独立代理应用管理",
                        subtitle = "Noctis Logo 下标 · 四角定位 · 多选批量创建",
                        trailingText = "${state.installedProxyApps.size} 个",
                        icon = Icons.AutoMirrored.Outlined.AddToHomeScreen,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = {
                            onDismissToolsSheet()
                            showProxyManagerSheet = true
                        }
                    )
                    NoctisDivider(insetStart = 60.dp)
                    NoctisActionRow(
                        title = "分组与依赖关系",
                        subtitle = "如打开 Morphe 自动先解冻 MicroG",
                        trailingText = if (depGrpCount > 0) "$depGrpCount 项" else null,
                        icon = Icons.Outlined.Link,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = {
                            onDismissToolsSheet()
                            depInitApp = null
                            showGroupsDepsSheet = true
                        }
                    )
                    NoctisDivider(insetStart = 60.dp)
                    NoctisActionRow(
                        title = "冻结与唤醒策略",
                        subtitle = "$screenOffTxt · ${modeTxt}模式",
                        icon = Icons.Outlined.Tune,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = {
                            onDismissToolsSheet()
                            showStrategySheet = true
                        }
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Strategy Settings BottomSheet
    if (showStrategySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val delayOptions = listOf(0 to "立即", 5 to "5秒", 15 to "15秒", 30 to "30秒", 60 to "1分", 300 to "5分")
        val delayIndex = delayOptions.indexOfFirst { it.first == cfg.smartFreezeDelaySeconds }.coerceAtLeast(0)

        ModalBottomSheet(
            onDismissRequest = { showStrategySheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("冻结与唤醒策略", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                // Core toggles
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    NoctisSwitchRow(
                        title = "熄屏自动冻结",
                        subtitle = "锁屏后自动冻结名单内活跃应用",
                        checked = cfg.smartFreezeScreenOffEnabled,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(smartFreezeScreenOffEnabled = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow(
                        title = "智能唤醒",
                        subtitle = "被其他应用调用、分享、支付或深链跳转时自动解冻",
                        checked = cfg.enableOnLaunchEnabled,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(enableOnLaunchEnabled = v) } }
                    )
                }

                // Freeze method & delay
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSectionHeader("冻结方式")
                    val suspendLabel = if (cfg.suspendKeepIconColorEnabled) "挂起（彩色图标·推荐）" else "挂起（暗色图标·推荐）"
                    NoctisSegmentedControl(
                        items = listOf(suspendLabel, "停用（隐藏图标）"),
                        selectedIndex = if (cfg.freezeMethod == FreezeMethod.SUSPEND) 0 else 1,
                        onSelect = { idx ->
                            val targetMethod = if (idx == 0) FreezeMethod.SUSPEND else FreezeMethod.DISABLE
                            if (targetMethod == cfg.freezeMethod) return@NoctisSegmentedControl
                            val managed = cfg.effectiveEnableOnLaunchPkgs()
                            val hasFrozen = state.apps.any { app ->
                                val matchesOld = if (cfg.freezeMethod == FreezeMethod.SUSPEND) app.isSuspended else app.isDisabled
                                app.isFrozen && (app.userPkg in managed || (!app.isSystem && matchesOld))
                            }
                            val hasProxies = state.installedProxyApps.isNotEmpty()
                            if (hasFrozen || hasProxies) {
                                pendingModeSwitch = targetMethod
                            } else {
                                vm.switchFreezeMethod(targetMethod, FreezeModeSwitchAction.SWITCH_ONLY)
                            }
                        }
                    )
                    if (cfg.freezeMethod == FreezeMethod.SUSPEND) {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "挂起保持彩色图标（不变灰）",
                                subtitle = "对系统与第三方桌面隐藏灰化标记，原生匹配图标包，点击直接无感解挂",
                                checked = cfg.suspendKeepIconColorEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(suspendKeepIconColorEnabled = v) } }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSectionHeader("熄屏延迟")
                    NoctisInlineOptionRow(
                        options = delayOptions.map { it.second },
                        selectedIndex = delayIndex,
                        onSelect = { idx ->
                            vm.updateConfig { it.copy(smartFreezeDelaySeconds = delayOptions[idx].first) }
                        }
                    )
                }

                // Protection & behavior switches
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSectionHeader("保护与行为")
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                        NoctisSwitchRow(
                            title = "前台应用不冻结",
                            checked = cfg.smartFreezeSkipForeground,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(smartFreezeSkipForeground = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "正在播放音频不冻结",
                            checked = cfg.smartFreezeSkipAudio,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(smartFreezeSkipAudio = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "存在通知时不冻结",
                            checked = cfg.smartFreezeSkipNotification,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(smartFreezeSkipNotification = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "划掉最近任务自动冻结",
                            checked = cfg.smartFreezeOnTaskRemovedEnabled,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(smartFreezeOnTaskRemovedEnabled = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "新增应用默认开启智能唤醒",
                            checked = cfg.enableOnLaunchByDefault,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(enableOnLaunchByDefault = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "冻结后显示提示",
                            checked = cfg.smartFreezeShowTips,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(smartFreezeShowTips = v) } }
                        )
                    }
                }

                // Batch & shortcut actions
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSectionHeader("批量与桌面快捷")
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                        NoctisActionRow(
                            title = "解冻全部名单应用",
                            icon = Icons.Outlined.WbSunny,
                            iconTint = ext.amber,
                            onClick = {
                                showStrategySheet = false
                                vm.unfreezeAllSmartFreeze()
                            }
                        )
                        NoctisDivider(insetStart = 60.dp)
                        NoctisActionRow(
                            title = "固定「冻结抽屉」到桌面",
                            icon = Icons.Outlined.PushPin,
                            iconTint = MaterialTheme.colorScheme.primary,
                            onClick = {
                                showStrategySheet = false
                                vm.pinDrawerShortcut()
                            }
                        )
                        NoctisDivider(insetStart = 60.dp)
                        NoctisActionRow(
                            title = "固定「一键冻结」到桌面",
                            icon = Icons.Outlined.PushPin,
                            iconTint = MaterialTheme.colorScheme.primary,
                            onClick = {
                                showStrategySheet = false
                                vm.pinFreezeAllShortcut()
                            }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Per-App Quick Actions BottomSheet (replaces 4 wrapped micro-pills under every card!)
    actionSheetApp?.let { app ->
        val inFreeze = app.userPkg in freezeSet
        val installedProxy = proxyByTarget[app.userPkg]
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = { actionSheetApp = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 46.dp)
                    Column(Modifier.weight(1f)) {
                        Text(app.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            app.userPkg.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    NoctisPillBadge(
                        text = if (app.isFrozen) "已冻结" else "已激活",
                        tint = if (app.isFrozen) ext.frost else ext.emerald
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            actionSheetApp = null
                            vm.launchApp(app)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("启动应用")
                    }
                    FilledTonalButton(
                        onClick = {
                            actionSheetApp = null
                            if (app.isFrozen) vm.unfreezeSingle(app) else vm.freezeSingle(app)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(if (app.isFrozen) Icons.Outlined.WbSunny else Icons.Outlined.AcUnit, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (app.isFrozen) "临时解冻" else "立即冻结")
                    }
                }

                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    val curDepCount = cfg.freezeDependencies[app.userPkg]?.size ?: 0
                    NoctisActionRow(
                        title = "设置依赖应用（自动解冻）",
                        subtitle = if (curDepCount > 0) "已关联 $curDepCount 个依赖框架，启动时自动先解冻" else "如 ReVanced 关联 microG / GmsCore",
                        icon = Icons.Outlined.Link,
                        iconTint = ext.teal,
                        onClick = {
                            actionSheetApp = null
                            depInitApp = app
                            showGroupsDepsSheet = true
                        }
                    )
                    NoctisDivider(insetStart = 60.dp)
                    NoctisActionRow(
                        title = if (installedProxy != null) "改名或管理代理应用" else "创建独立代理应用",
                        subtitle = if (installedProxy != null) "当前代理：${installedProxy.label}" else "冻结后桌面不消失，点开秒醒",
                        icon = Icons.AutoMirrored.Outlined.AddToHomeScreen,
                        iconTint = ext.violet,
                        onClick = {
                            actionSheetApp = null
                            proxyTargetApp = app
                        }
                    )
                    NoctisDivider(insetStart = 60.dp)
                    NoctisActionRow(
                        title = "固定桌面快捷方式",
                        subtitle = "添加启动快捷方式到主屏幕",
                        icon = Icons.Outlined.PushPin,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = {
                            actionSheetApp = null
                            vm.pinAppShortcut(app)
                        }
                    )
                    if (inFreeze) {
                        NoctisDivider(insetStart = 60.dp)
                        NoctisActionRow(
                            title = "移出智能冻结名单",
                            icon = Icons.Outlined.DeleteOutline,
                            iconTint = ext.rose,
                            showChevron = false,
                            onClick = {
                                actionSheetApp = null
                                vm.toggleSmartFreeze(app.userPkg)
                            }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Single-App Proxy Create / Rename / Update BottomSheet (Noctis Logo Badge + 4-Corner Live Picker)
    proxyTargetApp?.let { app ->
        val existing = proxyByTarget[app.userPkg]
        val defaultLabel = ProxyApkBuilder.defaultProxyLabel(app.label, app.userPkg.userId, appendProxySuffix)
        var customLabel by remember(app.userPkg) {
            mutableStateOf(existing?.label ?: defaultLabel)
        }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = { proxyTargetApp = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ProxyIconPreviewBox(
                        targetPackageName = app.userPkg.packageName,
                        label = app.label,
                        badgePosition = proxyBadgePos,
                        size = 54.dp
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (existing != null) "管理「${app.label}」代理应用" else "创建「${app.label}」独立代理",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (existing != null) "改名或调整角标后支持原位静默更新" else "使用 Noctis Logo 角标，冻结后桌面不消失",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = customLabel,
                    onValueChange = { customLabel = it },
                    label = { Text("代理图标名称（默认 $defaultLabel）") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                    NoctisSwitchRow(
                        title = "名称追加「代理」后缀",
                        subtitle = "默认保留原应用名称，开启后自动加「代理」",
                        checked = appendProxySuffix,
                        onCheckedChange = { checked ->
                            appendProxySuffix = checked
                            customLabel = ProxyApkBuilder.defaultProxyLabel(app.label, app.userPkg.userId, checked)
                        }
                    )
                }

                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Noctis Logo 下标位置",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (proxyBadgePos == ProxyBadgePosition.NONE) "已隐藏角标" else "不显示角标",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (proxyBadgePos == ProxyBadgePosition.NONE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        proxyBadgePos = if (proxyBadgePos == ProxyBadgePosition.NONE) {
                                            ProxyBadgePosition.BOTTOM_RIGHT
                                        } else ProxyBadgePosition.NONE
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                ProxyBadgePosition.TOP_LEFT,
                                ProxyBadgePosition.TOP_RIGHT,
                                ProxyBadgePosition.BOTTOM_LEFT,
                                ProxyBadgePosition.BOTTOM_RIGHT
                            ).forEach { pos ->
                                val selected = proxyBadgePos == pos
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { proxyBadgePos = pos },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(
                                        0.8.dp,
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else ext.cardBorder
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        ProxyIconPreviewBox(
                                            targetPackageName = app.userPkg.packageName,
                                            label = app.label,
                                            badgePosition = pos,
                                            size = 34.dp
                                        )
                                        Text(
                                            pos.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (existing != null) {
                    Text(
                        text = "包名：${existing.proxyPackageName}（现名：${existing.label}）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (existing != null) {
                        OutlinedButton(
                            enabled = !state.busy,
                            shape = RoundedCornerShape(14.dp),
                            onClick = {
                                proxyTargetApp = null
                                vm.uninstallProxyApp(existing.proxyPackageName, existing.label) { intent ->
                                    runCatching { context.startActivity(intent) }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("卸载代理")
                        }
                    }
                    Button(
                        enabled = !state.busy,
                        shape = RoundedCornerShape(14.dp),
                        onClick = {
                            val label = customLabel.trim().ifBlank { defaultLabel }
                            proxyTargetApp = null
                            vm.createProxyApp(app.userPkg, label, proxyBadgePos) { intent ->
                                runCatching { context.startActivity(intent) }
                            }
                        },
                        modifier = Modifier.weight(1.4f)
                    ) {
                        Text(if (existing != null) "原位更新代理" else "立即创建")
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Multi-Select Batch Proxy Manager BottomSheet (Noctis Logo Badge + 4-Corner Control + Multi-Select!)
    if (showProxyManagerSheet) {
        val freezeApps = remember(state.apps, freezeSet) {
            state.apps
                .filter { it.userPkg in freezeSet }
                .sortedWith(
                    compareBy<ManagedAppInfo> { it.userPkg in proxyByTarget }
                        .thenBy { it.userPkg.userId }
                        .thenBy { it.label.lowercase() }
                )
        }
        var selectedTargets by remember(showProxyManagerSheet) { mutableStateOf(emptySet<UserPkg>()) }
        var confirmUninstallAllProxies by remember(showProxyManagerSheet) { mutableStateOf(false) }
        val freezeTargetSet = remember(freezeApps) { freezeApps.map { it.userPkg }.toSet() }
        val orphanProxies = remember(state.installedProxyApps, freezeTargetSet) {
            state.installedProxyApps.filter { it.target !in freezeTargetSet }
        }
        val uncreatedKeys = remember(freezeApps, proxyByTarget) {
            freezeApps.filter { it.userPkg !in proxyByTarget }.map { it.userPkg }.toSet()
        }
        val previewSample = freezeApps.firstOrNull { it.userPkg in selectedTargets } ?: freezeApps.firstOrNull()
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = { showProxyManagerSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("独立代理应用管理", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "已创建 ${state.installedProxyApps.size} 个 · 已勾选 ${selectedTargets.size} 个",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.installedProxyApps.isNotEmpty()) {
                            TextButton(
                                enabled = !state.busy,
                                onClick = { confirmUninstallAllProxies = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    "全部卸载 (${state.installedProxyApps.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        if (freezeApps.isNotEmpty()) {
                            val allUncreatedSelected = uncreatedKeys.isNotEmpty() && uncreatedKeys.all { it in selectedTargets }
                            TextButton(
                                onClick = {
                                    selectedTargets = when {
                                        selectedTargets.isNotEmpty() && (allUncreatedSelected || uncreatedKeys.isEmpty()) -> emptySet()
                                        uncreatedKeys.isNotEmpty() -> uncreatedKeys
                                        else -> freezeApps.map { it.userPkg }.toSet()
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    when {
                                        selectedTargets.isNotEmpty() && (allUncreatedSelected || uncreatedKeys.isEmpty()) -> "清空"
                                        uncreatedKeys.isNotEmpty() -> "全选未建"
                                        else -> "全选"
                                    },
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                // Live Logo Badge Position Selector Card
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (previewSample != null) {
                                ProxyIconPreviewBox(
                                    targetPackageName = previewSample.userPkg.packageName,
                                    label = previewSample.label,
                                    badgePosition = proxyBadgePos,
                                    size = 46.dp
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Noctis 图标下标位置", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    "用 Noctis Logo 代替雪花角标，可自由指定上下左右角落",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        NoctisInlineOptionRow(
                            options = ProxyBadgePosition.entries.map { it.label },
                            selectedIndex = ProxyBadgePosition.entries.indexOf(proxyBadgePos).coerceAtLeast(0),
                            onSelect = { idx -> proxyBadgePos = ProxyBadgePosition.entries[idx] }
                        )
                        NoctisDivider()
                        NoctisSwitchRow(
                            title = "名称追加「代理」后缀",
                            subtitle = "默认保留原应用名，开启后自动加「代理」",
                            checked = appendProxySuffix,
                            onCheckedChange = { appendProxySuffix = it }
                        )
                    }
                }

                if (freezeApps.isEmpty() && orphanProxies.isEmpty()) {
                    NoctisEmptyState(
                        title = "智能冻结名单为空",
                        subtitle = "请先在列表中开启需要冻结的应用"
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (orphanProxies.isNotEmpty()) {
                            items(orphanProxies, key = { "orphan_${it.proxyPackageName}" }) { orphan ->
                                NoctisCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 14.dp,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AppIconImage(
                                            packageName = orphan.target.packageName,
                                            label = orphan.label,
                                            isFrozen = false,
                                            size = 36.dp
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    orphan.label,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                NoctisPillBadge("已移出名单", ext.amber)
                                            }
                                            Text(
                                                orphan.proxyPackageName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            enabled = !state.busy,
                                            modifier = Modifier.size(34.dp),
                                            onClick = {
                                                vm.uninstallProxyApp(orphan.proxyPackageName, orphan.label) { intent ->
                                                    runCatching { context.startActivity(intent) }
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, "卸载残留代理", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                        items(freezeApps, key = { "px_${it.userPkg.toKey()}" }) { app ->
                            val existing = proxyByTarget[app.userPkg]
                            val defaultLabel = ProxyApkBuilder.defaultProxyLabel(app.label, app.userPkg.userId, appendProxySuffix)
                            val checked = app.userPkg in selectedTargets
                            NoctisCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 14.dp,
                                containerColor = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.surfaceContainer,
                                borderColor = if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else null,
                                onClick = {
                                    selectedTargets = if (checked) selectedTargets - app.userPkg else selectedTargets + app.userPkg
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 6.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = null,
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    )
                                    ProxyIconPreviewBox(
                                        targetPackageName = app.userPkg.packageName,
                                        label = app.label,
                                        badgePosition = if (checked || existing != null) proxyBadgePos else ProxyBadgePosition.NONE,
                                        size = 38.dp
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(app.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (app.userPkg.userId != 0) NoctisPillBadge("双开${app.userPkg.userId}", ext.amber)
                                            if (existing != null) NoctisPillBadge("已创建", ext.emerald)
                                        }
                                        Text(
                                            when {
                                                existing != null && existing.label != defaultLabel ->
                                                    "当前：${existing.label} → 更新为：$defaultLabel"
                                                existing != null -> "当前：${existing.label}"
                                                else -> "将创建：$defaultLabel"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (existing != null) {
                                        IconButton(
                                            enabled = !state.busy,
                                            modifier = Modifier.size(34.dp),
                                            onClick = {
                                                showProxyManagerSheet = false
                                                proxyTargetApp = app
                                            }
                                        ) {
                                            Icon(Icons.Outlined.Edit, "改名或更新代理", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(
                                            enabled = !state.busy,
                                            modifier = Modifier.size(34.dp),
                                            onClick = {
                                                vm.uninstallProxyApp(existing.proxyPackageName, existing.label) { intent ->
                                                    runCatching { context.startActivity(intent) }
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, "卸载代理应用", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        enabled = !state.busy && selectedTargets.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        onClick = {
                            val batchItems = freezeApps
                                .filter { it.userPkg in selectedTargets }
                                .map { app ->
                                    val lbl = ProxyApkBuilder.defaultProxyLabel(app.label, app.userPkg.userId, appendProxySuffix)
                                    app.userPkg to lbl
                                }
                            showProxyManagerSheet = false
                            vm.createProxyAppsBatch(batchItems, proxyBadgePos) { intent ->
                                runCatching { context.startActivity(intent) }
                            }
                        }
                    ) {
                        Text(
                            when {
                                selectedTargets.isEmpty() -> "请先勾选要创建代理的应用"
                                state.hasBackend -> "一键批量静默安装 (${selectedTargets.size})"
                                else -> "批量创建 / 更新已选代理 (${selectedTargets.size})"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
            }
        }

        if (confirmUninstallAllProxies) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { confirmUninstallAllProxies = false },
                title = { Text("一键卸载全部代理应用", fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "将静默卸载全部 ${state.installedProxyApps.size} 个 Noctis 独立代理应用（仅移除代理壳，不会卸载或清除原版应用数据）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            confirmUninstallAllProxies = false
                            showProxyManagerSheet = false
                            vm.uninstallAllProxyApps { intent ->
                                runCatching { context.startActivity(intent) }
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("确认全部卸载")
                    }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { confirmUninstallAllProxies = false }) {
                        Text("取消")
                    }
                }
            )
        }
    }

    if (showGroupsDepsSheet) {
        FreezeGroupsAndDepsSheet(
            state = state,
            vm = vm,
            initialMainAppForDep = depInitApp,
            onDismiss = {
                showGroupsDepsSheet = false
                depInitApp = null
            }
        )
    }

    pendingModeSwitch?.let { targetMethod ->
        val managed = cfg.effectiveEnableOnLaunchPkgs()
        val frozenCount = state.apps.count { app ->
            val matchesOld = if (cfg.freezeMethod == FreezeMethod.SUSPEND) app.isSuspended else app.isDisabled
            app.isFrozen && (app.userPkg in managed || (!app.isSystem && matchesOld))
        }
        val proxyCount = state.installedProxyApps.size
        // When switching to SUSPEND, default to cleaning up obsolete proxy apps so desktop never shows duplicate icons!
        var cleanupProxies by remember(targetMethod, proxyCount) {
            mutableStateOf(proxyCount > 0 && targetMethod == FreezeMethod.SUSPEND)
        }
        val suspendLabel = if (cfg.suspendKeepIconColorEnabled) "挂起（彩色图标）" else "挂起（暗色图标）"
        val oldName = if (cfg.freezeMethod == FreezeMethod.SUSPEND) suspendLabel else "停用（隐藏图标）"
        val newName = if (targetMethod == FreezeMethod.SUSPEND) suspendLabel else "停用（隐藏图标）"
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingModeSwitch = null },
            title = { Text("切换冻结方式", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        when {
                            frozenCount > 0 && proxyCount > 0 ->
                                "当前有 $frozenCount 个应用处于「$oldName」冻结状态，且已安装 $proxyCount 个独立代理应用。切换到「$newName」前，希望如何处理？"
                            frozenCount > 0 ->
                                "当前有 $frozenCount 个应用处于「$oldName」冻结状态。切换到「$newName」前，希望如何处理这些应用？"
                            else ->
                                "当前已安装 $proxyCount 个独立代理应用。切换到「$newName」后桌面可直接点击原版图标，是否一并清理旧代理应用？"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (proxyCount > 0) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { cleanupProxies = !cleanupProxies },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = cleanupProxies,
                                    onCheckedChange = null
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "同时静默清理全部 $proxyCount 个代理应用",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        if (targetMethod == FreezeMethod.SUSPEND) {
                                            "避免挂起模式下桌面出现原版+代理双图标"
                                        } else {
                                            "仅移除代理壳，不影响原版应用与数据"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    if (frozenCount > 0) {
                        Button(
                            onClick = {
                                pendingModeSwitch = null
                                showStrategySheet = false
                                vm.switchFreezeMethod(
                                    newMethod = targetMethod,
                                    action = FreezeModeSwitchAction.UNFREEZE_AND_SWITCH,
                                    cleanupProxyApps = cleanupProxies
                                ) { intent -> runCatching { context.startActivity(intent) } }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (cleanupProxies) "全部解冻、清理代理并切换（推荐）" else "全部恢复（解冻）并切换（推荐）")
                        }
                        FilledTonalButton(
                            onClick = {
                                pendingModeSwitch = null
                                showStrategySheet = false
                                vm.switchFreezeMethod(
                                    newMethod = targetMethod,
                                    action = FreezeModeSwitchAction.MIGRATE_TO_NEW_MODE,
                                    cleanupProxyApps = cleanupProxies
                                ) { intent -> runCatching { context.startActivity(intent) } }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (cleanupProxies) "按新模式重新冻结并清理代理" else "恢复并按新模式重新冻结")
                        }
                        OutlinedButton(
                            onClick = {
                                pendingModeSwitch = null
                                showStrategySheet = false
                                vm.switchFreezeMethod(
                                    newMethod = targetMethod,
                                    action = FreezeModeSwitchAction.SWITCH_ONLY,
                                    cleanupProxyApps = cleanupProxies
                                ) { intent -> runCatching { context.startActivity(intent) } }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (cleanupProxies) "保留冻结状态，仅清理代理并切换" else "仅切换模式（保留当前已冻结状态）")
                        }
                    } else {
                        Button(
                            onClick = {
                                pendingModeSwitch = null
                                showStrategySheet = false
                                vm.switchFreezeMethod(
                                    newMethod = targetMethod,
                                    action = FreezeModeSwitchAction.SWITCH_ONLY,
                                    cleanupProxyApps = cleanupProxies
                                ) { intent -> runCatching { context.startActivity(intent) } }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (cleanupProxies) "清理全部代理并切换（推荐）" else "仅切换模式")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingModeSwitch = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ProxyIconPreviewBox(
    targetPackageName: String,
    label: String,
    badgePosition: ProxyBadgePosition,
    size: Dp
) {
    val badgeSize = size * 0.40f
    val badgeAlign = when (badgePosition) {
        ProxyBadgePosition.TOP_LEFT -> Alignment.TopStart
        ProxyBadgePosition.TOP_RIGHT -> Alignment.TopEnd
        ProxyBadgePosition.BOTTOM_LEFT -> Alignment.BottomStart
        ProxyBadgePosition.BOTTOM_RIGHT -> Alignment.BottomEnd
        ProxyBadgePosition.NONE -> Alignment.BottomEnd
    }
    Box(modifier = Modifier.size(size)) {
        AppIconImage(
            packageName = targetPackageName,
            label = label,
            isFrozen = false,
            size = size
        )
        if (badgePosition != ProxyBadgePosition.NONE) {
            Box(
                modifier = Modifier
                    .align(badgeAlign)
                    .size(badgeSize),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                    contentDescription = "Noctis",
                    modifier = Modifier
                        .size(badgeSize)
                        .graphicsLayer {
                            scaleX = 2.15f
                            scaleY = 2.15f
                        }
                )
            }
        }
    }
}

@Composable
internal fun MiniTag(text: String) {
    NoctisPillBadge(text = text, tint = MaterialTheme.colorScheme.primary)
}
