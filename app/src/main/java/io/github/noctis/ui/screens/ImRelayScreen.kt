package io.github.noctis.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.outlined.MarkChatUnread
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.noctis.model.DomesticImPresets
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.service.ImPushDelegateReceiver
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 国内 IM 推送代收（实验性，可能漏推或丢消息）：
 * 1. Hook system_server BroadcastController / AMS.broadcastIntentLocked，截获 FCM/MiPush/HMS 等推送载荷
 * 2. 免唤醒代发模式（默认）：不启动原 IM 进程，直接解析推送内容并由 Noctis 代发原生通知，点击通知秒醒并跳转
 * 3. FCMFix 强推模式：收到推送或语音/视频来电时自动解冻并注入 FLAG_INCLUDE_STOPPED_PACKAGES 唤醒原应用
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImRelayScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val context = LocalContext.current
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    var subTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var showStrategySheet by remember { mutableStateOf(false) }

    var hasNotifPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
        if (granted) {
            ImPushDelegateReceiver.ensureChannel(context)
            Toast.makeText(context, "已授予通知权限，推送代收就绪", Toast.LENGTH_SHORT).show()
        }
    }

    val imPkgNames = remember(cfg.imRelayPkgs) { cfg.imRelayPkgs.map { it.packageName }.toSet() }
    val allNotifs = state.runtimeStatus?.notifications.orEmpty()
    val imMessages = remember(allNotifs, imPkgNames) {
        if (imPkgNames.isEmpty()) allNotifs.filter { it.packageName in DomesticImPresets.IM_PACKAGES }
        else allNotifs.filter { it.packageName in imPkgNames }
    }
    val appByPkg = remember(state.apps) {
        state.apps.filter { it.userPkg.userId == 0 }.associateBy { it.userPkg.packageName }
    }
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    var pinnedSet by remember(subTab) { mutableStateOf(cfg.imRelayPkgs) }
    LaunchedEffect(state.loading) {
        if (!state.loading && pinnedSet.isEmpty() && cfg.imRelayPkgs.isNotEmpty()) {
            pinnedSet = cfg.imRelayPkgs
        }
    }

    val presetInstalled = remember(state.apps) {
        state.apps
            .filter { !it.isSystem && it.userPkg.packageName in DomesticImPresets.IM_PACKAGES }
            .sortedWith(compareBy<ManagedAppInfo> { it.userPkg.userId }.thenBy { it.label.lowercase() })
    }

    val otherThirdParty = remember(state.apps, query, pinnedSet, cfg.imRelayPkgs) {
        val q = query.trim().lowercase()
        state.apps
            .asSequence()
            .filter { !it.isSystem || it.userPkg in cfg.imRelayPkgs }
            .filter { it.userPkg.packageName !in DomesticImPresets.IM_PACKAGES || q.isNotEmpty() }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
            .sortedWith(
                compareByDescending<ManagedAppInfo> { it.userPkg in pinnedSet }
                    .thenBy { it.userPkg.userId }
                    .thenBy { it.label.lowercase() }
            )
            .toList()
    }

    val strategySummary = buildList {
        add(if (cfg.imRelayShowContent) "显示正文" else "隐藏正文")
        if (cfg.imRelaySkipIfRunning) add("运行时跳过")
        if (cfg.imRelayWakeOnCall) add("来电唤醒")
        if (cfg.imRelayPulseEnabled) add("脉冲${cfg.imRelayPulseIntervalMinutes}分")
    }.joinToString(" · ")

    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf("代收应用 (${cfg.imRelayPkgs.size})", "代收记录 (${imMessages.size})"),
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
                if (imMessages.isEmpty()) {
                    item {
                        NoctisEmptyState(
                            title = "暂无代收消息记录",
                            subtitle = "截获到勾选 IM 的 FCM / 厂商推送后，通知内容会自动记录于此，点击可直接解冻打开",
                            icon = Icons.Outlined.MarkChatUnread
                        )
                    }
                } else {
                    items(imMessages) { msg ->
                        val managed = appByPkg[msg.packageName]
                        NoctisCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 16.dp,
                            onClick = managed?.let { { vm.launchApp(it) } }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppIconImage(msg.packageName, managed?.label ?: msg.packageName, managed?.isFrozen == true, size = 38.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = msg.title.ifBlank { managed?.label ?: msg.packageName },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = fmt.format(Date(msg.timestampMs)),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (msg.text.isNotBlank()) {
                                        Text(msg.text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (managed != null) {
                                    IconButton(onClick = { vm.launchApp(managed) }) {
                                        Icon(Icons.Outlined.PlayArrow, "打开应用", tint = ext.emerald)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    item(key = "im_notif_perm") {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Outlined.NotificationsActive, null, tint = ext.amber, modifier = Modifier.size(22.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("需要通知权限", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("授权后 Noctis 才能在免唤醒模式下代发推送通知", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Button(
                                    onClick = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) { Text("授权") }
                            }
                        }
                    }
                }

                item(key = "im_hook_diag") {
                    val hookStatus = state.runtimeStatus?.hooks?.get("AMS.pushDelegate").orEmpty()
                    val hookOk = hookStatus.startsWith("OK")
                    val delegatedCount = state.runtimeStatus?.events?.count { it.type == "IM_RELAY" } ?: 0
                    NoctisCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
                        containerColor = if (hookOk) ext.emerald.copy(alpha = 0.10f)
                        else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (hookOk) "推送代收内核已就绪" else "推送代收 Hook 未激活",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (hookOk) ext.emerald else ext.rose
                                )
                                NoctisPillBadge(
                                    text = if (hookOk) "已拦截 $delegatedCount 次" else hookStatus.ifBlank { "等待重启" },
                                    tint = if (hookOk) ext.emerald else ext.amber
                                )
                            }
                            Text(
                                text = if (hookOk) {
                                    "Hook: $hookStatus · 需先冻结/强停目标 IM 后台，断开原长连接后才会走 FCM 代收"
                                } else {
                                    "状态: ${hookStatus.ifBlank { "未连接" }}（请更新并重启一次以激活 Android 14–17 BroadcastController Hook）"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item(key = "im_header") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        NoctisSwitchRow(
                            title = "启用推送代收（实验性）",
                            subtitle = "实验性功能，可能存在漏推或丢消息；在系统层截获 FCM / 厂商推送广播并免唤醒代发通知",
                            checked = cfg.imRelayEnabled,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(imRelayEnabled = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            NoctisSegmentedControl(
                                items = listOf("免唤醒代发通知（推荐）", "强推唤醒原应用 (FCMFix)"),
                                selectedIndex = if (cfg.imRelayWakeAppOnPush) 1 else 0,
                                onSelect = { idx ->
                                    vm.updateConfig { it.copy(imRelayWakeAppOnPush = idx == 1) }
                                }
                            )
                        }
                        NoctisDivider(insetStart = 16.dp)
                        NoctisActionRow(
                            title = "代收策略与通知设置",
                            subtitle = strategySummary,
                            icon = Icons.Outlined.Tune,
                            onClick = { showStrategySheet = true }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        return@FilledTonalButton
                                    }
                                    val sample = cfg.imRelayPkgs.firstOrNull()
                                        ?: presetInstalled.firstOrNull()?.userPkg
                                        ?: state.apps.firstOrNull { !it.isSystem }?.userPkg
                                    if (sample != null) {
                                        ImPushDelegateReceiver.postMockTestNotification(
                                            context = context,
                                            targetPkg = sample.packageName,
                                            userId = sample.userId,
                                            showContent = cfg.imRelayShowContent
                                        )
                                        Toast.makeText(context, "已发送模拟代收通知，下拉通知栏查看", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.NotificationsActive, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("模拟代收通知", maxLines = 1)
                            }
                            if (cfg.imRelayPulseEnabled) {
                                OutlinedButton(
                                    onClick = { vm.triggerImRelayPulseNow() },
                                    enabled = !state.busy && cfg.imRelayPkgs.isNotEmpty(),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.Sync, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("脉冲拉取", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                item(key = "im_search") {
                    NoctisSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "搜索任意应用加入推送代收"
                    )
                }

                if (query.isBlank() && presetInstalled.isNotEmpty()) {
                    item(key = "im_preset_hdr") {
                        NoctisSectionHeader("已识别的国内常用 IM (${presetInstalled.size})")
                    }
                    items(presetInstalled, key = { "im_pre_${it.userPkg.toKey()}" }) { app ->
                        ImRelayAppRow(
                            app = app,
                            checked = app.userPkg in cfg.imRelayPkgs,
                            inFreeze = app.userPkg in cfg.smartFreezePkgs,
                            onToggle = { vm.toggleImRelayPkg(app.userPkg) }
                        )
                    }
                    item(key = "im_other_hdr") {
                        NoctisSectionHeader("其他第三方应用")
                    }
                }

                items(otherThirdParty, key = { "im_oth_${it.userPkg.toKey()}" }) { app ->
                    ImRelayAppRow(
                        app = app,
                        checked = app.userPkg in cfg.imRelayPkgs,
                        inFreeze = app.userPkg in cfg.smartFreezePkgs,
                        onToggle = { vm.toggleImRelayPkg(app.userPkg) }
                    )
                }
            }
        }
    }

    if (showStrategySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val intervals = listOf(5 to "5分", 10 to "10分", 15 to "15分", 30 to "30分", 60 to "1小时")
        val intervalIdx = intervals.indexOfFirst { it.first == cfg.imRelayPulseIntervalMinutes }.let { if (it < 0) 2 else it }
        val windows = listOf(15 to "15秒", 20 to "20秒", 30 to "30秒", 45 to "45秒")
        val windowIdx = windows.indexOfFirst { it.first == cfg.imRelayWakeWindowSeconds }.let { if (it < 0) 1 else it }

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
                Text("推送代收策略", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    NoctisSwitchRow(
                        title = "通知栏显示消息正文",
                        subtitle = "关闭则启用隐私模式，仅提示「收到 N 条新消息」",
                        checked = cfg.imRelayShowContent,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(imRelayShowContent = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow(
                        title = "原应用正在运行时跳过代收",
                        subtitle = "应用已打开或进程存活时交由原应用自己弹通知，避免重复",
                        checked = cfg.imRelaySkipIfRunning,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(imRelaySkipIfRunning = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow(
                        title = "语音 / 视频通话自动唤醒原应用",
                        subtitle = "免唤醒模式下检测到微信/QQ来电推送时自动解冻响铃，防漏接",
                        checked = cfg.imRelayWakeOnCall,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(imRelayWakeOnCall = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisSwitchRow(
                        title = "留存代收历史记录",
                        subtitle = "将截获的推送记录保存在「代收记录」中",
                        checked = cfg.imRelayKeepNotification,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(imRelayKeepNotification = v) } }
                    )
                }

                NoctisSectionHeader("无 FCM / 厂商推送时的可选兜底")
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    NoctisSwitchRow(
                        title = "启用定时脉冲拉取（默认关闭）",
                        subtitle = "仅在手机无 FCM 且无厂商推送通道时开启，按周期短暂唤醒拉信",
                        checked = cfg.imRelayPulseEnabled,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(imRelayPulseEnabled = v) } }
                    )
                    if (cfg.imRelayPulseEnabled) {
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "熄屏期间保持脉冲",
                            checked = cfg.imRelayPulseOnScreenOff,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(imRelayPulseOnScreenOff = v) } }
                        )
                    }
                }

                if (cfg.imRelayPulseEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NoctisSectionHeader("脉冲间隔")
                        NoctisInlineOptionRow(
                            options = intervals.map { it.second },
                            selectedIndex = intervalIdx,
                            onSelect = { idx -> vm.updateConfig { it.copy(imRelayPulseIntervalMinutes = intervals[idx].first) } }
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NoctisSectionHeader("唤醒窗口（结束后自动回冻）")
                        NoctisInlineOptionRow(
                            options = windows.map { it.second },
                            selectedIndex = windowIdx,
                            onSelect = { idx -> vm.updateConfig { it.copy(imRelayWakeWindowSeconds = windows[idx].first) } }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun ImRelayAppRow(
    app: ManagedAppInfo,
    checked: Boolean,
    inFreeze: Boolean,
    onToggle: () -> Unit
) {
    val ext = LocalNoctisColors.current
    NoctisCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        containerColor = if (checked) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onToggle
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (app.userPkg.userId != 0) NoctisPillBadge("双开${app.userPkg.userId}", ext.amber)
                    if (inFreeze) NoctisPillBadge("冻结名单", ext.frost)
                }
                Text(
                    text = app.userPkg.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Switch(checked = checked, onCheckedChange = { onToggle() })
        }
    }
}
