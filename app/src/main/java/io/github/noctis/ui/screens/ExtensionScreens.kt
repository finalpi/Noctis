package io.github.noctis.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import io.github.noctis.model.LaunchOtherAppMode
import io.github.noctis.model.ProfileAction
import io.github.noctis.model.ProfileRule
import io.github.noctis.model.ProfileTrigger
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.PkgSetRuleKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 移花接木 (Activity Trampoline + 可视化 Activity 选择器) */
@Composable
fun TrampolineScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var showAdd by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("启用移花接木", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("在 ActivityStarter 解析前改写目标 ComponentName（如跳过开屏广告页、替换内置浏览器）。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = cfg.trampolineEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(trampolineEnabled = v) } })
                    }
                    FilledTonalButton(onClick = { showAdd = true }) {
                        Icon(Icons.Outlined.Add, null)
                        Spacer(Modifier.width(6.dp))
                        Text("新建替换规则")
                    }
                }
            }
        }
        items(cfg.trampolineRules, key = { it.id }) { rule ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(rule.note.ifBlank { "${rule.fromPackage} -> ${rule.toPackage}" }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text("源：${rule.fromPackage}/${rule.fromActivity}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        Text("替：${rule.toPackage}/${rule.toActivity}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                    }
                    Switch(checked = rule.enabled, onCheckedChange = { vm.toggleTrampolineRule(rule.id) })
                    IconButton(onClick = { vm.deleteTrampolineRule(rule.id) }) { Icon(Icons.Outlined.Delete, "删除") }
                }
            }
        }
    }

    if (showAdd) {
        var fromPkg by remember { mutableStateOf("") }
        var fromAct by remember { mutableStateOf("*") }
        var toPkg by remember { mutableStateOf("") }
        var toAct by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var pickerMode by remember { mutableStateOf<String?>(null) } // "from" or "to"
        var pickerActivities by remember { mutableStateOf<List<String>>(emptyList()) }
        var pickerAppPkg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("新建移花接木规则") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { pickerMode = "from"; pickerAppPkg = null; pickerActivities = emptyList() }, modifier = Modifier.weight(1f)) {
                            Text("挑选源页面")
                        }
                        OutlinedButton(onClick = { pickerMode = "to"; pickerAppPkg = null; pickerActivities = emptyList() }, modifier = Modifier.weight(1f)) {
                            Text("挑选目标页")
                        }
                    }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("规则备注") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = fromPkg, onValueChange = { fromPkg = it }, label = { Text("源包名 (fromPackage)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = fromAct, onValueChange = { fromAct = it }, label = { Text("源 Activity（* 匹配全部）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = toPkg, onValueChange = { toPkg = it }, label = { Text("目标包名 (toPackage)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = toAct, onValueChange = { toAct = it }, label = { Text("目标 Activity 完整类名") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.addTrampolineRule(fromPkg, fromAct, toPkg, toAct, note)
                        showAdd = false
                    },
                    enabled = fromPkg.isNotBlank() && toPkg.isNotBlank() && toAct.isNotBlank()
                ) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("取消") } }
        )

        if (pickerMode != null) {
            var pQuery by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { pickerMode = null },
                title = { Text(if (pickerAppPkg == null) "选择应用" else "选择 Activity (${pickerAppPkg})") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = pQuery,
                            onValueChange = { pQuery = it },
                            placeholder = { Text(if (pickerAppPkg == null) "搜索应用" else "搜索 Activity") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (pickerAppPkg == null) {
                            val list = state.apps.filter {
                                val q = pQuery.trim().lowercase()
                                it.userPkg.userId == 0 && (q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q))
                            }
                            LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                items(list, key = { it.userPkg.packageName }) { app ->
                                    Card(Modifier.fillMaxWidth().clickable {
                                        pickerAppPkg = app.userPkg.packageName
                                        pQuery = ""
                                        vm.loadActivitiesForPicker(app.userPkg.packageName) { pickerActivities = it }
                                    }) {
                                        Column(Modifier.padding(10.dp)) {
                                            Text(app.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            Text(app.userPkg.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        } else {
                            val list = pickerActivities.filter { pQuery.isBlank() || it.lowercase().contains(pQuery.trim().lowercase()) }
                            LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                items(list, key = { it }) { act ->
                                    Card(Modifier.fillMaxWidth().clickable {
                                        if (pickerMode == "from") {
                                            fromPkg = pickerAppPkg!!
                                            fromAct = act
                                        } else {
                                            toPkg = pickerAppPkg!!
                                            toAct = act
                                        }
                                        pickerMode = null
                                    }) {
                                        Column(Modifier.padding(10.dp)) {
                                            Text(act.substringAfterLast('.'), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            Text(act, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { pickerMode = null }) { Text("关闭") } }
            )
        }
    }
}

/** 情景模式 (Profile Engine) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var showAdd by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("启用情景模式引擎", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("在 system_server 内按触发条件（熄屏/亮屏/切后台/低电量/充电/Wi-Fi/启动/划卡）自动执行冻结、强停、乖巧闲置或提示。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = cfg.profileEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(profileEnabled = v) } })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { showAdd = true }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Add, null)
                            Spacer(Modifier.width(4.dp))
                            Text("新建规则")
                        }
                        OutlinedButton(onClick = { vm.loadBuiltinProfileTemplates() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.AutoAwesome, null)
                            Spacer(Modifier.width(4.dp))
                            Text("导入 7 条模板")
                        }
                    }
                }
            }
        }
        items(cfg.profileRules, key = { it.id }) { rule ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(rule.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(
                            "触发：${rule.trigger.label} (匹配 ${rule.matchPackage}) · 延迟 ${rule.delaySeconds}s",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "动作：${rule.action.label}${if (rule.actionTarget.isNotBlank()) " -> ${rule.actionTarget}" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Switch(checked = rule.enabled, onCheckedChange = { vm.toggleProfileRule(rule.id) })
                    IconButton(onClick = { vm.deleteProfileRule(rule.id) }) { Icon(Icons.Outlined.Delete, "删除") }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var trigger by remember { mutableStateOf(ProfileTrigger.SCREEN_OFF) }
        var matchPkg by remember { mutableStateOf("*") }
        var delayStr by remember { mutableStateOf("0") }
        var action by remember { mutableStateOf(ProfileAction.FORCE_STOP) }
        var target by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("新建情景模式规则") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("规则名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("触发事件", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ProfileTrigger.entries.forEach { t ->
                            FilterChip(selected = trigger == t, onClick = { trigger = t }, label = { Text(t.label, style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                    OutlinedTextField(value = matchPkg, onValueChange = { matchPkg = it }, label = { Text("触发匹配包名（* 为全部）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = delayStr, onValueChange = { if (it.all(Char::isDigit)) delayStr = it }, label = { Text("延迟秒数") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("执行动作", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ProfileAction.entries.forEach { a ->
                            FilterChip(selected = action == a, onClick = { action = a }, label = { Text(a.label, style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                    OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("动作目标（如 0:com.taobao.taobao 或提示内容）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.addProfileRule(
                            ProfileRule(
                                id = "pr_${System.currentTimeMillis()}",
                                name = name.ifBlank { "${trigger.label} -> ${action.label}" },
                                enabled = true,
                                trigger = trigger,
                                matchPackage = matchPkg.ifBlank { "*" },
                                delaySeconds = delayStr.toIntOrNull() ?: 0,
                                action = action,
                                actionTarget = target.trim()
                            )
                        )
                        showAdd = false
                    }
                ) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("取消") } }
        )
    }
}

/** 乖巧模式 (6 项策略子开关 + 切后台/熄屏触发) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartStandbyScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    AppTogglePolicyScreen(
        state = state,
        vm = vm,
        kind = PkgSetRuleKind.SMART_STANDBY,
        description = "不隐藏桌面图标，应用切后台或熄屏后按下方 6 项子策略优雅休眠并压制后台服务唤醒。",
        masterSwitchLabel = "启用乖巧模式",
        masterChecked = cfg.smartStandbyEnabled,
        onMasterToggle = { v -> vm.updateConfig { it.copy(smartStandbyEnabled = v) } },
        extraHeader = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("乖巧策略子开关（6 项）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = cfg.standbyStopService,
                        onClick = { vm.updateConfig { it.copy(standbyStopService = !it.standbyStopService) } },
                        label = { Text("停止后台服务") }
                    )
                    FilterChip(
                        selected = cfg.standbyUnbindService,
                        onClick = { vm.updateConfig { it.copy(standbyUnbindService = !it.standbyUnbindService) } },
                        label = { Text("解绑服务") }
                    )
                    FilterChip(
                        selected = cfg.standbySetInactive,
                        onClick = { vm.updateConfig { it.copy(standbySetInactive = !it.standbySetInactive) } },
                        label = { Text("置为闲置(Inactive)") }
                    )
                    FilterChip(
                        selected = cfg.standbyBlockBgServiceStart,
                        onClick = { vm.updateConfig { it.copy(standbyBlockBgServiceStart = !it.standbyBlockBgServiceStart) } },
                        label = { Text("拦截后台启服务") }
                    )
                    FilterChip(
                        selected = cfg.standbyBypassNotification,
                        onClick = { vm.updateConfig { it.copy(standbyBypassNotification = !it.standbyBypassNotification) } },
                        label = { Text("有通知跳过") }
                    )
                    FilterChip(
                        selected = cfg.standbyBypassVisibleWindow,
                        onClick = { vm.updateConfig { it.copy(standbyBypassVisibleWindow = !it.standbyBypassVisibleWindow) } },
                        label = { Text("有悬浮窗跳过") }
                    )
                }
                FilledTonalButton(
                    onClick = { vm.applySmartStandbyNow() },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("立即将勾选应用置为乖巧闲置") }
            }
        }
    )
}

/** 唤醒锁拦截 (当前正持有 / 历史与拦截双视图) */
@Composable
fun WakeLockScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var subTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }

    val heldKeys = state.runtimeStatus?.heldWakeLocks.orEmpty()
    val allKeys = remember(state.runtimeStatus?.seenWakelocks, cfg.blockedWakelocks, heldKeys, query, subTab) {
        val q = query.trim().lowercase()
        val base = if (subTab == 0) heldKeys else (cfg.blockedWakelocks + state.runtimeStatus?.seenWakelocks.orEmpty() + heldKeys).distinct()
        base.filter { q.isEmpty() || it.lowercase().contains(q) }
            .sortedByDescending { it in cfg.blockedWakelocks }
    }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = subTab) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("当前正持有 (${heldKeys.size})") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("历史与已拦截 (${cfg.blockedWakelocks.size})") })
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("启用唤醒锁拦截", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("实时追踪 PowerManagerService 持有与释放，按 包名|Tag 或 包名|* 拦截耗电唤醒锁。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = cfg.wakelockBlockerEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(wakelockBlockerEnabled = v) } })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索包名或 Tag（${allKeys.size}）") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(onClick = { showAdd = true }) { Icon(Icons.Outlined.Add, "手动添加") }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (allKeys.isEmpty()) {
                item {
                    Text(
                        if (subTab == 0) "当前暂无活跃持有中的唤醒锁（激活 LSPosed 后自动实时上报）。" else "尚未观测到唤醒锁记录；也可点右侧 + 手动添加 包名|*。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(allKeys, key = { "${subTab}_$it" }) { key ->
                val parts = key.split('|', limit = 2)
                val pkg = parts.getOrElse(0) { key }
                val tag = parts.getOrElse(1) { "*" }
                val blocked = key in cfg.blockedWakelocks
                val held = key in heldKeys
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (blocked) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)) else CardDefaults.cardColors()
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (held) MiniTag("持有中")
                                Text(tag, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                            }
                            Text(pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = blocked, onCheckedChange = { vm.toggleBlockedWakeLock(key) })
                    }
                }
            }
        }
    }

    if (showAdd) {
        var pkg by remember { mutableStateOf("") }
        var tag by remember { mutableStateOf("*") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("添加拦截唤醒锁") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = pkg, onValueChange = { pkg = it }, label = { Text("应用包名") }, singleLine = true)
                    OutlinedTextField(value = tag, onValueChange = { tag = it }, label = { Text("WakeLock Tag（* 拦截该应用全部）") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.toggleBlockedWakeLock("${pkg.trim()}|${tag.trim().ifBlank { "*" }}")
                        showAdd = false
                    },
                    enabled = pkg.isNotBlank()
                ) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("取消") } }
        )
    }
}

