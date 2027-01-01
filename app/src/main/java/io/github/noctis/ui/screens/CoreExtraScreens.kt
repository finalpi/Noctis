package io.github.noctis.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.model.AccessibilityHideMode
import io.github.noctis.model.ArtCompileMode
import io.github.noctis.model.LaunchOtherAppMode
import io.github.noctis.model.PrivacyCheatEntry
import io.github.noctis.model.SensorOffMode
import io.github.noctis.root.ComponentType
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.PkgSetRuleKind
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisInlineOptionRow
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisUniformTagGrid
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSegmentedControl
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.NoctisTogglePill
import io.github.noctis.ui.theme.NoctisUniformChipGrid
import io.github.noctis.ui.theme.UniformChipItem

@Composable
fun RecentAppsScreen(
    state: MainUiState,
    vm: MainViewModel,
    onOpenDetail: (ManagedAppInfo) -> Unit
) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    if (state.loadingRecentUsage) {
        Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
        return
    }
    val appMap = remember(state.apps) { state.apps.filter { it.userPkg.userId == 0 }.associateBy { it.userPkg.packageName } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (state.recentUsage.isEmpty()) {
            item {
                NoctisEmptyState(
                    title = "暂无最近使用记录",
                    subtitle = "请确认已在 LSPosed 启用 Noctis 并重启手机，或点击右上角刷新",
                    icon = Icons.Outlined.History
                )
            }
        }
        items(state.recentUsage, key = { it.packageName }) { item ->
            val managed = appMap[item.packageName]
            NoctisCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                onClick = managed?.let { { onOpenDetail(it) } }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIconImage(item.packageName, item.label, managed?.isFrozen == true, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${item.lastUsedText} · 前台 ${item.foregroundText}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (managed != null) {
                        IconButton(onClick = { vm.launchApp(managed) }) {
                            Icon(Icons.Outlined.PlayArrow, "启动", tint = ext.emerald)
                        }
                        IconButton(onClick = { vm.forceStopSingle(managed) }) {
                            Icon(Icons.Outlined.StopCircle, "强停", tint = ext.rose)
                        }
                    }
                }
            }
        }
    }
}

private enum class AllAppsFilter { ALL, RUNNING, FROZEN }

