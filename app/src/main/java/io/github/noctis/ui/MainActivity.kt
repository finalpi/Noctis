package io.github.noctis.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.SpaceDashboard
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.noctis.ui.screens.AllAppsScreen
import io.github.noctis.ui.screens.AppDetailScreen
import io.github.noctis.ui.screens.AppLockScreen
import io.github.noctis.ui.screens.AppOpsStandaloneScreen
import io.github.noctis.ui.screens.AppProtectHubScreen
import io.github.noctis.ui.screens.AppTogglePolicyScreen
import io.github.noctis.ui.screens.AppsAndRecentHubScreen
import io.github.noctis.ui.screens.AudioFocusHistoryScreen
import io.github.noctis.ui.screens.BackgroundControlHubScreen
import io.github.noctis.ui.screens.BgRestrictScreen
import io.github.noctis.ui.screens.DualAppsScreen
import io.github.noctis.ui.screens.FreezeAndStandbyHubScreen
import io.github.noctis.ui.screens.FreezeScreen
import io.github.noctis.ui.screens.HomeGridScreen
import io.github.noctis.ui.screens.ImRelayScreen
import io.github.noctis.ui.screens.JumpAndShortcutHubScreen
import io.github.noctis.ui.screens.LaunchOtherAppScreen
import io.github.noctis.ui.screens.LightOnNotificationScreen
import io.github.noctis.ui.screens.LogsScreen
import io.github.noctis.ui.screens.NotifyAndAudioHubScreen
import io.github.noctis.ui.screens.PrivacyShieldHubScreen
import io.github.noctis.ui.screens.NotificationRecorderScreen
import io.github.noctis.ui.screens.OpsReminderScreen
import io.github.noctis.ui.screens.OptimizePresetsScreen
import io.github.noctis.ui.screens.PrivacyCheatScreen
import io.github.noctis.ui.screens.ProcessManageScreen
import io.github.noctis.ui.screens.ProfileScreen
import io.github.noctis.ui.screens.RecentAppsScreen
import io.github.noctis.ui.screens.ResidentScreen
import io.github.noctis.ui.screens.RunningAppDetailScreen
import io.github.noctis.ui.screens.SensorOffScreen
import io.github.noctis.ui.screens.ShortcutCleanerScreen
import io.github.noctis.ui.screens.SmartStandbyScreen
import io.github.noctis.ui.screens.StartBlockScreen
import io.github.noctis.ui.screens.TaskBlurScreen
import io.github.noctis.ui.screens.TaskCleanScreen
import io.github.noctis.ui.screens.ToolboxScreen
import io.github.noctis.ui.screens.TrampolineScreen
import io.github.noctis.ui.screens.VirtualGalleryScreen
import io.github.noctis.ui.screens.WakeLockScreen
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisHomeSkeleton
import io.github.noctis.ui.theme.NoctisTheme

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()
    private var requestedRoute by mutableStateOf<FeatureRoute?>(null)
    private var routeRequestSeq by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        IconPackManager.init(applicationContext)
        consumeRouteIntent(intent)
        setContent {
            NoctisTheme {
                NoctisRoot(
                    vm = vm,
                    requestedRoute = requestedRoute,
                    routeRequestSeq = routeRequestSeq
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshOnResume()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeRouteIntent(intent)
    }

    private fun consumeRouteIntent(intent: Intent?) {
        val raw = intent?.getStringExtra(EXTRA_ROUTE) ?: return
        val parsed = FeatureRoute.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: return
        requestedRoute = parsed
        routeRequestSeq++
    }

    companion object {
        const val EXTRA_ROUTE = "extra_route"
    }
}

private enum class PrimaryTab(
    val route: FeatureRoute,
    val label: String,
    val icon: ImageVector,
    val activeIcon: ImageVector
) {
    HOME(FeatureRoute.HOME, "概览", Icons.Outlined.SpaceDashboard, Icons.Filled.SpaceDashboard),
    FREEZE(FeatureRoute.SMART_FREEZE, "冻结", Icons.Outlined.AcUnit, Icons.Filled.AcUnit),
    PROCESS(FeatureRoute.PROCESS_MANAGE, "进程", Icons.Outlined.Memory, Icons.Filled.Memory),
    TOOLBOX(FeatureRoute.TOOLBOX, "工具", Icons.Outlined.GridView, Icons.Filled.GridView)
}

private val PRIMARY_ROUTES = PrimaryTab.entries.map { it.route }.toSet()

private fun primaryTabIndex(route: FeatureRoute): Int =
    PrimaryTab.entries.indexOfFirst { it.route == route }.coerceAtLeast(0)

private enum class NavTransitionKind { TAB, PUSH, POP }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoctisRoot(
    vm: MainViewModel,
    requestedRoute: FeatureRoute? = null,
    routeRequestSeq: Int = 0
) {
    val state by vm.uiState.collectAsState()
    val haptic = LocalHapticFeedback.current
    val backStack = remember { mutableStateListOf(FeatureRoute.HOME) }
    var transitionKind by remember { mutableStateOf(NavTransitionKind.TAB) }
    var tabDirection by remember { mutableIntStateOf(1) }
    var refreshSpinStep by remember { mutableIntStateOf(0) }
    var showHomeSettings by remember { mutableStateOf(false) }
    var activeHelpGuide by remember { mutableStateOf<RouteGuide?>(null) }

    val currentRoute = backStack.last()
    val currentGuide = remember(currentRoute) { RouteHelpRegistry.guideFor(currentRoute) }
    val isPrimaryScreen = backStack.size == 1 && currentRoute in PRIMARY_ROUTES
    val snackbarHostState = remember { SnackbarHostState() }

    val refreshRotation by animateFloatAsState(
        targetValue = refreshSpinStep * 360f,
        animationSpec = tween(520, easing = FastOutSlowInEasing),
        label = "topbar_refresh_spin"
    )

    fun selectTab(route: FeatureRoute) {
        if (backStack.size == 1 && backStack.first() == route) return
        val oldIdx = primaryTabIndex(currentRoute)
        val newIdx = primaryTabIndex(route)
        tabDirection = if (newIdx >= oldIdx) 1 else -1
        transitionKind = NavTransitionKind.TAB
        backStack.clear()
        backStack.add(route)
    }

    fun navigate(route: FeatureRoute) {
        if (route in PRIMARY_ROUTES && backStack.size == 1) {
            selectTab(route)
            return
        }
        if (backStack.lastOrNull() != route) {
            transitionKind = NavTransitionKind.PUSH
            backStack.add(route)
        }
    }

    fun popBack() {
        if (backStack.size > 1) {
            transitionKind = NavTransitionKind.POP
            backStack.removeAt(backStack.lastIndex)
        } else if (currentRoute != FeatureRoute.HOME) {
            selectTab(FeatureRoute.HOME)
        }
    }

    LaunchedEffect(requestedRoute, routeRequestSeq) {
        val req = requestedRoute ?: return@LaunchedEffect
        if (req in PRIMARY_ROUTES) {
            selectTab(req)
        } else if (req != FeatureRoute.HOME) {
            navigate(req)
        }
    }

    BackHandler(enabled = backStack.size > 1 || currentRoute != FeatureRoute.HOME) { popBack() }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearMessage()
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val subPageBottomInset = if (isPrimaryScreen) 0.dp else navBarBottom

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                title = {
                    Text(
                        text = currentRoute.title,
                        style = if (isPrimaryScreen) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    if (!isPrimaryScreen) {
                        IconButton(onClick = { popBack() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                        }
                    }
                },
                actions = {
                    if (currentGuide != null) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeHelpGuide = currentGuide
                            }
                        ) {
                            Icon(Icons.Outlined.HelpOutline, contentDescription = "使用说明")
                        }
                    }
                    if (currentRoute == FeatureRoute.HOME) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showHomeSettings = true
                            }
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = "设置与迁移")
                        }
                    }
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            refreshSpinStep++
                            vm.refreshAll()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "刷新",
                            modifier = Modifier.rotate(refreshRotation)
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (isPrimaryScreen) {
                NoctisBottomNavBar(
                    currentRoute = currentRoute,
                    onSelect = ::selectTab
                )
            }
        }
    ) { padding ->
        CompositionLocalProvider(LocalNoctisBottomInset provides subPageBottomInset) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (state.loading && state.apps.isEmpty()) {
                    NoctisHomeSkeleton()
                } else {
                    AnimatedContent(
                        targetState = currentRoute,
                        transitionSpec = {
                            when (transitionKind) {
                                NavTransitionKind.TAB -> {
                                    val dir = tabDirection
                                    (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                                        slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { (it / 20) * dir })
                                        .togetherWith(
                                            fadeOut(tween(120)) +
                                                slideOutHorizontally(tween(160, easing = FastOutSlowInEasing)) { -(it / 26) * dir }
                                        )
                                }
                                NavTransitionKind.PUSH -> {
                                    (slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 5 } +
                                        fadeIn(tween(190)))
                                        .togetherWith(
                                            slideOutHorizontally(tween(190, easing = FastOutSlowInEasing)) { -it / 12 } +
                                                fadeOut(tween(140))
                                        )
                                }
                                NavTransitionKind.POP -> {
                                    (slideInHorizontally(tween(210, easing = FastOutSlowInEasing)) { -it / 10 } +
                                        fadeIn(tween(180)))
                                        .togetherWith(
                                            slideOutHorizontally(tween(210, easing = FastOutSlowInEasing)) { it / 5 } +
                                                fadeOut(tween(140))
                                        )
                                }
                            }
                        },
                        label = "noctis_route_transition"
                    ) { route ->
                        when (route) {
                            FeatureRoute.HOME -> HomeGridScreen(
                                state = state,
                                vm = vm,
                                onNavigate = ::navigate,
                                showSettingsSheet = showHomeSettings,
                                onSetShowSettingsSheet = { showHomeSettings = it }
                            )
                            FeatureRoute.TOOLBOX -> ToolboxScreen(state, vm, onNavigate = ::navigate)

                            // 核心控制
                            FeatureRoute.PROCESS_MANAGE -> ProcessManageScreen(
                                state = state,
                                vm = vm,
                                onOpenRunningDetail = { navigate(FeatureRoute.RUNNING_APP_DETAIL) },
                                onOpenAppDetail = { app ->
                                    vm.selectAppForDetail(app)
                                    navigate(FeatureRoute.APP_DETAIL)
                                }
                            )
                            FeatureRoute.RUNNING_APP_DETAIL -> RunningAppDetailScreen(
                                state = state,
                                vm = vm,
                                onOpenAppDetail = { app ->
                                    vm.selectAppForDetail(app)
                                    navigate(FeatureRoute.APP_DETAIL)
                                },
                                onBack = { popBack() }
                            )
                            FeatureRoute.BG_CONTROL_HUB -> BackgroundControlHubScreen(state, vm)
                            FeatureRoute.START_BLOCK -> StartBlockScreen(state, vm)
                            FeatureRoute.BG_RESTRICT -> BgRestrictScreen(state, vm)
                            FeatureRoute.TASK_CLEAN -> TaskCleanScreen(state, vm)
                            FeatureRoute.SMART_FREEZE -> FreezeAndStandbyHubScreen(state, vm)
                            FeatureRoute.APPS_HUB -> AppsAndRecentHubScreen(state, vm) { app ->
                                vm.selectAppForDetail(app)
                                navigate(FeatureRoute.APP_DETAIL)
                            }
                            FeatureRoute.RECENT_APPS -> RecentAppsScreen(state, vm) { app ->
                                vm.selectAppForDetail(app)
                                navigate(FeatureRoute.APP_DETAIL)
                            }
                            FeatureRoute.ALL_APPS -> AllAppsScreen(state) { app ->
                                vm.selectAppForDetail(app)
                                navigate(FeatureRoute.APP_DETAIL)
                            }
                            FeatureRoute.APP_DETAIL -> AppDetailScreen(state, vm)

                            // 隐私
                            FeatureRoute.VIRTUAL_GALLERY -> VirtualGalleryScreen(state, vm)
                            FeatureRoute.PRIVACY_SHIELD_HUB -> PrivacyShieldHubScreen(state, vm)
                            FeatureRoute.PRIVACY_CHEAT -> PrivacyCheatScreen(state, vm)
                            FeatureRoute.APP_OPS -> AppOpsStandaloneScreen(state, vm)
                            FeatureRoute.APP_LOCK -> AppLockScreen(state, vm)
                            FeatureRoute.TASK_BLUR -> TaskBlurScreen(state, vm)
                            FeatureRoute.OPS_REMINDER -> OpsReminderScreen(state, vm)
                            FeatureRoute.SENSOR_OFF -> SensorOffScreen(state, vm)
                            FeatureRoute.APP_PROTECT_HUB -> AppProtectHubScreen(state, vm)
                            FeatureRoute.PREVENT_UNINSTALL -> AppTogglePolicyScreen(
                                state = state,
                                vm = vm,
                                kind = PkgSetRuleKind.PREVENT_UNINSTALL,
                                description = "通过 ProtectedPackages + DeletePackageHelper + PackageInstallerService 三重 Hook 阻止勾选应用被卸载。"
                            )
                            FeatureRoute.PREVENT_CLEAR_DATA -> AppTogglePolicyScreen(
                                state = state,
                                vm = vm,
                                kind = PkgSetRuleKind.PREVENT_CLEAR_DATA,
                                description = "通过 ProtectedPackages + ActivityManagerService.clearApplicationUserData 双重 Hook 阻止清除勾选应用的用户数据。"
                            )
                            FeatureRoute.PREVENT_UPDATE -> AppTogglePolicyScreen(
                                state = state,
                                vm = vm,
                                kind = PkgSetRuleKind.PREVENT_UPDATE,
                                description = "通过 InstallPackageHelper.preparePackage + PackageInstallerService 双重 Hook 阻止应用商店或安装包覆盖更新勾选应用。"
                            )

                            // 拓展
                            FeatureRoute.JUMP_CONTROL_HUB -> JumpAndShortcutHubScreen(state, vm)
                            FeatureRoute.TRAMPOLINE -> TrampolineScreen(state, vm)
                            FeatureRoute.PROFILES -> ProfileScreen(state, vm)
                            FeatureRoute.SMART_STANDBY -> SmartStandbyScreen(state, vm)
                            FeatureRoute.WAKELOCK_BLOCKER -> WakeLockScreen(state, vm)
                            FeatureRoute.DUAL_APPS -> DualAppsScreen(state, vm)
                            FeatureRoute.LAUNCH_OTHER_APP -> LaunchOtherAppScreen(state, vm)
                            FeatureRoute.RESIDENT -> ResidentScreen(state, vm)
                            FeatureRoute.SHORTCUT_CLEANER -> ShortcutCleanerScreen(state, vm)

                            // 通知中心
                            FeatureRoute.IM_RELAY -> ImRelayScreen(state, vm)
                            FeatureRoute.NOTIFY_HUB -> NotifyAndAudioHubScreen(state, vm)
                            FeatureRoute.LIGHT_ON_NOTIFICATION -> LightOnNotificationScreen(state, vm)
                            FeatureRoute.NOTIFICATION_RECORDER -> NotificationRecorderScreen(state, vm)
                            FeatureRoute.AUDIO_FOCUS_HISTORY -> AudioFocusHistoryScreen(state, vm)

                            // 系统与诊断
                            FeatureRoute.OPTIMIZE_PRESETS -> OptimizePresetsScreen(state, vm)
                            FeatureRoute.LOGS -> LogsScreen(state, vm)
                        }
                    }
                }
            }
        }
    }

    activeHelpGuide?.let { guide ->
        NoctisGuideBottomSheet(
            guide = guide,
            onDismiss = { activeHelpGuide = null }
        )
    }

    if (state.showUpdateDialog) {
        val upd = state.updateInfo
        if (upd != null) {
            val ctx = LocalContext.current
            val sizeMb = if (upd.apkSizeBytes > 0L) "（%.1f MB）".format(upd.apkSizeBytes / (1024.0 * 1024.0)) else ""
            val hasErr = upd.errorMessage.isNotBlank()
            AlertDialog(
                onDismissRequest = { vm.dismissUpdateDialog() },
                title = {
                    Text(
                        when {
                            hasErr -> "自动检测受限"
                            upd.hasUpdate -> "发现新版本 ${upd.tagName}"
                            else -> "已是最新版本"
                        },
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            if (hasErr) "当前版本：v${upd.currentVersion}"
                            else "当前版本：v${upd.currentVersion}  ·  最新版本：${upd.tagName}$sizeMb",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (upd.releaseNotes.isNotBlank()) {
                            Text(
                                upd.releaseNotes.take(1600),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                confirmButton = {
                    if (upd.hasUpdate && upd.apkDownloadUrl.isNotBlank()) {
                        Button(onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(upd.apkDownloadUrl)))
                            }
                            vm.dismissUpdateDialog()
                        }) { Text("下载 APK") }
                    } else {
                        Button(onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(upd.releaseUrl)))
                            }
                            vm.dismissUpdateDialog()
                        }) { Text("打开下载页") }
                    }
                },
                dismissButton = {
                    if (upd.hasUpdate && upd.apkDownloadUrl.isNotBlank()) {
                        TextButton(onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(upd.releaseUrl)))
                            }
                            vm.dismissUpdateDialog()
                        }) { Text("打开下载页") }
                    } else {
                        TextButton(onClick = { vm.dismissUpdateDialog() }) { Text("关闭") }
                    }
                }
            )
        }
    }
}

/**
 * Clean docked Material 3 bottom navigation bar with crisp top divider.
 * Never obscures list items, FABs, or snackbars.
 */
@Composable
private fun NoctisBottomNavBar(
    currentRoute: FeatureRoute,
    onSelect: (FeatureRoute) -> Unit
) {
    val ext = LocalNoctisColors.current
    val haptic = LocalHapticFeedback.current
    val selectedIndex = primaryTabIndex(currentRoute)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            HorizontalDivider(thickness = 0.6.dp, color = ext.cardBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PrimaryTab.entries.forEachIndexed { index, tab ->
                    val selected = index == selectedIndex
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(160),
                        label = "nav_color"
                    )
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        animationSpec = tween(160),
                        label = "nav_pill"
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (!selected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(tab.route)
                                }
                            }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(pillBg)
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (selected) tab.activeIcon else tab.icon,
                                contentDescription = tab.label,
                                tint = contentColor,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = contentColor
                        )
                    }
                }
            }
        }
    }
}
