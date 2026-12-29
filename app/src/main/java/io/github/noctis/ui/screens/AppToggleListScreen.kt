package io.github.noctis.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.UserPkg
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.NoctisSelectedAppField
import io.github.noctis.ui.NoctisSingleAppPickerSheet
import io.github.noctis.ui.PkgSetRuleKind
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisActionRow
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisUniformChipGrid
import io.github.noctis.ui.theme.UniformChipItem
import io.github.noctis.ui.theme.NoctisInlineOptionRow
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSegmentedControl
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.NoctisTogglePill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class PolicyListFilter {
    ALL,
    CHECKED,
    RUNNING
}

/**
 * Unified single-LazyColumn policy toggle list used across all per-app toggle screens.
 * Everything scrolls cleanly together — zero pinned mega-headers squeezing the app list!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppTogglePolicyScreen(
    state: MainUiState,
    vm: MainViewModel,
    kind: PkgSetRuleKind,
    description: String,
    masterSwitchLabel: String? = null,
    masterChecked: Boolean = true,
    onMasterToggle: ((Boolean) -> Unit)? = null,
    strategyRowTitle: String? = null,
    strategyRowSummary: String? = null,
    onOpenStrategySheet: (() -> Unit)? = null,
    primaryActionLabel: String? = null,
    primaryActionEnabled: Boolean = true,
    onPrimaryAction: (() -> Unit)? = null,
    extraHeader: (@Composable () -> Unit)? = null,
    rowExtraAction: (@Composable (ManagedAppInfo, Boolean) -> Unit)? = null
) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    var query by remember { mutableStateOf("") }
    var filterTab by remember { mutableStateOf(PolicyListFilter.ALL) }
    var showSystem by remember { mutableStateOf(false) }
    var showFilterMenu by remember { mutableStateOf(false) }

    val activeSet: Set<UserPkg> = when (kind) {
        PkgSetRuleKind.SMART_FREEZE -> state.config.smartFreezePkgs
        PkgSetRuleKind.ENABLE_ON_LAUNCH -> state.config.enableOnLaunchPkgs
        PkgSetRuleKind.BG_RESTRICT -> state.config.bgRestrictPkgs
        PkgSetRuleKind.TASK_REMOVAL_CLEAN -> state.config.taskRemovalCleanPkgs
        PkgSetRuleKind.START_BLOCK -> state.config.startBlockPkgs
        PkgSetRuleKind.RESIDENT -> state.config.residentPkgs
        PkgSetRuleKind.SMART_STANDBY -> state.config.smartStandbyPkgs
        PkgSetRuleKind.APP_LOCK -> state.config.appLockPkgs
        PkgSetRuleKind.TASK_BLUR -> state.config.taskBlurPkgs
        PkgSetRuleKind.OPS_REMINDER_PKG -> state.config.opsReminderPkgs
        PkgSetRuleKind.SENSOR_OFF -> state.config.sensorOffPkgSet()
        PkgSetRuleKind.PREVENT_UNINSTALL -> state.config.preventUninstallPkgs
        PkgSetRuleKind.PREVENT_CLEAR_DATA -> state.config.preventClearDataPkgs
        PkgSetRuleKind.PREVENT_UPDATE -> state.config.preventUpdatePkgs
        PkgSetRuleKind.RECENT_EXCLUDE -> state.config.recentForceExcludePkgs
        PkgSetRuleKind.RECENT_INCLUDE -> state.config.recentForceIncludePkgs
        PkgSetRuleKind.LIGHT_ON_NOTIFICATION -> state.config.lightOnNotificationPkgs
    }

    // Keep sort order pinned while toggling switches so rows stay in place
    var pinnedOrderSet by remember(kind, filterTab, showSystem) { mutableStateOf(activeSet) }
    LaunchedEffect(state.loading) {
        if (!state.loading && pinnedOrderSet.isEmpty() && activeSet.isNotEmpty()) {
            pinnedOrderSet = activeSet
        }
    }

    val filtered = remember(state.apps, pinnedOrderSet, activeSet, query, filterTab, showSystem) {
        val q = query.trim().lowercase()
        state.apps
            .asSequence()
            .filter { showSystem || !it.isSystem || it.userPkg in activeSet || it.userPkg in pinnedOrderSet }
            .filter {
                when (filterTab) {
                    PolicyListFilter.ALL -> true
                    PolicyListFilter.CHECKED -> it.userPkg in activeSet
                    PolicyListFilter.RUNNING -> it.isRunning
                }
            }
            .filter {
                q.isEmpty() ||
                    it.label.lowercase().contains(q) ||
                    it.userPkg.packageName.lowercase().contains(q)
            }
            .sortedWith(
                compareByDescending<ManagedAppInfo> { it.userPkg in pinnedOrderSet }
                    .thenByDescending { it.isRunning }
                    .thenBy { it.userPkg.userId }
                    .thenBy { it.label.lowercase() }
            )
            .toList()
    }

    val hasControlCard = (masterSwitchLabel != null && onMasterToggle != null) ||
        (strategyRowTitle != null && onOpenStrategySheet != null) ||
        (primaryActionLabel != null && onPrimaryAction != null)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (hasControlCard) {
            item(key = "policy_header_card") {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    var needsDivider = false
                    if (masterSwitchLabel != null && onMasterToggle != null) {
                        NoctisSwitchRow(
                            title = masterSwitchLabel,
                            subtitle = null,
                            checked = masterChecked,
                            onCheckedChange = onMasterToggle
                        )
                        needsDivider = true
                    }
                    if (strategyRowTitle != null && onOpenStrategySheet != null) {
                        if (needsDivider) NoctisDivider(insetStart = 16.dp)
                        NoctisActionRow(
                            title = strategyRowTitle,
                            subtitle = strategyRowSummary,
                            icon = Icons.Outlined.Tune,
                            iconTint = MaterialTheme.colorScheme.primary,
                            onClick = onOpenStrategySheet
                        )
                        needsDivider = true
                    }
                    if (primaryActionLabel != null && onPrimaryAction != null) {
                        if (needsDivider) NoctisDivider(insetStart = 16.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onPrimaryAction,
                                enabled = primaryActionEnabled,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(primaryActionLabel, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        if (extraHeader != null) {
            item(key = "policy_extra") {
                extraHeader()
            }
        }

        item(key = "policy_controls") {
            val hasFilter = filterTab != PolicyListFilter.ALL || showSystem
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NoctisSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "搜索应用（共 ${filtered.size} · 已启用 ${activeSet.size}）",
                    modifier = Modifier.weight(1f)
                )
                Box {
                    Surface(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showFilterMenu = true },
                        shape = RoundedCornerShape(14.dp),
                        color = if (hasFilter) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            0.7.dp,
                            if (hasFilter) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else ext.cardBorder
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.FilterList,
                                contentDescription = "筛选列表",
                                tint = if (hasFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            if (hasFilter) {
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
                                .width(228.dp)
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
                                    PolicyListFilter.ALL to "全部",
                                    PolicyListFilter.CHECKED to "已启用 ${activeSet.size}",
                                    PolicyListFilter.RUNNING to "运行中"
                                ).map { (tab, label) ->
                                    UniformChipItem(
                                        label = label,
                                        selected = filterTab == tab,
                                        onClick = { filterTab = tab }
                                    )
                                },
                                columns = 3,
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
        }

        if (filtered.isEmpty()) {
            item(key = "policy_empty") {
                NoctisEmptyState(
                    title = "没有匹配的应用",
                    subtitle = "尝试更改搜索词或切换上方筛选条件"
                )
            }
        } else {
            items(filtered, key = { "${kind.name}_${it.userPkg.toKey()}" }) { app ->
                val checked = app.userPkg in activeSet
                NoctisCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(),
                    cornerRadius = 16.dp,
                    containerColor = if (checked) {
                        MaterialTheme.colorScheme.surfaceContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    onClick = { vm.togglePkgRule(kind, app.userPkg) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 40.dp)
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
                                if (app.isRunning) NoctisPillBadge("运行中", ext.emerald)
                                if (app.isFrozen) NoctisPillBadge("已冻结", ext.frost)
                            }
                            Text(
                                text = app.userPkg.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        rowExtraAction?.invoke(app, checked)
                        Spacer(Modifier.width(4.dp))
                        Switch(checked = checked, onCheckedChange = { vm.togglePkgRule(kind, app.userPkg) })
                    }
                }
            }
        }
    }
}

/** 后台启动管理：应用拦截 + 拦截记录 + 自定义规则 (ALLOW/BLOCK) */
@Composable
fun StartBlockScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    var subTab by remember { mutableIntStateOf(0) }
    val records = state.runtimeStatus?.startRecords.orEmpty()
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }
    var showAddRule by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf(
                "应用拦截 (${cfg.startBlockPkgs.size})",
                "记录 (${records.size})",
                "规则 (${cfg.startRules.size})"
            ),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        when (subTab) {
            0 -> AppTogglePolicyScreen(
                state = state,
                vm = vm,
                kind = PkgSetRuleKind.START_BLOCK,
                description = "拦截关联唤醒与后台自启服务/广播/Provider，内置 FCM 推送豁免。",
                masterSwitchLabel = "启用后台启动拦截",
                masterChecked = cfg.startBlockerEnabled,
                onMasterToggle = { v -> vm.updateConfig { it.copy(startBlockerEnabled = v) } }
            )
            1 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (records.isEmpty()) {
                    item {
                        NoctisEmptyState(
                            title = "暂无拦截记录",
                            subtitle = "在 LSPosed 激活并勾选目标应用后，被拦自启记录将显示于此",
                            icon = Icons.Outlined.Block
                        )
                    }
                }
                items(records) { rec ->
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    NoctisPillBadge(rec.kind, ext.rose)
                                    Text(rec.targetPkg, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                }
                                Text(
                                    fmt.format(Date(rec.timestampMs)),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text("调用方：${rec.callerInfo} · User ${rec.userId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (rec.detail.isNotBlank()) {
                                Text(rec.detail, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("自定义放行 / 拦截规则", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "格式：ALLOW 包名/组件名 或 BLOCK 包名/*（优先级高于应用开关，可精准放行推送服务）。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FilledTonalButton(
                                onClick = { showAddRule = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("新建规则")
                            }
                        }
                    }
                }
                if (cfg.startRules.isEmpty()) {
                    item {
                        NoctisEmptyState(title = "暂无自定义规则", subtitle = "点击上方按钮添加 ALLOW 或 BLOCK 规则")
                    }
                } else {
                    items(cfg.startRules, key = { it }) { rule ->
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(rule, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                                IconButton(onClick = { vm.deleteStartRule(rule) }) {
                                    Icon(Icons.Outlined.DeleteOutline, "删除", tint = ext.rose)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddRule) {
        var isAllow by remember { mutableStateOf(true) }
        var pattern by remember { mutableStateOf("") }
        var pickedApp by remember { mutableStateOf<io.github.noctis.root.ManagedAppInfo?>(null) }
        var showAppPick by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAddRule = false },
            title = { Text("新建自定义启动规则") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    NoctisSegmentedControl(
                        items = listOf("ALLOW 放行", "BLOCK 拦截"),
                        selectedIndex = if (isAllow) 0 else 1,
                        onSelect = { isAllow = it == 0 }
                    )
                    NoctisSelectedAppField(
                        label = "快速选择应用",
                        selectedApp = pickedApp,
                        fallbackText = "",
                        placeholder = "点此挑选应用（自动填入包名）",
                        onClick = { showAppPick = true }
                    )
                    OutlinedTextField(
                        value = pattern,
                        onValueChange = { pattern = it },
                        label = { Text("包名或组件（如 com.pkg/* 或 com.pkg/.PushService）") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val prefix = if (isAllow) "ALLOW " else "BLOCK "
                        vm.addStartRule(prefix + pattern.trim())
                        showAddRule = false
                    },
                    enabled = pattern.isNotBlank()
                ) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showAddRule = false }) { Text("取消") } }
        )
        if (showAppPick) {
            NoctisSingleAppPickerSheet(
                title = "选择要配置启动规则的应用",
                apps = state.apps,
                onlyUserZero = true,
                onDismiss = { showAppPick = false },
                onSelect = { app ->
                    pickedApp = app
                    pattern = "${app.userPkg.packageName}/*"
                    showAppPick = false
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskCleanScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    var subTab by remember { mutableIntStateOf(0) }
    var showSkipSheet by remember { mutableStateOf(false) }

    val skipSummary = buildList {
        if (cfg.taskRemovalSkipNotification) add("有通知跳过")
        if (cfg.taskRemovalSkipAudio) add("播音跳过")
        if (cfg.taskRemovalSkipVpn) add("VPN跳过")
    }.ifEmpty { listOf("无跳过保护") }.joinToString(" · ")

    val cleanCount = cfg.taskRemovalCleanPkgs.size
    val cardRuleCount = cfg.recentForceExcludePkgs.size + cfg.recentForceIncludePkgs.size

    Column(modifier = Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf("划卡即清 ($cleanCount)", "最近任务卡片 ($cardRuleCount)"),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (subTab == 0) {
            AppTogglePolicyScreen(
                state = state,
                vm = vm,
                kind = PkgSetRuleKind.TASK_REMOVAL_CLEAN,
                description = "完全独立任务清理名单（留空不清理，不会回退后台限制名单）。已接入系统 RecentTasks 回调，划卡后自动跳过前台与同包多任务（如划掉小程序不杀主微信）。",
                masterSwitchLabel = "划掉最近任务卡片立即强停",
                masterChecked = cfg.cleanOnTaskRemovedEnabled,
                onMasterToggle = { v -> vm.updateConfig { it.copy(cleanOnTaskRemovedEnabled = v) } },
                strategyRowTitle = "跳过保护条件（实时检测）",
                strategyRowSummary = skipSummary,
                onOpenStrategySheet = { showSkipSheet = true },
                rowExtraAction = { app, _ ->
                    if (app.isRunning) {
                        IconButton(onClick = { vm.forceStopSingle(app) }) {
                            Icon(Icons.Outlined.StopCircle, contentDescription = "强停", tint = ext.rose)
                        }
                    }
                }
            )
        } else {
            // Unified 3-state mutually exclusive Recent Task Card visibility selector (默认 / 隐藏 / 强制显示)
            var query by remember { mutableStateOf("") }
            var onlyConfigured by remember { mutableStateOf(false) }
            var showSystem by remember { mutableStateOf(false) }

            val apps = remember(state.apps, cfg.recentForceExcludePkgs, cfg.recentForceIncludePkgs, query, onlyConfigured, showSystem) {
                val q = query.trim().lowercase()
                state.apps
                    .asSequence()
                    .filter {
                        val configured = PolicyEngine.getRecentTaskMode(cfg, it.userPkg) != PolicyEngine.RecentTaskExcludeMode.DEFAULT
                        showSystem || !it.isSystem || configured
                    }
                    .filter { !onlyConfigured || PolicyEngine.getRecentTaskMode(cfg, it.userPkg) != PolicyEngine.RecentTaskExcludeMode.DEFAULT }
                    .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
                    .sortedWith(
                        compareByDescending<ManagedAppInfo> {
                            PolicyEngine.getRecentTaskMode(cfg, it.userPkg) != PolicyEngine.RecentTaskExcludeMode.DEFAULT
                        }
                            .thenBy { it.userPkg.userId }
                            .thenBy { it.label.lowercase() }
                    )
                    .toList()
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "recents_desc") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("最近任务卡片可见性（三态互斥）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "「隐藏」通过 RecentTasks + Intent 双切点隐藏卡片；「强制显示」同时剥离 Intent 与 AndroidManifest 静态 excludeFromRecents 标记。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            NoctisSearchBar(
                                query = query,
                                onQueryChange = { query = it },
                                placeholder = "搜索应用（已配置 $cardRuleCount）"
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NoctisTogglePill(
                                    label = "仅已配置 ($cardRuleCount)",
                                    selected = onlyConfigured,
                                    onClick = { onlyConfigured = !onlyConfigured }
                                )
                                NoctisTogglePill(
                                    label = "显示系统应用",
                                    selected = showSystem,
                                    onClick = { showSystem = !showSystem }
                                )
                            }
                        }
                    }
                }

                items(apps, key = { "rt_${it.userPkg.toKey()}" }) { app ->
                    val mode = PolicyEngine.getRecentTaskMode(cfg, app.userPkg)
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 38.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                        if (app.userPkg.userId != 0) NoctisPillBadge("双开${app.userPkg.userId}", ext.amber)
                                        if (mode == PolicyEngine.RecentTaskExcludeMode.EXCLUDE) NoctisPillBadge("隐藏", ext.violet)
                                        if (mode == PolicyEngine.RecentTaskExcludeMode.INCLUDE) NoctisPillBadge("强显", ext.emerald)
                                    }
                                    Text(app.userPkg.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            NoctisSegmentedControl(
                                items = PolicyEngine.RecentTaskExcludeMode.entries.map { it.label },
                                selectedIndex = mode.ordinal,
                                onSelect = { idx ->
                                    vm.setRecentTaskMode(app.userPkg, PolicyEngine.RecentTaskExcludeMode.entries[idx])
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSkipSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSkipSheet = false },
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
                Text("划卡清理跳过条件", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    NoctisSwitchRow(
                        title = "存在通知时跳过",
                        checked = cfg.taskRemovalSkipNotification,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(taskRemovalSkipNotification = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow(
                        title = "正在播放音频时跳过",
                        checked = cfg.taskRemovalSkipAudio,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(taskRemovalSkipAudio = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow(
                        title = "存在 VPN 连接时跳过",
                        checked = cfg.taskRemovalSkipVpn,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(taskRemovalSkipVpn = v) } }
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BgRestrictScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    var showStrategySheet by remember { mutableStateOf(false) }

    val delayTxt = if (cfg.bgRestrictDelaySeconds == 0) "立即" else "${cfg.bgRestrictDelaySeconds}秒"
    val skipCount = listOf(cfg.bgSkipForeground, cfg.bgSkipAudioFocus, cfg.bgSkipNotification, cfg.bgSkipRecentTask).count { it }

    AppTogglePolicyScreen(
        state = state,
        vm = vm,
        kind = PkgSetRuleKind.BG_RESTRICT,
        description = "熄屏后自动强行停止勾选的运行中应用，支持 4 项安全跳过保护。",
        masterSwitchLabel = "熄屏自动清理受限后台",
        masterChecked = cfg.bgRestrictScreenOffEnabled,
        onMasterToggle = { v -> vm.updateConfig { it.copy(bgRestrictScreenOffEnabled = v) } },
        strategyRowTitle = "延迟与跳过保护",
        strategyRowSummary = "熄屏延迟 $delayTxt · 已开启 $skipCount/4 项保护",
        onOpenStrategySheet = { showStrategySheet = true },
        primaryActionLabel = "立即强停全部受限应用",
        primaryActionEnabled = !state.busy,
        onPrimaryAction = { vm.forceStopAllRestricted() },
        rowExtraAction = { app, _ ->
            if (app.isRunning) {
                IconButton(onClick = { vm.forceStopSingle(app) }) {
                    Icon(Icons.Outlined.StopCircle, contentDescription = "立即强停", tint = ext.rose)
                }
            }
        }
    )

    if (showStrategySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showStrategySheet = false },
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
                Text("后台清理策略", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                DelayChipRow("熄屏清理延迟", cfg.bgRestrictDelaySeconds) { sec ->
                    vm.updateConfig { it.copy(bgRestrictDelaySeconds = sec) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSectionHeader("满足以下条件时跳过清理")
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                        NoctisSwitchRow(
                            title = "跳过前台应用",
                            checked = cfg.bgSkipForeground,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(bgSkipForeground = v, protectForeground = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "跳过正在播放音频",
                            checked = cfg.bgSkipAudioFocus,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(bgSkipAudioFocus = v, protectAudioFocus = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "跳过存在通知的应用",
                            checked = cfg.bgSkipNotification,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(bgSkipNotification = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "跳过最近任务中的卡片",
                            checked = cfg.bgSkipRecentTask,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(bgSkipRecentTask = v) } }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
fun ResidentScreen(state: MainUiState, vm: MainViewModel) {
    val ext = LocalNoctisColors.current
    AppTogglePolicyScreen(
        state = state,
        vm = vm,
        kind = PkgSetRuleKind.RESIDENT,
        description = "绝对豁免一键加速、熄屏冻结、后台清理、划卡清理、乖巧模式与自启拦截；开启后可一键加入系统电池白名单。",
        rowExtraAction = { app, checked ->
            if (checked) {
                IconButton(onClick = { vm.whitelistBattery(app) }) {
                    Icon(Icons.Outlined.BatteryChargingFull, contentDescription = "加入电池白名单", tint = ext.emerald)
                }
            }
        }
    )
}

@Composable
fun DelayChipRow(label: String, selectedSec: Int, onSelect: (Int) -> Unit) {
    val opts = listOf(0 to "立即", 5 to "5秒", 15 to "15秒", 30 to "30秒", 60 to "1分", 300 to "5分")
    val idx = opts.indexOfFirst { it.first == selectedSec }.coerceAtLeast(0)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NoctisSectionHeader(label)
        NoctisInlineOptionRow(
            options = opts.map { it.second },
            selectedIndex = idx,
            onSelect = { onSelect(opts[it].first) }
        )
    }
}
