package io.github.noctis.ui

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WbSunny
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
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
import io.github.noctis.proxy.ProxyApkBuilder
import io.github.noctis.proxy.ProxyAppManager
import io.github.noctis.proxy.ProxyBadgePosition
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.root.RootAdvancedController
import io.github.noctis.root.RootAppController
import io.github.noctis.root.RootShell
import io.github.noctis.service.ShortcutHelper
import io.github.noctis.service.SystemRpcClient
import io.github.noctis.service.XposedBridgeClient
import io.github.noctis.ui.screens.MiniTag
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSpringOverscrollBox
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
    private var resumeSeq by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        XposedBridgeClient.init()
        handleIncomingIntent(intent)
        setContent {
            NoctisTheme {
                FreezeDrawerContent(
                    expandSearchRequested = expandSearchState,
                    searchRequestSeq = searchRequestSeq,
                    resumeSeq = resumeSeq,
                    onLaunchDone = { finish() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeSeq++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
        resumeSeq++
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
        resumeSeq: Int,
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
                            .filter { it.packageName != PolicyEngine.SELF_PACKAGE && !ProxyApkBuilder.isProxyPackage(it.packageName) }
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

        LaunchedEffect(resumeSeq) { reloadFast() }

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

        val ext = LocalNoctisColors.current
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("冻结抽屉", style = MaterialTheme.typography.titleLarge)
                            NoctisPillBadge(
                                text = if (activeCount > 0) "激活 $activeCount/${drawerApps.size}" else "全冻 ${drawerApps.size}",
                                tint = if (activeCount > 0) ext.emerald else ext.frost
                            )
                        }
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
            NoctisSpringOverscrollBox(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                if (searchVisible) {
                    NoctisSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "搜索冻结应用，点图标秒醒（长按管理）",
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
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        inputModifier = Modifier.focusRequester(focusRequester)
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
                                        .animateItem()
                                        .combinedClickable(
                                            onClick = { launchSingle(app) },
                                            onLongClick = { menuApp = app }
                                        )
                                        .padding(4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(contentAlignment = Alignment.TopEnd) {
                                        AppIconImage(
                                            packageName = app.userPkg.packageName,
                                            label = app.label,
                                            isFrozen = app.isFrozen,
                                            size = 54.dp
                                        )
                                        if (!app.isFrozen) {
                                            Box(
                                                modifier = Modifier
                                                    .size(11.dp)
                                                    .background(ext.emerald, CircleShape)
                                            )
                                        }
                                    }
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
                                        NoctisPillBadge("已激活", ext.emerald)
                                    } else if (app.userPkg.userId != 0) {
                                        Spacer(Modifier.height(2.dp))
                                        NoctisPillBadge("双开${app.userPkg.userId}", ext.amber)
                                    }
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
            val pinnedPickerSet = remember(showAddPicker) { config.smartFreezePkgs }
            val shown = remember(pickerCandidates, pinnedPickerSet, config.smartFreezePkgs, pQuery, showSystem) {
                val q = pQuery.trim().lowercase()
                pickerCandidates
                    .filter { showSystem || !it.isSystem || it.userPkg in config.smartFreezePkgs || it.userPkg in pinnedPickerSet }
                    .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
                    .sortedWith(
                        compareByDescending<PickerCandidate> { it.userPkg in pinnedPickerSet }
                            .thenBy { it.label.lowercase() }
                    )
            }
            AlertDialog(
                onDismissRequest = { showAddPicker = false },
                title = { Text("快速添加 / 管理冻结列表") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NoctisSearchBar(
                            query = pQuery,
                            onQueryChange = { pQuery = it },
                            placeholder = "搜索应用添加冻结（已选 ${config.smartFreezePkgs.size}）"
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

        // Modern ModalBottomSheet for long-press quick actions
        menuApp?.let { app ->
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { menuApp = null },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 48.dp)
                        Column(Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${app.userPkg.packageName} · User ${app.userPkg.userId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        NoctisPillBadge(
                            if (app.isFrozen) "已冻结" else "已激活",
                            if (app.isFrozen) ext.frost else ext.emerald
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    Button(
                        onClick = {
                            menuApp = null
                            val defaultLabel = ProxyApkBuilder.defaultProxyLabel(app.label, app.userPkg.userId)
                            scope.launch {
                                Toast.makeText(applicationContext, "正在创建「$defaultLabel」代理应用...", Toast.LENGTH_SHORT).show()
                                val res = withContext(Dispatchers.IO) {
                                    ProxyAppManager.createAndInstallProxyApp(
                                        context = applicationContext,
                                        target = app.userPkg,
                                        displayLabel = defaultLabel,
                                        badgePosition = ProxyBadgePosition.BOTTOM_RIGHT,
                                        rootFallback = !SystemRpcClient.isAvailable && RootShell.isRootAvailable()
                                    )
                                }
                                if (res.installedSilently) {
                                    Toast.makeText(applicationContext, "已创建「$defaultLabel」独立代理应用（桌面/抽屉可见）", Toast.LENGTH_SHORT).show()
                                } else if (res.fallbackInstallIntent != null) {
                                    runCatching { startActivity(res.fallbackInstallIntent) }
                                } else {
                                    Toast.makeText(applicationContext, "创建代理应用失败：${res.error}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.AddToHomeScreen, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("创建独立代理应用（${ProxyApkBuilder.defaultProxyLabel(app.label, app.userPkg.userId)}）")
                    }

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
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(if (app.isFrozen) Icons.Outlined.WbSunny else Icons.Outlined.AcUnit, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (app.isFrozen) "临时解冻（不启动）" else "立即冻结此应用")
                    }

                    OutlinedButton(
                        onClick = {
                            menuApp = null
                            val ok = ShortcutHelper.pinFrozenAppShortcut(applicationContext, app.userPkg, app.label)
                            Toast.makeText(applicationContext, if (ok) "已请求固定桌面快捷方式" else "当前桌面不支持固定", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.PushPin, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("固定桌面快捷方式")
                    }

                    OutlinedButton(
                        onClick = {
                            menuApp = null
                            toggleAppInSmartFreeze(app.userPkg, add = false)
                            Toast.makeText(applicationContext, "已将 ${app.label} 移出冻结列表并恢复显示", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("移出冻结列表（恢复正常应用）")
                    }

                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }

    companion object {
        const val ACTION_OPEN_DRAWER = "io.github.noctis.ACTION_OPEN_DRAWER"
        const val EXTRA_EXPAND_SEARCH = "expand_search"
    }
}
