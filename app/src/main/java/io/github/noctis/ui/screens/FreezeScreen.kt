package io.github.noctis.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.model.FreezeMethod
import io.github.noctis.proxy.ProxyApkBuilder
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.FreezeDrawerActivity
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSegmentedControl
import io.github.noctis.ui.theme.bounceClick
import kotlinx.coroutines.delay

private enum class FreezeFilterTab {
    ALL,
    SELECTED,
    WITH_PROXY,
    DUAL_USER
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FreezeScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val cfg = state.config
    var query by remember { mutableStateOf("") }
    var filterTab by remember { mutableStateOf(FreezeFilterTab.ALL) }
    var showSystem by remember { mutableStateOf(false) }
    var strategyExpanded by remember { mutableStateOf(false) }
    var isPullRefreshing by remember { mutableStateOf(false) }

    var showProxyManagerSheet by remember { mutableStateOf(false) }
    var proxyTargetApp by remember { mutableStateOf<ManagedAppInfo?>(null) }
    var addSnowflakeBadge by remember { mutableStateOf(false) }

    LaunchedEffect(state.loading, state.busy) {
        if (!state.loading && !state.busy && isPullRefreshing) {
            delay(220)
            isPullRefreshing = false
        }
    }

    val freezeSet = cfg.smartFreezePkgs
    val proxyByTarget = remember(state.installedProxyApps) {
        state.installedProxyApps.associateBy { it.target }
    }
    val activeFreezeCount = remember(state.apps, freezeSet) {
        state.apps.count { it.userPkg in freezeSet && !it.isFrozen }
    }
    val filtered = remember(state.apps, freezeSet, proxyByTarget, query, filterTab, showSystem) {
        val q = query.trim().lowercase()
        state.apps
            .asSequence()
            .filter { showSystem || !it.isSystem || it.userPkg in freezeSet }
            .filter {
                when (filterTab) {
                    FreezeFilterTab.ALL -> true
                    FreezeFilterTab.SELECTED -> it.userPkg in freezeSet
                    FreezeFilterTab.WITH_PROXY -> it.userPkg in proxyByTarget
                    FreezeFilterTab.DUAL_USER -> it.userPkg.userId != 0
                }
            }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
            .sortedWith(
                compareByDescending<ManagedAppInfo> { it.userPkg in freezeSet }
                    .thenBy { it.isFrozen } // Active (unfrozen) apps in freeze list surface first!
                    .thenBy { it.userPkg.userId }
                    .thenBy { it.label.lowercase() }
            )
            .toList()
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (strategyExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "strategy_chevron"
    )

    val segmentLabels = listOf(
        "全部",
        "冻结 ${freezeSet.size}",
        "代理 ${state.installedProxyApps.size}",
        "双开"
    )

    PullToRefreshBox(
        isRefreshing = isPullRefreshing,
        onRefresh = {
            isPullRefreshing = true
            vm.refreshAll()
        },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Compact Action & Collapsible Strategy Card
            item(key = "freeze_header") {
                NoctisCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)),
                    cornerRadius = 24.dp
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { vm.freezeAllSmartFreeze() },
                                enabled = !state.busy,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.AcUnit, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    if (activeFreezeCount > 0) "冻结激活 ($activeFreezeCount)" else "均已冻结",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            FilledTonalButton(
                                onClick = { showProxyManagerSheet = true },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.AddToHomeScreen, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    if (state.installedProxyApps.isNotEmpty()) "代理 (${state.installedProxyApps.size})" else "创建代理",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = { context.startActivity(Intent(context, FreezeDrawerActivity::class.java)) },
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp)
                            ) {
                                Icon(Icons.Outlined.Apps, "冻结抽屉", Modifier.size(18.dp))
                            }
                        }

                        HorizontalDivider(color = ext.subtleDivider)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .bounceClick(scaleDown = 0.985f) { strategyExpanded = !strategyExpanded }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Tune, null, tint = ext.frost, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text("冻结与唤醒策略", style = MaterialTheme.typography.titleSmall)
                                val modeTxt = if (cfg.freezeMethod == FreezeMethod.DISABLE) "停用" else "挂起"
                                val delayTxt = if (cfg.smartFreezeDelaySeconds == 0) "立即" else "${cfg.smartFreezeDelaySeconds}s"
                                val fgTxt = if (cfg.smartFreezeSkipForeground) "前台保护" else "含前台"
                                val wakeTxt = if (cfg.enableOnLaunchEnabled) "智能唤醒开" else "唤醒关"
                                Text(
                                    text = "${if (cfg.smartFreezeScreenOffEnabled) "熄屏$delayTxt" else "手动"} · $modeTxt · $fgTxt · $wakeTxt",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                Icons.Outlined.ExpandMore,
                                contentDescription = if (strategyExpanded) "收起策略" else "展开策略",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.rotate(chevronRotation)
                            )
                        }

                        AnimatedVisibility(
                            visible = strategyExpanded,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                HorizontalDivider(color = ext.subtleDivider)
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("熄屏自动冻结", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text("锁屏后自动冻结名单内活跃应用", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = cfg.smartFreezeScreenOffEnabled,
                                        onCheckedChange = { v -> vm.updateConfig { it.copy(smartFreezeScreenOffEnabled = v) } }
                                    )
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("智能唤醒（含支付/分享/深链）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text("被其他应用调用、分享或支付跳转时自动解冻", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = cfg.enableOnLaunchEnabled,
                                        onCheckedChange = { v -> vm.updateConfig { it.copy(enableOnLaunchEnabled = v) } }
                                    )
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    FilterChip(
                                        selected = cfg.smartFreezeSkipForeground,
                                        onClick = { vm.updateConfig { it.copy(smartFreezeSkipForeground = !it.smartFreezeSkipForeground) } },
                                        label = { Text("前台不冻结") }
                                    )
                                    FilterChip(
                                        selected = cfg.smartFreezeSkipAudio,
                                        onClick = { vm.updateConfig { it.copy(smartFreezeSkipAudio = !it.smartFreezeSkipAudio) } },
                                        label = { Text("播音不冻结") }
                                    )
                                    FilterChip(
                                        selected = cfg.smartFreezeSkipNotification,
                                        onClick = { vm.updateConfig { it.copy(smartFreezeSkipNotification = !it.smartFreezeSkipNotification) } },
                                        label = { Text("有通知不冻") }
                                    )
                                    FilterChip(
                                        selected = cfg.smartFreezeOnTaskRemovedEnabled,
                                        onClick = { vm.updateConfig { it.copy(smartFreezeOnTaskRemovedEnabled = !it.smartFreezeOnTaskRemovedEnabled) } },
                                        label = { Text("划卡自动冻") }
                                    )
                                    FilterChip(
                                        selected = cfg.enableOnLaunchByDefault,
                                        onClick = { vm.updateConfig { it.copy(enableOnLaunchByDefault = !it.enableOnLaunchByDefault) } },
                                        label = { Text("默认开启唤醒") }
                                    )
                                    FilterChip(
                                        selected = cfg.smartFreezeShowTips,
                                        onClick = { vm.updateConfig { it.copy(smartFreezeShowTips = !it.smartFreezeShowTips) } },
                                        label = { Text("冻结弹窗提示") }
                                    )
                                }
                                DelayChipRow("熄屏延迟", cfg.smartFreezeDelaySeconds) { sec ->
                                    vm.updateConfig { it.copy(smartFreezeDelaySeconds = sec) }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("模式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    FilterChip(
                                        selected = cfg.freezeMethod == FreezeMethod.DISABLE,
                                        onClick = { vm.updateConfig { it.copy(freezeMethod = FreezeMethod.DISABLE) } },
                                        label = { Text("停用 (彻底隔离)") }
                                    )
                                    FilterChip(
                                        selected = cfg.freezeMethod == FreezeMethod.SUSPEND,
                                        onClick = { vm.updateConfig { it.copy(freezeMethod = FreezeMethod.SUSPEND) } },
                                        label = { Text("挂起 (灰图标)") }
                                    )
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AssistChip(onClick = { vm.unfreezeAllSmartFreeze() }, label = { Text("解冻全部") }, leadingIcon = { Icon(Icons.Outlined.WbSunny, null, Modifier.size(16.dp)) })
                                    AssistChip(onClick = { vm.pinDrawerShortcut() }, label = { Text("固定冻结抽屉") }, leadingIcon = { Icon(Icons.Outlined.PushPin, null, Modifier.size(16.dp)) })
                                    AssistChip(onClick = { vm.pinFreezeAllShortcut() }, label = { Text("固定一键冻结") }, leadingIcon = { Icon(Icons.Outlined.PushPin, null, Modifier.size(16.dp)) })
                                }
                            }
                        }
                    }
                }
            }

            // 2. Pill Search Bar & Gliding Segmented Pill Filter
            item(key = "freeze_search") {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NoctisSearchBar(
                            query = query,
                            onQueryChange = { query = it },
                            placeholder = "搜索应用（显示 ${filtered.size}）",
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            modifier = Modifier
                                .height(46.dp)
                                .clip(RoundedCornerShape(23.dp))
                                .bounceClick(scaleDown = 0.94f, haptic = true) { showSystem = !showSystem },
                            shape = RoundedCornerShape(23.dp),
                            color = if (showSystem) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                0.6.dp,
                                if (showSystem) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else ext.cardBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "系统",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (showSystem) FontWeight.Bold else FontWeight.Medium,
                                    color = if (showSystem) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    NoctisSegmentedControl(
                        items = segmentLabels,
                        selectedIndex = filterTab.ordinal,
                        onSelect = { idx -> filterTab = FreezeFilterTab.entries[idx] }
                    )
                }
            }

            // 3. App Cards with smooth animateItem()
            items(filtered, key = { it.userPkg.toKey() }) { app ->
                val inFreeze = app.userPkg in freezeSet
                val installedProxy = proxyByTarget[app.userPkg]
                NoctisCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(),
                    cornerRadius = 20.dp,
                    containerColor = if (inFreeze) {
                        MaterialTheme.colorScheme.surfaceContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    }
                ) {
                    Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (app.userPkg.userId != 0) NoctisPillBadge("双开${app.userPkg.userId}", ext.amber)
                                    if (app.isFrozen) NoctisPillBadge(if (app.isSuspended) "已挂起" else "已冻结", ext.frost)
                                    else if (app.isRunning) NoctisPillBadge("运行中", ext.emerald)
                                    if (installedProxy != null) NoctisPillBadge("代理", ext.violet)
                                }
                                Text(
                                    text = if (installedProxy != null) "代理名：${installedProxy.label} · ${app.userPkg.packageName}" else app.userPkg.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Switch(checked = inFreeze, onCheckedChange = { vm.toggleSmartFreeze(app.userPkg) })
                        }

                        if (inFreeze || app.isFrozen) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ActionMicroPill(
                                    text = if (installedProxy != null) "改名/管理代理" else "创建代理",
                                    icon = Icons.AutoMirrored.Outlined.AddToHomeScreen,
                                    tint = ext.violet,
                                    onClick = { proxyTargetApp = app }
                                )
                                ActionMicroPill(
                                    text = "快捷方式",
                                    icon = Icons.Outlined.PushPin,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    onClick = { vm.pinAppShortcut(app) }
                                )
                                ActionMicroPill(
                                    text = "启动",
                                    icon = Icons.Outlined.PlayArrow,
                                    tint = ext.emerald,
                                    onClick = { vm.launchApp(app) }
                                )
                                ActionMicroPill(
                                    text = if (app.isFrozen) "解冻" else "冻结",
                                    icon = if (app.isFrozen) Icons.Outlined.WbSunny else Icons.Outlined.AcUnit,
                                    tint = if (app.isFrozen) ext.amber else ext.frost,
                                    onClick = { if (app.isFrozen) vm.unfreezeSingle(app) else vm.freezeSingle(app) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Thumb-friendly Single-App Proxy Create / Rename / In-place Update BottomSheet
    proxyTargetApp?.let { app ->
        val existing = proxyByTarget[app.userPkg]
        val defaultLabel = ProxyApkBuilder.defaultProxyLabel(app.label, app.userPkg.userId)
        var customLabel by remember(app.userPkg) {
            mutableStateOf(existing?.label?.takeUnless { it == app.label } ?: defaultLabel)
        }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = { proxyTargetApp = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppIconImage(app.userPkg.packageName, app.label, false, size = 46.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (existing != null) "管理「${app.label}」代理应用" else "创建「${app.label}」独立代理应用",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (existing != null) "支持直接改名或换图标原位静默更新，无需卸载重装" else "桌面与 Tasker 均可见，冻结后不消失、点开秒醒",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = customLabel,
                    onValueChange = { customLabel = it },
                    label = { Text("代理图标显示名称（如 $defaultLabel）") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("右下角添加雪花微标", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("关闭则使用 100% 原版应用图标", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = addSnowflakeBadge, onCheckedChange = { addSnowflakeBadge = it })
                    }
                }

                if (existing != null) {
                    Text(
                        text = "当前包名：${existing.proxyPackageName}（现名：${existing.label}）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (existing != null) {
                        OutlinedButton(
                            enabled = !state.busy,
                            shape = RoundedCornerShape(16.dp),
                            onClick = {
                                proxyTargetApp = null
                                vm.uninstallProxyApp(existing.proxyPackageName, existing.label) { intent ->
                                    runCatching { context.startActivity(intent) }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("卸载代理")
                        }
                    }
                    Button(
                        enabled = !state.busy,
                        shape = RoundedCornerShape(16.dp),
                        onClick = {
                            val label = customLabel.trim().ifBlank { defaultLabel }
                            proxyTargetApp = null
                            vm.createProxyApp(app.userPkg, label, addSnowflakeBadge) { intent ->
                                runCatching { context.startActivity(intent) }
                            }
                        },
                        modifier = Modifier.weight(1.4f)
                    ) {
                        Text(if (existing != null) "原位更新代理" else "立即静默创建")
                    }
                }

                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Thumb-friendly Batch Proxy App Manager BottomSheet
    if (showProxyManagerSheet) {
        val freezeApps = remember(state.apps, freezeSet) {
            state.apps
                .filter { it.userPkg in freezeSet }
                .sortedWith(compareBy<ManagedAppInfo> { it.userPkg.userId }.thenBy { it.label.lowercase() })
        }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = { showProxyManagerSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("独立代理应用管理", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "已创建 ${state.installedProxyApps.size} 个 · 支持桌面、Tasker 与抽屉秒醒",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("雪花微标", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Switch(checked = addSnowflakeBadge, onCheckedChange = { addSnowflakeBadge = it })
                    }
                }

                HorizontalDivider(color = ext.subtleDivider)

                if (freezeApps.isEmpty()) {
                    Text(
                        "智能冻结名单为空，请先勾选需要冻结的应用。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(freezeApps, key = { "px_${it.userPkg.toKey()}" }) { app ->
                            val existing = proxyByTarget[app.userPkg]
                            val defaultLabel = ProxyApkBuilder.defaultProxyLabel(app.label, app.userPkg.userId)
                            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 36.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(app.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (app.userPkg.userId != 0) NoctisPillBadge("双开${app.userPkg.userId}", ext.amber)
                                        }
                                        Text(
                                            if (existing != null) "已创建：${existing.label}" else "将创建：$defaultLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (existing != null) ext.violet else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (existing != null) {
                                        IconButton(
                                            enabled = !state.busy,
                                            onClick = {
                                                showProxyManagerSheet = false
                                                proxyTargetApp = app
                                            }
                                        ) {
                                            Icon(Icons.Outlined.Edit, "改名或更新代理", tint = ext.frost)
                                        }
                                        IconButton(
                                            enabled = !state.busy,
                                            onClick = {
                                                vm.uninstallProxyApp(existing.proxyPackageName, existing.label) { intent ->
                                                    runCatching { context.startActivity(intent) }
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, "卸载代理应用")
                                        }
                                    } else {
                                        FilledTonalButton(
                                            enabled = !state.busy,
                                            shape = RoundedCornerShape(14.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            onClick = {
                                                vm.createProxyApp(app.userPkg, defaultLabel, addSnowflakeBadge) { intent ->
                                                    runCatching { context.startActivity(intent) }
                                                }
                                            }
                                        ) { Text("创建", style = MaterialTheme.typography.labelSmall) }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun ActionMicroPill(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .bounceClick(scaleDown = 0.94f, haptic = true, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = tint.copy(alpha = 0.12f),
        border = BorderStroke(0.5.dp, tint.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(14.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, color = tint, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun MiniTag(text: String) {
    NoctisPillBadge(text = text, tint = MaterialTheme.colorScheme.primary)
}
