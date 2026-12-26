package io.github.noctis.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.SensorsOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import io.github.noctis.ui.theme.LocalNoctisBottomInset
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 隐匿 (完整设备与网络信息伪装 + 隐藏应用列表 + 伪装读取记录) */
@Composable
fun PrivacyCheatScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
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
        NoctisSegmentedControl(
            items = listOf("伪装配置 (${cfg.privacyCheats.size})", "读取记录 (${cheatRecords.size})"),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (subTab == 1) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (cheatRecords.isEmpty()) {
                    item {
                        NoctisEmptyState(
                            title = "暂无伪装命中记录",
                            subtitle = "开启隐匿并在 LSPosed 激活后，应用读取 Android ID 或已安装列表时将显示于此",
                            icon = Icons.Outlined.VisibilityOff
                        )
                    }
                }
                items(cheatRecords) { rec ->
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    NoctisPillBadge(rec.fieldName, ext.violet)
                                    Text(rec.packageName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                }
                                Text(fmt.format(Date(rec.timestampMs)), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("返回伪装值：${rec.spoofedValue}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "cheat_header") {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    NoctisSwitchRow(
                        title = "启用隐匿伪装引擎",
                        subtitle = "为指定应用伪装 Android ID、IMEI、SIM 信息或隐藏已安装应用列表",
                        checked = cfg.privacyCheatEnabled,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(privacyCheatEnabled = v) } }
                    )
                }
            }
            item(key = "cheat_search") {
                NoctisSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "搜索应用配置隐匿（已配置 ${cfg.privacyCheats.size}）"
                )
            }
            items(apps, key = { it.userPkg.toKey() }) { app ->
                val entry = cfg.privacyCheats[app.userPkg]
                val active = entry?.isActive == true
                NoctisCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    containerColor = if (active) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    onClick = { editingApp = app }
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (active && entry != null) {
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
                        IconButton(onClick = { editingApp = app }) {
                            Icon(Icons.Outlined.Edit, "配置", tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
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
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Casino, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("随机整套")
                        }
                        OutlinedButton(
                            onClick = {
                                androidId = ""; imei = ""; meid = ""; line1 = ""
                                simSerial = ""; simCountry = ""; simOpName = ""
                                netCountry = ""; netOpName = ""; hideApps = false
                            },
                            shape = RoundedCornerShape(12.dp)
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
@Composable
fun AppOpsStandaloneScreen(state: MainUiState, vm: MainViewModel) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    var subTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var pickedApp by remember { mutableStateOf<ManagedAppInfo?>(null) }

    if (pickedApp != null) {
        Column(Modifier.fillMaxSize()) {
            NoctisCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                cornerRadius = 16.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { pickedApp = null }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回应用列表")
                    }
                    AppIconImage(pickedApp!!.userPkg.packageName, pickedApp!!.label, pickedApp!!.isFrozen, size = 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(pickedApp!!.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(pickedApp!!.userPkg.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            AppOpsEditorList(state = state, app = pickedApp!!, vm = vm)
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf("按应用管理", "按权限批量管理"),
            selectedIndex = subTab,
            onSelect = { idx ->
                subTab = idx
                if (idx == 1) vm.loadAppOpMatrix(state.selectedMatrixOp)
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (subTab == 0) {
            val filtered = remember(state.apps, query) {
                val q = query.trim().lowercase()
                state.apps.filter { !it.isSystem && (q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q)) }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "appops_search") {
                    NoctisSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "搜索应用管理 35 项 AppOps（${filtered.size}）"
                    )
                }
                items(filtered, key = { it.userPkg.toKey() }) { app ->
                    NoctisCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
                        onClick = {
                            pickedApp = app
                            vm.selectAppForDetail(app)
                        }
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (app.userPkg.userId != 0) NoctisPillBadge("双开${app.userPkg.userId}", ext.amber)
                                }
                                Text(app.userPkg.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

@Composable
private fun AppOpsByPermissionTab(state: MainUiState, vm: MainViewModel) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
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

    val quickModes = listOf("allow" to "允许", "ignore" to "忽略", "deny" to "拒绝", "default" to "默认")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "matrix_header") {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(selectedMeta.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("${selectedMeta.category} · ${selectedMeta.opName}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton(onClick = { showOpPicker = true }, shape = RoundedCornerShape(12.dp)) {
                            Text("切换权限")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { vm.batchSetAppOp(userApps.map { it.userPkg }, selectedMeta.opName, "ignore") },
                            enabled = !state.busy && userApps.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("批量忽略(${userApps.size})", maxLines = 1) }
                        OutlinedButton(
                            onClick = { vm.batchSetAppOp(userApps.map { it.userPkg }, selectedMeta.opName, "default") },
                            enabled = !state.busy && userApps.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("批量恢复默认", maxLines = 1) }
                    }
                }
            }
        }
        item(key = "matrix_search") {
            NoctisSearchBar(
                query = appQuery,
                onQueryChange = { appQuery = it },
                placeholder = "过滤应用（${userApps.size}）"
            )
        }
        if (state.loadingOpMatrix) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp)) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
            }
        } else {
            items(userApps, key = { "opm_${it.userPkg.toKey()}" }) { app ->
                val mode = state.opMatrixModes[app.userPkg.packageName] ?: "default"
                val selectedIdx = quickModes.indexOfFirst { it.first.equals(mode, ignoreCase = true) }.coerceAtLeast(3)
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(app.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            NoctisPillBadge(
                                text = quickModes[selectedIdx].second,
                                tint = when (quickModes[selectedIdx].first) {
                                    "allow" -> ext.emerald
                                    "ignore", "deny" -> ext.rose
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        NoctisInlineOptionRow(
                            options = quickModes.map { it.second },
                            selectedIndex = selectedIdx,
                            onSelect = { idx -> vm.setAppOpMode(app.userPkg, selectedMeta.opName, quickModes[idx].first) }
                        )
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
                    NoctisSearchBar(
                        query = opQuery,
                        onQueryChange = { opQuery = it },
                        placeholder = "搜索权限名或代码"
                    )
                    val ops = RootAdvancedController.MANAGED_APP_OPS.filter {
                        val q = opQuery.trim().lowercase()
                        q.isEmpty() || it.displayName.lowercase().contains(q) || it.opName.lowercase().contains(q) || it.category.contains(q)
                    }
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ops, key = { it.opName }) { meta ->
                            NoctisCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 12.dp,
                                onClick = {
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

/** 应用锁 (策略统一收进 ModalBottomSheet，列表不再被 13 个芯片挤压！) */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppLockScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    var showStrategySheet by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showHintDialog by remember { mutableStateOf(false) }
    var showWhitelistDialog by remember { mutableStateOf(false) }

    val timeoutLabel = when (cfg.appLockTimeoutSeconds) {
        60 -> "1分钟"
        180 -> "3分钟"
        600 -> "10分钟"
        1800 -> "30分钟"
        else -> "${cfg.appLockTimeoutSeconds}秒"
    }

    AppTogglePolicyScreen(
        state = state,
        vm = vm,
        kind = PkgSetRuleKind.APP_LOCK,
        description = "拦截已加锁应用的启动，支持 PIN、系统指纹/锁屏、时间密码及组件白名单。",
        masterSwitchLabel = "启用应用锁（${cfg.appLockMethod.label}）",
        masterChecked = cfg.appLockEnabled,
        onMasterToggle = { v ->
            if (v && cfg.appLockMethod == AppLockMethod.PIN && cfg.appLockPinHash.isBlank()) {
                showPinDialog = true
            } else {
                vm.updateConfig { it.copy(appLockEnabled = v) }
            }
        },
        strategyRowTitle = "验证方式与重锁策略",
        strategyRowSummary = "${cfg.appLockMethod.label} · 有效期 $timeoutLabel · 白名单 ${cfg.appLockWhitelistComponents.size}",
        onOpenStrategySheet = { showStrategySheet = true }
    )

    if (showStrategySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val timeouts = listOf(60 to "1分", 180 to "3分", 600 to "10分", 1800 to "30分")
        val timeoutIdx = timeouts.indexOfFirst { it.first == cfg.appLockTimeoutSeconds }.coerceAtLeast(0)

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
                Text("应用锁策略", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSectionHeader("验证方式")
                    NoctisSegmentedControl(
                        items = AppLockMethod.entries.map { it.label },
                        selectedIndex = AppLockMethod.entries.indexOf(cfg.appLockMethod).coerceAtLeast(0),
                        onSelect = { vm.setAppLockMethod(AppLockMethod.entries[it]) }
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSectionHeader("单次解锁有效期")
                    NoctisInlineOptionRow(
                        options = timeouts.map { it.second },
                        selectedIndex = timeoutIdx,
                        onSelect = { vm.updateConfig { c -> c.copy(appLockTimeoutSeconds = timeouts[it].first) } }
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSectionHeader("重锁触发条件")
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                        NoctisSwitchRow(
                            title = "熄屏后立即重锁",
                            checked = cfg.appLockOnScreenOff,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(appLockOnScreenOff = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "切走应用后重锁",
                            checked = cfg.appLockOnAppSwitch,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(appLockOnAppSwitch = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "划掉任务卡片重锁",
                            checked = cfg.appLockOnTaskRemoved,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(appLockOnTaskRemoved = v) } }
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoctisSectionHeader("密码与白名单")
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                        NoctisActionRow(
                            title = if (cfg.appLockPinHash.isBlank()) "设置 PIN 密码" else "修改 PIN 密码",
                            icon = Icons.Outlined.Key,
                            onClick = {
                                showStrategySheet = false
                                showPinDialog = true
                            }
                        )
                        NoctisDivider(insetStart = 60.dp)
                        NoctisActionRow(
                            title = "自定义锁屏提示语",
                            subtitle = cfg.appLockCustomHint.ifBlank { "使用默认提示" },
                            icon = Icons.Outlined.Edit,
                            onClick = {
                                showStrategySheet = false
                                showHintDialog = true
                            }
                        )
                        NoctisDivider(insetStart = 60.dp)
                        NoctisActionRow(
                            title = "免验证白名单组件",
                            trailingText = "${cfg.appLockWhitelistComponents.size} 项",
                            icon = Icons.Outlined.Tune,
                            onClick = {
                                showStrategySheet = false
                                showWhitelistDialog = true
                            }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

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
                    shape = RoundedCornerShape(14.dp),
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
                    shape = RoundedCornerShape(14.dp),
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
            title = { Text("应用锁白名单组件") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "例如扫码/支付界面（com.tencent.mm/.plugin.scanner.ui.BaseScanUI），加入后直通免验证。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = compInput,
                        onValueChange = { compInput = it },
                        label = { Text("组件类名或 包名/类名") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    cfg.appLockWhitelistComponents.sorted().forEach { comp ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(comp, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { vm.removeAppLockWhitelistComponent(comp) }) {
                                Icon(Icons.Outlined.DeleteOutline, "移除")
                            }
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
@Composable
fun TaskBlurScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    AppTogglePolicyScreen(
        state = state,
        vm = vm,
        kind = PkgSetRuleKind.TASK_BLUR,
        description = "拦截多任务卡片快照，防止最近任务泄露敏感界面（不影响应用内正常截屏）。",
        masterSwitchLabel = "启用卡片模糊保护",
        masterChecked = cfg.taskBlurEnabled,
        onMasterToggle = { v -> vm.updateConfig { it.copy(taskBlurEnabled = v) } },
        extraHeader = {
            NoctisSegmentedControl(
                items = BlurMode.entries.map { it.label },
                selectedIndex = BlurMode.entries.indexOf(cfg.taskBlurMode).coerceAtLeast(0),
                onSelect = { idx -> vm.updateConfig { it.copy(taskBlurMode = BlurMode.entries[idx]) } }
            )
        }
    )
}

/** 隐私提醒 (实时 Toast + 监控项 + 分应用过滤 + 历史记录) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpsReminderScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    var subTab by remember { mutableIntStateOf(0) }
    val events = state.runtimeStatus?.privacyEvents.orEmpty()
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf("提醒与记录 (${events.size})", "监控应用 (${cfg.opsReminderPkgs.size})"),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (subTab == 1) {
            AppTogglePolicyScreen(
                state = state,
                vm = vm,
                kind = PkgSetRuleKind.OPS_REMINDER_PKG,
                description = "列表为空时监控全部第三方应用；勾选后仅对所选应用触发隐私提醒。"
            )
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    NoctisSwitchRow(
                        title = "启用敏感权限监测",
                        subtitle = "实时监测相机、录音、定位、剪贴板与传感器调用",
                        checked = cfg.opsReminderEnabled,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(opsReminderEnabled = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow(
                        title = "调用时弹出 Toast 提醒",
                        checked = cfg.opsReminderToastEnabled,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(opsReminderToastEnabled = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("监测项目", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                NoctisSectionHeader("近期敏感访问记录 (${events.size})")
            }
            if (events.isEmpty()) {
                item {
                    NoctisEmptyState(
                        title = "暂无敏感访问记录",
                        subtitle = "开启开关并在 LSPosed 激活后将实时记录敏感权限调用",
                        icon = Icons.Outlined.NotificationsActive
                    )
                }
            }
            items(events) { ev ->
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                NoctisPillBadge(ev.opName, ext.amber)
                                if (ev.blocked) NoctisPillBadge("已拦截", ext.rose)
                                Text(ev.packageName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                            Text(
                                "User ${ev.userId} · ${fmt.format(Date(ev.timestampMs))}",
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

/** 关闭传感器 (3 模式: 默认 / 启动时关闭 / 始终关闭) */
@Composable
fun SensorOffScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val bottomInset = LocalNoctisBottomInset.current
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

    val modeLabels = listOf("默认", "启动关闭(治摇一摇)", "始终关闭")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "sensor_header") {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                NoctisSwitchRow(
                    title = "启用分应用传感器屏蔽",
                    subtitle = "联动原生 sensorservice 与 AppOps 拦截摇一摇开屏广告",
                    checked = cfg.sensorOffEnabled,
                    onCheckedChange = { v -> vm.updateConfig { it.copy(sensorOffEnabled = v) } }
                )
                NoctisDivider(insetStart = 16.dp)
                NoctisSwitchRow(
                    title = "全局屏蔽所有第三方传感器",
                    checked = cfg.globalSensorOff,
                    onCheckedChange = { v -> vm.updateConfig { it.copy(globalSensorOff = v) } }
                )
            }
        }
        item(key = "sensor_search") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NoctisSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "搜索应用（已限制 ${cfg.sensorOffPkgSet().size}）",
                    modifier = Modifier.weight(1f)
                )
                NoctisTogglePill(
                    label = "已配",
                    selected = onlyConfigured,
                    onClick = { onlyConfigured = !onlyConfigured }
                )
            }
        }
        if (apps.isEmpty()) {
            item {
                NoctisEmptyState(
                    title = "没有匹配的应用",
                    icon = Icons.Outlined.SensorsOff
                )
            }
        } else {
            items(apps, key = { "sf_${it.userPkg.toKey()}" }) { app ->
                val mode = cfg.sensorOffModes[app.userPkg] ?: SensorOffMode.DEFAULT
                val configured = mode != SensorOffMode.DEFAULT
                NoctisCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    containerColor = if (configured) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.userPkg.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        NoctisInlineOptionRow(
                            options = modeLabels,
                            selectedIndex = SensorOffMode.entries.indexOf(mode).coerceAtLeast(0),
                            onSelect = { idx -> vm.setSensorOffMode(app.userPkg, SensorOffMode.entries[idx]) }
                        )
                    }
                }
            }
        }
    }
}
