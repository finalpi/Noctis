package io.github.noctis.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.DialogProperties
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.SpaceDashboard
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.Restore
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as lerpFloat
import io.github.noctis.BuildConfig
import io.github.noctis.model.HomeWidgetId
import io.github.noctis.ui.theme.CardLaunchOrigin
import io.github.noctis.ui.theme.LocalActiveExpandingCardKeyState
import io.github.noctis.ui.theme.LocalCardLaunchReporter
import io.github.noctis.ui.theme.LocalLayer1TransformActive
import io.github.noctis.ui.theme.LocalNoctisStagger
import io.github.noctis.ui.theme.NoctisMotion
import io.github.noctis.ui.theme.NoctisSpringOverscrollBox
import io.github.noctis.ui.theme.NoctisStaggerCoordinator
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import io.github.noctis.ui.screens.AllAppsScreen
import io.github.noctis.ui.screens.AppDetailScreen
import io.github.noctis.ui.screens.AppLockScreen
import io.github.noctis.ui.screens.AppOpsStandaloneScreen
import io.github.noctis.ui.screens.AppProtectHubScreen
import io.github.noctis.ui.screens.AppTogglePolicyScreen
import io.github.noctis.ui.screens.AppsAndRecentHubScreen
import io.github.noctis.ui.screens.AudioFocusHistoryScreen
import io.github.noctis.ui.screens.BackgroundControlHubScreen
import io.github.noctis.ui.screens.BehaviorInsightsScreen
import io.github.noctis.ui.screens.BgRestrictScreen
import io.github.noctis.ui.screens.DualAppsScreen
import io.github.noctis.ui.screens.FreezeAndStandbyHubScreen
import io.github.noctis.ui.screens.FreezeScreen
import io.github.noctis.ui.screens.HomeGridScreen
import io.github.noctis.ui.screens.ImRelayScreen
import io.github.noctis.ui.screens.JumpAndShortcutHubScreen
import io.github.noctis.ui.screens.LanSyncScreen
import io.github.noctis.ui.screens.LaunchOtherAppScreen
import io.github.noctis.ui.screens.LightOnNotificationScreen
import io.github.noctis.ui.screens.LogsScreen
import io.github.noctis.ui.screens.MemoryOptimizerScreen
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
import io.github.noctis.ui.screens.TrafficMonitorScreen
import io.github.noctis.ui.screens.TrampolineScreen
import io.github.noctis.ui.screens.ClipboardPrivacyScreen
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

    override fun onPause() {
        vm.flushPendingConfigSave()
        super.onPause()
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

private data class OverlayNavEntry(
    val id: Int,
    val route: FeatureRoute,
    val origin: CardLaunchOrigin? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoctisRoot(
    vm: MainViewModel,
    requestedRoute: FeatureRoute? = null,
    routeRequestSeq: Int = 0
) {
    val state by vm.uiState.collectAsState()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var primaryRoute by remember { mutableStateOf(FeatureRoute.HOME) }
    val overlayStack = remember { mutableStateListOf<OverlayNavEntry>() }
    var activeOverlaySnapshot by remember { mutableStateOf<OverlayNavEntry?>(null) }
    var overlayTransitionKind by remember { mutableStateOf(NavTransitionKind.PUSH) }
    var nextOverlayId by remember { mutableIntStateOf(1) }

    val expandAnim = remember { Animatable(0f) }
    var expandJob by remember { mutableStateOf<Job?>(null) }
    var rootBounds by remember { mutableStateOf(Rect.Zero) }
    var pendingOrigin by remember { mutableStateOf<Pair<CardLaunchOrigin, Long>?>(null) }
    val airborneCardKeyState = remember { mutableStateOf<String?>(null) }
    val overlayVisibleState = remember { mutableStateOf(false) }
    var isCollapsing by remember { mutableStateOf(false) }
    var captureCollapseFrame by remember { mutableStateOf(false) }
    var activeStaggerCoord by remember { mutableStateOf<NoctisStaggerCoordinator?>(null) }
    var overlaySettled by remember { mutableStateOf(false) }

    var showHomeSettings by remember { mutableStateOf(false) }
    var homeEditMode by remember { mutableStateOf(false) }
    var activeHelpGuide by remember { mutableStateOf<RouteGuide?>(null) }
    var guideDismissVersion by remember { mutableIntStateOf(0) }
    var freezeHubTab by remember { mutableIntStateOf(0) } // 0 = 冻结, 1 = 休眠
    var showFreezeToolsSheet by remember { mutableStateOf(false) }
    var memoryHubTab by remember { mutableIntStateOf(0) } // 0 = 编译, 1 = 内存
    var showMemoryToolsSheet by remember { mutableStateOf(false) }

    val currentOverlay = overlayStack.lastOrNull()
    val effectiveRoute = currentOverlay?.route ?: primaryRoute
    val snackbarHostState = remember { SnackbarHostState() }

    fun consumePendingOrigin(): CardLaunchOrigin? {
        val pair = pendingOrigin
        pendingOrigin = null
        if (pair == null) return null
        return if (SystemClock.uptimeMillis() - pair.second <= 400L) pair.first else null
    }

    fun selectTab(route: FeatureRoute) {
        showFreezeToolsSheet = false
        showMemoryToolsSheet = false
        homeEditMode = false
        pendingOrigin = null
        if (overlayStack.isNotEmpty() || activeOverlaySnapshot != null) {
            expandJob?.cancel()
            overlayStack.clear()
            activeOverlaySnapshot = null
            airborneCardKeyState.value = null
            overlayVisibleState.value = false
            isCollapsing = false
            captureCollapseFrame = false
            activeStaggerCoord = null
            overlaySettled = false
            scope.launch { expandAnim.snapTo(0f) }
        }
        if (primaryRoute != route) {
            primaryRoute = route
        }
    }

    fun navigate(route: FeatureRoute) {
        showFreezeToolsSheet = false
        showMemoryToolsSheet = false
        homeEditMode = false
        val origin = consumePendingOrigin()

        // If no overlay is open and user navigated without a card origin to a primary tab, switch tab directly
        if (overlayStack.isEmpty() && origin == null && route in PRIMARY_ROUTES) {
            selectTab(route)
            return
        }

        if (overlayStack.isEmpty()) {
            val entry = OverlayNavEntry(
                id = nextOverlayId++,
                route = route,
                origin = origin
            )
            val stagger = NoctisStaggerCoordinator(entry.id)
            overlayStack.add(entry)
            activeOverlaySnapshot = entry
            activeStaggerCoord = stagger
            overlayVisibleState.value = false
            isCollapsing = false
            captureCollapseFrame = false
            airborneCardKeyState.value = null
            overlaySettled = false
            expandJob?.cancel()
            expandJob = scope.launch {
                expandAnim.snapTo(0f)
                // Pre-mount & measure the destination screen invisibly for 2 frames so the heavy
                // first-layout pass is 100% finished BEFORE the spring clock starts (ZERO dropped frames!).
                withFrameNanos { }
                withFrameNanos { }
                if (overlayStack.firstOrNull()?.id != entry.id) return@launch
                airborneCardKeyState.value = origin?.key
                overlayVisibleState.value = true
                stagger.triggerReveal()
                expandAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = NoctisMotion.expandSpring()
                )
                if (overlayStack.isNotEmpty()) {
                    overlaySettled = true
                }
            }
        } else if (overlayStack.lastOrNull()?.route != route) {
            overlayTransitionKind = NavTransitionKind.PUSH
            val entry = OverlayNavEntry(
                id = nextOverlayId++,
                route = route,
                origin = origin
            )
            val stagger = NoctisStaggerCoordinator(entry.id).apply { triggerReveal() }
            overlayStack.add(entry)
            activeOverlaySnapshot = entry
            activeStaggerCoord = stagger
        }
    }

    fun popBack() {
        if (isCollapsing || captureCollapseFrame) return
        showFreezeToolsSheet = false
        showMemoryToolsSheet = false
        if (homeEditMode && overlayStack.isEmpty()) {
            homeEditMode = false
            return
        }
        when {
            overlayStack.size > 1 -> {
                overlayTransitionKind = NavTransitionKind.POP
                overlayStack.removeAt(overlayStack.lastIndex)
                activeOverlaySnapshot = overlayStack.lastOrNull()
            }
            overlayStack.size == 1 -> {
                val closing = overlayStack.removeAt(overlayStack.lastIndex)
                activeOverlaySnapshot = closing
                expandJob?.cancel()
                expandJob = scope.launch {
                    val fullScreenCovered = expandAnim.value >= 0.98f
                    // 1. Freeze the current destination screen into a rigid GPU snapshot BEFORE
                    //    starting shrink so NOTHING inside the collapsing card can animate or shift.
                    // 2. When full-screen opaque, silently refresh the real source card's GPU layer
                    //    behind Layer 2 so any state changes made inside the sub-page appear immediately.
                    captureCollapseFrame = true
                    if (fullScreenCovered) {
                        airborneCardKeyState.value = null
                    }
                    withFrameNanos { }
                    withFrameNanos { }
                    if (overlayStack.isNotEmpty()) {
                        captureCollapseFrame = false
                        return@launch
                    }
                    airborneCardKeyState.value = closing.origin?.key
                    isCollapsing = true
                    captureCollapseFrame = false
                    overlaySettled = false
                    expandAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = NoctisMotion.collapseSpring()
                    )
                    if (overlayStack.isEmpty()) {
                        activeOverlaySnapshot = null
                        airborneCardKeyState.value = null
                        overlayVisibleState.value = false
                        isCollapsing = false
                        activeStaggerCoord = null
                    }
                }
            }
            primaryRoute != FeatureRoute.HOME -> {
                selectTab(FeatureRoute.HOME)
            }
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

    BackHandler(enabled = homeEditMode || overlayStack.isNotEmpty() || primaryRoute != FeatureRoute.HOME) { popBack() }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearMessage()
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val ext = LocalNoctisColors.current
    val cardSurfaceColor = MaterialTheme.colorScheme.surfaceContainerLow
    val pageBgColor = MaterialTheme.colorScheme.background
    val cardBorderColor = ext.cardBorder
    val clipPath = remember { Path() }

    CompositionLocalProvider(
        LocalCardLaunchReporter provides { origin ->
            pendingOrigin = origin to SystemClock.uptimeMillis()
        },
        LocalActiveExpandingCardKeyState provides airborneCardKeyState,
        LocalLayer1TransformActive provides overlayVisibleState
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(pageBgColor)
                .onGloballyPositioned { coords ->
                    rootBounds = coords.boundsInRoot()
                }
        ) {
            // =========================================================================
            // LAYER 1: Underlying Primary Tab Layer (ZERO per-frame recomposition!)
            // All scale + depth dim run 100% in GPU graphicsLayer / drawWithContent!
            // =========================================================================
            val primaryGuide = remember(primaryRoute) { RouteHelpRegistry.guideFor(primaryRoute) }
            val showPrimaryTip = remember(primaryGuide?.key, guideDismissVersion) {
                primaryGuide != null && !RouteHelpRegistry.isDismissed(context, primaryGuide.key)
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = expandAnim.value.coerceIn(0f, 1f)
                        val baseScale = 1f - 0.045f * p
                        scaleX = baseScale
                        scaleY = baseScale
                    }
                    .drawWithContent {
                        drawContent()
                        val p = expandAnim.value.coerceIn(0f, 1f)
                        if (p > 0.004f) {
                            drawRect(Color.Black.copy(alpha = 0.42f * p))
                        }
                    }
            ) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.statusBars,
                    snackbarHost = {
                        if (overlayStack.isEmpty()) {
                            SnackbarHost(hostState = snackbarHostState)
                        }
                    },
                    topBar = {
                        NoctisTopBar(
                            route = primaryRoute,
                            isPrimaryScreen = true,
                            state = state,
                            vm = vm,
                            homeEditMode = homeEditMode,
                            onSetHomeEditMode = { homeEditMode = it },
                            onOpenHomeSettings = { showHomeSettings = true },
                            freezeHubTab = freezeHubTab,
                            onSelectFreezeTab = { tab ->
                                showFreezeToolsSheet = false
                                freezeHubTab = tab
                            },
                            onOpenFreezeTools = { showFreezeToolsSheet = true },
                            memoryHubTab = memoryHubTab,
                            onSelectMemoryTab = { tab ->
                                showMemoryToolsSheet = false
                                memoryHubTab = tab
                            },
                            onOpenMemoryTools = { showMemoryToolsSheet = true },
                            guide = primaryGuide,
                            showTipDot = showPrimaryTip,
                            onOpenHelp = { g ->
                                RouteHelpRegistry.dismiss(context, g.key)
                                guideDismissVersion++
                                activeHelpGuide = g
                            },
                            onBack = { popBack() }
                        )
                    },
                    bottomBar = {
                        NoctisBottomNavBar(
                            currentRoute = primaryRoute,
                            onSelect = ::selectTab
                        )
                    }
                ) { padding ->
                    CompositionLocalProvider(LocalNoctisBottomInset provides 0.dp) {
                        val hasPullToRefresh = primaryRoute == FeatureRoute.HOME ||
                            primaryRoute == FeatureRoute.SMART_FREEZE ||
                            primaryRoute == FeatureRoute.PROCESS_MANAGE ||
                            primaryRoute == FeatureRoute.MEMORY_OPTIMIZER
                        NoctisSpringOverscrollBox(
                            enableTopOverscroll = !hasPullToRefresh,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding)
                        ) {
                            if (state.loading && state.apps.isEmpty()) {
                                NoctisHomeSkeleton()
                            } else {
                                AnimatedContent(
                                    targetState = primaryRoute,
                                    transitionSpec = {
                                        val dur = NoctisMotion.TAB_SLIDE_MS
                                        val ease = NoctisMotion.NonlinearEasing
                                        val movingRight = primaryTabIndex(targetState) >= primaryTabIndex(initialState)
                                        val enterSign = if (movingRight) -1 else 1
                                        (fadeIn(tween(dur, easing = ease)) +
                                            slideInHorizontally(tween(dur, easing = ease)) { (it / 5) * enterSign })
                                            .togetherWith(
                                                fadeOut(tween(dur, easing = ease)) +
                                                    slideOutHorizontally(tween(dur, easing = ease)) { -(it / 5) * enterSign }
                                            )
                                    },
                                    label = "noctis_primary_tab_transition"
                                ) { route ->
                                    NoctisRouteContent(
                                        route = route,
                                        state = state,
                                        vm = vm,
                                        onNavigate = ::navigate,
                                        onPopBack = ::popBack,
                                        homeEditMode = homeEditMode,
                                        showHomeSettings = showHomeSettings,
                                        onSetShowHomeSettings = { showHomeSettings = it },
                                        freezeHubTab = freezeHubTab,
                                        showFreezeToolsSheet = showFreezeToolsSheet && overlayStack.isEmpty(),
                                        onDismissFreezeToolsSheet = { showFreezeToolsSheet = false },
                                        memoryHubTab = memoryHubTab,
                                        showMemoryToolsSheet = showMemoryToolsSheet && overlayStack.isEmpty(),
                                        onDismissMemoryToolsSheet = { showMemoryToolsSheet = false }
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = overlayStack.isEmpty() && activeOverlaySnapshot == null && primaryGuide != null && showPrimaryTip && activeHelpGuide == null && !state.loading,
                                enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 4 },
                                exit = fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 4 },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 4.dp, end = 12.dp)
                            ) {
                                if (primaryGuide != null) {
                                    NoctisTopHelpTipPopover(
                                        guide = primaryGuide,
                                        onShowDetail = {
                                            RouteHelpRegistry.dismiss(context, primaryGuide.key)
                                            guideDismissVersion++
                                            activeHelpGuide = primaryGuide
                                        },
                                        onDismiss = {
                                            RouteHelpRegistry.dismiss(context, primaryGuide.key)
                                            guideDismissVersion++
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // =========================================================================
            // LAYER 2: Pure GPU Draw-Phase Shared-Element Card Expand / Collapse Layer!
            // Fixed fillMaxSize() layout -> ZERO recompositions & ZERO relayouts per frame!
            // =========================================================================
            val rootOverlay = overlayStack.firstOrNull() ?: activeOverlaySnapshot
            val topOverlay = overlayStack.lastOrNull() ?: activeOverlaySnapshot

            if (rootOverlay != null && topOverlay != null) {
                val pageSnapshotLayer = rememberGraphicsLayer()
                val rootW = rootBounds.width.coerceAtLeast(1f)
                val rootH = rootBounds.height.coerceAtLeast(1f)
                val localOrigin = remember(rootOverlay.id, rootBounds) {
                    rootOverlay.origin?.rect
                        ?.translate(-rootBounds.left, -rootBounds.top)
                        ?.takeIf { it.width > 8f && it.height > 8f }
                        ?: Rect(
                            left = rootW * 0.08f,
                            top = rootH * 0.22f,
                            right = rootW * 0.92f,
                            bottom = rootH * 0.62f
                        )
                }
                val originCornerPx = with(density) { (rootOverlay.origin?.cornerRadius ?: 20.dp).toPx() }
                val originCardColor = rootOverlay.origin?.containerColor?.takeIf { it != Color.Unspecified } ?: cardSurfaceColor
                val sourceCardLayer = rootOverlay.origin?.contentLayer

                val overlayGuide = remember(topOverlay.route) { RouteHelpRegistry.guideFor(topOverlay.route) }
                val showOverlayTip = remember(overlayGuide?.key, guideDismissVersion) {
                    overlayGuide != null && !RouteHelpRegistry.isDismissed(context, overlayGuide.key)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .drawWithContent {
                            if (!overlayVisibleState.value) return@drawWithContent
                            val p = expandAnim.value.coerceIn(0f, 1f)
                            if (p <= 0.0005f && overlayStack.isEmpty()) return@drawWithContent
                            val w = size.width
                            val h = size.height
                            // Track the EXACT live Layer-1-scaled card slot so the container converges
                            // onto the underlying card with 0px trajectory drift!
                            val baseScale = 1f - 0.045f * p
                            val cx = w * 0.5f
                            val cy = h * 0.5f
                            val slotL = cx + (localOrigin.left - cx) * baseScale
                            val slotT = cy + (localOrigin.top - cy) * baseScale
                            val slotW = localOrigin.width * baseScale
                            val slotH = localOrigin.height * baseScale

                            val curL = lerpFloat(slotL, 0f, p)
                            val curT = lerpFloat(slotT, 0f, p)
                            val curW = lerpFloat(slotW, w, p).coerceAtLeast(1f)
                            val curH = lerpFloat(slotH, h, p).coerceAtLeast(1f)
                            val curR = lerpFloat(originCornerPx * baseScale, 0f, p)

                            // Soft GPU elevation halo during flight (zero hardware shadow outline re-bake!)
                            val haloAlpha = (0.30f * sin(p * PI).toFloat()).coerceIn(0f, 0.30f)
                            if (haloAlpha > 0.01f) {
                                val pad = 10.dp.toPx()
                                drawRoundRect(
                                    color = Color.Black.copy(alpha = haloAlpha),
                                    topLeft = Offset(curL - pad * 0.4f, curT + pad * 0.55f),
                                    size = Size(curW + pad * 0.8f, curH + pad * 0.8f),
                                    cornerRadius = CornerRadius(curR + pad * 0.45f, curR + pad * 0.45f)
                                )
                            }

                            clipPath.rewind()
                            clipPath.addRoundRect(
                                RoundRect(
                                    left = curL,
                                    top = curT,
                                    right = curL + curW,
                                    bottom = curT + curH,
                                    cornerRadius = CornerRadius(curR, curR)
                                )
                            )

                            val bgBlend = if (isCollapsing) {
                                smoothStep(((p - 0.36f) / 0.50f).coerceIn(0f, 1f))
                            } else {
                                smoothStep(((p - 0.06f) / 0.36f).coerceIn(0f, 1f))
                            }
                            val shellColor = lerp(originCardColor, pageBgColor, bgBlend)

                            clipPath(clipPath) {
                                drawRect(color = shellColor)
                                this@drawWithContent.drawContent()
                            }

                            val borderAlpha = ((1f - p) / 0.55f).coerceIn(0f, 1f)
                            if (borderAlpha > 0.02f) {
                                drawRoundRect(
                                    color = cardBorderColor.copy(alpha = borderAlpha),
                                    topLeft = Offset(curL, curT),
                                    size = Size(curW, curH),
                                    cornerRadius = CornerRadius(curR, curR),
                                    style = Stroke(width = 0.8.dp.toPx())
                                )
                            }
                        }
                ) {
                    // CHILD 1: Destination Screen
                    // - On Open: fades in cleanly as container expands.
                    // - On Collapse: draws a 100% FROZEN GPU snapshot that fades out early (p: 1.0 -> 0.42)
                    //   so ZERO elements inside the collapsing container can ever shift, reflow, or animate!
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (!overlayVisibleState.value) {
                                    alpha = 0f
                                    return@graphicsLayer
                                }
                                val p = expandAnim.value.coerceIn(0f, 1f)
                                val pageAlpha = if (isCollapsing) {
                                    smoothStep(((p - 0.42f) / 0.58f).coerceIn(0f, 1f))
                                } else {
                                    smoothStep(((p - 0.14f) / 0.34f).coerceIn(0f, 1f))
                                }
                                alpha = pageAlpha
                                if (pageAlpha <= 0.002f) return@graphicsLayer

                                val w = size.width.coerceAtLeast(1f)
                                val h = size.height.coerceAtLeast(1f)
                                val baseScale = 1f - 0.045f * p
                                val cx = w * 0.5f
                                val cy = h * 0.5f
                                val slotL = cx + (localOrigin.left - cx) * baseScale
                                val slotT = cy + (localOrigin.top - cy) * baseScale
                                val slotW = localOrigin.width * baseScale
                                val curL = lerpFloat(slotL, 0f, p)
                                val curT = lerpFloat(slotT, 0f, p)
                                val curW = lerpFloat(slotW, w, p).coerceAtLeast(1f)
                                val pageScale = (curW / w).coerceIn(0.1f, 1f)

                                transformOrigin = TransformOrigin(0f, 0f)
                                translationX = curL
                                translationY = curT
                                scaleX = pageScale
                                scaleY = pageScale
                            }
                            .drawWithContent {
                                when {
                                    isCollapsing && !pageSnapshotLayer.isReleased && pageSnapshotLayer.size.width > 0 -> {
                                        drawLayer(pageSnapshotLayer)
                                    }
                                    captureCollapseFrame && !pageSnapshotLayer.isReleased -> {
                                        pageSnapshotLayer.record {
                                            this@drawWithContent.drawContent()
                                        }
                                        drawLayer(pageSnapshotLayer)
                                    }
                                    else -> {
                                        drawContent()
                                    }
                                }
                            }
                    ) {
                        Scaffold(
                            containerColor = Color.Transparent,
                            contentWindowInsets = WindowInsets.statusBars,
                            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                            topBar = {
                                NoctisTopBar(
                                    route = topOverlay.route,
                                    isPrimaryScreen = false,
                                    state = state,
                                    vm = vm,
                                    homeEditMode = false,
                                    onSetHomeEditMode = {},
                                    onOpenHomeSettings = {},
                                    freezeHubTab = freezeHubTab,
                                    onSelectFreezeTab = { tab ->
                                        showFreezeToolsSheet = false
                                        freezeHubTab = tab
                                    },
                                    onOpenFreezeTools = { showFreezeToolsSheet = true },
                                    memoryHubTab = memoryHubTab,
                                    onSelectMemoryTab = { tab ->
                                        showMemoryToolsSheet = false
                                        memoryHubTab = tab
                                    },
                                    onOpenMemoryTools = { showMemoryToolsSheet = true },
                                    guide = overlayGuide,
                                    showTipDot = showOverlayTip,
                                    onOpenHelp = { g ->
                                        RouteHelpRegistry.dismiss(context, g.key)
                                        guideDismissVersion++
                                        activeHelpGuide = g
                                    },
                                    onBack = { popBack() },
                                    titleAlphaProvider = { 1f }
                                )
                            }
                        ) { subPadding ->
                            CompositionLocalProvider(
                                LocalNoctisBottomInset provides navBarBottom,
                                LocalNoctisStagger provides activeStaggerCoord
                            ) {
                                val overlayHasPullToRefresh = topOverlay.route == FeatureRoute.HOME ||
                                    topOverlay.route == FeatureRoute.SMART_FREEZE ||
                                    topOverlay.route == FeatureRoute.PROCESS_MANAGE ||
                                    topOverlay.route == FeatureRoute.MEMORY_OPTIMIZER
                                NoctisSpringOverscrollBox(
                                    enableTopOverscroll = !overlayHasPullToRefresh,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(subPadding)
                                ) {
                                    AnimatedContent(
                                        targetState = topOverlay,
                                        transitionSpec = {
                                            val dur = NoctisMotion.TAB_SLIDE_MS
                                            val ease = NoctisMotion.NonlinearEasing
                                            if (overlayTransitionKind == NavTransitionKind.POP) {
                                                (slideInHorizontally(tween(dur, easing = ease)) { -it / 7 } +
                                                    fadeIn(tween(dur, easing = ease)))
                                                    .togetherWith(
                                                        slideOutHorizontally(tween(dur, easing = ease)) { it / 5 } +
                                                            fadeOut(tween(dur - 40, easing = ease))
                                                    )
                                            } else {
                                                (slideInHorizontally(tween(dur, easing = ease)) { it / 5 } +
                                                    fadeIn(tween(dur, easing = ease)))
                                                    .togetherWith(
                                                        slideOutHorizontally(tween(dur, easing = ease)) { -it / 7 } +
                                                            fadeOut(tween(dur - 40, easing = ease))
                                                    )
                                            }
                                        },
                                        label = "noctis_overlay_nested_transition"
                                    ) { entry ->
                                        NoctisRouteContent(
                                            route = entry.route,
                                            state = state,
                                            vm = vm,
                                            onNavigate = ::navigate,
                                            onPopBack = ::popBack,
                                            homeEditMode = false,
                                            showHomeSettings = false,
                                            onSetShowHomeSettings = {},
                                            freezeHubTab = freezeHubTab,
                                            showFreezeToolsSheet = showFreezeToolsSheet,
                                            onDismissFreezeToolsSheet = { showFreezeToolsSheet = false },
                                            memoryHubTab = memoryHubTab,
                                            showMemoryToolsSheet = showMemoryToolsSheet,
                                            onDismissMemoryToolsSheet = { showMemoryToolsSheet = false }
                                        )
                                    }

                                    AnimatedVisibility(
                                        visible = overlaySettled && overlayGuide != null && showOverlayTip && activeHelpGuide == null && !state.loading,
                                        enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 4 },
                                        exit = fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 4 },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 4.dp, end = 12.dp)
                                    ) {
                                        if (overlayGuide != null) {
                                            NoctisTopHelpTipPopover(
                                                guide = overlayGuide,
                                                onShowDetail = {
                                                    RouteHelpRegistry.dismiss(context, overlayGuide.key)
                                                    guideDismissVersion++
                                                    activeHelpGuide = overlayGuide
                                                },
                                                onDismiss = {
                                                    RouteHelpRegistry.dismiss(context, overlayGuide.key)
                                                    guideDismissVersion++
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // CHILD 2: Pixel-exact Real Source Card Interior GPU Layer!
                    // Replaces the mismatched synthetic preview: scales rigidly with the container
                    // as ONE solid sheet (zero internal element drift, zero layout jump on landing!).
                    if (sourceCardLayer != null && overlayStack.size <= 1) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (!overlayVisibleState.value || sourceCardLayer.isReleased || sourceCardLayer.size.width <= 0) {
                                        alpha = 0f
                                        return@graphicsLayer
                                    }
                                    val p = expandAnim.value.coerceIn(0f, 1f)
                                    val cardAlpha = if (isCollapsing) {
                                        // Fades in cleanly AFTER destination page exits (p: 0.44 -> 0.12),
                                        // remaining 100% solid & opaque through the final magnetic landing!
                                        smoothStep(((0.44f - p) / 0.32f).coerceIn(0f, 1f))
                                    } else {
                                        // Starts 100% identical to tapped card, fades out cleanly on launch
                                        smoothStep((1f - p / 0.24f).coerceIn(0f, 1f))
                                    }
                                    alpha = cardAlpha
                                    if (cardAlpha <= 0.002f) return@graphicsLayer

                                    val w = size.width.coerceAtLeast(1f)
                                    val h = size.height.coerceAtLeast(1f)
                                    val baseScale = 1f - 0.045f * p
                                    val cx = w * 0.5f
                                    val cy = h * 0.5f
                                    val slotL = cx + (localOrigin.left - cx) * baseScale
                                    val slotT = cy + (localOrigin.top - cy) * baseScale
                                    val slotW = localOrigin.width * baseScale
                                    val curL = lerpFloat(slotL, 0f, p)
                                    val curT = lerpFloat(slotT, 0f, p)
                                    val curW = lerpFloat(slotW, w, p).coerceAtLeast(1f)
                                    val layerW = sourceCardLayer.size.width.toFloat().coerceAtLeast(1f)
                                    val cardScale = (curW / layerW).coerceAtLeast(0.1f)

                                    transformOrigin = TransformOrigin(0f, 0f)
                                    translationX = curL
                                    translationY = curT
                                    scaleX = cardScale
                                    scaleY = cardScale
                                }
                                .drawBehind {
                                    if (!sourceCardLayer.isReleased && sourceCardLayer.size.width > 0 && sourceCardLayer.size.height > 0) {
                                        drawLayer(sourceCardLayer)
                                    }
                                }
                        )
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
            val prog = state.updateProgress
            val sizeMb = if (upd.apkSizeBytes > 0L) "（%.1f MB）".format(upd.apkSizeBytes / (1024.0 * 1024.0)) else ""
            val hasErr = upd.errorMessage.isNotBlank()
            val installModeLabel = when {
                state.lspEngineActive -> "系统服务静默更新"
                state.rootAvailable -> "Root 静默更新"
                else -> "应用内下载 · 系统安装器"
            }
            AlertDialog(
                onDismissRequest = { if (!prog.isRunning) vm.dismissUpdateDialog() },
                properties = DialogProperties(
                    dismissOnBackPress = !prog.isRunning,
                    dismissOnClickOutside = !prog.isRunning
                ),
                title = {
                    Text(
                        when {
                            hasErr -> "自动检测受限"
                            prog.stage == UpdateStage.DOWNLOADING -> "正在下载 ${upd.tagName}"
                            prog.stage == UpdateStage.VERIFYING -> "正在校验安装包"
                            prog.stage == UpdateStage.INSTALLING -> "正在静默安装"
                            upd.hasUpdate -> "发现新版本 ${upd.tagName}"
                            else -> "已是最新版本"
                        },
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            if (hasErr) "当前版本：v${upd.currentVersion}"
                            else "当前版本：v${upd.currentVersion}  ·  最新版本：${upd.tagName}$sizeMb",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )

                        if (upd.hasUpdate && !hasErr) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            ) {
                                Text(
                                    text = "更新通道：$installModeLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        if (prog.stage != UpdateStage.IDLE) {
                            when (prog.stage) {
                                UpdateStage.DOWNLOADING -> {
                                    val frac = prog.fraction
                                    if (frac != null) {
                                        LinearProgressIndicator(
                                            progress = { frac },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        val dlMb = prog.downloadedBytes / (1024.0 * 1024.0)
                                        val totMb = prog.totalBytes / (1024.0 * 1024.0)
                                        Text(
                                            "%.1f MB / %.1f MB（%d%%）".format(dlMb, totMb, (frac * 100f).toInt()),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                        Text(
                                            prog.statusText.ifBlank { "正在下载..." },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                UpdateStage.VERIFYING, UpdateStage.INSTALLING -> {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    Text(
                                        prog.statusText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                UpdateStage.ERROR -> {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.errorContainer
                                    ) {
                                        Text(
                                            text = prog.errorMessage.ifBlank { "应用内更新失败" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                                UpdateStage.IDLE -> Unit
                            }
                        }

                        if (upd.releaseNotes.isNotBlank()) {
                            val bullets = remember(upd.releaseNotes) { extractConciseChangelogBullets(upd.releaseNotes) }
                            if (bullets.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    bullets.forEach { item ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                            Text(
                                                text = "•",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = item,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (upd.hasUpdate && !prog.isRunning && upd.releaseUrl.isNotBlank()) {
                            Text(
                                text = "在浏览器中查看 GitHub Release 页面",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        runCatching {
                                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(upd.releaseUrl)))
                                        }
                                    }
                                    .padding(vertical = 4.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    when {
                        prog.stage == UpdateStage.DOWNLOADING -> {
                            TextButton(onClick = { vm.cancelInAppUpdate() }) { Text("取消下载") }
                        }
                        prog.stage == UpdateStage.VERIFYING || prog.stage == UpdateStage.INSTALLING -> {
                            Text(
                                "请勿关闭应用...",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                        upd.hasUpdate && upd.apkDownloadUrl.isNotBlank() -> {
                            Button(onClick = {
                                vm.startInAppUpdate { fallbackIntent ->
                                    runCatching { ctx.startActivity(fallbackIntent) }
                                }
                            }) {
                                Text(
                                    when {
                                        prog.stage == UpdateStage.ERROR -> "重试更新"
                                        state.hasBackend -> "应用内静默更新"
                                        else -> "应用内下载安装"
                                    }
                                )
                            }
                        }
                        else -> {
                            Button(onClick = {
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(upd.releaseUrl)))
                                }
                                vm.dismissUpdateDialog()
                            }) { Text("打开下载页") }
                        }
                    }
                },
                dismissButton = {
                    when {
                        prog.isRunning -> Unit
                        upd.hasUpdate && upd.apkDownloadUrl.isNotBlank() -> {
                            TextButton(onClick = { vm.dismissUpdateDialog() }) { Text("稍后") }
                        }
                        else -> {
                            TextButton(onClick = { vm.dismissUpdateDialog() }) { Text("关闭") }
                        }
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoctisTopBar(
    route: FeatureRoute,
    isPrimaryScreen: Boolean,
    state: MainUiState,
    vm: MainViewModel,
    homeEditMode: Boolean,
    onSetHomeEditMode: (Boolean) -> Unit,
    onOpenHomeSettings: () -> Unit,
    freezeHubTab: Int,
    onSelectFreezeTab: (Int) -> Unit,
    onOpenFreezeTools: () -> Unit,
    memoryHubTab: Int,
    onSelectMemoryTab: (Int) -> Unit,
    onOpenMemoryTools: () -> Unit,
    guide: RouteGuide?,
    showTipDot: Boolean,
    onOpenHelp: (RouteGuide) -> Unit,
    onBack: () -> Unit,
    titleAlphaProvider: () -> Float = { 1f }
) {
    val haptic = LocalHapticFeedback.current
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        title = {
            when (route) {
                FeatureRoute.HOME -> {
                    if (homeEditMode) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "编辑首页",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "拖动换位",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    } else {
                        val hasUpdate = state.updateInfo?.hasUpdate == true
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (hasUpdate) {
                                        vm.openUpdateDialog()
                                    } else {
                                        vm.checkForUpdates(silent = false)
                                    }
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Noctis",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (hasUpdate) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    0.6.dp,
                                    if (hasUpdate) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else LocalNoctisColors.current.cardBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "v${BuildConfig.VERSION_NAME}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = if (hasUpdate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (hasUpdate) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                FeatureRoute.SMART_FREEZE -> {
                    Row(
                        modifier = Modifier.graphicsLayer { alpha = titleAlphaProvider() },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        TopBarSwitchTitle(
                            label = "冻结",
                            count = state.config.smartFreezePkgs.size,
                            selected = freezeHubTab == 0,
                            onClick = {
                                if (freezeHubTab != 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectFreezeTab(0)
                                }
                            }
                        )
                        TopBarSwitchTitle(
                            label = "休眠",
                            count = state.config.smartStandbyPkgs.size,
                            selected = freezeHubTab == 1,
                            onClick = {
                                if (freezeHubTab != 1) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectFreezeTab(1)
                                }
                            }
                        )
                    }
                }
                FeatureRoute.MEMORY_OPTIMIZER -> {
                    Row(
                        modifier = Modifier.graphicsLayer { alpha = titleAlphaProvider() },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        TopBarSwitchTitle(
                            label = "编译",
                            count = state.artSelectedPackages.size,
                            selected = memoryHubTab == 0,
                            onClick = {
                                if (memoryHubTab != 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectMemoryTab(0)
                                }
                            }
                        )
                        TopBarSwitchTitle(
                            label = "内存",
                            count = state.memOptSnapshot.parasiticChildren.size,
                            selected = memoryHubTab == 1,
                            onClick = {
                                if (memoryHubTab != 1) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectMemoryTab(1)
                                }
                            }
                        )
                    }
                }
                else -> {
                    Text(
                        text = route.title,
                        style = if (isPrimaryScreen) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.graphicsLayer { alpha = titleAlphaProvider() }
                    )
                }
            }
        },
        navigationIcon = {
            if (!isPrimaryScreen) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                }
            }
        },
        actions = {
            if (route == FeatureRoute.HOME) {
                if (homeEditMode) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            vm.resetHomeDashboard()
                        }
                    ) {
                        Icon(Icons.Outlined.Restore, contentDescription = "恢复默认卡片")
                    }
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSetHomeEditMode(false)
                        }
                    ) {
                        Icon(
                            Icons.Outlined.Check,
                            contentDescription = "完成编辑",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSetHomeEditMode(true)
                        }
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = "编辑首页卡片")
                    }
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenHomeSettings()
                        }
                    ) {
                        Icon(Icons.Outlined.Tune, contentDescription = "设置与迁移")
                    }
                }
            } else {
                if (route == FeatureRoute.SMART_FREEZE) {
                    if (freezeHubTab == 0) {
                        val activeFreezeCount = remember(state.apps, state.config.smartFreezePkgs) {
                            state.apps.count { it.userPkg in state.config.smartFreezePkgs && !it.isFrozen }
                        }
                        IconButton(
                            enabled = !state.busy,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                vm.freezeAllSmartFreeze()
                            }
                        ) {
                            Box {
                                Icon(
                                    Icons.Outlined.AcUnit,
                                    contentDescription = "冻结",
                                    tint = if (activeFreezeCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (activeFreezeCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }
                        }
                    } else {
                        IconButton(
                            enabled = !state.busy,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                vm.applySmartStandbyNow()
                            }
                        ) {
                            Icon(
                                Icons.Outlined.PauseCircleOutline,
                                contentDescription = "休眠",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                if (guide != null) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenHelp(guide)
                        }
                    ) {
                        Box {
                            Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = "使用说明")
                            if (showTipDot) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (guide.isWarning) LocalNoctisColors.current.amber
                                            else MaterialTheme.colorScheme.primary
                                        )
                                )
                            }
                        }
                    }
                }

                if (route == FeatureRoute.SMART_FREEZE) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenFreezeTools()
                        }
                    ) {
                        Icon(Icons.Outlined.Tune, contentDescription = "工具与策略")
                    }
                } else if (route == FeatureRoute.MEMORY_OPTIMIZER) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenMemoryTools()
                        }
                    ) {
                        Icon(Icons.Outlined.Tune, contentDescription = "内存与底层设置")
                    }
                }
            }
        }
    )
}

@Composable
private fun NoctisRouteContent(
    route: FeatureRoute,
    state: MainUiState,
    vm: MainViewModel,
    onNavigate: (FeatureRoute) -> Unit,
    onPopBack: () -> Unit,
    homeEditMode: Boolean,
    showHomeSettings: Boolean,
    onSetShowHomeSettings: (Boolean) -> Unit,
    freezeHubTab: Int,
    showFreezeToolsSheet: Boolean,
    onDismissFreezeToolsSheet: () -> Unit,
    memoryHubTab: Int,
    showMemoryToolsSheet: Boolean,
    onDismissMemoryToolsSheet: () -> Unit
) {
    when (route) {
        FeatureRoute.HOME -> HomeGridScreen(
            state = state,
            vm = vm,
            onNavigate = onNavigate,
            editMode = homeEditMode,
            showSettingsSheet = showHomeSettings,
            onSetShowSettingsSheet = onSetShowHomeSettings
        )
        FeatureRoute.TOOLBOX -> ToolboxScreen(state, vm, onNavigate = onNavigate)

        // 核心控制
        FeatureRoute.PROCESS_MANAGE -> ProcessManageScreen(
            state = state,
            vm = vm,
            onOpenRunningDetail = { onNavigate(FeatureRoute.RUNNING_APP_DETAIL) },
            onOpenAppDetail = { app ->
                vm.selectAppForDetail(app)
                onNavigate(FeatureRoute.APP_DETAIL)
            }
        )
        FeatureRoute.RUNNING_APP_DETAIL -> RunningAppDetailScreen(
            state = state,
            vm = vm,
            onOpenAppDetail = { app ->
                vm.selectAppForDetail(app)
                onNavigate(FeatureRoute.APP_DETAIL)
            },
            onBack = onPopBack
        )
        FeatureRoute.TRAFFIC_MONITOR -> TrafficMonitorScreen(state, vm)
        FeatureRoute.BG_CONTROL_HUB -> BackgroundControlHubScreen(state, vm)
        FeatureRoute.START_BLOCK -> StartBlockScreen(state, vm)
        FeatureRoute.BG_RESTRICT -> BgRestrictScreen(state, vm)
        FeatureRoute.TASK_CLEAN -> TaskCleanScreen(state, vm)
        FeatureRoute.SMART_FREEZE -> FreezeAndStandbyHubScreen(
            state = state,
            vm = vm,
            activeTab = freezeHubTab,
            showToolsSheet = showFreezeToolsSheet,
            onDismissToolsSheet = onDismissFreezeToolsSheet
        )
        FeatureRoute.APPS_HUB -> AppsAndRecentHubScreen(state, vm) { app ->
            vm.selectAppForDetail(app)
            onNavigate(FeatureRoute.APP_DETAIL)
        }
        FeatureRoute.RECENT_APPS -> RecentAppsScreen(state, vm) { app ->
            vm.selectAppForDetail(app)
            onNavigate(FeatureRoute.APP_DETAIL)
        }
        FeatureRoute.ALL_APPS -> AllAppsScreen(state) { app ->
            vm.selectAppForDetail(app)
            onNavigate(FeatureRoute.APP_DETAIL)
        }
        FeatureRoute.APP_DETAIL -> AppDetailScreen(state, vm)

        // 隐私
        FeatureRoute.VIRTUAL_GALLERY -> VirtualGalleryScreen(state, vm)
        FeatureRoute.CLIPBOARD_PRIVACY -> ClipboardPrivacyScreen(state, vm)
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
        FeatureRoute.MEMORY_OPTIMIZER -> MemoryOptimizerScreen(
            state = state,
            vm = vm,
            activeTab = memoryHubTab,
            showToolsSheet = showMemoryToolsSheet,
            onDismissToolsSheet = onDismissMemoryToolsSheet
        )
        FeatureRoute.LAN_SYNC -> LanSyncScreen(state, vm)
        FeatureRoute.BEHAVIOR_INSIGHTS -> BehaviorInsightsScreen(
            state = state,
            vm = vm,
            onOpenLanSync = { onNavigate(FeatureRoute.LAN_SYNC) }
        )
        FeatureRoute.OPTIMIZE_PRESETS -> OptimizePresetsScreen(state, vm)
        FeatureRoute.LOGS -> LogsScreen(state, vm)
    }
}

/**
 * Fluid spring-gliding Material 3 Expressive bottom navigation bar:
 * a single floating highlight capsule glides across tabs with bouncy spring physics
 * paired with subtle icon spring-pop feedback.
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
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                val tabWidth = maxWidth / PrimaryTab.entries.size
                val indicatorOffset by animateDpAsState(
                    targetValue = tabWidth * selectedIndex,
                    animationSpec = spring(
                        dampingRatio = 0.78f,
                        stiffness = 440f
                    ),
                    label = "nav_glide_offset"
                )

                // Spring-gliding luminous selection capsule
                Surface(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .padding(horizontal = 4.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (ext.isDark) 0.72f else 0.90f),
                    border = BorderStroke(0.65.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f))
                ) {}

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PrimaryTab.entries.forEachIndexed { index, tab ->
                        val selected = index == selectedIndex
                        val contentColor by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = tween(180),
                            label = "nav_color"
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (selected) 1.08f else 0.96f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = 460f
                            ),
                            label = "nav_icon_scale"
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(16.dp))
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
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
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

@Composable
private fun TopBarSwitchTitle(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = if (selected) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                ),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }
        Box(
            modifier = Modifier
                .width(if (selected) 26.dp else 0.dp)
                .height(2.5.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primary)
        )
    }
}

private fun smoothStep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/**
 * Extracts ONLY concise changelog bullet items from GitHub Release markdown,
 * stripping boilerplate intros, SHA-256 checksums, and usage instructions.
 */
private fun extractConciseChangelogBullets(rawNotes: String): List<String> {
    val lines = rawNotes.lines()
    val out = mutableListOf<String>()
    var inIgnoredSection = false
    for (raw in lines) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) continue
        if (trimmed.startsWith("---")) {
            inIgnoredSection = true
            continue
        }
        if (trimmed.startsWith("#")) {
            val lower = trimmed.lowercase()
            inIgnoredSection = lower.contains("校验") ||
                lower.contains("签名") ||
                lower.contains("使用说明") ||
                lower.contains("checksum") ||
                lower.contains("构建与")
            continue
        }
        if (inIgnoredSection) continue
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")) {
            val cleaned = trimmed
                .removePrefix("- ")
                .removePrefix("* ")
                .removePrefix("• ")
                .replace("**", "")
                .replace("`", "")
                .trim()
            if (cleaned.isNotEmpty() && !cleaned.startsWith("安装包") && !cleaned.startsWith("APK SHA-256")) {
                out += cleaned
            }
        }
    }
    if (out.isNotEmpty()) return out.take(12)
    // Fallback if a release had plain non-bulleted lines
    return lines
        .map { it.trim().replace("**", "").replace("`", "") }
        .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("---") }
        .take(6)
}
