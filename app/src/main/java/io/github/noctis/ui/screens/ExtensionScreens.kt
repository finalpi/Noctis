package io.github.noctis.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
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
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.NoctisFirstTimeGuide
import io.github.noctis.ui.NoctisMultiAppPickerSheet
import io.github.noctis.ui.NoctisSelectedAppField
import io.github.noctis.ui.NoctisSingleAppPickerSheet
import io.github.noctis.ui.RouteHelpRegistry
import io.github.noctis.ui.PkgSetRuleKind
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisActionRow
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisInlineOptionRow
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSegmentedControl
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.NoctisUniformChipGrid
import io.github.noctis.ui.theme.UniformChipItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 移花接木 (Activity Trampoline + 可视化 Activity 选择器) */
@Composable
fun TrampolineScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    var showAdd by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                NoctisSwitchRow(
                    title = "启用移花接木",
                    subtitle = "在页面启动前改写目标 Activity（跳过开屏页、替换内置浏览器）",
                    checked = cfg.trampolineEnabled,
                    onCheckedChange = { v -> vm.updateConfig { it.copy(trampolineEnabled = v) } }
                )
                NoctisDivider(insetStart = 16.dp)
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                    FilledTonalButton(
                        onClick = { showAdd = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("新建替换规则")
                    }
                }
            }
        }
        if (cfg.trampolineRules.isEmpty()) {
            item {
                NoctisEmptyState(title = "暂无替换规则", subtitle = "点击上方按钮创建一条 Activity 重定向规则")
            }
        } else {
            items(cfg.trampolineRules, key = { it.id }) { rule ->
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(rule.note.ifBlank { "${rule.fromPackage} -> ${rule.toPackage}" }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text("源：${rule.fromPackage}/${rule.fromActivity}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("替：${rule.toPackage}/${rule.toActivity}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                        }
                        Switch(checked = rule.enabled, onCheckedChange = { vm.toggleTrampolineRule(rule.id) })
                        IconButton(onClick = { vm.deleteTrampolineRule(rule.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, "删除", tint = ext.rose)
                        }
                    }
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
        var pickerMode by remember { mutableStateOf<String?>(null) }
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
                        OutlinedButton(onClick = { pickerMode = "from"; pickerAppPkg = null; pickerActivities = emptyList() }, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                            Text("挑选源页面")
                        }
                        OutlinedButton(onClick = { pickerMode = "to"; pickerAppPkg = null; pickerActivities = emptyList() }, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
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
            if (pickerAppPkg == null) {
                NoctisSingleAppPickerSheet(
                    title = if (pickerMode == "from") "选择源应用" else "选择目标应用",
                    apps = state.apps,
                    onlyUserZero = true,
                    onDismiss = { pickerMode = null },
                    onSelect = { app ->
                        pickerAppPkg = app.userPkg.packageName
                        vm.loadActivitiesForPicker(app.userPkg.packageName) { pickerActivities = it }
                    }
                )
            } else {
                var pQuery by remember(pickerAppPkg) { mutableStateOf("") }
                val pickedAppLabel = state.apps.firstOrNull { it.userPkg.packageName == pickerAppPkg }?.label ?: pickerAppPkg.orEmpty()
                AlertDialog(
                    onDismissRequest = { pickerMode = null },
                    title = { Text("选择 Activity · $pickedAppLabel") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NoctisSearchBar(
                                query = pQuery,
                                onQueryChange = { pQuery = it },
                                placeholder = "搜索 Activity 类名"
                            )
                            val list = pickerActivities.filter { pQuery.isBlank() || it.lowercase().contains(pQuery.trim().lowercase()) }
                            LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(list, key = { it }) { act ->
                                    NoctisCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        cornerRadius = 12.dp,
                                        onClick = {
                                            if (pickerMode == "from") {
                                                fromPkg = pickerAppPkg!!
                                                fromAct = act
                                            } else {
                                                toPkg = pickerAppPkg!!
                                                toAct = act
                                            }
                                            pickerMode = null
                                        }
                                    ) {
                                        Column(Modifier.padding(10.dp)) {
                                            Text(act.substringAfterLast('.'), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            Text(act, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
}

/** 情景模式 (Profile Engine) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    var showAdd by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                NoctisSwitchRow(
                    title = "启用情景模式引擎",
                    subtitle = "按熄屏/亮屏/低电量/充电/Wi-Fi/划卡等触发条件自动执行动作",
                    checked = cfg.profileEnabled,
                    onCheckedChange = { v -> vm.updateConfig { it.copy(profileEnabled = v) } }
                )
                NoctisDivider(insetStart = 16.dp)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(onClick = { showAdd = true }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("新建规则", maxLines = 1)
                    }
                    OutlinedButton(onClick = { vm.loadBuiltinProfileTemplates() }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("导入 7 条模板", maxLines = 1)
                    }
                }
            }
        }
        if (cfg.profileRules.isEmpty()) {
            item {
                NoctisEmptyState(title = "暂无情景规则", subtitle = "可点击「导入 7 条模板」快速上手或自定义新建")
            }
        } else {
            items(cfg.profileRules, key = { it.id }) { rule ->
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(rule.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                "触发：${rule.trigger.label} (${rule.matchPackage}) · 延迟 ${rule.delaySeconds}s",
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
                        IconButton(onClick = { vm.deleteProfileRule(rule.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, "删除", tint = ext.rose)
                        }
                    }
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
        var pickingField by remember { mutableStateOf<String?>(null) } // "match" or "target"
        val matchApp = remember(state.apps, matchPkg) { state.apps.firstOrNull { it.userPkg.packageName == matchPkg } }
        val targetApp = remember(state.apps, target) {
            val cleanPkg = target.substringAfter(':', target)
            state.apps.firstOrNull { it.userPkg.toKey() == target || it.userPkg.packageName == cleanPkg }
        }
        val needsAppTarget = action != ProfileAction.FREEZE_ALL &&
            action != ProfileAction.FORCE_STOP_ALL_BG &&
            action != ProfileAction.SHOW_TOAST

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
                    NoctisUniformChipGrid(
                        items = ProfileTrigger.entries.map { t ->
                            UniformChipItem(label = t.label, selected = trigger == t, onClick = { trigger = t })
                        },
                        columns = 2,
                        itemHeight = 34.dp,
                        spacing = 6.dp
                    )
                    NoctisSelectedAppField(
                        label = "触发匹配应用",
                        selectedApp = matchApp,
                        fallbackText = if (matchPkg == "*") "全部应用 (*)" else matchPkg,
                        onClick = { pickingField = "match" }
                    )
                    OutlinedTextField(value = delayStr, onValueChange = { if (it.all(Char::isDigit)) delayStr = it }, label = { Text("延迟秒数") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("执行动作", style = MaterialTheme.typography.labelMedium)
                    NoctisUniformChipGrid(
                        items = ProfileAction.entries.map { a ->
                            UniformChipItem(label = a.label, selected = action == a, onClick = { action = a })
                        },
                        columns = 2,
                        itemHeight = 34.dp,
                        spacing = 6.dp
                    )
                    if (needsAppTarget) {
                        NoctisSelectedAppField(
                            label = "动作目标应用",
                            selectedApp = targetApp,
                            fallbackText = target,
                            placeholder = "点击选择目标应用（图标 + 名称）",
                            onClick = { pickingField = "target" }
                        )
                    } else if (action == ProfileAction.SHOW_TOAST) {
                        OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("提示文本") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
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

        if (pickingField == "match") {
            NoctisSingleAppPickerSheet(
                title = "选择触发匹配应用",
                apps = state.apps,
                onlyUserZero = true,
                allowWildcardAll = true,
                onDismiss = { pickingField = null },
                onSelectWildcard = {
                    matchPkg = "*"
                    pickingField = null
                },
                onSelect = { app ->
                    matchPkg = app.userPkg.packageName
                    pickingField = null
                }
            )
        } else if (pickingField == "target") {
            NoctisSingleAppPickerSheet(
                title = "选择动作目标应用",
                apps = state.apps,
                onDismiss = { pickingField = null },
                onSelect = { app ->
                    target = app.userPkg.toKey()
                    pickingField = null
                }
            )
        }
    }
}

/** 乖巧模式 (7 项实装内核子策略收进 BottomSheet + 防抖切后台延迟 + KEEP 服务保留规则) */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SmartStandbyScreen(
    state: MainUiState,
    vm: MainViewModel,
    showToolsSheet: Boolean = false,
    onDismissToolsSheet: () -> Unit = {}
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val cfg = state.config
    var subTab by remember { mutableIntStateOf(0) }
    var showStrategySheet by remember { mutableStateOf(false) }
    var showAddRuleSheet by remember { mutableStateOf(false) }

    val enabledCount = listOf(
        cfg.standbyStopService,
        cfg.standbyUnbindService,
        cfg.standbySetInactive,
        cfg.standbyBlockBgServiceStart,
        cfg.standbyBypassNotification,
        cfg.standbyBypassVisibleWindow,
        cfg.standbyOnScreenOff
    ).count { it }
    val delayText = if (cfg.standbyDelaySeconds == 0) "立即" else "${cfg.standbyDelaySeconds}秒"

    Column(modifier = Modifier.fillMaxSize()) {
        if (subTab == 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("保留规则 KEEP (${cfg.standbyRules.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { subTab = 0 }) { Text("返回应用列表") }
            }
        }

        if (subTab == 0) {
            AppTogglePolicyScreen(
                state = state,
                vm = vm,
                kind = PkgSetRuleKind.SMART_STANDBY,
                description = "",
                masterSwitchLabel = null,
                masterChecked = cfg.smartStandbyEnabled,
                onMasterToggle = null,
                strategyRowTitle = null,
                strategyRowSummary = null,
                onOpenStrategySheet = null,
                primaryActionLabel = null,
                primaryActionEnabled = !state.busy,
                onPrimaryAction = null
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("乖巧服务保留规则（KEEP）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "格式：KEEP 包名/服务类名 或 KEEP 包名/*（如 KEEP com.tencent.mm/.booter.CoreService）。命中保留规则的服务在停止、解绑与拦截后台启服务时都会被放行；也可在「全部应用 → 组件」页一键添加。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { showAddRuleSheet = true },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("添加规则")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        val clipText = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                                        vm.importStandbyRules(clipText.lines())
                                    },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentPaste, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("导入")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("NoctisStandbyRules", cfg.standbyRules.joinToString("\n")))
                                        Toast.makeText(context, "已复制 ${cfg.standbyRules.size} 条规则", Toast.LENGTH_SHORT).show()
                                    },
                                    enabled = cfg.standbyRules.isNotEmpty(),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("导出")
                                }
                            }
                        }
                    }
                }

                if (cfg.standbyRules.isEmpty()) {
                    item {
                        NoctisEmptyState(
                            icon = Icons.Outlined.AutoAwesome,
                            title = "暂无服务保留规则",
                            subtitle = "点击上方「添加规则」，或在应用详情「组件」页点击服务右侧书签图标一键加入 KEEP 规则"
                        )
                    }
                } else {
                    items(cfg.standbyRules, key = { it }) { rule ->
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                NoctisPillBadge("KEEP", ext.emerald)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = rule.removePrefix("KEEP ").removePrefix("keep "),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { vm.deleteStandbyRule(rule) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除规则")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showToolsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                Text("乖巧休眠工具与策略", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    NoctisSwitchRow(
                        title = "启用乖巧模式",
                        checked = cfg.smartStandbyEnabled,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(smartStandbyEnabled = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisActionRow(
                        title = "乖巧策略子开关",
                        subtitle = "已开启 $enabledCount / 7 项 · 切后台延迟 $delayText",
                        icon = Icons.Outlined.Tune,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = {
                            onDismissToolsSheet()
                            showStrategySheet = true
                        }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisActionRow(
                        title = "服务保留规则 (KEEP)",
                        subtitle = "豁免指定服务不被停服或解绑",
                        trailingText = "${cfg.standbyRules.size} 条",
                        icon = Icons.Outlined.AutoAwesome,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = {
                            onDismissToolsSheet()
                            subTab = if (subTab == 0) 1 else 0
                        }
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showStrategySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val delayOptions = listOf(0 to "立即", 3 to "3秒", 10 to "10秒", 30 to "30秒", 60 to "1分钟")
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("乖巧策略子开关", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    NoctisSwitchRow("停止后台服务", cfg.standbyStopService, { v -> vm.updateConfig { it.copy(standbyStopService = v) } })
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow("解绑绑定服务 (ActiveServices)", cfg.standbyUnbindService, { v -> vm.updateConfig { it.copy(standbyUnbindService = v) } })
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow("置为系统闲置 (Inactive)", cfg.standbySetInactive, { v -> vm.updateConfig { it.copy(standbySetInactive = v) } })
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow("拦截后台启动服务（含同包自启）", cfg.standbyBlockBgServiceStart, { v -> vm.updateConfig { it.copy(standbyBlockBgServiceStart = v) } })
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow("存在活跃通知时跳过", cfg.standbyBypassNotification, { v -> vm.updateConfig { it.copy(standbyBypassNotification = v) } })
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow("存在可见悬浮窗/画中画时跳过", cfg.standbyBypassVisibleWindow, { v -> vm.updateConfig { it.copy(standbyBypassVisibleWindow = v) } })
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow("熄屏时同步执行乖巧", cfg.standbyOnScreenOff, { v -> vm.updateConfig { it.copy(standbyOnScreenOff = v) } })
                }

                Text("切后台触发延迟（支持回前台自动取消防抖）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                NoctisUniformChipGrid(
                    items = delayOptions.map { (sec, label) ->
                        UniformChipItem(
                            label = label,
                            selected = cfg.standbyDelaySeconds == sec,
                            onClick = { vm.updateConfig { it.copy(standbyDelaySeconds = sec) } }
                        )
                    },
                    columns = 5,
                    itemHeight = 34.dp,
                    spacing = 6.dp
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showAddRuleSheet) {
        var ruleInput by remember { mutableStateOf("") }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAddRuleSheet = false },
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
                Text("新建乖巧保留规则（KEEP）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "输入要保留的包名/服务组件名，系统会自动补全 KEEP 前缀。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = ruleInput,
                    onValueChange = { ruleInput = it },
                    label = { Text("例如 com.pkg/.PushService 或 com.pkg/*") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                HorizontalDivider(color = ext.subtleDivider)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { showAddRuleSheet = false },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("取消") }
                    Button(
                        enabled = ruleInput.isNotBlank(),
                        onClick = {
                            vm.addStandbyRule(ruleInput)
                            showAddRuleSheet = false
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("保存规则") }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

/** 唤醒与省电治理（唤醒锁 / Alarm 定时唤醒 / 息屏掉电溯源） */
@Composable
fun WakeLockScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    var mainTab by remember { mutableIntStateOf(0) } // 0 = 唤醒锁, 1 = 定时唤醒 Alarm, 2 = 息屏掉电溯源
    var query by remember { mutableStateOf("") }
    var showAddWakeLock by remember { mutableStateOf(false) }
    var showAddAlarm by remember { mutableStateOf(false) }

    val appLabelByPkg = remember(state.apps) {
        state.apps.associate { it.userPkg.packageName to it.label }
    }

    androidx.compose.runtime.LaunchedEffect(mainTab) {
        if (mainTab == 2 && state.behaviorInsights == null) {
            vm.refreshBehaviorInsights()
        }
    }

    val heldKeys = state.runtimeStatus?.heldWakeLocks.orEmpty()
    val wlKeys = remember(state.runtimeStatus?.seenWakelocks, cfg.blockedWakelocks, heldKeys, query) {
        val q = query.trim().lowercase()
        (heldKeys + cfg.blockedWakelocks + state.runtimeStatus?.seenWakelocks.orEmpty())
            .distinct()
            .filter {
                if (q.isEmpty()) return@filter true
                val pkg = it.substringBefore('|')
                val label = appLabelByPkg[pkg].orEmpty().lowercase()
                it.lowercase().contains(q) || label.contains(q)
            }
            .sortedWith(
                compareByDescending<String> { it in heldKeys }
                    .thenByDescending { it in cfg.blockedWakelocks }
            )
    }

    val alarmKeys = remember(state.runtimeStatus?.seenAlarms, cfg.blockedAlarms, query) {
        val q = query.trim().lowercase()
        (cfg.blockedAlarms + state.runtimeStatus?.seenAlarms.orEmpty())
            .distinct()
            .filter {
                if (q.isEmpty()) return@filter true
                val pkg = it.substringBefore('|')
                val label = appLabelByPkg[pkg].orEmpty().lowercase()
                it.lowercase().contains(q) || label.contains(q)
            }
            .sortedByDescending { it in cfg.blockedAlarms }
    }

    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf(
                "唤醒锁 (${heldKeys.size})",
                "定时唤醒 (${cfg.blockedAlarms.size})",
                "掉电溯源 (${state.behaviorInsights?.standbySessions?.size ?: 0})"
            ),
            selectedIndex = mainTab,
            onSelect = { mainTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        when (mainTab) {
            0 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "wl_header") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        NoctisSwitchRow(
                            title = "启用唤醒锁拦截",
                            subtitle = "实时追踪 PowerManagerService 持有状态，按 应用|Tag 或 应用|* 拦截",
                            checked = cfg.wakelockBlockerEnabled,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(wakelockBlockerEnabled = v) } }
                        )
                    }
                }
                item(key = "wl_search") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NoctisSearchBar(
                            query = query,
                            onQueryChange = { query = it },
                            placeholder = "搜索应用名、包名或 Tag（${wlKeys.size}）",
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = { showAddWakeLock = true },
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(Icons.Outlined.Add, "手动添加", Modifier.size(18.dp))
                        }
                    }
                }
                if (wlKeys.isEmpty()) {
                    item {
                        NoctisEmptyState(
                            title = "暂无唤醒锁记录",
                            subtitle = "运行后将自动实时上报，也可点右上角 + 选择应用添加拦截",
                            icon = Icons.Outlined.ContentCut
                        )
                    }
                } else {
                    items(wlKeys, key = { "wl_$it" }) { key ->
                        val parts = key.split('|', limit = 2)
                        val pkg = parts.getOrElse(0) { key }
                        val tag = parts.getOrElse(1) { "*" }
                        val appLabel = appLabelByPkg[pkg] ?: pkg.substringAfterLast('.')
                        val blocked = key in cfg.blockedWakelocks
                        val held = key in heldKeys
                        NoctisCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 16.dp,
                            containerColor = if (blocked) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                AppIconImage(pkg, appLabel, false, size = 34.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (held) NoctisPillBadge("持有中", ext.amber)
                                        if (blocked) NoctisPillBadge("已拦截", ext.rose)
                                        Text(appLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text("$tag · $pkg", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Switch(checked = blocked, onCheckedChange = { vm.toggleBlockedWakeLock(key) })
                            }
                        }
                    }
                }
            }

            1 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "al_header") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        NoctisSwitchRow(
                            title = "启用定时唤醒（Alarm）拦截",
                            subtitle = "拦截 AlarmManager WAKEUP 定时闹钟，防止待机时反复拍醒 CPU（常驻白名单自动豁免）",
                            checked = cfg.alarmBlockerEnabled,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(alarmBlockerEnabled = v) } }
                        )
                    }
                }
                item(key = "al_search") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NoctisSearchBar(
                            query = query,
                            onQueryChange = { query = it },
                            placeholder = "搜索应用名或定时 Tag（${alarmKeys.size}）",
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = { showAddAlarm = true },
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(Icons.Outlined.Add, "添加 Alarm 规则", Modifier.size(18.dp))
                        }
                    }
                }
                if (alarmKeys.isEmpty()) {
                    item {
                        NoctisEmptyState(
                            title = "暂无观测到的定时唤醒",
                            subtitle = "系统运行后将自动记录 WAKEUP Alarm，也可点右上角 + 选择应用添加拦截",
                            icon = Icons.Outlined.ContentCut
                        )
                    }
                } else {
                    items(alarmKeys, key = { "al_$it" }) { key ->
                        val parts = key.split('|', limit = 2)
                        val pkg = parts.getOrElse(0) { key }
                        val tag = parts.getOrElse(1) { "*" }
                        val appLabel = appLabelByPkg[pkg] ?: pkg.substringAfterLast('.')
                        val blocked = key in cfg.blockedAlarms
                        NoctisCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 16.dp,
                            containerColor = if (blocked) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                AppIconImage(pkg, appLabel, false, size = 34.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (blocked) NoctisPillBadge("已拦截", ext.rose)
                                        Text(appLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text("$tag · $pkg", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Switch(checked = blocked, onCheckedChange = { vm.toggleBlockedAlarm(key) })
                            }
                        }
                    }
                }
            }

            else -> {
                val sessions = state.behaviorInsights?.standbySessions.orEmpty()
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "drain_refresh") {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("息屏待机掉电溯源", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("记录未充电息屏 ≥3 分钟的掉电率及期间活跃唤醒源，同步供给局域网 AI", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                FilledTonalButton(onClick = { vm.refreshBehaviorInsights() }, shape = RoundedCornerShape(12.dp)) {
                                    Text("刷新")
                                }
                            }
                        }
                    }
                    if (sessions.isEmpty()) {
                        item {
                            NoctisEmptyState(
                                title = "暂无息屏待机记录",
                                subtitle = "锁屏未充电待机超过 3 分钟后亮屏，将自动生成一条掉电溯源记录"
                            )
                        }
                    } else {
                        items(sessions, key = { "dr_${it.startMs}_${it.endMs}" }) { sess ->
                            StandbyDrainSessionCard(sess, appLabelByPkg)
                        }
                    }
                }
            }
        }
    }

    if (showAddWakeLock) {
        var pickedApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
        var showAppPick by remember { mutableStateOf(false) }
        var pkg by remember { mutableStateOf("") }
        var tag by remember { mutableStateOf("*") }
        AlertDialog(
            onDismissRequest = { showAddWakeLock = false },
            title = { Text("添加拦截唤醒锁") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSelectedAppField(
                        label = "目标应用",
                        selectedApp = pickedApp,
                        fallbackText = pkg,
                        onClick = { showAppPick = true }
                    )
                    OutlinedTextField(value = tag, onValueChange = { tag = it }, label = { Text("WakeLock Tag（* 拦截全部）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.toggleBlockedWakeLock("${pkg.trim()}|${tag.trim().ifBlank { "*" }}")
                        showAddWakeLock = false
                    },
                    enabled = pkg.isNotBlank()
                ) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showAddWakeLock = false }) { Text("取消") } }
        )
        if (showAppPick) {
            NoctisSingleAppPickerSheet(
                title = "选择要拦截唤醒锁的应用",
                apps = state.apps,
                onlyUserZero = true,
                onDismiss = { showAppPick = false },
                onSelect = { app ->
                    pickedApp = app
                    pkg = app.userPkg.packageName
                    showAppPick = false
                }
            )
        }
    }

    if (showAddAlarm) {
        var pickedApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
        var showAppPick by remember { mutableStateOf(false) }
        var pkg by remember { mutableStateOf("") }
        var tag by remember { mutableStateOf("*") }
        AlertDialog(
            onDismissRequest = { showAddAlarm = false },
            title = { Text("添加定时唤醒（Alarm）拦截") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSelectedAppField(
                        label = "目标应用",
                        selectedApp = pickedApp,
                        fallbackText = pkg,
                        onClick = { showAppPick = true }
                    )
                    OutlinedTextField(value = tag, onValueChange = { tag = it }, label = { Text("Alarm Tag（* 拦截该应用全部唤醒闹钟）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.toggleBlockedAlarm("${pkg.trim()}|${tag.trim().ifBlank { "*" }}")
                        showAddAlarm = false
                    },
                    enabled = pkg.isNotBlank()
                ) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showAddAlarm = false }) { Text("取消") } }
        )
        if (showAppPick) {
            NoctisSingleAppPickerSheet(
                title = "选择要拦截定时唤醒的应用",
                apps = state.apps,
                onlyUserZero = true,
                onDismiss = { showAppPick = false },
                onSelect = { app ->
                    pickedApp = app
                    pkg = app.userPkg.packageName
                    showAppPick = false
                }
            )
        }
    }
}

