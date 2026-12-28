package io.github.noctis.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.model.FreezeMethod
import io.github.noctis.proxy.ProxyApkBuilder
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
import io.github.noctis.ui.theme.NoctisTogglePill
import kotlinx.coroutines.delay

private enum class FreezeFilterTab {
    ALL,
    SELECTED,
    WITH_PROXY,
    DUAL_USER
}

/**
 * Clean Smart Freeze workspace:
 * - Compact summary header + equal 3-action strip (Drawer / Proxy / Strategy)
 * - Strategy settings neatly organized in a dedicated ModalBottomSheet (zero 19-control inline clutter)
 * - Clean single-row app list (zero 4-pill FlowRow wrapping per app; tap any frozen app for actions)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreezeScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val cfg = state.config
    var query by remember { mutableStateOf("") }
    var filterTab by remember { mutableStateOf(FreezeFilterTab.ALL) }
    var showSystem by remember { mutableStateOf(false) }
    var isPullRefreshing by remember { mutableStateOf(false) }

    var showStrategySheet by remember { mutableStateOf(false) }
    var pendingModeSwitch by remember { mutableStateOf<FreezeMethod?>(null) }
    var showProxyManagerSheet by remember { mutableStateOf(false) }
    var showGroupsDepsSheet by remember { mutableStateOf(false) }
    var depInitApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
    var actionSheetApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
    var proxyTargetApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
    var addSnowflakeBadge by remember { mutableStateOf(false) }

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
    // Keep sort order pinned while user is actively toggling switches so rows never jump or swap icons under their thumb.
    var pinnedOrderSet by remember(filterTab, showSystem) { mutableStateOf(freezeSet) }
    LaunchedEffect(state.loading) {
        if (!state.loading && pinnedOrderSet.isEmpty() && freezeSet.isNotEmpty()) {
            pinnedOrderSet = freezeSet
        }
    }
    val activeFreezeCount = remember(state.apps, freezeSet) {
        state.apps.count { it.userPkg in freezeSet && !it.isFrozen }
    }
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

    val segmentLabels = listOf(
        "全部",
        "名单 ${freezeSet.size}",
        "代理 ${state.installedProxyApps.size}",
        "双开"
    )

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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Clean Summary & 3-Action Tool Strip Card
            item(key = "freeze_header") {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (activeFreezeCount > 0) "$activeFreezeCount 个已激活待冻结" else "名单应用均已冻结",
                                style = MaterialTheme.typography.titleMedium
                            )
                            val modeTxt = if (cfg.freezeMethod == FreezeMethod.SUSPEND) "挂起暗色图标" else "停用隐藏图标"
                            val screenOffTxt = if (cfg.smartFreezeScreenOffEnabled) {
                                if (cfg.smartFreezeDelaySeconds == 0) "熄屏即冻" else "熄屏 ${cfg.smartFreezeDelaySeconds}s"
                            } else "仅手动"
                            Text(
                                text = "名单 ${freezeSet.size} · $screenOffTxt · $modeTxt",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { vm.freezeAllSmartFreeze() },
                            enabled = !state.busy,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Outlined.AcUnit, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (activeFreezeCount > 0) "一键冻结" else "全已冻", maxLines = 1)
                        }
                    }

                    NoctisDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        HeaderToolButton(
                            icon = Icons.Outlined.Apps,
                            label = "抽屉",
                            modifier = Modifier.weight(1f),
                            onClick = { context.startActivity(Intent(context, FreezeDrawerActivity::class.java)) }
                        )
                        val depGrpCount = cfg.freezeDependencies.size + cfg.freezeGroups.size
                        HeaderToolButton(
                            icon = Icons.Outlined.Link,
                            label = if (depGrpCount > 0) "分组($depGrpCount)" else "分组依赖",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                depInitApp = null
                                showGroupsDepsSheet = true
                            }
                        )
                        HeaderToolButton(
                            icon = Icons.AutoMirrored.Outlined.AddToHomeScreen,
                            label = if (state.installedProxyApps.isNotEmpty()) "代理(${state.installedProxyApps.size})" else "代理",
                            modifier = Modifier.weight(1f),
                            onClick = { showProxyManagerSheet = true }
                        )
                        HeaderToolButton(
                            icon = Icons.Outlined.Tune,
                            label = "策略",
                            modifier = Modifier.weight(1f),
                            onClick = { showStrategySheet = true }
                        )
                    }
                }
            }

            // 2. Search + System Toggle + Single Segmented Control
            item(key = "freeze_controls") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NoctisSearchBar(
                            query = query,
                            onQueryChange = { query = it },
                            placeholder = "搜索应用（${filtered.size}）",
                            modifier = Modifier.weight(1f)
                        )
                        NoctisTogglePill(
                            label = "系统",
                            selected = showSystem,
                            onClick = { showSystem = !showSystem }
                        )
                    }

                    NoctisSegmentedControl(
                        items = segmentLabels,
                        selectedIndex = filterTab.ordinal,
                        onSelect = { idx -> filterTab = FreezeFilterTab.entries[idx] }
                    )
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
                    NoctisSegmentedControl(
                        items = listOf("挂起（暗色图标·推荐）", "停用（隐藏图标）"),
                        selectedIndex = if (cfg.freezeMethod == FreezeMethod.SUSPEND) 0 else 1,
                        onSelect = { idx ->
                            val targetMethod = if (idx == 0) FreezeMethod.SUSPEND else FreezeMethod.DISABLE
                            if (targetMethod == cfg.freezeMethod) return@NoctisSegmentedControl
                            val managed = cfg.effectiveEnableOnLaunchPkgs()
                            val hasFrozen = state.apps.any { app ->
                                val matchesOld = if (cfg.freezeMethod == FreezeMethod.SUSPEND) app.isSuspended else app.isDisabled
                                app.isFrozen && (app.userPkg in managed || (!app.isSystem && matchesOld))
                            }
                            if (hasFrozen) {
                                pendingModeSwitch = targetMethod
                            } else {
                                vm.switchFreezeMethod(targetMethod, FreezeModeSwitchAction.SWITCH_ONLY)
                            }
                        }
                    )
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

    // Single-App Proxy Create / Rename / Update BottomSheet
    proxyTargetApp?.let { app ->
        val existing = proxyByTarget[app.userPkg]
        val defaultLabel = ProxyApkBuilder.defaultProxyLabel(app.label, app.userPkg.userId)
        var customLabel by remember(app.userPkg) {
            mutableStateOf(existing?.label?.takeUnless { it == app.label } ?: defaultLabel)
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
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppIconImage(app.userPkg.packageName, app.label, false, size = 46.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (existing != null) "管理「${app.label}」代理应用" else "创建「${app.label}」独立代理",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (existing != null) "支持直接改名或换图标原位静默更新" else "桌面与 Tasker 均可见，冻结后不消失",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = customLabel,
                    onValueChange = { customLabel = it },
                    label = { Text("代理图标名称（如 $defaultLabel）") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    NoctisSwitchRow(
                        title = "右下角添加雪花微标",
                        subtitle = "关闭则使用原版应用图标",
                        checked = addSnowflakeBadge,
                        onCheckedChange = { addSnowflakeBadge = it }
                    )
                }

                if (existing != null) {
                    Text(
                        text = "当前包名：${existing.proxyPackageName}（现名：${existing.label}）",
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
                            vm.createProxyApp(app.userPkg, label, addSnowflakeBadge) { intent ->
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

    // Batch Proxy Manager BottomSheet
    if (showProxyManagerSheet) {
        val freezeApps = remember(state.apps, freezeSet) {
            state.apps
                .filter { it.userPkg in freezeSet }
                .sortedWith(compareBy<ManagedAppInfo> { it.userPkg.userId }.thenBy { it.label.lowercase() })
        }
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
                    Column {
                        Text("独立代理应用管理", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "已创建 ${state.installedProxyApps.size} 个 · 冻结后桌面常驻、点开秒醒",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("雪花微标", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Switch(checked = addSnowflakeBadge, onCheckedChange = { addSnowflakeBadge = it })
                    }
                }

                NoctisDivider()

                if (freezeApps.isEmpty()) {
                    NoctisEmptyState(
                        title = "智能冻结名单为空",
                        subtitle = "请先在列表中开启需要冻结的应用"
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(freezeApps, key = { "px_${it.userPkg.toKey()}" }) { app ->
                            val existing = proxyByTarget[app.userPkg]
                            val defaultLabel = ProxyApkBuilder.defaultProxyLabel(app.label, app.userPkg.userId)
                            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 36.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(app.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (app.userPkg.userId != 0) NoctisPillBadge("双开${app.userPkg.userId}", ext.amber)
                                        }
                                        Text(
                                            if (existing != null) "已创建：${existing.label}" else "默认名：$defaultLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (existing != null) ext.violet else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (existing != null) {
                                        IconButton(
                                            enabled = !state.busy,
                                            onClick = {
                                                showProxyManagerSheet = false
                                                proxyTargetApp = app
                                            }
                                        ) {
                                            Icon(Icons.Outlined.Edit, "改名或更新代理", tint = MaterialTheme.colorScheme.primary)
                                        }
                                        IconButton(
                                            enabled = !state.busy,
                                            onClick = {
                                                vm.uninstallProxyApp(existing.proxyPackageName, existing.label) { intent ->
                                                    runCatching { context.startActivity(intent) }
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, "卸载代理应用")
                                        }
                                    } else {
                                        FilledTonalButton(
                                            enabled = !state.busy,
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            onClick = {
                                                vm.createProxyApp(app.userPkg, defaultLabel, addSnowflakeBadge) { intent ->
                                                    runCatching { context.startActivity(intent) }
                                                }
                                            }
                                        ) { Text("创建", style = MaterialTheme.typography.labelSmall) }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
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
        val oldName = if (cfg.freezeMethod == FreezeMethod.SUSPEND) "挂起（暗色图标）" else "停用（隐藏图标）"
        val newName = if (targetMethod == FreezeMethod.SUSPEND) "挂起（暗色图标）" else "停用（隐藏图标）"
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingModeSwitch = null },
            title = { Text("切换冻结方式", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "当前有 $frozenCount 个应用处于「$oldName」冻结状态。切换到「$newName」前，希望如何处理这些应用？",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            pendingModeSwitch = null
                            showStrategySheet = false
                            vm.switchFreezeMethod(targetMethod, FreezeModeSwitchAction.UNFREEZE_AND_SWITCH)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("全部恢复（解冻）并切换（推荐）")
                    }
                    FilledTonalButton(
                        onClick = {
                            pendingModeSwitch = null
                            showStrategySheet = false
                            vm.switchFreezeMethod(targetMethod, FreezeModeSwitchAction.MIGRATE_TO_NEW_MODE)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("恢复并按新模式重新冻结")
                    }
                    OutlinedButton(
                        onClick = {
                            pendingModeSwitch = null
                            vm.switchFreezeMethod(targetMethod, FreezeModeSwitchAction.SWITCH_ONLY)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("仅切换模式（保留当前已冻结状态）")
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
private fun HeaderToolButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun MiniTag(text: String) {
    NoctisPillBadge(text = text, tint = MaterialTheme.colorScheme.primary)
}