/** 经典双开 (Dual Apps / Multi-User Clone + UserTypeFactory Hook 上限突破) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DualAppsScreen(state: MainUiState, vm: MainViewModel) {
    val cloneUsers = remember(state.users) { state.users.filter { it.id != 0 } }
    var selectedCloneUserId by remember(cloneUsers) { mutableIntStateOf(cloneUsers.firstOrNull()?.id ?: -1) }
    var query by remember { mutableStateOf("") }

    val clonedPkgs = remember(state.apps, selectedCloneUserId) {
        state.apps.filter { it.userPkg.userId == selectedCloneUserId }.associateBy { it.userPkg.packageName }
    }
    val user0Apps = remember(state.apps, query, clonedPkgs) {
        val q = query.trim().lowercase()
        state.apps
            .filter { it.userPkg.userId == 0 && !it.isSystem && (q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q)) }
            .sortedByDescending { it.userPkg.packageName in clonedPkgs }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("系统多用户与双开空间（已 Hook UserTypeFactory 突破多开数量上限）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.users.forEach { u ->
                            FilterChip(
                                selected = u.id == selectedCloneUserId,
                                onClick = { if (u.id != 0) selectedCloneUserId = u.id },
                                label = { Text("${u.name} (ID ${u.id}${if (u.running) "·运行中" else ""})") }
                            )
                        }
                    }
                    FilledTonalButton(onClick = { vm.createCloneUser() }, enabled = !state.busy) {
                        Icon(Icons.Outlined.Add, null)
                        Spacer(Modifier.width(6.dp))
                        Text("创建新的双开用户空间")
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索主空间应用一键双开到 User $selectedCloneUserId") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (selectedCloneUserId <= 0) {
            Text(
                "当前未检测到双开用户空间，可点击上方按钮创建一个。",
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(user0Apps, key = { it.userPkg.packageName }) { app ->
                val cloned = clonedPkgs[app.userPkg.packageName]
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (cloned != null) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)) else CardDefaults.cardColors()
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIconImage(app.userPkg.packageName, app.label, cloned?.isFrozen == true)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                if (cloned != null) MiniTag("已双开 ($selectedCloneUserId)")
                            }
                            Text(app.userPkg.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (cloned != null) {
                            IconButton(onClick = { vm.launchApp(cloned) }) { Icon(Icons.Outlined.PlayArrow, "启动双开") }
                            IconButton(onClick = { vm.removeClonedApp(app.userPkg.packageName, selectedCloneUserId) }) { Icon(Icons.Outlined.Delete, "移除双开") }
                        } else {
                            FilledTonalButton(onClick = { vm.cloneAppToUser(app.userPkg.packageName, selectedCloneUserId) }, enabled = !state.busy) {
                                Text("双开")
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 打开其他应用 (4 模式: 允许 / 每次询问弹窗 / 仅白名单 / 静默禁止) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LaunchOtherAppScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var query by remember { mutableStateOf("") }
    var editingWhitelistApp by remember { mutableStateOf<ManagedAppInfo?>(null) }

    val apps = remember(state.apps, cfg.launchOtherAppRules, query) {
        val q = query.trim().lowercase()
        state.apps
            .filter { (!it.isSystem || it.userPkg in cfg.launchOtherAppRules) && (q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q)) }
            .sortedByDescending { it.userPkg in cfg.launchOtherAppRules }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("启用「打开其他应用」管控", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("支持 4 种跳转策略：允许 / 每次询问（弹窗+记住+复制 Intent） / 仅白名单 / 静默禁止。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = cfg.launchOtherAppEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(launchOtherAppEnabled = v) } })
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索应用设置跳转权限（已限制 ${cfg.launchOtherAppRules.size}）") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(apps, key = { it.userPkg.toKey() }) { app ->
                val rule = cfg.launchOtherAppRules[app.userPkg]
                val mode = rule?.mode ?: LaunchOtherAppMode.ALLOW
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (mode != LaunchOtherAppMode.ALLOW) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)) else CardDefaults.cardColors()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(app.userPkg.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (mode == LaunchOtherAppMode.ASK || mode == LaunchOtherAppMode.ALLOW_WHITELIST) {
                                OutlinedButton(onClick = { editingWhitelistApp = app }) {
                                    Text("白名单(${rule?.allowedTargets?.size ?: 0})")
                                }
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LaunchOtherAppMode.entries.forEach { m ->
                                FilterChip(
                                    selected = mode == m,
                                    onClick = { vm.setLaunchOtherAppRule(app.userPkg, m) },
                                    label = { Text(m.label) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editingWhitelistApp?.let { callerApp ->
        val rule = cfg.launchOtherAppRules[callerApp.userPkg]
        val mode = rule?.mode ?: LaunchOtherAppMode.ALLOW_WHITELIST
        var selectedTargets by remember(callerApp) { mutableStateOf(rule?.allowedTargets ?: emptySet()) }
        var wQuery by remember { mutableStateOf("") }
        val candidates = remember(state.apps, wQuery, selectedTargets) {
            val q = wQuery.trim().lowercase()
            state.apps
                .filter { it.userPkg.userId == 0 && (!it.isSystem || it.userPkg.packageName in selectedTargets) }
                .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
                .sortedByDescending { it.userPkg.packageName in selectedTargets }
        }
        AlertDialog(
            onDismissRequest = { editingWhitelistApp = null },
            title = { Text("允许「${callerApp.label}」跳转的目标白名单") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = wQuery,
                        onValueChange = { wQuery = it },
                        placeholder = { Text("搜索目标应用（已选 ${selectedTargets.size}）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(candidates, key = { it.userPkg.packageName }) { target ->
                            val checked = target.userPkg.packageName in selectedTargets
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    selectedTargets = if (checked) selectedTargets - target.userPkg.packageName else selectedTargets + target.userPkg.packageName
                                }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = checked, onCheckedChange = {
                                    selectedTargets = if (checked) selectedTargets - target.userPkg.packageName else selectedTargets + target.userPkg.packageName
                                })
                                Column(Modifier.weight(1f)) {
                                    Text(target.label, style = MaterialTheme.typography.bodyMedium)
                                    Text(target.userPkg.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.setLaunchOtherAppRule(callerApp.userPkg, mode, selectedTargets)
                    editingWhitelistApp = null
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editingWhitelistApp = null }) { Text("取消") } }
        )
    }
}

/** 净化快捷方式 (逐条观测过滤 + 按应用屏蔽全部双视图) */
@Composable
fun ShortcutCleanerScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var subTab by remember { mutableIntStateOf(0) }
    var appQuery by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }

    val seenItems = remember(state.runtimeStatus?.seenShortcuts, cfg.hiddenShortcuts) {
        val map = linkedMapOf<String, String>()
        state.runtimeStatus?.seenShortcuts.orEmpty().forEach { raw ->
            val p = raw.split('|', limit = 3)
            if (p.size >= 2) map["${p[0]}|${p[1]}"] = p.getOrElse(2) { p[1] }
        }
        cfg.hiddenShortcuts.forEach { k -> map.putIfAbsent(k, k.substringAfter('|')) }
        map.entries.sortedByDescending { it.key in cfg.hiddenShortcuts }
    }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = subTab) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("单条快捷方式 (${seenItems.size})") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("按应用清空全部") })
        }

        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("启用快捷方式净化", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("双切点 Hook LauncherAppsService + ShortcutService，过滤长按图标弹出的多余广告/无用快捷方式。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = cfg.shortcutCleanerEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(shortcutCleanerEnabled = v) } })
                    }
                    if (subTab == 0) {
                        FilledTonalButton(onClick = { showAdd = true }) {
                            Icon(Icons.Outlined.Add, null)
                            Spacer(Modifier.width(6.dp))
                            Text("手动添加规则 (pkg|id 或 pkg|*)")
                        }
                    }
                }
            }
        }

        if (subTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (seenItems.isEmpty()) {
                    item { Text("在桌面长按任意应用图标后，系统采集到的快捷方式会自动出现在此处供逐条隐藏。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                items(seenItems, key = { it.key }) { (key, label) ->
                    val pkg = key.substringBefore('|')
                    val id = key.substringAfter('|')
                    val hidden = key in cfg.hiddenShortcuts
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text("$pkg · id=$id", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = hidden, onCheckedChange = { vm.toggleHiddenShortcut(key) })
                        }
                    }
                }
            }
        } else {
            val apps = remember(state.apps, cfg.hiddenShortcuts, appQuery) {
                val q = appQuery.trim().lowercase()
                state.apps
                    .filter { it.userPkg.userId == 0 && !it.isSystem }
                    .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
                    .sortedByDescending { "${it.userPkg.packageName}|*" in cfg.hiddenShortcuts }
            }
            OutlinedTextField(
                value = appQuery,
                onValueChange = { appQuery = it },
                placeholder = { Text("搜索应用一键清空全部长按快捷方式") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(apps, key = { "sc_${it.userPkg.packageName}" }) { app ->
                    val wildKey = "${app.userPkg.packageName}|*"
                    val hiddenAll = wildKey in cfg.hiddenShortcuts
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(wildKey, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = hiddenAll, onCheckedChange = { vm.toggleHiddenShortcut(wildKey) })
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var pkg by remember { mutableStateOf("") }
        var id by remember { mutableStateOf("*") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("隐藏快捷方式规则") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = pkg, onValueChange = { pkg = it }, label = { Text("应用包名") }, singleLine = true)
                    OutlinedTextField(value = id, onValueChange = { id = it }, label = { Text("Shortcut ID（* 为隐藏该应用全部）") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.toggleHiddenShortcut("${pkg.trim()}|${id.trim().ifBlank { "*" }}")
                        showAdd = false
                    },
                    enabled = pkg.isNotBlank()
                ) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("取消") } }
        )
    }
}

