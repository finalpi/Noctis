package io.github.noctis.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import io.github.noctis.ui.screens.TrampolineScreen
import io.github.noctis.ui.screens.WakeLockScreen
import io.github.noctis.ui.theme.NoctisTheme

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()
    private var requestedRoute by mutableStateOf<FeatureRoute?>(null)
    private var routeRequestSeq by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoctisRoot(
    vm: MainViewModel,
    requestedRoute: FeatureRoute? = null,
    routeRequestSeq: Int = 0
) {
    val state by vm.uiState.collectAsState()
    val backStack = remember { mutableStateListOf(FeatureRoute.HOME) }
    val currentRoute = backStack.last()
    val snackbarHostState = remember { SnackbarHostState() }

    fun navigate(route: FeatureRoute) {
        if (backStack.lastOrNull() != route) {
            backStack.add(route)
        }
    }

    LaunchedEffect(requestedRoute, routeRequestSeq) {
        if (requestedRoute != null && requestedRoute != FeatureRoute.HOME) {
            navigate(requestedRoute)
        }
    }

    fun popBack() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    BackHandler(enabled = backStack.size > 1) { popBack() }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearMessage()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(currentRoute.title, fontWeight = FontWeight.SemiBold)
                        if (currentRoute == FeatureRoute.HOME) {
                            Spacer(Modifier.width(10.dp))
                            val (pillText, pillColor) = when {
                                state.lspEngineActive -> "纯 LSP 零 Root" to Color(0xFF2E7D32)
                                state.runtimeStatus?.active == true || state.xposedState.connected -> "LSP 待重启" to Color(0xFF00695C)
                                state.rootAvailable -> "Root 回退" to Color(0xFF00695C)
                                else -> "待激活" to Color(0xFF546E7A)
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = pillColor
                            ) {
                                Text(
                                    text = pillText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    if (currentRoute != FeatureRoute.HOME) {
                        IconButton(onClick = { popBack() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { vm.refreshAll() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.loading && state.apps.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                when (currentRoute) {
                    FeatureRoute.HOME -> HomeGridScreen(state, vm, onNavigate = ::navigate)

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
}
