package io.github.noctis.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import io.github.noctis.model.UserPkg
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.PkgSetRuleKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    extraHeader: (@Composable () -> Unit)? = null,
    rowExtraAction: (@Composable (ManagedAppInfo, Boolean) -> Unit)? = null
) {
    var query by remember { mutableStateOf("") }
    var onlyChecked by remember { mutableStateOf(false) }
    var onlyRunning by remember { mutableStateOf(false) }
    var showSystem by remember { mutableStateOf(false) }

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

    val filtered = remember(state.apps, activeSet, query, onlyChecked, onlyRunning, showSystem) {
        val q = query.trim().lowercase()
        state.apps
            .asSequence()
            .filter { showSystem || !it.isSystem || it.userPkg in activeSet }
            .filter { !onlyChecked || it.userPkg in activeSet }
            .filter { !onlyRunning || it.isRunning }
            .filter {
                q.isEmpty() ||
                    it.label.lowercase().contains(q) ||
                    it.userPkg.packageName.lowercase().contains(q)
            }
            .sortedWith(
                compareByDescending<ManagedAppInfo> { it.userPkg in activeSet }
                    .thenByDescending { it.isRunning }
                    .thenBy { it.userPkg.userId }
                    .thenBy { it.label.lowercase() }
            )
            .toList()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (masterSwitchLabel != null && onMasterToggle != null) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(masterSwitchLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(checked = masterChecked, onCheckedChange = onMasterToggle)
                    }
                }
            }
            extraHeader?.invoke()
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索应用（匹配 ${filtered.size} / 已勾选 ${activeSet.size}）") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = onlyChecked, onClick = { onlyChecked = !onlyChecked }, label = { Text("已勾选 (${activeSet.size})") })
                FilterChip(selected = onlyRunning, onClick = { onlyRunning = !onlyRunning }, label = { Text("运行中") })
                FilterChip(selected = showSystem, onClick = { showSystem = !showSystem }, label = { Text("显示系统应用") })
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { "${kind.name}_${it.userPkg.toKey()}" }) { app ->
                val checked = app.userPkg in activeSet
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (checked) {
                        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                    } else CardDefaults.cardColors()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconImage(app.userPkg.packageName, app.label, app.isFrozen)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (app.userPkg.userId != 0) MiniTag("双开${app.userPkg.userId}")
                                if (app.isRunning) MiniTag("运行中")
                                if (app.isFrozen) MiniTag("已冻结")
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
                        Switch(checked = checked, onCheckedChange = { vm.togglePkgRule(kind, app.userPkg) })
                    }
                }
            }
        }
    }
}

