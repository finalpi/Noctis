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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import io.github.noctis.model.AppLockMethod
import io.github.noctis.model.BlurMode
import io.github.noctis.model.PrivacyCheatEntry
import io.github.noctis.model.SensitiveOps
import io.github.noctis.model.SensorOffMode
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.root.RootAdvancedController
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.PkgSetRuleKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 隐匿 (完整设备与网络信息伪装 + 隐藏应用列表 + 伪装读取记录) */
@Composable
fun PrivacyCheatScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var subTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var editingApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
    val cheatRecords = state.runtimeStatus?.cheatRecords.orEmpty()
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    val apps = remember(state.apps, cfg.privacyCheats, query) {
        val q = query.trim().lowercase()
        state.apps
            .filter { (!it.isSystem || it.userPkg in cfg.privacyCheats) && (q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q)) }
            .sortedByDescending { it.userPkg in cfg.privacyCheats }
    }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = subTab) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("伪装配置 (${cfg.privacyCheats.size})") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("读取记录 (${cheatRecords.size})") })
        }

        if (subTab == 1) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (cheatRecords.isEmpty()) {
                    item {
                        Text(
                            "暂无伪装命中记录（开启隐匿并在 LSPosed 激活后，每当目标应用读取 Android ID 或已安装应用列表时将记录于此）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(cheatRecords) { rec ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    MiniTag(rec.fieldName)
                                    Text(rec.packageName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                }
                                Text(fmt.format(Date(rec.timestampMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("返回伪装值：${rec.spoofedValue}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            return
        }

        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "在 system_server 与 SettingsProvider 层为目标应用提供完整设备隐匿档案（Android ID / IMEI / MEID / SIM / 运营商 / 隐藏应用列表）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("启用隐匿伪装引擎", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = cfg.privacyCheatEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(privacyCheatEnabled = v) } })
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索应用配置隐匿（已配置 ${cfg.privacyCheats.size}）") },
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
                val entry = cfg.privacyCheats[app.userPkg]
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { editingApp = app },
                    colors = if (entry?.isActive == true) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)) else CardDefaults.cardColors()
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIconImage(app.userPkg.packageName, app.label, app.isFrozen)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (entry?.isActive == true) {
                                val parts = buildList {
                                    if (entry.spoofAndroidId.isNotBlank()) add("ID=${entry.spoofAndroidId.take(8)}…")
                                    if (entry.spoofImei.isNotBlank()) add("IMEI")
                                    if (entry.spoofLine1Number.isNotBlank()) add("号码")
                                    if (entry.spoofSimSerial.isNotBlank()) add("SIM")
                                    if (entry.hideInstalledApps) add("隐藏应用列表")
                                }
                                Text(parts.joinToString(" · "), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                            } else {
                                Text(app.userPkg.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        IconButton(onClick = { editingApp = app }) { Icon(Icons.Outlined.Edit, "配置") }
                    }
                }
            }
        }
    }

    editingApp?.let { app ->
        val existing = cfg.privacyCheats[app.userPkg] ?: PrivacyCheatEntry()
        var androidId by remember(app) { mutableStateOf(existing.spoofAndroidId) }
        var imei by remember(app) { mutableStateOf(existing.spoofImei) }
        var meid by remember(app) { mutableStateOf(existing.spoofMeid) }
        var line1 by remember(app) { mutableStateOf(existing.spoofLine1Number) }
        var simSerial by remember(app) { mutableStateOf(existing.spoofSimSerial) }
        var simCountry by remember(app) { mutableStateOf(existing.spoofSimCountryIso) }
        var simOpName by remember(app) { mutableStateOf(existing.spoofSimOperatorName) }
        var netCountry by remember(app) { mutableStateOf(existing.spoofNetCountryIso) }
        var netOpName by remember(app) { mutableStateOf(existing.spoofNetOperatorName) }
        var hideApps by remember(app) { mutableStateOf(existing.hideInstalledApps) }

        AlertDialog(
            onDismissRequest = { editingApp = null },
            title = { Text("隐匿档案 · ${app.label}") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(
                            onClick = {
                                val p = vm.generateRandomPrivacyProfile(hideApps)
                                androidId = p.spoofAndroidId
                                imei = p.spoofImei
                                meid = p.spoofMeid
                                line1 = p.spoofLine1Number
                                simSerial = p.spoofSimSerial
                                simCountry = p.spoofSimCountryIso
                                simOpName = p.spoofSimOperatorName
                                netCountry = p.spoofNetCountryIso
                                netOpName = p.spoofNetOperatorName
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Casino, null)
                            Spacer(Modifier.width(4.dp))
                            Text("随机整套")
                        }
                        OutlinedButton(
                            onClick = {
                                androidId = ""; imei = ""; meid = ""; line1 = ""
                                simSerial = ""; simCountry = ""; simOpName = ""
                                netCountry = ""; netOpName = ""; hideApps = false
                            }
                        ) { Text("清空") }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("隐藏其他已安装应用列表", modifier = Modifier.weight(1f))
                        Switch(checked = hideApps, onCheckedChange = { hideApps = it })
                    }
                    OutlinedTextField(
                        value = androidId,
                        onValueChange = { androidId = it },
                        label = { Text("Android ID (16 位 hex)") },
                        trailingIcon = {
                            IconButton(onClick = { androidId = vm.generateRandomAndroidId() }) {
                                Icon(Icons.Outlined.Casino, "随机")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(value = imei, onValueChange = { imei = it }, label = { Text("IMEI") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = meid, onValueChange = { meid = it }, label = { Text("MEID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = line1, onValueChange = { line1 = it }, label = { Text("手机号 (Line1Number)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = simSerial, onValueChange = { simSerial = it }, label = { Text("SIM 序列号 (ICCID)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = simCountry, onValueChange = { simCountry = it }, label = { Text("SIM 国家码 (如 cn)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = simOpName, onValueChange = { simOpName = it }, label = { Text("SIM 运营商名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = netCountry, onValueChange = { netCountry = it }, label = { Text("网络国家码 (如 cn)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = netOpName, onValueChange = { netOpName = it }, label = { Text("网络运营商名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.setPrivacyCheat(
                        app.userPkg,
                        PrivacyCheatEntry(
                            spoofAndroidId = androidId.trim(),
                            spoofImei = imei.trim(),
                            spoofMeid = meid.trim(),
                            spoofLine1Number = line1.trim(),
                            spoofSimSerial = simSerial.trim(),
                            spoofSimCountryIso = simCountry.trim(),
                            spoofSimOperatorName = simOpName.trim(),
                            spoofNetCountryIso = netCountry.trim(),
                            spoofNetOperatorName = netOpName.trim(),
                            hideInstalledApps = hideApps
                        )
                    )
                    editingApp = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editingApp = null }) { Text("取消") }
            }
        )
    }
}

/** 权限管理 (按应用管理 / 按权限批量管理双视图，35 项分类 AppOps) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppOpsStandaloneScreen(state: MainUiState, vm: MainViewModel) {
    var subTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var pickedApp by remember { mutableStateOf<ManagedAppInfo?>(null) }

    if (pickedApp != null) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = { pickedApp = null }) { Text("← 返回应用列表") }
                Spacer(Modifier.width(10.dp))
                Text(pickedApp!!.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            AppOpsEditorList(state = state, app = pickedApp!!, vm = vm)
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = subTab) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("按应用管理") })
            Tab(selected = subTab == 1, onClick = {
                subTab = 1
                vm.loadAppOpMatrix(state.selectedMatrixOp)
            }, text = { Text("按权限批量管理") })
        }

        if (subTab == 0) {
            val filtered = remember(state.apps, query) {
                val q = query.trim().lowercase()
                state.apps.filter { !it.isSystem && (q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q)) }
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("选择一个应用即可管理其 35 项分类 AppOps（后台、定位、相机、录音、剪贴板、传感器等）。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索应用（${filtered.size}）") },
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
                items(filtered, key = { it.userPkg.toKey() }) { app ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable {
                            pickedApp = app
                            vm.selectAppForDetail(app)
                        }
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(app.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                    if (app.userPkg.userId != 0) MiniTag("双开${app.userPkg.userId}")
                                }
                                Text(app.userPkg.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        } else {
            AppOpsByPermissionTab(state, vm)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppOpsByPermissionTab(state: MainUiState, vm: MainViewModel) {
    var opQuery by remember { mutableStateOf("") }
    var appQuery by remember { mutableStateOf("") }
    var showOpPicker by remember { mutableStateOf(false) }

    val selectedMeta = remember(state.selectedMatrixOp) {
        RootAdvancedController.MANAGED_APP_OPS.firstOrNull { it.opName == state.selectedMatrixOp }
            ?: RootAdvancedController.MANAGED_APP_OPS.first()
    }
    LaunchedEffect(Unit) {
        if (state.opMatrixModes.isEmpty() && !state.loadingOpMatrix) {
            vm.loadAppOpMatrix(selectedMeta.opName)
        }
    }

    val userApps = remember(state.apps, state.opMatrixModes, appQuery) {
        val q = appQuery.trim().lowercase()
        state.apps
            .filter { it.userPkg.userId == 0 && !it.isSystem }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
            .sortedByDescending { state.opMatrixModes[it.userPkg.packageName] in setOf("ignore", "deny") }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("当前权限：${selectedMeta.displayName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("${selectedMeta.category} · ${selectedMeta.opName}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton(onClick = { showOpPicker = true }) { Text("切换权限") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { vm.batchSetAppOp(userApps.map { it.userPkg }, selectedMeta.opName, "ignore") },
                            enabled = !state.busy && userApps.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) { Text("批量忽略(${userApps.size})") }
                        OutlinedButton(
                            onClick = { vm.batchSetAppOp(userApps.map { it.userPkg }, selectedMeta.opName, "default") },
                            enabled = !state.busy && userApps.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) { Text("批量恢复默认") }
                    }
                }
            }
            OutlinedTextField(
                value = appQuery,
                onValueChange = { appQuery = it },
                placeholder = { Text("过滤应用（${userApps.size}）") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (state.loadingOpMatrix) {
            Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
        } else {
            val quickModes = listOf("allow" to "允许", "ignore" to "忽略", "deny" to "拒绝", "default" to "默认")
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(userApps, key = { "opm_${it.userPkg.toKey()}" }) { app ->
                    val mode = state.opMatrixModes[app.userPkg.packageName] ?: "default"
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 34.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(app.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                MiniTag(mode)
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                quickModes.forEach { (mk, ml) ->
                                    FilterChip(
                                        selected = mode.equals(mk, ignoreCase = true),
                                        onClick = { vm.setAppOpMode(app.userPkg, selectedMeta.opName, mk) },
                                        label = { Text(ml) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showOpPicker) {
        AlertDialog(
            onDismissRequest = { showOpPicker = false },
            title = { Text("选择权限项（共 ${RootAdvancedController.MANAGED_APP_OPS.size} 项）") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = opQuery,
                        onValueChange = { opQuery = it },
                        placeholder = { Text("搜索权限名或代码") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    val ops = RootAdvancedController.MANAGED_APP_OPS.filter {
                        val q = opQuery.trim().lowercase()
                        q.isEmpty() || it.displayName.lowercase().contains(q) || it.opName.lowercase().contains(q) || it.category.contains(q)
                    }
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(ops, key = { it.opName }) { meta ->
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    showOpPicker = false
                                    vm.loadAppOpMatrix(meta.opName)
                                }
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    Text("${meta.displayName} (${meta.category})", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(meta.opName, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showOpPicker = false }) { Text("关闭") } }
        )
    }
}

/** 应用锁 (3 种验证方式 + 3 种重锁触发 + 自定义提示 + 白名单组件) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppLockScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var showPinDialog by remember { mutableStateOf(false) }
    var showHintDialog by remember { mutableStateOf(false) }
    var showWhitelistDialog by remember { mutableStateOf(false) }

    AppTogglePolicyScreen(
        state = state,
        vm = vm,
        kind = PkgSetRuleKind.APP_LOCK,
        description = "拦截已加锁应用的 Activity 启动：支持 PIN、系统指纹/锁屏、当前时间动态密码 (HHmm)，以及熄屏/切走/划卡 3 种重锁触发与组件白名单。",
        masterSwitchLabel = "启用应用锁（${cfg.appLockMethod.label}）",
        masterChecked = cfg.appLockEnabled,
        onMasterToggle = { v ->
            if (v && cfg.appLockMethod == AppLockMethod.PIN && cfg.appLockPinHash.isBlank()) {
                showPinDialog = true
            } else {
                vm.updateConfig { it.copy(appLockEnabled = v) }
            }
        },
        extraHeader = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("验证方式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppLockMethod.entries.forEach { method ->
                        FilterChip(
                            selected = cfg.appLockMethod == method,
                            onClick = { vm.setAppLockMethod(method) },
                            label = { Text(method.label) }
                        )
                    }
                }
                Text("重锁条件", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = cfg.appLockOnScreenOff,
                        onClick = { vm.updateConfig { it.copy(appLockOnScreenOff = !it.appLockOnScreenOff) } },
                        label = { Text("熄屏重锁") }
                    )
                    FilterChip(
                        selected = cfg.appLockOnAppSwitch,
                        onClick = { vm.updateConfig { it.copy(appLockOnAppSwitch = !it.appLockOnAppSwitch) } },
                        label = { Text("切走应用重锁") }
                    )
                    FilterChip(
                        selected = cfg.appLockOnTaskRemoved,
                        onClick = { vm.updateConfig { it.copy(appLockOnTaskRemoved = !it.appLockOnTaskRemoved) } },
                        label = { Text("划掉卡片重锁") }
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(60 to "解锁1分", 180 to "解锁3分", 600 to "解锁10分", 1800 to "解锁30分").forEach { (sec, label) ->
                        FilterChip(
                            selected = cfg.appLockTimeoutSeconds == sec,
                            onClick = { vm.updateConfig { it.copy(appLockTimeoutSeconds = sec) } },
                            label = { Text(label) }
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { showPinDialog = true }) {
                        Icon(Icons.Outlined.Key, null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (cfg.appLockPinHash.isBlank()) "设 PIN 密码" else "改 PIN")
                    }
                    OutlinedButton(onClick = { showHintDialog = true }) { Text("自定义提示语") }
                    OutlinedButton(onClick = { showWhitelistDialog = true }) { Text("白名单组件 (${cfg.appLockWhitelistComponents.size})") }
                }
            }
        }
    )

    if (showPinDialog) {
        var pinInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("设置应用锁 PIN 密码") },
            text = {
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinInput = it },
                    label = { Text("输入 4~6 位数字 PIN") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.setAppLockPin(pinInput)
                        showPinDialog = false
                    },
                    enabled = pinInput.length in 4..6
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showPinDialog = false }) { Text("取消") } }
        )
    }

    if (showHintDialog) {
        var hintInput by remember { mutableStateOf(cfg.appLockCustomHint) }
        AlertDialog(
            onDismissRequest = { showHintDialog = false },
            title = { Text("自定义锁屏提示语") },
            text = {
                OutlinedTextField(
                    value = hintInput,
                    onValueChange = { hintInput = it },
                    label = { Text("留空则使用默认提示") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.updateConfig { it.copy(appLockCustomHint = hintInput.trim()) }
                    showHintDialog = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showHintDialog = false }) { Text("取消") } }
        )
    }

    if (showWhitelistDialog) {
        var compInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showWhitelistDialog = false },
            title = { Text("应用锁白名单组件（免验证直通）") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "例如扫码/支付/通话界面（如 com.tencent.mm/.plugin.scanner.ui.BaseScanUI），加入后不触发应用锁。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = compInput,
                        onValueChange = { compInput = it },
                        label = { Text("组件类名或 包名/类名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    cfg.appLockWhitelistComponents.sorted().forEach { comp ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(comp, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { vm.removeAppLockWhitelistComponent(comp) }) { Icon(Icons.Outlined.Delete, "移除") }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.addAppLockWhitelistComponent(compInput)
                        compInput = ""
                    },
                    enabled = compInput.isNotBlank()
                ) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showWhitelistDialog = false }) { Text("完成") } }
        )
    }
}

/** 卡片模糊 (Blur / Mask 双模式) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskBlurScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    AppTogglePolicyScreen(
        state = state,
        vm = vm,
        kind = PkgSetRuleKind.TASK_BLUR,
        description = "通过 TaskSnapshotController 拦截多任务卡片快照，防止最近任务列表泄露银行/聊天等敏感界面（不影响应用内正常截屏）。",
        masterSwitchLabel = "启用卡片模糊保护",
        masterChecked = cfg.taskBlurEnabled,
        onMasterToggle = { v -> vm.updateConfig { it.copy(taskBlurEnabled = v) } },
        extraHeader = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BlurMode.entries.forEach { mode ->
                    FilterChip(
                        selected = cfg.taskBlurMode == mode,
                        onClick = { vm.updateConfig { it.copy(taskBlurMode = mode) } },
                        label = { Text(mode.label) }
                    )
                }
            }
        }
    )
}

/** 隐私提醒 (实时 Toast + 监控项 + 分应用过滤 + 历史记录) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpsReminderScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var subTab by remember { mutableIntStateOf(0) }
    val events = state.runtimeStatus?.privacyEvents.orEmpty()
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = subTab) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("提醒与记录 (${events.size})") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("指定监控应用 (${cfg.opsReminderPkgs.size})") })
        }

        if (subTab == 1) {
            AppTogglePolicyScreen(
                state = state,
                vm = vm,
                kind = PkgSetRuleKind.OPS_REMINDER_PKG,
                description = "可选分应用过滤：若本列表为空则监控全部第三方应用；勾选后仅对所选应用触发隐私提醒。"
            )
            return
        }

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
                                Text("启用敏感权限调用监测", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("Hook AppOpsService 实时监测相机、录音、定位、剪贴板、传感器调用。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = cfg.opsReminderEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(opsReminderEnabled = v) } })
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("调用时弹出实时 Toast 提醒", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(checked = cfg.opsReminderToastEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(opsReminderToastEnabled = v) } })
                        }
                        Text("监测项", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SensitiveOps.ALL_REMINDER_OPS.forEach { (code, label) ->
                                FilterChip(
                                    selected = code in cfg.opsReminderCodes,
                                    onClick = { vm.toggleReminderOpCode(code) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }
            item {
                Text("近期敏感访问记录（${events.size} 条）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            if (events.isEmpty()) {
                item { Text("暂无记录，开启开关并在 LSPosed 激活后此处将实时记录敏感访问。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(events) { ev ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                MiniTag(ev.opName)
                                if (ev.blocked) MiniTag("已拦截")
                                Text(ev.packageName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                            Text("User ${ev.userId} · ${fmt.format(Date(ev.timestampMs))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** 关闭传感器 (3 模式: 默认 / 启动时关闭治摇一摇 / 始终关闭 + Android 16 原生 sensorservice) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SensorOffScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var query by remember { mutableStateOf("") }
    var onlyConfigured by remember { mutableStateOf(false) }

    val apps = remember(state.apps, cfg.sensorOffModes, query, onlyConfigured) {
        val q = query.trim().lowercase()
        state.apps
            .filter { (!it.isSystem || it.userPkg in cfg.sensorOffModes) }
            .filter { !onlyConfigured || (cfg.sensorOffModes[it.userPkg] ?: SensorOffMode.DEFAULT) != SensorOffMode.DEFAULT }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
            .sortedByDescending { (cfg.sensorOffModes[it.userPkg] ?: SensorOffMode.DEFAULT) != SensorOffMode.DEFAULT }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "支持 3 模式传感器控制，同时联动 Android 16 原生 cmd sensorservice 硬件级拦截摇一摇开屏广告（加速度计/陀螺仪）与 AppOps 传感器调用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("启用分应用传感器屏蔽", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(checked = cfg.sensorOffEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(sensorOffEnabled = v) } })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("全局屏蔽所有第三方应用传感器", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = cfg.globalSensorOff, onCheckedChange = { v -> vm.updateConfig { it.copy(globalSensorOff = v) } })
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索应用（已限制 ${cfg.sensorOffPkgSet().size}）") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            FilterChip(
                selected = onlyConfigured,
                onClick = { onlyConfigured = !onlyConfigured },
                label = { Text("仅看已配置 (${cfg.sensorOffPkgSet().size})") }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(apps, key = { "sf_${it.userPkg.toKey()}" }) { app ->
                val mode = cfg.sensorOffModes[app.userPkg] ?: SensorOffMode.DEFAULT
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (mode != SensorOffMode.DEFAULT) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)) else CardDefaults.cardColors()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(app.userPkg.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SensorOffMode.entries.forEach { m ->
                                val chipLabel = when (m) {
                                    SensorOffMode.DEFAULT -> "默认"
                                    SensorOffMode.ON_START -> "启动时关闭 (治摇一摇)"
                                    SensorOffMode.ALWAYS -> "始终关闭"
                                }
                                FilterChip(
                                    selected = mode == m,
                                    onClick = { vm.setSensorOffMode(app.userPkg, m) },
                                    label = { Text(chipLabel) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
