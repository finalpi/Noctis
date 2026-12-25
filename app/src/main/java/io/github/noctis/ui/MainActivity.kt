package io.github.noctis.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.SpaceDashboard
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.noctis.ui.screens.AllAppsScreen
import io.github.noctis.ui.screens.AppDetailScreen
import io.github.noctis.ui.screens.AppLockScreen
import io.github.noctis.ui.screens.AppOpsStandaloneScreen
import io.github.noctis.ui.screens.AppTogglePolicyScreen
import io.github.noctis.ui.screens.AudioFocusHistoryScreen
import io.github.noctis.ui.screens.BgRestrictScreen
import io.github.noctis.ui.screens.DualAppsScreen
import io.github.noctis.ui.screens.FreezeScreen
import io.github.noctis.ui.screens.HomeGridScreen
import io.github.noctis.ui.screens.LaunchOtherAppScreen
import io.github.noctis.ui.screens.LightOnNotificationScreen
import io.github.noctis.ui.screens.LogsScreen
import io.github.noctis.ui.screens.NotificationRecorderScreen
import io.github.noctis.ui.screens.OpsReminderScreen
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
import io.github.noctis.ui.screens.WakeLockScreen
import io.github.noctis.ui.theme.BreathingStatusDot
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
    HOME(FeatureRoute.HOME, "总览", Icons.Outlined.SpaceDashboard, Icons.Filled.SpaceDashboard),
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
    val ext = LocalNoctisColors.current
    val haptic = LocalHapticFeedback.current
    val backStack = remember { mutableStateListOf(FeatureRoute.HOME) }
    var transitionKind by remember { mutableStateOf(NavTransitionKind.TAB) }
    var tabDirection by remember { mutableIntStateOf(1) }
    var refreshSpinStep by remember { mutableIntStateOf(0) }
    var homeSheetTrigger by remember { mutableIntStateOf(0) }

    val currentRoute = backStack.last()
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
    val bottomDockInset = if (isPrimaryScreen) navBarBottom + 86.dp else navBarBottom

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = currentRoute.title,
                            style = if (isPrimaryScreen) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (currentRoute == FeatureRoute.HOME) {
                            Spacer(Modifier.width(10.dp))
                            val (pillText, pillTint, livePulse) = when {
                                state.lspEngineActive -> Triple("纯 LSP 零 Root", ext.emerald, true)
                                state.runtimeStatus?.active == true || state.xposedState.connected -> Triple("LSP 待重启", ext.amber, false)
                                state.rootAvailable -> Triple("Root 回退", ext.frost, false)
                                else -> Triple("待激活", MaterialTheme.colorScheme.onSurfaceVariant, false)
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = pillTint.copy(alpha = 0.14f),
                                border = BorderStroke(0.6.dp, pillTint.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    BreathingStatusDot(active = livePulse, activeColor = pillTint, inactiveColor = pillTint)
                                    Text(
                                        text = pillText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = pillTint
                                    )
                                }
                            }
                        }
                    }
                },
                navigationIcon = {
                    if (!isPrimaryScreen) {
                        IconButton(onClick = { popBack() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                        }
                    }
                },
                actions = {
                    if (currentRoute == FeatureRoute.HOME) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                homeSheetTrigger++
                            }
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = "快捷设置与迁移")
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
        }
    ) { padding ->
        CompositionLocalProvider(LocalNoctisBottomInset provides bottomDockInset) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                // Content Layer: edge-to-edge behind the floating dock on primary tabs, padded safely above nav bar on sub-pages
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = if (isPrimaryScreen) 0.dp else navBarBottom)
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
                                        (fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                                            slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { (it / 16) * dir })
                                            .togetherWith(
                                                fadeOut(tween(130)) +
                                                    slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { -(it / 22) * dir }
                                            )
                                    }
                                    NavTransitionKind.PUSH -> {
                                        (slideInHorizontally(tween(250, easing = FastOutSlowInEasing)) { it / 5 } +
                                            fadeIn(tween(210)))
                                            .togetherWith(
                                                slideOutHorizontally(tween(210, easing = FastOutSlowInEasing)) { -it / 12 } +
                                                    fadeOut(tween(150))
                                            )
                                    }
                                    NavTransitionKind.POP -> {
                                        (slideInHorizontally(tween(230, easing = FastOutSlowInEasing)) { -it / 10 } +
                                            fadeIn(tween(190)))
                                            .togetherWith(
                                                slideOutHorizontally(tween(230, easing = FastOutSlowInEasing)) { it / 5 } +
                                                    fadeOut(tween(150))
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
                                    openSettingsTrigger = homeSheetTrigger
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
                                FeatureRoute.START_BLOCK -> StartBlockScreen(state, vm)
                                FeatureRoute.BG_RESTRICT -> BgRestrictScreen(state, vm)
                                FeatureRoute.TASK_CLEAN -> TaskCleanScreen(state, vm)
                                FeatureRoute.SMART_FREEZE -> FreezeScreen(state, vm)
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
                                FeatureRoute.PRIVACY_CHEAT -> PrivacyCheatScreen(state, vm)
                                FeatureRoute.APP_OPS -> AppOpsStandaloneScreen(state, vm)
                                FeatureRoute.APP_LOCK -> AppLockScreen(state, vm)
                                FeatureRoute.TASK_BLUR -> TaskBlurScreen(state, vm)
                                FeatureRoute.OPS_REMINDER -> OpsReminderScreen(state, vm)
                                FeatureRoute.SENSOR_OFF -> SensorOffScreen(state, vm)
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
                                FeatureRoute.TRAMPOLINE -> TrampolineScreen(state, vm)
                                FeatureRoute.PROFILES -> ProfileScreen(state, vm)
                                FeatureRoute.SMART_STANDBY -> SmartStandbyScreen(state, vm)
                                FeatureRoute.WAKELOCK_BLOCKER -> WakeLockScreen(state, vm)
                                FeatureRoute.DUAL_APPS -> DualAppsScreen(state, vm)
                                FeatureRoute.LAUNCH_OTHER_APP -> LaunchOtherAppScreen(state, vm)
                                FeatureRoute.RESIDENT -> ResidentScreen(state, vm)
                                FeatureRoute.SHORTCUT_CLEANER -> ShortcutCleanerScreen(state, vm)

                                // 通知中心
                                FeatureRoute.LIGHT_ON_NOTIFICATION -> LightOnNotificationScreen(state, vm)
                                FeatureRoute.NOTIFICATION_RECORDER -> NotificationRecorderScreen(state, vm)
                                FeatureRoute.AUDIO_FOCUS_HISTORY -> AudioFocusHistoryScreen(state, vm)

                                // 系统与诊断
                                FeatureRoute.LOGS -> LogsScreen(state, vm)
                            }
                        }
                    }
                }

                // True Overlay Floating Dock with soft bottom scrim + liquid spring-gliding indicator
                AnimatedVisibility(
                    visible = isPrimaryScreen,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(180)),
                    exit = slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(140))
                ) {
                    NoctisFloatingNavBar(
                        currentRoute = currentRoute,
                        onSelect = ::selectTab
                    )
                }

                // Floating Snackbar always clears the dock cleanly
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottomDockInset)
                )
            }
        }
    }
}

