package io.github.noctis.ui

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.config.ConfigRepository
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.UserPkg
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.root.RootAdvancedController
import io.github.noctis.root.RootAppController
import io.github.noctis.root.RootShell
import io.github.noctis.service.ShortcutHelper
import io.github.noctis.service.SystemRpcClient
import io.github.noctis.service.XposedBridgeClient
import io.github.noctis.ui.screens.MiniTag
import io.github.noctis.ui.theme.NoctisTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Standalone Smart Freeze app drawer, launched directly from the desktop widget.
 * - Instant (~15ms) Phase-1 PackageManager render + background disabled-state verification (~150ms)
 * - Top-bar '+' quick toggle picker to add/remove ANY app to/from Smart Freeze right from the widget
 * - Long-press any app icon for quick freeze/unfreeze/wake-on-launch/shortcut/remove menu
 * - Freeze FAB strictly freezes ONLY currently active apps (respecting audio focus protection)
 */
class FreezeDrawerActivity : ComponentActivity() {

    private var expandSearchState by mutableStateOf(false)
    private var searchRequestSeq by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        XposedBridgeClient.init()
        handleIncomingIntent(intent)
        setContent {
            NoctisTheme {
                FreezeDrawerContent(
                    expandSearchRequested = expandSearchState,
                    searchRequestSeq = searchRequestSeq,
                    onLaunchDone = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_EXPAND_SEARCH, false) == true) {
            expandSearchState = true
            searchRequestSeq++
        }
    }

