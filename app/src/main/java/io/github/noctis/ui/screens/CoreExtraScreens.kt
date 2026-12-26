package io.github.noctis.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.root.ComponentType
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.PkgSetRuleKind
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisInlineOptionRow
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSegmentedControl
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.NoctisTogglePill

@Composable
fun RecentAppsScreen(
    state: MainUiState,
    vm: MainViewModel,
    onOpenDetail: (ManagedAppInfo) -> Unit
) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    if (state.loadingRecentUsage) {
        Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
        return
    }
    val appMap = remember(state.apps) { state.apps.filter { it.userPkg.userId == 0 }.associateBy { it.userPkg.packageName } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (state.recentUsage.isEmpty()) {
            item {
                NoctisEmptyState(
                    title = "暂无最近使用记录",
                    subtitle = "请确认已在 LSPosed 启用 Noctis 并重启手机，或点击右上角刷新",
                    icon = Icons.Outlined.History
                )
            }
        }
        items(state.recentUsage, key = { it.packageName }) { item ->
            val managed = appMap[item.packageName]
            NoctisCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                onClick = managed?.let { { onOpenDetail(it) } }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIconImage(item.packageName, item.label, managed?.isFrozen == true, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${item.lastUsedText} · 前台 ${item.foregroundText}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (managed != null) {
                        IconButton(onClick = { vm.launchApp(managed) }) {
                            Icon(Icons.Outlined.PlayArrow, "启动", tint = ext.emerald)
                        }
                        IconButton(onClick = { vm.forceStopSingle(managed) }) {
                            Icon(Icons.Outlined.StopCircle, "强停", tint = ext.rose)
                        }
                    }
                }
            }
        }
    }
}

private enum class AllAppsFilter { ALL, RUNNING, FROZEN }