/** 经典双开 (Dual Apps / Multi-User Clone) */
private val DUAL_RISK_PACKAGES = setOf(
    "com.tencent.mm",
    "com.tencent.wework",
    "com.tencent.mobileqq"
)

@Composable
fun DualAppsScreen(state: MainUiState, vm: MainViewModel) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val cloneUsers = remember(state.users) { state.users.filter { it.id != 0 } }
    var selectedCloneUserId by remember(cloneUsers) { mutableIntStateOf(cloneUsers.firstOrNull()?.id ?: -1) }
    var query by remember { mutableStateOf("") }
    var pendingRiskCloneApp by remember { mutableStateOf<ManagedAppInfo?>(null) }

    val clonedPkgs = remember(state.apps, selectedCloneUserId) {
        state.apps.filter { it.userPkg.userId == selectedCloneUserId }.associateBy { it.userPkg.packageName }
    }
    val user0Apps = remember(state.apps, query, clonedPkgs) {
        val q = query.trim().lowercase()
        state.apps
            .filter { it.userPkg.userId == 0 && !it.isSystem && (q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q)) }
            .sortedByDescending { it.userPkg.packageName in clonedPkgs }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "dual_header") {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("系统多用户与双开空间", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.users.forEach { u ->
                            val selected = u.id == selectedCloneUserId
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable(enabled = u.id != 0) { selectedCloneUserId = u.id },
                                shape = RoundedCornerShape(50),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = "${u.name} (ID ${u.id})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                    FilledTonalButton(
                        onClick = { vm.createCloneUser() },
                        enabled = !state.busy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("创建新的双开用户空间")
                    }
                }
            }
        }

        if (selectedCloneUserId <= 0) {
            item {
                NoctisEmptyState(
                    title = "未检测到双开空间",
                    subtitle = "点击上方按钮创建一个新的系统双开用户空间",
                    icon = Icons.Outlined.WorkOutline
                )
            }
        } else {
            item(key = "dual_search") {
                NoctisSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "搜索主空间应用双开到 User $selectedCloneUserId"
                )
            }
            items(user0Apps, key = { it.userPkg.packageName }) { app ->
                val cloned = clonedPkgs[app.userPkg.packageName]
                val isRiskApp = app.userPkg.packageName in DUAL_RISK_PACKAGES
                NoctisCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    containerColor = if (cloned != null) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIconImage(app.userPkg.packageName, app.label, cloned?.isFrozen == true, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (cloned != null) NoctisPillBadge("已双开", ext.emerald)
                                if (isRiskApp && selectedCloneUserId != 999) NoctisPillBadge("风控提示", ext.amber)
                            }
                            Text(app.userPkg.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (cloned != null) {
                            IconButton(onClick = { vm.launchApp(cloned) }) { Icon(Icons.Outlined.PlayArrow, "启动双开", tint = ext.emerald) }
                            IconButton(onClick = { vm.removeClonedApp(app.userPkg.packageName, selectedCloneUserId) }) { Icon(Icons.Outlined.DeleteOutline, "移除双开", tint = ext.rose) }
                        } else {
                            FilledTonalButton(
                                onClick = {
                                    if (isRiskApp) {
                                        pendingRiskCloneApp = app
                                    } else {
                                        vm.cloneAppToUser(app.userPkg.packageName, selectedCloneUserId)
                                    }
                                },
                                enabled = !state.busy,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text("双开")
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRiskCloneApp?.let { targetApp ->
        AlertDialog(
            onDismissRequest = { pendingRiskCloneApp = null },
            title = { Text("双开「${targetApp.label}」风险确认") },
            text = {
                Text(
                    "目标空间为 User $selectedCloneUserId。\n\n" +
                        "微信 / QQ / 企业微信等应用会校验多用户白名单与 ROM 属性：在非厂商官方分身空间中登录会被记入异常环境，后续若叠加协议/插件等行为极易直接进小黑屋或封号，且无法通过伪装设备属性安全绕过。\n\n" +
                        "如手机支持系统自带应用分身（通常为 User 999），建议优先使用系统分身，切勿在自建空间登录重要账号。是否仍要继续双开？"
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.cloneAppToUser(targetApp.userPkg.packageName, selectedCloneUserId)
                    pendingRiskCloneApp = null
                }) { Text("已知晓风险，继续双开") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRiskCloneApp = null }) { Text("取消") }
            }
        )
    }
}

/** 打开其他应用 (4 模式: 允许 / 询问 / 白名单 / 禁止) */
@Composable
fun LaunchOtherAppScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val bottomInset = LocalNoctisBottomInset.current
    var query by remember { mutableStateOf("") }
    var editingWhitelistApp by remember { mutableStateOf<ManagedAppInfo?>(null) }

    val apps = remember(state.apps, cfg.launchOtherAppRules, query) {
        val q = query.trim().lowercase()
        state.apps
            .filter { (!it.isSystem || it.userPkg in cfg.launchOtherAppRules) && (q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q)) }
            .sortedByDescending { it.userPkg in cfg.launchOtherAppRules }
    }

    val modeShortLabels = listOf("允许", "询问", "白名单", "禁止")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "loa_header") {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                NoctisSwitchRow(
                    title = "启用「打开其他应用」管控",
                    subtitle = "拦截应用擅自跳转第三方，支持每次询问、目标白名单或静默禁止",
                    checked = cfg.launchOtherAppEnabled,
                    onCheckedChange = { v -> vm.updateConfig { it.copy(launchOtherAppEnabled = v) } }
                )
            }
        }
        item(key = "loa_search") {
            NoctisSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "搜索应用设置跳转权限（已限制 ${cfg.launchOtherAppRules.size}）"
            )
        }
        items(apps, key = { it.userPkg.toKey() }) { app ->
            val rule = cfg.launchOtherAppRules[app.userPkg]
            val mode = rule?.mode ?: LaunchOtherAppMode.ALLOW
            NoctisCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                containerColor = if (mode != LaunchOtherAppMode.ALLOW) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.userPkg.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (mode == LaunchOtherAppMode.ASK || mode == LaunchOtherAppMode.ALLOW_WHITELIST) {
                            OutlinedButton(
                                onClick = { editingWhitelistApp = app },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("白名单(${rule?.allowedTargets?.size ?: 0})", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    NoctisInlineOptionRow(
                        options = modeShortLabels,
                        selectedIndex = LaunchOtherAppMode.entries.indexOf(mode).coerceAtLeast(0),
                        onSelect = { idx -> vm.setLaunchOtherAppRule(app.userPkg, LaunchOtherAppMode.entries[idx]) }
                    )
                }
            }
        }
    }

    editingWhitelistApp?.let { callerApp ->
        val rule = cfg.launchOtherAppRules[callerApp.userPkg]
        val mode = rule?.mode ?: LaunchOtherAppMode.ALLOW_WHITELIST
        val initialSet = remember(callerApp, rule) {
            rule?.allowedTargets.orEmpty().map { io.github.noctis.model.UserPkg(0, it) }.toSet()
        }
        NoctisMultiAppPickerSheet(
            title = "允许「${callerApp.label}」跳转的目标",
            apps = state.apps,
            initialSelected = initialSet,
            onlyUserZero = true,
            confirmLabel = { n -> "保存白名单 ($n)" },
            onDismiss = { editingWhitelistApp = null },
            onConfirm = { picked ->
                vm.setLaunchOtherAppRule(callerApp.userPkg, mode, picked.map { it.packageName }.toSet())
                editingWhitelistApp = null
            }
        )
    }
}