@Composable
fun AllAppsScreen(
    state: MainUiState,
    onOpenDetail: (ManagedAppInfo) -> Unit
) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(AllAppsFilter.ALL) }

    val filtered = remember(state.apps, query, showSystem, filter) {
        val q = query.trim().lowercase()
        state.apps.filter { app ->
            (showSystem || !app.isSystem) &&
                when (filter) {
                    AllAppsFilter.ALL -> true
                    AllAppsFilter.RUNNING -> app.isRunning
                    AllAppsFilter.FROZEN -> app.isFrozen
                } &&
                (q.isEmpty() || app.label.lowercase().contains(q) || app.userPkg.packageName.lowercase().contains(q))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "all_controls") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NoctisSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "搜索全部应用（${filtered.size}）",
                        modifier = Modifier.weight(1f)
                    )
                    NoctisTogglePill(
                        label = "系统",
                        selected = showSystem,
                        onClick = { showSystem = !showSystem }
                    )
                }
                NoctisSegmentedControl(
                    items = listOf("全部", "运行中", "已冻结"),
                    selectedIndex = filter.ordinal,
                    onSelect = { filter = AllAppsFilter.entries[it] }
                )
            }
        }

        if (filtered.isEmpty()) {
            item {
                NoctisEmptyState(
                    title = "没有匹配的应用",
                    subtitle = "点击任意应用可进入组件、权限与全策略配置页",
                    icon = Icons.Outlined.Apps
                )
            }
        } else {
            items(filtered, key = { it.userPkg.toKey() }) { app ->
                NoctisCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    onClick = { onOpenDetail(app) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    app.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (app.userPkg.userId != 0) NoctisPillBadge("双开${app.userPkg.userId}", ext.amber)
                                if (app.isSystem) NoctisPillBadge("系统", MaterialTheme.colorScheme.onSurfaceVariant)
                                if (app.isFrozen) NoctisPillBadge("已冻结", ext.frost)
                                else if (app.isRunning) NoctisPillBadge("运行中", ext.emerald)
                            }
                            Text(
                                app.userPkg.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun AppDetailScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val app = state.selectedApp
    if (app == null) {
        Box(Modifier.fillMaxSize()) {
            NoctisEmptyState(title = "未选择应用", modifier = Modifier.align(Alignment.Center))
        }
        return
    }
    LaunchedEffect(app.userPkg) {
        if (state.behaviorInsights == null) vm.refreshBehaviorInsights()
    }
    val cfg = state.config
    var subTab by remember { mutableIntStateOf(0) }
    var compFilter by remember { mutableStateOf<ComponentType?>(null) }
    var compQuery by remember { mutableStateOf("") }
    val appProfile = remember(state.behaviorInsights, app.userPkg.packageName) {
        state.behaviorInsights?.profiles?.firstOrNull { it.packageName == app.userPkg.packageName }
    }

    Column(Modifier.fillMaxSize()) {
        // Compact App Header + Equal-Width 4-Action Toolbar
        NoctisCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            cornerRadius = 18.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(app.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${app.userPkg.packageName} · User ${app.userPkg.userId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Package", app.userPkg.packageName))
                                    Toast.makeText(context, "已复制 ${app.userPkg.packageName}", Toast.LENGTH_SHORT).show()
                                }
                            )
                    )
                }
            }
            NoctisDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                AppQuickActionCell(
                    icon = Icons.Outlined.PlayArrow,
                    label = "启动",
                    tint = ext.emerald,
                    modifier = Modifier.weight(1f),
                    onClick = { vm.launchApp(app) }
                )
                AppQuickActionCell(
                    icon = if (app.isFrozen) Icons.Outlined.WbSunny else Icons.Outlined.AcUnit,
                    label = if (app.isFrozen) "解冻" else "冻结",
                    tint = if (app.isFrozen) ext.amber else ext.frost,
                    modifier = Modifier.weight(1f),
                    onClick = { if (app.isFrozen) vm.unfreezeSingle(app) else vm.freezeSingle(app) }
                )
                AppQuickActionCell(
                    icon = Icons.Outlined.StopCircle,
                    label = "强停",
                    tint = ext.rose,
                    modifier = Modifier.weight(1f),
                    onClick = { vm.forceStopSingle(app) }
                )
                AppQuickActionCell(
                    icon = Icons.Outlined.CleaningServices,
                    label = "清缓存",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    onClick = { vm.clearAppCache(app) }
                )
            }
        }

        NoctisSegmentedControl(
            items = listOf(
                "全策略",
                "组件 (${state.selectedAppComponents.size})",
                "权限 (${state.selectedAppOps.size})"
            ),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        when (subTab) {
            0 -> {
                val bgPolicies = listOf(
                    Triple("智能冻结", PkgSetRuleKind.SMART_FREEZE, app.userPkg in cfg.smartFreezePkgs),
                    Triple("按需自动解冻", PkgSetRuleKind.ENABLE_ON_LAUNCH, app.userPkg in cfg.enableOnLaunchPkgs),
                    Triple("乖巧休眠", PkgSetRuleKind.SMART_STANDBY, app.userPkg in cfg.smartStandbyPkgs),
                    Triple("息屏后台强停", PkgSetRuleKind.BG_RESTRICT, app.userPkg in cfg.bgRestrictPkgs),
                    Triple("后台启动拦截", PkgSetRuleKind.START_BLOCK, app.userPkg in cfg.startBlockPkgs),
                    Triple("任务清理（划卡即清）", PkgSetRuleKind.TASK_REMOVAL_CLEAN, app.userPkg in cfg.taskRemovalCleanPkgs),
                    Triple("后台保护（常驻白名单）", PkgSetRuleKind.RESIDENT, app.userPkg in cfg.residentPkgs)
                )
                val protectPolicies = listOf(
                    Triple("应用锁", PkgSetRuleKind.APP_LOCK, app.userPkg in cfg.appLockPkgs),
                    Triple("多任务卡片模糊", PkgSetRuleKind.TASK_BLUR, app.userPkg in cfg.taskBlurPkgs),
                    Triple("隐私权限提醒", PkgSetRuleKind.OPS_REMINDER_PKG, app.userPkg in cfg.opsReminderPkgs),
                    Triple("阻止卸载", PkgSetRuleKind.PREVENT_UNINSTALL, app.userPkg in cfg.preventUninstallPkgs),
                    Triple("阻止清除数据", PkgSetRuleKind.PREVENT_CLEAR_DATA, app.userPkg in cfg.preventClearDataPkgs),
                    Triple("阻止更新", PkgSetRuleKind.PREVENT_UPDATE, app.userPkg in cfg.preventUpdatePkgs)
                )
                val extraPolicies = listOf(
                    Triple("最近任务强制隐藏", PkgSetRuleKind.RECENT_EXCLUDE, app.userPkg in cfg.recentForceExcludePkgs),
                    Triple("最近任务强制显示", PkgSetRuleKind.RECENT_INCLUDE, app.userPkg in cfg.recentForceIncludePkgs),
                    Triple("息屏通知亮屏", PkgSetRuleKind.LIGHT_ON_NOTIFICATION, app.userPkg in cfg.lightOnNotificationPkgs)
                )
                val curSensorMode = cfg.sensorOffModes[app.userPkg] ?: SensorOffMode.DEFAULT
                val curLoaRule = cfg.launchOtherAppRules[app.userPkg]
                val curLoaMode = curLoaRule?.mode ?: LaunchOtherAppMode.ALLOW
                val curCheat = cfg.privacyCheats[app.userPkg] ?: PrivacyCheatEntry()
                val vgChecked = if (cfg.virtualGalleryGlobalMode) {
                    app.userPkg in cfg.virtualGalleryWhitelistPkgs
                } else {
                    app.userPkg in cfg.virtualGalleryTargetPkgs
                }
                val isInsightLocked = app.userPkg.packageName in cfg.insightLockedPkgs

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Group 1: Background & Freeze (most frequent controls right at the top!)
                    item(key = "hdr_bg") { NoctisSectionHeader("后台与冻结") }
                    item(key = "card_bg") {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                            bgPolicies.forEachIndexed { idx, (label, kind, checked) ->
                                if (idx > 0) NoctisDivider(insetStart = 16.dp)
                                NoctisSwitchRow(
                                    title = label,
                                    checked = checked,
                                    onCheckedChange = { vm.togglePkgRule(kind, app.userPkg) }
                                )
                            }
                        }
                    }

                    // Group 2: Sensor & App Jump
                    item(key = "hdr_sensor_jump") { NoctisSectionHeader("防摇一摇与跳转管控") }
                    item(key = "card_sensor_jump") {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("关闭传感器（拦截摇一摇广告）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                NoctisInlineOptionRow(
                                    options = listOf("默认", "启动时关", "始终关闭"),
                                    selectedIndex = SensorOffMode.entries.indexOf(curSensorMode).coerceAtLeast(0),
                                    onSelect = { idx ->
                                        vm.setSensorOffMode(app.userPkg, SensorOffMode.entries[idx])
                                    }
                                )
                                NoctisDivider()
                                Text("打开其他应用权限", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                NoctisInlineOptionRow(
                                    options = listOf("允许", "询问", "白名单", "禁止"),
                                    selectedIndex = LaunchOtherAppMode.entries.indexOf(curLoaMode).coerceAtLeast(0),
                                    onSelect = { idx ->
                                        vm.setLaunchOtherAppRule(app.userPkg, LaunchOtherAppMode.entries[idx])
                                    }
                                )
                            }
                        }
                    }

                    // Group 3: Privacy & Protection
                    item(key = "hdr_priv") { NoctisSectionHeader("隐私与防误操作") }
                    item(key = "card_priv") {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                            NoctisSwitchRow(
                                title = if (cfg.virtualGalleryGlobalMode) "虚拟相册白名单（放行全部照片）" else "启用虚拟相册隔离",
                                subtitle = if (cfg.virtualGalleryGlobalMode) "当前为全局隔离模式，开启则允许该应用查看全部相册" else "仅允许该应用查看指定目录与临时放行照片",
                                checked = vgChecked,
                                onCheckedChange = { want ->
                                    vm.updateConfig { c ->
                                        if (c.virtualGalleryGlobalMode) {
                                            val next = if (want) c.virtualGalleryWhitelistPkgs + app.userPkg else c.virtualGalleryWhitelistPkgs - app.userPkg
                                            c.copy(virtualGalleryWhitelistPkgs = next)
                                        } else {
                                            val next = if (want) c.virtualGalleryTargetPkgs + app.userPkg else c.virtualGalleryTargetPkgs - app.userPkg
                                            c.copy(virtualGalleryTargetPkgs = next)
                                        }
                                    }
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisSwitchRow(
                                title = "隐藏已安装应用列表（隐匿）",
                                checked = curCheat.hideInstalledApps,
                                onCheckedChange = { hide ->
                                    vm.setPrivacyCheat(app.userPkg, curCheat.copy(hideInstalledApps = hide))
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "隐藏无障碍服务列表（隐匿）",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                NoctisUniformChipGrid(
                                    items = listOf(
                                        UniformChipItem(
                                            label = "跟随全局",
                                            selected = curCheat.hideAccessibilityMode == AccessibilityHideMode.OFF,
                                            onClick = { vm.setPrivacyCheat(app.userPkg, curCheat.copy(hideAccessibilityMode = AccessibilityHideMode.OFF)) }
                                        ),
                                        UniformChipItem(
                                            label = "仅隐藏列表",
                                            selected = curCheat.hideAccessibilityMode == AccessibilityHideMode.HIDE_LIST_ONLY,
                                            accent = ext.frost,
                                            onClick = { vm.setPrivacyCheat(app.userPkg, curCheat.copy(hideAccessibilityMode = AccessibilityHideMode.HIDE_LIST_ONLY)) }
                                        ),
                                        UniformChipItem(
                                            label = "彻底隐身",
                                            selected = curCheat.hideAccessibilityMode == AccessibilityHideMode.HIDE_COMPLETELY,
                                            accent = ext.amber,
                                            onClick = { vm.setPrivacyCheat(app.userPkg, curCheat.copy(hideAccessibilityMode = AccessibilityHideMode.HIDE_COMPLETELY)) }
                                        ),
                                        UniformChipItem(
                                            label = "强制放行",
                                            selected = curCheat.hideAccessibilityMode == AccessibilityHideMode.ALLOW_EXPLICIT,
                                            accent = ext.emerald,
                                            onClick = { vm.setPrivacyCheat(app.userPkg, curCheat.copy(hideAccessibilityMode = AccessibilityHideMode.ALLOW_EXPLICIT)) }
                                        )
                                    ),
                                    columns = 4,
                                    itemHeight = 32.dp,
                                    spacing = 6.dp
                                )
                                Text(
                                    text = curCheat.hideAccessibilityMode.desc,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            protectPolicies.forEach { (label, kind, checked) ->
                                NoctisDivider(insetStart = 16.dp)
                                NoctisSwitchRow(
                                    title = label,
                                    checked = checked,
                                    onCheckedChange = { vm.togglePkgRule(kind, app.userPkg) }
                                )
                            }
                        }
                    }

                    // Group 4: Recents, Notifications & Quick ART DexOpt
                    item(key = "hdr_extra") { NoctisSectionHeader("最近任务、通知与 ART 编译") }
                    item(key = "card_extra") {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                            extraPolicies.forEachIndexed { idx, (label, kind, checked) ->
                                if (idx > 0) NoctisDivider(insetStart = 16.dp)
                                NoctisSwitchRow(
                                    title = label,
                                    checked = checked,
                                    onCheckedChange = { vm.togglePkgRule(kind, app.userPkg) }
                                )
                            }
                            NoctisDivider(insetStart = 16.dp)
                            NoctisSwitchRow(
                                title = "推送代收（实验性）",
                                subtitle = "可能存在漏推或丢消息风险",
                                checked = app.userPkg in cfg.imRelayPkgs,
                                onCheckedChange = { want ->
                                    vm.updateConfig { c ->
                                        val next = if (want) c.imRelayPkgs + app.userPkg else c.imRelayPkgs - app.userPkg
                                        c.copy(imRelayPkgs = next)
                                    }
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        vm.runArtCompileBatch(
                                            listOf(app.userPkg.packageName),
                                            ArtCompileMode.SPEED_PROFILE,
                                            force = false
                                        )
                                    },
                                    enabled = !state.artCompileProgress.running && state.hasBackend,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("ART 流畅均衡", style = MaterialTheme.typography.labelMedium)
                                }
                                OutlinedButton(
                                    onClick = {
                                        vm.runArtCompileBatch(
                                            listOf(app.userPkg.packageName),
                                            ArtCompileMode.SPACE_PROFILE,
                                            force = true
                                        )
                                    },
                                    enabled = !state.artCompileProgress.running && state.hasBackend,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("ART 省内存编译", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    // Secondary: Local Behavior Profile tucked cleanly at the bottom
                    item(key = "hdr_profile") { NoctisSectionHeader("本地行为画像") }
                    item(key = "app_profile_card") {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Insights, null, tint = ext.emerald, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "近 ${cfg.telemetryRetentionDays} 天记录",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isInsightLocked) NoctisPillBadge("已锁定策略", ext.amber)
                                }
                                if (appProfile != null) {
                                    val stats = buildList {
                                        add("启动 ${appProfile.launches} 次")
                                        if (appProfile.foregroundMinutes > 0) add("前台 ${appProfile.foregroundMinutes}m")
                                        if (appProfile.daysSinceLastUse >= 0) {
                                            add(if (appProfile.daysSinceLastUse == 0) "今天用过" else "${appProfile.daysSinceLastUse}天前")
                                        }
                                        if (appProfile.bgBlocked > 0) add("拦自启 ${appProfile.bgBlocked}")
                                        if (appProfile.alarms > 0) add("定时唤醒 ${appProfile.alarms}")
                                        if (appProfile.quickUnfreezes > 0) add("5分内秒醒 ${appProfile.quickUnfreezes}")
                                        if (appProfile.peakPssMb > 0) add("峰值 ${appProfile.peakPssMb}MB")
                                    }
                                    Text(
                                        stats.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (appProfile.tags.isNotEmpty()) {
                                        NoctisUniformTagGrid(
                                            tags = appProfile.tags.map { tag ->
                                                tag to (if (tag.contains("摩擦")) ext.amber else ext.frost)
                                            },
                                            columns = 3
                                        )
                                    }
                                } else {
                                    Text(
                                        "暂无该应用的行为记录，正常使用手机后将自动积累统计",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                NoctisDivider()
                                NoctisSwitchRow(
                                    title = "锁定策略（不再生成自动优化建议）",
                                    subtitle = "同时标记给局域网 AI，避免反复推荐修改此应用",
                                    checked = isInsightLocked,
                                    onCheckedChange = { vm.toggleInsightLockPackage(app.userPkg.packageName) }
                                )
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
                    val compTabs = listOf<ComponentType?>(null) + ComponentType.entries
                    val compTabIndex = compTabs.indexOf(compFilter).coerceAtLeast(0)

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "comp_controls") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                NoctisSearchBar(
                                    query = compQuery,
                                    onQueryChange = { compQuery = it },
                                    placeholder = "过滤组件类名（${comps.size}，已禁用 $disabledCount）"
                                )
                                NoctisInlineOptionRow(
                                    options = compTabs.map { it?.label ?: "全部" },
                                    selectedIndex = compTabIndex,
                                    onSelect = { compFilter = compTabs[it] }
                                )
                                if (disabledCount > 0) {
                                    FilledTonalButton(
                                        onClick = { vm.restoreDisabledComponents(app) },
                                        enabled = !state.busy,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Outlined.Restore, null, Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("恢复全部 $disabledCount 个禁用组件")
                                    }
                                }
                            }
                        }
                        items(comps, key = { "${it.type}_${it.className}" }) { comp ->
                            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            NoctisPillBadge(comp.type.label, MaterialTheme.colorScheme.primary)
                                            Text(
                                                comp.className.substringAfterLast('.'),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            comp.className,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (comp.type == ComponentType.SERVICE) {
                                        IconButton(
                                            onClick = { vm.addStandbyRule("KEEP ${comp.packageName}/${comp.className}") }
                                        ) {
                                            Icon(
                                                Icons.Outlined.BookmarkAdd,
                                                contentDescription = "加入乖巧保留规则 (KEEP)",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(6.dp))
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
            else -> AppOpsEditorList(state = state, app = app, vm = vm)
        }
    }
}

@Composable
private fun AppQuickActionCell(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

@Composable
fun AppOpsEditorList(state: MainUiState, app: ManagedAppInfo, vm: MainViewModel) {
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    if (state.loadingDetail) {
        Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
        return
    }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    val categories = remember(state.selectedAppOps) { state.selectedAppOps.map { it.category }.filter { it.isNotBlank() }.distinct() }
    val shownOps = remember(state.selectedAppOps, selectedCategory) {
        if (selectedCategory == null) state.selectedAppOps else state.selectedAppOps.filter { it.category == selectedCategory }
    }
    val modes = listOf("allow" to "允许", "ignore" to "忽略", "deny" to "拒绝", "foreground" to "前台", "default" to "默认")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (categories.isNotEmpty()) {
            item(key = "ops_cats") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CategoryPill("全部 (${state.selectedAppOps.size})", selectedCategory == null) { selectedCategory = null }
                    categories.forEach { cat ->
                        CategoryPill(cat, selectedCategory == cat) { selectedCategory = cat }
                    }
                }
            }
        }
        items(shownOps, key = { it.opName }) { op ->
            val currentIdx = modes.indexOfFirst { it.first.equals(op.mode, ignoreCase = true) }.let { if (it < 0) 4 else it }
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(op.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                "${op.category} · ${op.opName}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        NoctisPillBadge(
                            text = modes[currentIdx].second,
                            tint = when (modes[currentIdx].first) {
                                "allow" -> ext.emerald
                                "ignore", "deny" -> ext.rose
                                "foreground" -> ext.amber
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    NoctisInlineOptionRow(
                        options = modes.map { it.second },
                        selectedIndex = currentIdx,
                        onSelect = { idx -> vm.setAppOpMode(app.userPkg, op.opName, modes[idx].first) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryPill(label: String, selected: Boolean, onClick: () -> Unit) {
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