@Composable
private fun NoctisFloatingNavBar(
    currentRoute: FeatureRoute,
    onSelect: (FeatureRoute) -> Unit
) {
    val ext = LocalNoctisColors.current
    val haptic = LocalHapticFeedback.current
    val bg = MaterialTheme.colorScheme.background
    val selectedIndex = primaryTabIndex(currentRoute)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.42f to bg.copy(alpha = 0.78f),
                    1.0f to bg.copy(alpha = 0.96f)
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.95f),
            border = BorderStroke(0.75.dp, ext.cardBorder),
            shadowElevation = if (ext.isDark) 8.dp else 10.dp
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                val tabs = PrimaryTab.entries
                val tabWidth = maxWidth / tabs.size
                val indicatorOffset by animateDpAsState(
                    targetValue = tabWidth * selectedIndex,
                    animationSpec = spring(
                        dampingRatio = 0.76f,
                        stiffness = 430f
                    ),
                    label = "dock_pill_slide"
                )

                // Spring-gliding liquid indicator pill
                Surface(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(tabWidth)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(0.55.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
                ) {}

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val selected = index == selectedIndex
                        val contentColor by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = tween(180),
                            label = "dock_item_color"
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (selected) 1.08f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "dock_icon_scale"
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(24.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (!selected) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelect(tab.route)
                                    }
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (selected) tab.activeIcon else tab.icon,
                                contentDescription = tab.label,
                                tint = contentColor,
                                modifier = Modifier
                                    .size(21.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = contentColor
                            )
                        }
                    }
                }
            }
        }
    }
}