@Composable
fun AllAppsScreen(
    state: MainUiState,
    onOpenDetail: (ManagedAppInfo) -> Unit
) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(AllAppsFilter.ALL) }

    val filtered = remember(state.apps, query, showSystem, filter) {
        val q = query.trim().lowercase()
        state.apps.filter { app ->
            (showSystem || !app.isSystem) &&
                when (filter) {
                    AllAppsFilter.ALL -> true
                    AllAppsFilter.RUNNING -> app.isRunning
                    AllAppsFilter.FROZEN -> app.isFrozen
                } &&
                (q.isEmpty() || app.label.lowercase().contains(q) || app.userPkg.packageName.lowercase().contains(q))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "all_controls") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NoctisSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "搜索全部应用（${filtered.size}）",
                        modifier = Modifier.weight(1f)
                    )
                    NoctisTogglePill(
                        label = "系统",
                        selected = showSystem,
                        onClick = { showSystem = !showSystem }
                    )
                }
                NoctisSegmentedControl(
                    items = listOf("全部", "运行中", "已冻结"),
                    selectedIndex = filter.ordinal,
                    onSelect = { filter = AllAppsFilter.entries[it] }
                )
            }
        }

        if (filtered.isEmpty()) {
            item {
                NoctisEmptyState(
                    title = "没有匹配的应用",
                    subtitle = "点击任意应用可进入组件、权限与全策略配置页",
                    icon = Icons.Outlined.Apps
                )
            }
        } else {
            items(filtered, key = { it.userPkg.toKey() }) { app ->
                NoctisCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    onClick = { onOpenDetail(app) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    app.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (app.userPkg.userId != 0) NoctisPillBadge("双开${app.userPkg.userId}", ext.amber)
                                if (app.isSystem) NoctisPillBadge("系统", MaterialTheme.colorScheme.onSurfaceVariant)
                                if (app.isFrozen) NoctisPillBadge("已冻结", ext.frost)
                                else if (app.isRunning) NoctisPillBadge("运行中", ext.emerald)
                            }
                            Text(
                                app.userPkg.packageName,
                                style = MaterialTheme.typography.bodySmall,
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
}

@Composable
fun AppDetailScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val app = state.selectedApp
    if (app == null) {
        Box(Modifier.fillMaxSize()) {
            NoctisEmptyState(title = "未选择应用", modifier = Modifier.align(Alignment.Center))
        }
        return
    }
    val cfg = state.config
    var subTab by remember { mutableIntStateOf(0) }
    var compFilter by remember { mutableStateOf<ComponentType?>(null) }
    var compQuery by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        // Compact App Header + Equal-Width 4-Action Toolbar
        NoctisCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            cornerRadius = 18.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(app.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${app.userPkg.packageName} · User ${app.userPkg.userId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            NoctisDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                AppQuickActionCell(
                    icon = Icons.Outlined.PlayArrow,
                    label = "启动",
                    tint = ext.emerald,
                    modifier = Modifier.weight(1f),
                    onClick = { vm.launchApp(app) }
                )
                AppQuickActionCell(
                    icon = if (app.isFrozen) Icons.Outlined.WbSunny else Icons.Outlined.AcUnit,
                    label = if (app.isFrozen) "解冻" else "冻结",
                    tint = if (app.isFrozen) ext.amber else ext.frost,
                    modifier = Modifier.weight(1f),
                    onClick = { if (app.isFrozen) vm.unfreezeSingle(app) else vm.freezeSingle(app) }
                )
                AppQuickActionCell(
                    icon = Icons.Outlined.StopCircle,
                    label = "强停",
                    tint = ext.rose,
                    modifier = Modifier.weight(1f),
                    onClick = { vm.forceStopSingle(app) }
                )
                AppQuickActionCell(
                    icon = Icons.Outlined.CleaningServices,
                    label = "清缓存",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    onClick = { vm.clearAppCache(app) }
                )
            }
        }

        NoctisSegmentedControl(
            items = listOf(
                "全策略",
                "组件 (${state.selectedAppComponents.size})",
                "权限 (${state.selectedAppOps.size})"
            ),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        when (subTab) {
            0 -> {
                val policies = listOf(
                    Triple("智能冻结", PkgSetRuleKind.SMART_FREEZE, app.userPkg in cfg.smartFreezePkgs),
                    Triple("按需自动解冻", PkgSetRuleKind.ENABLE_ON_LAUNCH, app.userPkg in cfg.enableOnLaunchPkgs),
                    Triple("后台运行限制", PkgSetRuleKind.BG_RESTRICT, app.userPkg in cfg.bgRestrictPkgs),
                    Triple("任务清理（划卡即清）", PkgSetRuleKind.TASK_REMOVAL_CLEAN, app.userPkg in cfg.taskRemovalCleanPkgs),
                    Triple("后台启动拦截", PkgSetRuleKind.START_BLOCK, app.userPkg in cfg.startBlockPkgs),
                    Triple("乖巧模式", PkgSetRuleKind.SMART_STANDBY, app.userPkg in cfg.smartStandbyPkgs),
                    Triple("后台保护（常驻白名单）", PkgSetRuleKind.RESIDENT, app.userPkg in cfg.residentPkgs),
                    Triple("应用锁", PkgSetRuleKind.APP_LOCK, app.userPkg in cfg.appLockPkgs),
                    Triple("卡片模糊", PkgSetRuleKind.TASK_BLUR, app.userPkg in cfg.taskBlurPkgs),
                    Triple("关闭传感器", PkgSetRuleKind.SENSOR_OFF, app.userPkg in cfg.sensorOffPkgSet()),
                    Triple("阻止卸载", PkgSetRuleKind.PREVENT_UNINSTALL, app.userPkg in cfg.preventUninstallPkgs),
                    Triple("阻止清除数据", PkgSetRuleKind.PREVENT_CLEAR_DATA, app.userPkg in cfg.preventClearDataPkgs),
                    Triple("阻止更新", PkgSetRuleKind.PREVENT_UPDATE, app.userPkg in cfg.preventUpdatePkgs),
                    Triple("最近任务强制隐藏", PkgSetRuleKind.RECENT_EXCLUDE, app.userPkg in cfg.recentForceExcludePkgs),
                    Triple("最近任务强制显示", PkgSetRuleKind.RECENT_INCLUDE, app.userPkg in cfg.recentForceIncludePkgs),
                    Triple("息屏通知亮屏", PkgSetRuleKind.LIGHT_ON_NOTIFICATION, app.userPkg in cfg.lightOnNotificationPkgs)
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                            policies.forEachIndexed { idx, (label, kind, checked) ->
                                if (idx > 0) NoctisDivider(insetStart = 16.dp)
                                NoctisSwitchRow(
                                    title = label,
                                    checked = checked,
                                    onCheckedChange = { vm.togglePkgRule(kind, app.userPkg) }
                                )
                            }
                        }
                    }
                }
            }
            1 -> {
                if (state.loadingDetail) {
                    Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
                } else {
                    val disabledCount = remember(state.selectedAppComponents) { state.selectedAppComponents.count { !it.enabled } }
                    val comps = remember(state.selectedAppComponents, compFilter, compQuery) {
                        val q = compQuery.trim().lowercase()
                        state.selectedAppComponents.filter {
                            (compFilter == null || it.type == compFilter) &&
                                (q.isEmpty() || it.className.lowercase().contains(q))
                        }
                    }
                    val compTabs = listOf<ComponentType?>(null) + ComponentType.entries
                    val compTabIndex = compTabs.indexOf(compFilter).coerceAtLeast(0)

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "comp_controls") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                NoctisSearchBar(
                                    query = compQuery,
                                    onQueryChange = { compQuery = it },
                                    placeholder = "过滤组件类名（${comps.size}，已禁用 $disabledCount）"
                                )
                                NoctisInlineOptionRow(
                                    options = compTabs.map { it?.label ?: "全部" },
                                    selectedIndex = compTabIndex,
                                    onSelect = { compFilter = compTabs[it] }
                                )
                                if (disabledCount > 0) {
                                    FilledTonalButton(
                                        onClick = { vm.restoreDisabledComponents(app) },
                                        enabled = !state.busy,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Outlined.Restore, null, Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("恢复全部 $disabledCount 个禁用组件")
                                    }
                                }
                            }
                        }
                        items(comps, key = { "${it.type}_${it.className}" }) { comp ->
                            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            NoctisPillBadge(comp.type.label, MaterialTheme.colorScheme.primary)
                                            Text(
                                                comp.className.substringAfterLast('.'),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            comp.className,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (comp.type == ComponentType.SERVICE) {
                                        IconButton(
                                            onClick = { vm.addStandbyRule("KEEP ${comp.packageName}/${comp.className}") }
                                        ) {
                                            Icon(
                                                Icons.Outlined.BookmarkAdd,
                                                contentDescription = "加入乖巧保留规则 (KEEP)",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Switch(
                                        checked = comp.enabled,
                                        onCheckedChange = { vm.toggleAppComponent(comp, app.userPkg.userId) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> AppOpsEditorList(state = state, app = app, vm = vm)
        }
    }
}

@Composable
private fun AppQuickActionCell(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

@Composable
fun AppOpsEditorList(state: MainUiState, app: ManagedAppInfo, vm: MainViewModel) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    if (state.loadingDetail) {
        Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
        return
    }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    val categories = remember(state.selectedAppOps) { state.selectedAppOps.map { it.category }.filter { it.isNotBlank() }.distinct() }
    val shownOps = remember(state.selectedAppOps, selectedCategory) {
        if (selectedCategory == null) state.selectedAppOps else state.selectedAppOps.filter { it.category == selectedCategory }
    }
    val modes = listOf("allow" to "允许", "ignore" to "忽略", "deny" to "拒绝", "foreground" to "前台", "default" to "默认")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (categories.isNotEmpty()) {
            item(key = "ops_cats") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CategoryPill("全部 (${state.selectedAppOps.size})", selectedCategory == null) { selectedCategory = null }
                    categories.forEach { cat ->
                        CategoryPill(cat, selectedCategory == cat) { selectedCategory = cat }
                    }
                }
            }
        }
        items(shownOps, key = { it.opName }) { op ->
            val currentIdx = modes.indexOfFirst { it.first.equals(op.mode, ignoreCase = true) }.let { if (it < 0) 4 else it }
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(op.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                "${op.category} · ${op.opName}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        NoctisPillBadge(
                            text = modes[currentIdx].second,
                            tint = when (modes[currentIdx].first) {
                                "allow" -> ext.emerald
                                "ignore", "deny" -> ext.rose
                                "foreground" -> ext.amber
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    NoctisInlineOptionRow(
                        options = modes.map { it.second },
                        selectedIndex = currentIdx,
                        onSelect = { idx -> vm.setAppOpMode(app.userPkg, op.opName, modes[idx].first) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}
