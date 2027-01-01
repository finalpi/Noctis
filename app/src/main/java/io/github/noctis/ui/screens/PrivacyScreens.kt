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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import io.github.noctis.model.AccessibilityHideMode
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
import io.github.noctis.ui.theme.NoctisUniformChipGrid
import io.github.noctis.ui.theme.UniformChipItem
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSegmentedControl
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.NoctisTogglePill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 隐匿 (完整设备与网络信息伪装 + 隐藏应用列表 + 伪装读取记录) */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyCheatScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var subTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var editingApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
    var isRefreshingRecords by remember { mutableStateOf(false) }
    val cheatRecords = state.runtimeStatus?.cheatRecords.orEmpty()
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    LaunchedEffect(Unit) {
        vm.refreshRuntimeStatusOnly(silent = true)
    }

    LaunchedEffect(subTab) {
        if (subTab == 1) {
            vm.refreshRuntimeStatusOnly(silent = true)
        }
    }

    LaunchedEffect(isRefreshingRecords) {
        if (isRefreshingRecords) {
            delay(450)
            isRefreshingRecords = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshRuntimeStatusOnly(silent = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
            PullToRefreshBox(
                isRefreshing = isRefreshingRecords,
                onRefresh = {
                    isRefreshingRecords = true
                    vm.refreshRuntimeStatusOnly(silent = true)
                },
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (cheatRecords.isEmpty()) {
                        item {
                            NoctisEmptyState(
                                title = "暂无伪装命中记录",
                                subtitle = "开启隐匿后，应用读取 Android ID、已安装列表或无障碍服务列表时将显示于此（下拉可刷新）",
                                icon = Icons.Outlined.VisibilityOff
                            )
                        }
                    }
                    items(cheatRecords) { rec ->
                        val fieldLabel = when (rec.fieldName) {
                            "a11y_enabled_list" -> "无障碍已开列表"
                            "a11y_installed_list" -> "无障碍已装列表"
                            "a11y_enabled_state" -> "无障碍总开关"
                            "a11y_intent_services" -> "无障碍服务扫描"
                            "enabled_accessibility_services" -> "设置·无障碍列表"
                            "accessibility_enabled" -> "设置·无障碍开关"
                            "touch_exploration_enabled" -> "设置·触摸浏览"
                            "accessibility_button_targets",
                            "accessibility_shortcut_target_service" -> "设置·无障碍快捷"
                            "settings_secure_query" -> "设置表·无障碍查询"
                            "android_id" -> "Android ID"
                            "installed_packages", "installed_apps" -> "已安装应用列表"
                            else -> rec.fieldName
                        }
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        NoctisPillBadge(fieldLabel, ext.violet)
                                        Text(rec.packageName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(fmt.format(Date(rec.timestampMs)), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("返回伪装值：${rec.spoofedValue}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                            }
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
                    Column {
                        NoctisSwitchRow(
                            title = "启用隐匿伪装引擎",
                            subtitle = "伪装 Android ID · 隐藏应用列表 · 隐藏无障碍服务",
                            checked = cfg.privacyCheatEnabled,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(privacyCheatEnabled = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "全局隐藏无障碍服务列表",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (cfg.globalAccessibilityHideMode != AccessibilityHideMode.OFF) {
                                    NoctisPillBadge(
                                        text = cfg.globalAccessibilityHideMode.shortLabel,
                                        tint = if (cfg.globalAccessibilityHideMode == AccessibilityHideMode.HIDE_COMPLETELY) ext.amber else ext.frost
                                    )
                                }
                            }
                            NoctisUniformChipGrid(
                                items = listOf(
                                    UniformChipItem(
                                        label = "仅按应用",
                                        selected = cfg.globalAccessibilityHideMode == AccessibilityHideMode.OFF,
                                        onClick = { vm.setGlobalAccessibilityHideMode(AccessibilityHideMode.OFF) }
                                    ),
                                    UniformChipItem(
                                        label = "隐藏列表",
                                        selected = cfg.globalAccessibilityHideMode == AccessibilityHideMode.HIDE_LIST_ONLY,
                                        accent = ext.frost,
                                        onClick = { vm.setGlobalAccessibilityHideMode(AccessibilityHideMode.HIDE_LIST_ONLY) }
                                    ),
                                    UniformChipItem(
                                        label = "彻底隐身",
                                        selected = cfg.globalAccessibilityHideMode == AccessibilityHideMode.HIDE_COMPLETELY,
                                        accent = ext.amber,
                                        onClick = { vm.setGlobalAccessibilityHideMode(AccessibilityHideMode.HIDE_COMPLETELY) }
                                    )
                                ),
                                columns = 3,
                                itemHeight = 34.dp,
                                spacing = 6.dp
                            )
                            Text(
                                text = when (cfg.globalAccessibilityHideMode) {
                                    AccessibilityHideMode.OFF ->
                                        "仅对下方单独配置的应用隐藏无障碍；可为银行/风控类应用逐个指定策略。"
                                    AccessibilityHideMode.HIDE_LIST_ONLY ->
                                        "对所有第三方应用屏蔽无障碍列表、系统设置键与服务扫描；自动豁免已启用的无障碍工具自身，不影响 GKD / 自动化生效。"
                                    else ->
                                        "向所有第三方应用伪装无障碍总开关关闭且不派发事件（自动豁免无障碍工具自身）；已在运行的应用需强停重开生效。"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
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
                val active = entry != null && entry.isActive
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
                                    if (entry.hideAccessibilityMode != AccessibilityHideMode.OFF) {
                                        add(entry.hideAccessibilityMode.shortLabel)
                                    }
                                    if (entry.hideInstalledApps) add("隐藏应用列表")
                                    if (entry.spoofAndroidId.isNotBlank()) add("Android ID=${entry.spoofAndroidId.take(8)}…")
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
        var hideApps by remember(app) { mutableStateOf(existing.hideInstalledApps) }
        var hideA11y by remember(app) { mutableStateOf(existing.hideAccessibilityMode) }

        AlertDialog(
            onDismissRequest = { editingApp = null },
            title = { Text("隐匿档案 · ${app.label}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("无障碍服务列表隐匿", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        NoctisUniformChipGrid(
                            items = listOf(
                                UniformChipItem(
                                    label = "跟随全局",
                                    selected = hideA11y == AccessibilityHideMode.OFF,
                                    onClick = { hideA11y = AccessibilityHideMode.OFF }
                                ),
                                UniformChipItem(
                                    label = "仅隐藏列表",
                                    selected = hideA11y == AccessibilityHideMode.HIDE_LIST_ONLY,
                                    accent = ext.frost,
                                    onClick = { hideA11y = AccessibilityHideMode.HIDE_LIST_ONLY }
                                ),
                                UniformChipItem(
                                    label = "彻底隐身",
                                    selected = hideA11y == AccessibilityHideMode.HIDE_COMPLETELY,
                                    accent = ext.amber,
                                    onClick = { hideA11y = AccessibilityHideMode.HIDE_COMPLETELY }
                                ),
                                UniformChipItem(
                                    label = "强制放行",
                                    selected = hideA11y == AccessibilityHideMode.ALLOW_EXPLICIT,
                                    accent = ext.emerald,
                                    onClick = { hideA11y = AccessibilityHideMode.ALLOW_EXPLICIT }
                                )
                            ),
                            columns = 2,
                            itemHeight = 32.dp,
                            spacing = 6.dp
                        )
                        Text(
                            text = if (hideA11y == AccessibilityHideMode.HIDE_COMPLETELY) {
                                "${hideA11y.desc}（保存后需重启目标应用完全生效）"
                            } else {
                                hideA11y.desc
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    NoctisDivider()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("隐藏其他已安装应用列表", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("拦截 getInstalledPackages、getInstalledApplications 与无障碍服务扫描", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = hideApps, onCheckedChange = { hideApps = it })
                    }
                    OutlinedTextField(
                        value = androidId,
                        onValueChange = { androidId = it },
                        label = { Text("伪装 Android ID (16 位 hex)") },
                        placeholder = { Text("留空则不伪装") },
                        trailingIcon = {
                            IconButton(onClick = { androidId = vm.generateRandomAndroidId() }) {
                                Icon(Icons.Outlined.Casino, "随机生成")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(
                            onClick = {
                                androidId = vm.generateRandomAndroidId()
                                hideApps = true
                                if (hideA11y == AccessibilityHideMode.OFF || hideA11y == AccessibilityHideMode.ALLOW_EXPLICIT) {
                                    hideA11y = AccessibilityHideMode.HIDE_LIST_ONLY
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Casino, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("一键隐匿")
                        }
                        OutlinedButton(
                            onClick = {
                                androidId = ""
                                hideApps = false
                                hideA11y = AccessibilityHideMode.OFF
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("清空") }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.setPrivacyCheat(
                        app.userPkg,
                        existing.copy(
                            spoofAndroidId = androidId.trim(),
                            hideInstalledApps = hideApps,
                            hideAccessibilityMode = hideA11y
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
                val selectedIdx = quickModes.indexOfFirst { it.first.equals(mode, ignoreCase = true) }.let { if (it < 0) 3 else it }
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

/** 卡片防窥 (拦截最近任务快照，防止泄露敏感界面) */
@Composable
fun TaskBlurScreen(state: MainUiState, vm: MainViewModel) {
    val cfg = state.config
    AppTogglePolicyScreen(
        state = state,
        vm = vm,
        kind = PkgSetRuleKind.TASK_BLUR,
        description = "拦截多任务卡片快照，防止最近任务列表泄露敏感界面（不影响应用内正常截屏）。",
        masterSwitchLabel = "启用多任务卡片防窥",
        masterChecked = cfg.taskBlurEnabled,
        onMasterToggle = { v -> vm.updateConfig { it.copy(taskBlurEnabled = v) } }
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
                        NoctisUniformChipGrid(
                            items = SensitiveOps.ALL_REMINDER_OPS.map { (code, label) ->
                                UniformChipItem(
                                    label = label,
                                    selected = code in cfg.opsReminderCodes,
                                    onClick = { vm.toggleReminderOpCode(code) }
                                )
                            },
                            columns = 3,
                            itemHeight = 34.dp,
                            spacing = 6.dp
                        )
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