/** 净化快捷方式 (逐条观测过滤 + 按应用屏蔽全部双视图) */
@Composable
fun ShortcutCleanerScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val bottomInset = LocalNoctisBottomInset.current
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
        NoctisSegmentedControl(
            items = listOf("单条快捷方式 (${seenItems.size})", "按应用清空全部"),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (subTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "sc_header") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        NoctisSwitchRow(
                            title = "启用快捷方式净化",
                            subtitle = "过滤长按桌面图标弹出的多余广告或无用快捷入口",
                            checked = cfg.shortcutCleanerEnabled,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(shortcutCleanerEnabled = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                            FilledTonalButton(
                                onClick = { showAdd = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("手动添加规则 (pkg|id)")
                            }
                        }
                    }
                }
                if (seenItems.isEmpty()) {
                    item {
                        NoctisEmptyState(
                            title = "尚未采集到快捷方式",
                            subtitle = "在桌面长按任意应用图标后，系统采集到的快捷方式会自动出现在此处供逐条隐藏"
                        )
                    }
                } else {
                    items(seenItems, key = { it.key }) { (key, label) ->
                        val pkg = key.substringBefore('|')
                        val id = key.substringAfter('|')
                        val hidden = key in cfg.hiddenShortcuts
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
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
            }
        } else {
            val apps = remember(state.apps, cfg.hiddenShortcuts, appQuery) {
                val q = appQuery.trim().lowercase()
                state.apps
                    .filter { it.userPkg.userId == 0 && !it.isSystem }
                    .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
                    .sortedByDescending { "${it.userPkg.packageName}|*" in cfg.hiddenShortcuts }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "sc_app_header") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        NoctisSwitchRow(
                            title = "启用快捷方式净化",
                            checked = cfg.shortcutCleanerEnabled,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(shortcutCleanerEnabled = v) } }
                        )
                    }
                }
                item(key = "sc_app_search") {
                    NoctisSearchBar(
                        query = appQuery,
                        onQueryChange = { appQuery = it },
                        placeholder = "搜索应用一键清空全部长按快捷方式"
                    )
                }
                items(apps, key = { "sc_${it.userPkg.packageName}" }) { app ->
                    val wildKey = "${app.userPkg.packageName}|*"
                    val hiddenAll = wildKey in cfg.hiddenShortcuts
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 38.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        var pickedApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
        var showAppPick by remember { mutableStateOf(false) }
        var pkg by remember { mutableStateOf("") }
        var id by remember { mutableStateOf("*") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("隐藏快捷方式规则") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSelectedAppField(
                        label = "目标应用",
                        selectedApp = pickedApp,
                        fallbackText = pkg,
                        onClick = { showAppPick = true }
                    )
                    OutlinedTextField(value = id, onValueChange = { id = it }, label = { Text("Shortcut ID（* 为隐藏全部）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
        if (showAppPick) {
            NoctisSingleAppPickerSheet(
                title = "选择要隐藏快捷方式的应用",
                apps = state.apps,
                onlyUserZero = true,
                onDismiss = { showAppPick = false },
                onSelect = { app ->
                    pickedApp = app
                    pkg = app.userPkg.packageName
                    showAppPick = false
                }
            )
        }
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
        description = "熄屏状态下勾选应用发来新通知时自动点亮屏幕（列表为空时对全部通知生效）。",
        masterSwitchLabel = "启用息屏通知亮屏",
        masterChecked = cfg.lightOnNotificationEnabled,
        onMasterToggle = { v -> vm.updateConfig { it.copy(lightOnNotificationEnabled = v) } }
    )
}

/** 通知中心 - 通知记录 */
@Composable
fun NotificationRecorderScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val bottomInset = LocalNoctisBottomInset.current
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "nr_header") {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                NoctisSwitchRow(
                    title = "启用通知记录",
                    subtitle = "留存近期 60 条通知标题与正文（含已撤回/划掉通知）",
                    checked = cfg.notificationRecorderEnabled,
                    onCheckedChange = { v -> vm.updateConfig { it.copy(notificationRecorderEnabled = v) } }
                )
            }
        }
        if (pkgCounts.isNotEmpty()) {
            item(key = "nr_pkgs") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterPillItem("全部 (${all.size})", filterPkg == null) { filterPkg = null }
                    pkgCounts.forEach { (pkg, count) ->
                        FilterPillItem("${pkg.substringAfterLast('.')} ($count)", filterPkg == pkg) {
                            filterPkg = if (filterPkg == pkg) null else pkg
                        }
                    }
                }
            }
        }
        item(key = "nr_search") {
            NoctisSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "搜索通知内容或包名（${list.size}）"
            )
        }
        if (list.isEmpty()) {
            item {
                NoctisEmptyState(
                    title = "暂无通知记录",
                    subtitle = "开启开关后将自动留存新到达的通知",
                    icon = Icons.Outlined.NotificationsNone
                )
            }
        } else {
            items(list) { n ->
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(n.title.ifBlank { n.packageName }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text(fmt.format(Date(n.timestampMs)), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (n.text.isNotBlank()) {
                            Text(n.text, style = MaterialTheme.typography.bodySmall)
                        }
                        Text("${n.packageName} · User ${n.userId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterPillItem(label: String, selected: Boolean, onClick: () -> Unit) {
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

/** 通知中心 - 音频焦点历史 */
@Composable
fun AudioFocusHistoryScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val list = state.runtimeStatus?.audioFocusHistory.orEmpty()
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    fun gainLabel(gain: Int): String = when (gain) {
        1 -> "长期焦点"
        2 -> "短暂焦点"
        3 -> "闪避降音"
        4 -> "独占短暂"
        else -> "FOCUS($gain)"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "af_header") {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                NoctisSwitchRow(
                    title = "记录音频焦点历史",
                    subtitle = "排查偷偷打断音乐或后台偷放广告音频的应用",
                    checked = cfg.audioFocusHistoryEnabled,
                    onCheckedChange = { v -> vm.updateConfig { it.copy(audioFocusHistoryEnabled = v) } }
                )
            }
        }
        if (list.isEmpty()) {
            item {
                NoctisEmptyState(
                    title = "暂无音频焦点记录",
                    subtitle = "激活 LSPosed 后，每当应用抢占音频焦点时将自动记录",
                    icon = Icons.Outlined.GraphicEq
                )
            }
        } else {
            items(list) { rec ->
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                NoctisPillBadge(gainLabel(rec.focusGain), ext.frost)
                                Text(rec.packageName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                            Text(
                                "User ${rec.userId} · ${fmt.format(Date(rec.timestampMs))}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
