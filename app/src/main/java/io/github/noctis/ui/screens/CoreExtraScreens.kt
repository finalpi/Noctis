package io.github.noctis.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

@Composable
fun RecentAppsScreen(
    state: MainUiState,
    vm: MainViewModel,
    onOpenDetail: (ManagedAppInfo) -> Unit
) {
    if (state.loadingRecentUsage) {
        Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
        return
    }
    val appMap = remember(state.apps) { state.apps.filter { it.userPkg.userId == 0 }.associateBy { it.userPkg.packageName } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (state.recentUsage.isEmpty()) {
            item {
                Text(
                    "暂无最近使用记录（请确认已在 LSPosed 启用 Noctis 并重启手机，或点击右上角刷新）。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(state.recentUsage, key = { it.packageName }) { item ->
            val managed = appMap[item.packageName]
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = managed != null) { managed?.let(onOpenDetail) }
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIconImage(item.packageName, item.label, managed?.isFrozen == true)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "最近打开：${item.lastUsedText} · 前台 ${item.foregroundText}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(item.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (managed != null) {
                        IconButton(onClick = { vm.launchApp(managed) }) { Icon(Icons.Outlined.PlayArrow, "启动") }
                        IconButton(onClick = { vm.forceStopSingle(managed) }) { Icon(Icons.Outlined.StopCircle, "强停") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AllAppsScreen(
    state: MainUiState,
    onOpenDetail: (ManagedAppInfo) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var onlyFrozen by remember { mutableStateOf(false) }
    var onlyRunning by remember { mutableStateOf(false) }

    val filtered = remember(state.apps, query, showSystem, onlyFrozen, onlyRunning) {
        val q = query.trim().lowercase()
        state.apps.filter { app ->
            (showSystem || !app.isSystem) &&
                (!onlyFrozen || app.isFrozen) &&
                (!onlyRunning || app.isRunning) &&
                (q.isEmpty() || app.label.lowercase().contains(q) || app.userPkg.packageName.lowercase().contains(q))
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("点击任意应用可进入「组件管理 / 权限管理 / 全策略配置」详情页。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索全部应用（${filtered.size} 项）") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = showSystem, onClick = { showSystem = !showSystem }, label = { Text("含系统应用") })
                FilterChip(selected = onlyRunning, onClick = { onlyRunning = !onlyRunning }, label = { Text("运行中") })
                FilterChip(selected = onlyFrozen, onClick = { onlyFrozen = !onlyFrozen }, label = { Text("已冻结") })
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.userPkg.toKey() }) { app ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDetail(app) }
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIconImage(app.userPkg.packageName, app.label, app.isFrozen)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (app.userPkg.userId != 0) MiniTag("双开${app.userPkg.userId}")
                                if (app.isSystem) MiniTag("系统")
                                if (app.isFrozen) MiniTag("已冻结")
                                else if (app.isRunning) MiniTag("运行中")
                            }
                            Text(app.userPkg.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppDetailScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val app = state.selectedApp
    if (app == null) {
        Box(Modifier.fillMaxSize()) { Text("未选择应用", Modifier.align(Alignment.Center)) }
        return
    }
    val cfg = state.config
    var subTab by remember { mutableIntStateOf(0) }
    var compFilter by remember { mutableStateOf<ComponentType?>(null) }
    var compQuery by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        // Header card
        Card(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(app.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${app.userPkg.packageName} (User ${app.userPkg.userId})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(onClick = { vm.launchApp(app) }) {
                        Icon(Icons.Outlined.PlayArrow, null)
                        Spacer(Modifier.width(4.dp))
                        Text("启动")
                    }
                    OutlinedButton(onClick = { if (app.isFrozen) vm.unfreezeSingle(app) else vm.freezeSingle(app) }) {
                        Icon(Icons.Outlined.AcUnit, null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (app.isFrozen) "解冻" else "冻结")
                    }
                    OutlinedButton(onClick = { vm.forceStopSingle(app) }) {
                        Icon(Icons.Outlined.StopCircle, null)
                        Spacer(Modifier.width(4.dp))
                        Text("强停")
                    }
                    OutlinedButton(onClick = { vm.clearAppCache(app) }) {
                        Icon(Icons.Outlined.CleaningServices, null)
                        Spacer(Modifier.width(4.dp))
                        Text("清缓存")
                    }
                }
            }
        }

        TabRow(selectedTabIndex = subTab) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("全策略开关") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("组件 (${state.selectedAppComponents.size})") })
            Tab(selected = subTab == 2, onClick = { subTab = 2 }, text = { Text("权限 (${state.selectedAppOps.size})") })
        }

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
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(policies) { (label, kind, checked) ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Switch(checked = checked, onCheckedChange = { vm.togglePkgRule(kind, app.userPkg) })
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
                    Column(Modifier.fillMaxSize()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = compQuery,
                                onValueChange = { compQuery = it },
                                placeholder = { Text("过滤组件类名（${comps.size}，已禁用 $disabledCount）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selected = compFilter == null, onClick = { compFilter = null }, label = { Text("全部") })
                                ComponentType.entries.forEach { t ->
                                    FilterChip(selected = compFilter == t, onClick = { compFilter = t }, label = { Text(t.label) })
                                }
                            }
                            if (disabledCount > 0) {
                                FilledTonalButton(
                                    onClick = { vm.restoreDisabledComponents(app) },
                                    enabled = !state.busy,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Outlined.Restore, null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("一键恢复全部 $disabledCount 个禁用组件")
                                }
                            }
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(comps, key = { "${it.type}_${it.className}" }) { comp ->
                                Card(Modifier.fillMaxWidth()) {
                                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                MiniTag(comp.type.label)
                                                Text(comp.className.substringAfterLast('.'), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            }
                                            Text(comp.className, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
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
            }
            else -> AppOpsEditorList(state = state, app = app, vm = vm)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppOpsEditorList(state: MainUiState, app: ManagedAppInfo, vm: MainViewModel) {
    if (state.loadingDetail) {
        Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
        return
    }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    val categories = remember(state.selectedAppOps) { state.selectedAppOps.map { it.category }.filter { it.isNotBlank() }.distinct() }
    val shownOps = remember(state.selectedAppOps, selectedCategory) {
        if (selectedCategory == null) state.selectedAppOps else state.selectedAppOps.filter { it.category == selectedCategory }
    }
    val modes = listOf("allow" to "允许", "ignore" to "忽略", "deny" to "拒绝", "foreground" to "仅前台", "default" to "默认")

    Column(Modifier.fillMaxSize()) {
        if (categories.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(selected = selectedCategory == null, onClick = { selectedCategory = null }, label = { Text("全部 (${state.selectedAppOps.size})") })
                categories.forEach { cat ->
                    FilterChip(selected = selectedCategory == cat, onClick = { selectedCategory = cat }, label = { Text(cat) })
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(shownOps, key = { it.opName }) { op ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(op.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            MiniTag(op.mode)
                        }
                        Text("${op.category} · ${op.opName}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            modes.forEach { (modeKey, modeLabel) ->
                                FilterChip(
                                    selected = op.mode.equals(modeKey, ignoreCase = true),
                                    onClick = { vm.setAppOpMode(app.userPkg, op.opName, modeKey) },
                                    label = { Text(modeLabel) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
