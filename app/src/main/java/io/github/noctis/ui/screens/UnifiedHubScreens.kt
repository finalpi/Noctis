package io.github.noctis.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.PkgSetRuleKind
import io.github.noctis.ui.theme.NoctisSegmentedControl

/**
 * Unified Freeze + Smart Standby screen: combines Smart Freeze (suspend/disable) and
 * Smart Standby (gentle background idle) under one clean segmented control.
 */
@Composable
fun FreezeAndStandbyHubScreen(
    state: MainUiState,
    vm: MainViewModel,
    initialTab: Int = 0
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    val cfg = state.config
    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf(
                "智能冻结 (${cfg.smartFreezePkgs.size})",
                "乖巧休眠 (${cfg.smartStandbyPkgs.size})"
            ),
            selectedIndex = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> FreezeScreen(state, vm)
                else -> SmartStandbyScreen(state, vm)
            }
        }
    }
}

/**
 * Unified Background Control Hub:
 * Consolidates 后台运行 (息屏强停) | 后台启动 (自启拦截) | 任务清理 (划卡清理) | 后台保护 (常驻白名单)
 */
@Composable
fun BackgroundControlHubScreen(
    state: MainUiState,
    vm: MainViewModel,
    initialTab: Int = 0
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf("息屏强停", "拦自启", "划卡清", "常驻白名单"),
            selectedIndex = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> BgRestrictScreen(state, vm)
                1 -> StartBlockScreen(state, vm)
                2 -> TaskCleanScreen(state, vm)
                else -> ResidentScreen(state, vm)
            }
        }
    }
}

/**
 * Unified App Tamper Protection Hub:
 * Consolidates 防卸载 | 防清数据 | 防更新
 */
@Composable
fun AppProtectHubScreen(
    state: MainUiState,
    vm: MainViewModel,
    initialTab: Int = 0
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    val cfg = state.config
    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf(
                "防卸载 (${cfg.preventUninstallPkgs.size})",
                "防清数据 (${cfg.preventClearDataPkgs.size})",
                "防更新 (${cfg.preventUpdatePkgs.size})"
            ),
            selectedIndex = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> AppTogglePolicyScreen(
                    state = state,
                    vm = vm,
                    kind = PkgSetRuleKind.PREVENT_UNINSTALL,
                    description = "通过 ProtectedPackages + DeletePackageHelper + PackageInstallerService 三重 Hook 阻止勾选应用被卸载。"
                )
                1 -> AppTogglePolicyScreen(
                    state = state,
                    vm = vm,
                    kind = PkgSetRuleKind.PREVENT_CLEAR_DATA,
                    description = "通过 ProtectedPackages + ActivityManagerService.clearApplicationUserData 双重 Hook 阻止清除勾选应用的用户数据。"
                )
                else -> AppTogglePolicyScreen(
                    state = state,
                    vm = vm,
                    kind = PkgSetRuleKind.PREVENT_UPDATE,
                    description = "通过 InstallPackageHelper.preparePackage + PackageInstallerService 双重 Hook 阻止应用商店或安装包覆盖更新勾选应用。"
                )
            }
        }
    }
}

/**
 * Unified Privacy Guard Hub:
 * Consolidates 隐匿伪装 | 卡片模糊 | 隐私提醒
 */
@Composable
fun PrivacyShieldHubScreen(
    state: MainUiState,
    vm: MainViewModel,
    initialTab: Int = 0
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf("隐匿伪装", "卡片模糊", "隐私提醒"),
            selectedIndex = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> PrivacyCheatScreen(state, vm)
                1 -> TaskBlurScreen(state, vm)
                else -> OpsReminderScreen(state, vm)
            }
        }
    }
}

/**
 * Unified Jump & Shortcut Hub:
 * Consolidates 跳其他应用 | 移花接木 | 净化快捷方式
 */
@Composable
fun JumpAndShortcutHubScreen(
    state: MainUiState,
    vm: MainViewModel,
    initialTab: Int = 0
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf("防互跳", "移花接木", "净化快捷"),
            selectedIndex = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> LaunchOtherAppScreen(state, vm)
                1 -> TrampolineScreen(state, vm)
                else -> ShortcutCleanerScreen(state, vm)
            }
        }
    }
}

/**
 * Unified Notifications & Audio Events Hub:
 * Consolidates 通知记录 | 通知亮屏 | 音频焦点
 */
@Composable
fun NotifyAndAudioHubScreen(
    state: MainUiState,
    vm: MainViewModel,
    initialTab: Int = 0
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf("通知记录", "通知亮屏", "音频焦点"),
            selectedIndex = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> NotificationRecorderScreen(state, vm)
                1 -> LightOnNotificationScreen(state, vm)
                else -> AudioFocusHistoryScreen(state, vm)
            }
        }
    }
}

/**
 * Unified Apps & Usage Hub:
 * Consolidates 全部应用 | 最近打开
 */
@Composable
fun AppsAndRecentHubScreen(
    state: MainUiState,
    vm: MainViewModel,
    onOpenApp: (ManagedAppInfo) -> Unit
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(tab) {
        if (tab == 1) vm.loadRecentUsage()
    }
    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf("全部应用 (${state.apps.size})", "最近打开"),
            selectedIndex = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> AllAppsScreen(state, onOpenApp)
                else -> RecentAppsScreen(state, vm, onOpenApp)
            }
        }
    }
}