    private data class PickerCandidate(
        val userPkg: UserPkg,
        val label: String,
        val isSystem: Boolean,
        val isFrozen: Boolean
    )

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
    @Composable
    private fun FreezeDrawerContent(
        expandSearchRequested: Boolean,
        searchRequestSeq: Int,
        onLaunchDone: () -> Unit
    ) {
        val scope = rememberCoroutineScope()
        val repo = remember { ConfigRepository(applicationContext) }
        val focusRequester = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current

        var loading by remember { mutableStateOf(true) }
        var freezing by remember { mutableStateOf(false) }
        var config by remember { mutableStateOf(NoctisConfig()) }
        var drawerApps by remember { mutableStateOf<List<ManagedAppInfo>>(emptyList()) }
        var searchVisible by remember(expandSearchRequested, searchRequestSeq) { mutableStateOf(expandSearchRequested) }
        var query by remember { mutableStateOf("") }

        var showAddPicker by remember { mutableStateOf(false) }
        var pickerInitialQuery by remember { mutableStateOf("") }
        var pickerCandidates by remember { mutableStateOf<List<PickerCandidate>>(emptyList()) }
        var loadingPicker by remember { mutableStateOf(false) }

        var menuApp by remember { mutableStateOf<ManagedAppInfo?>(null) }

        fun reloadFast() {
            scope.launch {
                val cfg = withContext(Dispatchers.IO) { repo.load(rootFallback = true) }
                config = cfg
                val instant = withContext(Dispatchers.IO) {
                    RootAppController.loadSmartFreezeInstant(applicationContext, cfg.smartFreezePkgs)
                }
                drawerApps = instant
                loading = false

                val userIds = cfg.smartFreezePkgs.map { it.userId }.distinct()
                if (userIds.isNotEmpty()) {
                    val disabledSet = withContext(Dispatchers.IO) {
                        SystemRpcClient.queryDisabledPackages(applicationContext, userIds)
                            ?: if (RootShell.isRootAvailable()) RootAppController.queryDisabledPackages(userIds) else null
                    }
                    if (disabledSet != null) {
                        drawerApps = instant
                            .map { app -> app.copy(isDisabled = app.userPkg in disabledSet) }
                            .sortedWith(
                                compareBy<ManagedAppInfo> { it.isFrozen }
                                    .thenBy { it.userPkg.userId }
                                    .thenBy { it.label.lowercase() }
                            )
                    }
                }
            }
        }

        fun openQuickAddPicker(prefillQuery: String = "") {
            pickerInitialQuery = prefillQuery
            showAddPicker = true
            if (pickerCandidates.isEmpty()) {
                scope.launch {
                    loadingPicker = true
                    val list = withContext(Dispatchers.IO) {
                        val pm = applicationContext.packageManager
                        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
                        val installed = runCatching { pm.getInstalledApplications(flags) }.getOrDefault(emptyList())
                        installed
                            .asSequence()
                            .filter { it.packageName != PolicyEngine.SELF_PACKAGE }
                            .map { info ->
                                val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                                val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                                PickerCandidate(
                                    userPkg = UserPkg(0, info.packageName),
                                    label = label,
                                    isSystem = isSys,
                                    isFrozen = !info.enabled
                                )
                            }
                            .sortedWith(compareBy<PickerCandidate> { it.isSystem }.thenBy { it.label.lowercase() })
                            .toList()
                    }
                    pickerCandidates = list
                    loadingPicker = false
                }
            }
        }

        fun toggleAppInSmartFreeze(target: UserPkg, add: Boolean) {
            scope.launch {
                val updated = withContext(Dispatchers.IO) {
                    val cur = repo.load()
                    val next = if (add) {
                        cur.copy(
                            smartFreezePkgs = cur.smartFreezePkgs + target,
                            enableOnLaunchPkgs = if (cur.enableOnLaunchByDefault) cur.enableOnLaunchPkgs + target else cur.enableOnLaunchPkgs
                        )
                    } else {
                        // If removing an app that is currently frozen, unfreeze it so it cleanly returns to launcher
                        if (SystemRpcClient.unfreezePackage(applicationContext, target) == null) {
                            RootAppController.unfreezePackage(target)
                        }
                        cur.copy(smartFreezePkgs = cur.smartFreezePkgs - target)
                    }
                    repo.save(next, mirrorToSystemViaRoot = !SystemRpcClient.isAvailable && RootShell.isRootAvailable()).config
                }
                config = updated
                val instant = withContext(Dispatchers.IO) {
                    RootAppController.loadSmartFreezeInstant(applicationContext, updated.smartFreezePkgs)
                }
                drawerApps = instant
            }
        }

        fun freezeActiveApps() {
            if (freezing) return
            scope.launch {
                freezing = true
                val res = withContext(Dispatchers.IO) {
                    val cfg = repo.load()
                    SystemRpcClient.freezeActiveOnly(applicationContext, null, cfg.freezeMethod) ?: run {
                        val audioPkgs = if (cfg.smartFreezeSkipAudio && RootShell.isRootAvailable()) {
                            RootAdvancedController.collectAudioFocusPackages().map { UserPkg(0, it) }.toSet()
                        } else emptySet()
                        val targets = PolicyEngine.packagesToFreezeOnScreenOff(
                            cfg.copy(smartFreezeScreenOffEnabled = true),
                            foreground = null,
                            audioFocusPkgs = audioPkgs
                        )
                        RootAppController.freezeActiveOnly(targets, cfg.freezeMethod, applicationContext)
                    }
                }
                freezing = false
                val msg = if (res.frozenCount > 0) {
                    "已冻结 ${res.frozenCount} 个已激活应用"
                } else {
                    "当前无已激活应用（${res.totalCandidates} 个均已冻结）"
                }
                Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
                if (res.frozenPackages.isNotEmpty()) {
                    val newlyFrozen = res.frozenPackages.toSet()
                    drawerApps = drawerApps
                        .map { app -> if (app.userPkg in newlyFrozen) app.copy(isDisabled = true) else app }
                        .sortedWith(
                            compareBy<ManagedAppInfo> { it.isFrozen }
                                .thenBy { it.userPkg.userId }
                                .thenBy { it.label.lowercase() }
                        )
                }
            }
        }

        fun launchSingle(app: ManagedAppInfo) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    SystemRpcClient.unfreezeAndLaunch(applicationContext, app.userPkg)
                        ?: RootAppController.unfreezeAndLaunch(applicationContext, app.userPkg)
                }
                if (ok) {
                    onLaunchDone()
                } else {
                    Toast.makeText(applicationContext, "解冻启动 ${app.label} 失败", Toast.LENGTH_SHORT).show()
                }
            }
        }

        LaunchedEffect(Unit) { reloadFast() }

        LaunchedEffect(searchVisible, searchRequestSeq) {
            if (searchVisible) {
                delay(80)
                runCatching { focusRequester.requestFocus() }
                keyboard?.show()
            }
        }

        val activeCount = remember(drawerApps) { drawerApps.count { !it.isFrozen } }
        val filtered = remember(drawerApps, query) {
            val q = query.trim().lowercase()
            if (q.isEmpty()) drawerApps
            else drawerApps.filter {
                it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q)
            }
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        val subtitle = if (activeCount > 0) "激活 $activeCount / 共 ${drawerApps.size}" else "已全冻结 · ${drawerApps.size}"
                        Text("冻结抽屉 ($subtitle)")
                    },
                    actions = {
                        IconButton(onClick = { openQuickAddPicker() }) {
                            Icon(Icons.Outlined.Add, contentDescription = "添加应用到冻结列表")
                        }
                        IconButton(onClick = {
                            searchVisible = !searchVisible
                            if (!searchVisible) query = ""
                        }) {
                            Icon(
                                if (searchVisible) Icons.Outlined.Close else Icons.Outlined.Search,
                                contentDescription = "搜索冻结应用"
                            )
                        }
                        IconButton(onClick = { reloadFast() }) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                        }
                    }
                )
            },
            floatingActionButton = {
                if (drawerApps.isNotEmpty()) {
                    ExtendedFloatingActionButton(
                        onClick = { freezeActiveApps() },
                        icon = { Icon(Icons.Outlined.AcUnit, contentDescription = null) },
                        text = {
                            Text(
                                when {
                                    freezing -> "冻结中…"
                                    activeCount > 0 -> "冻结激活 ($activeCount)"
                                    else -> "均已冻结"
                                }
                            )
                        }
                    )
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (searchVisible) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("输入应用名快速解冻启动（长按图标可管理）…") },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "清除")
                                }
                            }
                        } else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (filtered.size == 1) {
                                    launchSingle(filtered.first())
                                } else {
                                    keyboard?.hide()
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .focusRequester(focusRequester)
                    )
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    when {
                        loading && drawerApps.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        filtered.isEmpty() -> Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = if (query.isNotBlank()) {
                                    "冻结列表中没有「$query」"
                                } else {
                                    "暂无智能冻结应用，点右上角 + 可快速勾选添加。"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center
                            )
                            FilledTonalButton(onClick = { openQuickAddPicker(query.trim()) }) {
                                Icon(Icons.Outlined.Add, null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (query.isNotBlank()) "去全部应用中将「$query」加入冻结" else "快速添加应用到冻结列表")
                            }
                        }
                        else -> LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 86.dp),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 84.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filtered, key = { it.userPkg.toKey() }) { app ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = { launchSingle(app) },
                                            onLongClick = { menuApp = app }
                                        )
                                        .padding(4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AppIconImage(
                                        packageName = app.userPkg.packageName,
                                        label = app.label,
                                        isFrozen = app.isFrozen,
                                        size = 52.dp
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                    if (!app.isFrozen) {
                                        Spacer(Modifier.height(2.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = Color(0xFF2E7D32)
                                        ) {
                                            Text(
                                                text = "已激活",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    } else if (app.userPkg.userId != 0) {
                                        Spacer(Modifier.height(2.dp))
                                        MiniTag("双开${app.userPkg.userId}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Add/Remove Freeze Picker Dialog (accessible right from desktop widget -> '+')
        if (showAddPicker) {
            var pQuery by remember(pickerInitialQuery) { mutableStateOf(pickerInitialQuery) }
            var showSystem by remember { mutableStateOf(false) }
            val shown = remember(pickerCandidates, config.smartFreezePkgs, pQuery, showSystem) {
                val q = pQuery.trim().lowercase()
                pickerCandidates
                    .filter { showSystem || !it.isSystem || it.userPkg in config.smartFreezePkgs }
                    .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
                    .sortedWith(
                        compareByDescending<PickerCandidate> { it.userPkg in config.smartFreezePkgs }
                            .thenBy { it.label.lowercase() }
                    )
            }
            AlertDialog(
                onDismissRequest = { showAddPicker = false },
                title = { Text("快速添加 / 管理冻结列表") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = pQuery,
                            onValueChange = { pQuery = it },
                            placeholder = { Text("搜索应用打开开关即加入冻结（已选 ${config.smartFreezePkgs.size}）") },
                            leadingIcon = { Icon(Icons.Outlined.Search, null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        FilterChip(
                            selected = showSystem,
                            onClick = { showSystem = !showSystem },
                            label = { Text("显示系统应用") }
                        )
                        if (loadingPicker) {
                            Box(Modifier.fillMaxWidth().height(160.dp)) {
                                CircularProgressIndicator(Modifier.align(Alignment.Center))
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.heightIn(max = 360.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(shown, key = { it.userPkg.toKey() }) { item ->
                                    val checked = item.userPkg in config.smartFreezePkgs
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AppIconImage(item.userPkg.packageName, item.label, item.isFrozen, size = 34.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(item.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(item.userPkg.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Switch(
                                            checked = checked,
                                            onCheckedChange = { on -> toggleAppInSmartFreeze(item.userPkg, on) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        showAddPicker = false
                        freezeActiveApps()
                    }) { Text("完成并冻结激活") }
                },
                dismissButton = {
                    TextButton(onClick = { showAddPicker = false }) { Text("完成") }
                }
            )
        }

        // Long-press quick menu for any app in the drawer
        menuApp?.let { app ->
            AlertDialog(
                onDismissRequest = { menuApp = null },
                title = { Text(app.label) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "${app.userPkg.packageName} (User ${app.userPkg.userId}) · ${if (app.isFrozen) "已冻结" else "已激活"} · ${if (config.enableOnLaunchEnabled) "智能唤醒已开" else "智能唤醒已关"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = {
                                menuApp = null
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        if (app.isFrozen) {
                                            SystemRpcClient.unfreezePackage(applicationContext, app.userPkg)
                                                ?: RootAppController.unfreezePackage(app.userPkg).isSuccess
                                        } else {
                                            SystemRpcClient.freezePackage(applicationContext, app.userPkg, config.freezeMethod)
                                                ?: RootAppController.freezePackage(app.userPkg, config.freezeMethod).isSuccess
                                        }
                                    }
                                    Toast.makeText(
                                        applicationContext,
                                        if (ok) (if (app.isFrozen) "已解冻 ${app.label}" else "已冻结 ${app.label}") else "操作失败",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    reloadFast()
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (app.isFrozen) "临时解冻（不启动）" else "立即冻结此应用") }

                        OutlinedButton(
                            onClick = {
                                menuApp = null
                                val ok = ShortcutHelper.pinFrozenAppShortcut(applicationContext, app.userPkg, app.label)
                                Toast.makeText(applicationContext, if (ok) "已请求固定桌面快捷方式" else "当前桌面不支持固定", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("固定桌面快捷方式") }

                        OutlinedButton(
                            onClick = {
                                menuApp = null
                                toggleAppInSmartFreeze(app.userPkg, add = false)
                                Toast.makeText(applicationContext, "已将 ${app.label} 移出冻结列表并恢复显示", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("移出冻结列表（恢复正常应用）") }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { menuApp = null }) { Text("关闭") }
                }
            )
        }
    }

    companion object {
        const val ACTION_OPEN_DRAWER = "io.github.noctis.ACTION_OPEN_DRAWER"
        const val EXTRA_EXPAND_SEARCH = "expand_search"
    }
}