/** 通知中心 - 息屏通知亮屏 */
@Composable
fun LightOnNotificationScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    AppTogglePolicyScreen(
        state = state,
        vm = vm,
        kind = PkgSetRuleKind.LIGHT_ON_NOTIFICATION,
        description = "熄屏状态下，当下方勾选的应用发送新通知时自动通过 PowerManager 点亮屏幕（若列表为空则对全部通知生效）。",
        masterSwitchLabel = "启用息屏通知亮屏",
        masterChecked = cfg.lightOnNotificationEnabled,
        onMasterToggle = { v -> vm.updateConfig { it.copy(lightOnNotificationEnabled = v) } }
    )
}

/** 通知中心 - 通知记录 (带应用分组计数) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationRecorderScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var query by remember { mutableStateOf("") }
    var filterPkg by remember { mutableStateOf<String?>(null) }
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }
    val all = state.runtimeStatus?.notifications.orEmpty()
    val pkgCounts = remember(all) { all.groupingBy { it.packageName }.eachCount().entries.sortedByDescending { it.value }.take(8) }
    val list = remember(all, query, filterPkg) {
        val q = query.trim().lowercase()
        all.filter {
            (filterPkg == null || it.packageName == filterPkg) &&
                (q.isEmpty() || it.packageName.lowercase().contains(q) || it.title.lowercase().contains(q) || it.text.lowercase().contains(q))
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("启用通知记录", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("通过 NotificationManagerService Hook 留存近期 60 条通知标题与正文（含已撤回/划掉通知）。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = cfg.notificationRecorderEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(notificationRecorderEnabled = v) } })
                }
            }
            if (pkgCounts.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = filterPkg == null, onClick = { filterPkg = null }, label = { Text("全部 (${all.size})") })
                    pkgCounts.forEach { (pkg, count) ->
                        FilterChip(
                            selected = filterPkg == pkg,
                            onClick = { filterPkg = if (filterPkg == pkg) null else pkg },
                            label = { Text("${pkg.substringAfterLast('.')} ($count)") }
                        )
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索通知内容或包名（${list.size}）") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(list) { n ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(n.title.ifBlank { n.packageName }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(fmt.format(Date(n.timestampMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (n.text.isNotBlank()) {
                            Text(n.text, style = MaterialTheme.typography.bodySmall)
                        }
                        Text("${n.packageName} (u${n.userId})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** 通知中心 - 音频焦点历史 */
@Composable
fun AudioFocusHistoryScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val list = state.runtimeStatus?.audioFocusHistory.orEmpty()
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    fun gainLabel(gain: Int): String = when (gain) {
        1 -> "长期焦点 (GAIN)"
        2 -> "短暂焦点 (TRANSIENT)"
        3 -> "闪避降音 (DUCK)"
        4 -> "独占短暂 (EXCLUSIVE)"
        else -> "FOCUS($gain)"
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("记录音频焦点历史", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("Hook MediaFocusControl.requestAudioFocus，快速揪出偷偷打断音乐或后台偷放广告音频的应用。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = cfg.audioFocusHistoryEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(audioFocusHistoryEnabled = v) } })
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (list.isEmpty()) {
                item {
                    Text(
                        "暂无音频焦点请求记录（在 LSPosed 激活后，每当应用抢占音频焦点时会自动记录）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(list) { rec ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                MiniTag(gainLabel(rec.focusGain))
                                Text(rec.packageName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                            Text("User ${rec.userId} · ${fmt.format(Date(rec.timestampMs))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