/** 后台启动管理：应用拦截 + 拦截记录 + 自定义规则 (ALLOW/BLOCK) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StartBlockScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var subTab by remember { mutableIntStateOf(0) }
    val records = state.runtimeStatus?.startRecords.orEmpty()
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }
    var showAddRule by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = subTab) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("应用拦截 (${cfg.startBlockPkgs.size})", style = MaterialTheme.typography.labelSmall) })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("拦截记录 (${records.size})", style = MaterialTheme.typography.labelSmall) })
            Tab(selected = subTab == 2, onClick = { subTab = 2 }, text = { Text("自定义规则 (${cfg.startRules.size})", style = MaterialTheme.typography.labelSmall) })
        }

        when (subTab) {
            0 -> AppTogglePolicyScreen(
                state = state,
                vm = vm,
                kind = PkgSetRuleKind.START_BLOCK,
                description = "通过 ActiveServices (startService/bindService 安全放空) + IntentFirewall (仅广播) + ContentProviderHelper 拦截关联唤醒，避免调用方崩溃（内置 FCM 豁免）。",
                masterSwitchLabel = "启用后台启动拦截",
                masterChecked = cfg.startBlockerEnabled,
                onMasterToggle = { v -> vm.updateConfig { it.copy(startBlockerEnabled = v) } }
            )
            1 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (records.isEmpty()) {
                    item {
                        Text(
                            "暂无后台自启拦截记录（在 LSPosed 激活并勾选目标应用后将实时记录被拦服务/绑定/广播/Provider）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(records) { rec ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    MiniTag(rec.kind)
                                    Text(rec.targetPkg, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                }
                                Text(fmt.format(Date(rec.timestampMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("调用方：${rec.callerInfo} · User ${rec.userId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (rec.detail.isNotBlank()) {
                                Text(rec.detail, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("自定义启动放行 / 拦截规则", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "格式：ALLOW 包名/组件名 或 BLOCK 包名/*（优先级高于应用开关，可用于放行特定推送服务）。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FilledTonalButton(onClick = { showAddRule = true }) {
                                Icon(Icons.Outlined.Add, null)
                                Spacer(Modifier.width(6.dp))
                                Text("新建规则")
                            }
                        }
                    }
                }
                items(cfg.startRules, key = { it }) { rule ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(rule, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                            IconButton(onClick = { vm.deleteStartRule(rule) }) { Icon(Icons.Outlined.Delete, "删除") }
                        }
                    }
                }
            }
        }
    }

    if (showAddRule) {
        var isAllow by remember { mutableStateOf(true) }
        var pattern by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddRule = false },
            title = { Text("新建自定义启动规则") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = isAllow, onClick = { isAllow = true }, label = { Text("ALLOW (放行)") })
                        FilterChip(selected = !isAllow, onClick = { isAllow = false }, label = { Text("BLOCK (拦截)") })
                    }
                    OutlinedTextField(
                        value = pattern,
                        onValueChange = { pattern = it },
                        label = { Text("包名或组件匹配（如 com.pkg/.PushService 或 com.pkg/*）") },
                        singleLine = true,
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
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskCleanScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var subTab by remember { mutableIntStateOf(0) }
    val cleanCount = cfg.taskRemovalCleanPkgs.size
    val tabs = listOf(
        "划卡即清 ($cleanCount)",
        "隐藏卡片 (${cfg.recentForceExcludePkgs.size})",
        "强制显示 (${cfg.recentForceIncludePkgs.size})"
    )
    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = subTab) {
            tabs.forEachIndexed { idx, label ->
                Tab(selected = subTab == idx, onClick = { subTab = idx }, text = { Text(label, style = MaterialTheme.typography.labelSmall) })
            }
        }
        when (subTab) {
            0 -> AppTogglePolicyScreen(
                state = state,
                vm = vm,
                kind = PkgSetRuleKind.TASK_REMOVAL_CLEAN,
                description = "独立任务清理名单：划掉最近任务卡片后立即强停勾选应用（若本名单为空，自动沿用「后台运行限制」名单）。",
                masterSwitchLabel = "划掉最近任务卡片立即强停",
                masterChecked = cfg.cleanOnTaskRemovedEnabled,
                onMasterToggle = { v -> vm.updateConfig { it.copy(cleanOnTaskRemovedEnabled = v) } },
                extraHeader = {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = cfg.taskRemovalSkipNotification,
                            onClick = { vm.updateConfig { it.copy(taskRemovalSkipNotification = !it.taskRemovalSkipNotification) } },
                            label = { Text("有通知跳过") }
                        )
                        FilterChip(
                            selected = cfg.taskRemovalSkipAudio,
                            onClick = { vm.updateConfig { it.copy(taskRemovalSkipAudio = !it.taskRemovalSkipAudio) } },
                            label = { Text("有音频跳过") }
                        )
                        FilterChip(
                            selected = cfg.taskRemovalSkipVpn,
                            onClick = { vm.updateConfig { it.copy(taskRemovalSkipVpn = !it.taskRemovalSkipVpn) } },
                            label = { Text("有 VPN 跳过") }
                        )
                    }
                },
                rowExtraAction = { app, _ ->
                    if (app.isRunning) {
                        IconButton(onClick = { vm.forceStopSingle(app) }) {
                            Icon(Icons.Outlined.StopCircle, contentDescription = "强停")
                        }
                    }
                }
            )
            1 -> AppTogglePolicyScreen(
                state = state,
                vm = vm,
                kind = PkgSetRuleKind.RECENT_EXCLUDE,
                description = "通过 RecentTasks Hook 从系统最近任务列表中强制隐藏勾选应用的卡片。"
            )
            else -> AppTogglePolicyScreen(
                state = state,
                vm = vm,
                kind = PkgSetRuleKind.RECENT_INCLUDE,
                description = "启动勾选应用时自动移除 FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS，确保卡片始终显示在最近任务中。"
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BgRestrictScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    AppTogglePolicyScreen(
        state = state,
        vm = vm,
        kind = PkgSetRuleKind.BG_RESTRICT,
        description = "熄屏后自动强行停止勾选的运行中应用，支持 4 项安全跳过保护条件。",
        masterSwitchLabel = "熄屏自动清理受限后台",
        masterChecked = cfg.bgRestrictScreenOffEnabled,
        onMasterToggle = { v -> vm.updateConfig { it.copy(bgRestrictScreenOffEnabled = v) } },
        extraHeader = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("清理保护（满足以下任一条件跳过清理）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = cfg.bgSkipForeground,
                        onClick = { vm.updateConfig { it.copy(bgSkipForeground = !it.bgSkipForeground, protectForeground = !it.bgSkipForeground) } },
                        label = { Text("跳过前台") }
                    )
                    FilterChip(
                        selected = cfg.bgSkipAudioFocus,
                        onClick = { vm.updateConfig { it.copy(bgSkipAudioFocus = !it.bgSkipAudioFocus, protectAudioFocus = !it.bgSkipAudioFocus) } },
                        label = { Text("跳过播放音频") }
                    )
                    FilterChip(
                        selected = cfg.bgSkipNotification,
                        onClick = { vm.updateConfig { it.copy(bgSkipNotification = !it.bgSkipNotification) } },
                        label = { Text("跳过有通知") }
                    )
                    FilterChip(
                        selected = cfg.bgSkipRecentTask,
                        onClick = { vm.updateConfig { it.copy(bgSkipRecentTask = !it.bgSkipRecentTask) } },
                        label = { Text("跳过最近任务") }
                    )
                }
                DelayChipRow("熄屏清理延迟", cfg.bgRestrictDelaySeconds) { sec ->
                    vm.updateConfig { it.copy(bgRestrictDelaySeconds = sec) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { vm.forceStopAllRestricted() },
                        enabled = !state.busy,
                        modifier = Modifier.weight(1f)
                    ) { Text("立即强停全部受限应用") }
                }
            }
        },
        rowExtraAction = { app, _ ->
            if (app.isRunning) {
                IconButton(onClick = { vm.forceStopSingle(app) }) {
                    Icon(Icons.Outlined.StopCircle, contentDescription = "立即强停")
                }
            }
        }
    )
}

@Composable
fun ResidentScreen(state: MainUiState, vm: MainViewModel) {
    AppTogglePolicyScreen(
        state = state,
        vm = vm,
        kind = PkgSetRuleKind.RESIDENT,
        description = "后台保护白名单：绝对豁免一键加速、熄屏冻结、后台清理、划卡清理、乖巧模式和自启拦截；可一键加入系统电池白名单。",
        rowExtraAction = { app, checked ->
            if (checked) {
                IconButton(onClick = { vm.whitelistBattery(app) }) {
                    Icon(Icons.Outlined.BatteryChargingFull, contentDescription = "加入电池白名单")
                }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DelayChipRow(label: String, selectedSec: Int, onSelect: (Int) -> Unit) {
    val opts = listOf(0 to "立即", 5 to "5秒", 15 to "15秒", 30 to "30秒", 60 to "1分", 300 to "5分")
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            opts.forEach { (sec, text) ->
                FilterChip(selected = selectedSec == sec, onClick = { onSelect(sec) }, label = { Text(text) })
            }
        }
    }
}
