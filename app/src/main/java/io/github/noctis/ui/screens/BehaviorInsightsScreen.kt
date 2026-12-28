package io.github.noctis.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.model.AppBehaviorProfile
import io.github.noctis.model.BehaviorInsightHint
import io.github.noctis.model.BehaviorInsightsEngine
import io.github.noctis.model.StandbyDrainSession
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.NoctisFirstTimeGuide
import io.github.noctis.ui.RouteHelpRegistry
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSegmentedControl
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BehaviorInsightsScreen(
    state: MainUiState,
    vm: MainViewModel,
    onOpenLanSync: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val cfg = state.config
    val report = state.behaviorInsights
    var sortTab by remember { mutableIntStateOf(0) } // 0 = 最常使用, 1 = 后台活跃, 2 = 误冻摩擦
    var showClearConfirm by remember { mutableStateOf(false) }

    val appLabelByPkg = remember(state.apps) {
        state.apps.associate { it.userPkg.packageName to it.label }
    }

    LaunchedEffect(Unit) {
        vm.refreshBehaviorInsights()
    }

    val sortedProfiles = remember(report, sortTab) {
        val list = report?.profiles.orEmpty()
        when (sortTab) {
            1 -> list.filter { it.bgBlocked > 0 || it.alarms > 0 || it.childCleans > 0 || it.forceStops > 0 }
                .sortedByDescending { it.bgBlocked * 2 + it.alarms * 2 + it.childCleans * 3 + it.forceStops }
            2 -> list.filter { it.quickUnfreezes > 0 || it.unfreezes > 0 }
                .sortedByDescending { it.quickUnfreezes * 10 + it.unfreezes }
            else -> list.sortedWith(
                compareByDescending<AppBehaviorProfile> { it.launches }
                    .thenByDescending { it.foregroundMinutes }
                    .thenBy { if (it.daysSinceLastUse < 0) Int.MAX_VALUE else it.daysSinceLastUse }
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = LocalNoctisBottomInset.current + 20.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            RouteHelpRegistry.guideFor(FeatureRoute.BEHAVIOR_INSIGHTS)?.let { guide ->
                NoctisFirstTimeGuide(guide = guide)
            }
        }

        // 1. Privacy & Retention Control Card
        item {
            NoctisCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ext.emerald.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.Insights,
                                contentDescription = null,
                                tint = ext.emerald,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "本地使用习惯统计",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                buildString {
                                    append("已统计 ${report?.recordedDayCount ?: 0} 天 · ${report?.trackedAppCount ?: 0} 个应用")
                                    append(" · 占用 ${((state.behaviorStorageBytes + 512L) / 1024L).coerceAtLeast(0)} KB")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        if (state.loadingInsights) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            IconButton(
                                onClick = { vm.refreshBehaviorInsights() },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Outlined.Refresh, "刷新统计", modifier = Modifier.size(18.dp), tint = cs.onSurfaceVariant)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ext.emerald.copy(alpha = 0.09f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Lock, null, tint = ext.emerald, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "严格保存在应用私有目录（0600）且已排除云备份；仅记行为计数元数据，不上传、不记录任何内容。",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurface
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("启用本地习惯记录", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("零轮询事件驱动，仅在切换应用、冻结/解冻、待机与拦截时累加", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        Switch(
                            checked = cfg.telemetryEnabled,
                            onCheckedChange = { enabled ->
                                vm.updateConfig { it.copy(telemetryEnabled = enabled) }
                            }
                        )
                    }

                    NoctisDivider()

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "滚动留存周期（当前 ${cfg.telemetryRetentionDays} 天，超期自动清理）",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BehaviorInsightsEngine.RETENTION_PRESETS.forEach { days ->
                                FilterChip(
                                    selected = cfg.telemetryRetentionDays == days,
                                    onClick = { vm.setTelemetryRetentionDays(days) },
                                    label = { Text("${days} 天") }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onOpenLanSync,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.Lan, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("局域网喂给 AI")
                        }
                        OutlinedButton(
                            onClick = { showClearConfirm = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.rose)
                        ) {
                            Icon(Icons.Outlined.DeleteSweep, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("彻底清空记录")
                        }
                    }
                }
            }
        }

        // 2. Layer-2 Actionable Evolution Hints (Adopt / Dismiss / Lock)
        val hints = report?.hints.orEmpty()
        if (hints.isNotEmpty() || cfg.insightLockedPkgs.isNotEmpty() || cfg.insightDismissedKeys.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    NoctisSectionHeader("智能进化建议 (${hints.size})")
                    if (cfg.insightDismissedKeys.isNotEmpty()) {
                        TextButton(onClick = { vm.resetDismissedInsights() }) {
                            Text("恢复已忽略 (${cfg.insightDismissedKeys.size})", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            items(hints, key = { it.hintKey }) { hint ->
                ActionableHintCard(
                    hint = hint,
                    onAdopt = { vm.adoptInsightHint(hint) },
                    onDismiss = { vm.dismissInsightHint(hint) },
                    onLock = { vm.toggleInsightLockPackage(hint.packageName) }
                )
            }
            if (cfg.insightLockedPkgs.isNotEmpty()) {
                item(key = "locked_apps_bar") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "已锁定策略的应用（端侧与 AI 均不再推荐修改）",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                cfg.insightLockedPkgs.sorted().forEach { pkg ->
                                    FilterChip(
                                        selected = true,
                                        onClick = { vm.toggleInsightLockPackage(pkg) },
                                        label = { Text(appLabelByPkg[pkg] ?: pkg.substringAfterLast('.')) },
                                        trailingIcon = { Icon(Icons.Outlined.LockOpen, "解锁", Modifier.size(14.dp)) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Screen-off Standby Battery Drain Sessions
        val drainSessions = report?.standbySessions.orEmpty()
        item {
            NoctisSectionHeader("息屏待机掉电溯源 (${drainSessions.size})")
        }
        if (drainSessions.isEmpty()) {
            item {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.BatteryAlert, null, tint = ext.amber, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "息屏未充电待机超过 3 分钟后，亮屏时会自动记录掉电率与期间活跃的 WakeLock / Alarm / 后台唤醒来源。",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(drainSessions.take(8), key = { "${it.startMs}_${it.endMs}" }) { sess ->
                StandbyDrainSessionCard(sess, appLabelByPkg)
            }
        }

        // 4. Per-App Behavior Profiles
        item {
            NoctisSectionHeader("应用行为画像")
        }
        item {
            NoctisSegmentedControl(
                items = listOf("最常使用", "后台活跃", "误冻摩擦"),
                selectedIndex = sortTab,
                onSelect = { sortTab = it }
            )
        }

        if (sortedProfiles.isEmpty()) {
            item {
                NoctisCard(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        NoctisEmptyState(
                            title = "暂无对应维度的记录",
                            subtitle = "保持开启并正常使用手机，系统会自动积累精准的行为统计供你与 AI 分析"
                        )
                    }
                }
            }
        } else {
            items(sortedProfiles.take(60), key = { it.packageName }) { p ->
                BehaviorProfileCard(p)
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("彻底清空本地习惯记录？") },
            text = { Text("将同时删除应用私有目录与内存中的全部行为统计及待机掉电记录，不可恢复。") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        vm.clearAllBehaviorInsights()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.rose)
                ) { Text("确认清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ActionableHintCard(
    hint: BehaviorInsightHint,
    onAdopt: () -> Unit,
    onDismiss: () -> Unit,
    onLock: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val (badgeText, tint) = when (hint.kind) {
        "UNFREEZE_FRICTION" -> "疑似误冻" to ext.amber
        "FREEZE_CANDIDATE" -> "可冻结" to ext.frost
        "BG_ACTIVE" -> "后台活跃" to ext.rose
        else -> "疑似依赖" to ext.violet
    }
    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconImage(hint.packageName, hint.label, false, size = 36.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            hint.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        NoctisPillBadge(badgeText, tint)
                    }
                    Text(hint.summary, style = MaterialTheme.typography.bodySmall, color = cs.onSurface)
                    Text(hint.suggestedAction, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onAdopt,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1.2f)
                ) {
                    Icon(Icons.Outlined.Check, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("一键采纳", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(0.9f)
                ) {
                    Icon(Icons.Outlined.Close, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("忽略", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onLock,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(0.9f)
                ) {
                    Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("锁定", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun StandbyDrainSessionCard(
    session: StandbyDrainSession,
    appLabelByPkg: Map<String, String>
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    val rate = session.drainPerHourPct
    val rateTint = when {
        rate >= 2.0f -> ext.rose
        rate >= 1.0f -> ext.amber
        else -> ext.emerald
    }
    val durText = if (session.durationMinutes >= 60) {
        "${session.durationMinutes / 60}h ${session.durationMinutes % 60}m"
    } else "${session.durationMinutes}m"

    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        "${fmt.format(Date(session.startMs))} · 待机 $durText",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "电量 ${session.startBatteryPct}% → ${session.endBatteryPct}%（-${session.drainPct}%）",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
                NoctisPillBadge(
                    text = String.format(Locale.US, "%.1f%%/h", rate),
                    tint = rateTint
                )
            }
            if (session.topOffenders.isNotEmpty()) {
                NoctisDivider()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    session.topOffenders.take(4).forEach { off ->
                        val label = appLabelByPkg[off.packageName] ?: off.packageName.substringAfterLast('.')
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconImage(off.packageName, label, false, size = 28.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                label,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            val detail = buildList {
                                if (off.wakelocks > 0) add("唤醒锁 ${off.wakelocks}")
                                if (off.alarms > 0) add("定时 ${off.alarms}")
                                if (off.bgWakes > 0) add("后台 ${off.bgWakes}")
                            }.joinToString(" · ")
                            Text(
                                detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BehaviorProfileCard(p: AppBehaviorProfile) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconImage(p.packageName, p.label, p.isFrozen, size = 38.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            p.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (p.inSmartFreeze) NoctisPillBadge("已冻结名单", ext.frost)
                        if (p.inResident) NoctisPillBadge("常驻", ext.emerald)
                        if (p.insightLocked) NoctisPillBadge("已锁定", ext.amber)
                    }
                    Text(
                        p.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val metrics = buildList {
                add("启动 ${p.launches} 次")
                if (p.foregroundMinutes > 0) add("前台 ${p.foregroundMinutes}m")
                if (p.daysSinceLastUse >= 0) {
                    add(if (p.daysSinceLastUse == 0) "今天用过" else "${p.daysSinceLastUse} 天前用过")
                }
                if (p.bgBlocked > 0) add("拦自启 ${p.bgBlocked}")
                if (p.alarms > 0) add("定时唤醒 ${p.alarms}")
                if (p.unfreezes > 0) add("解冻 ${p.unfreezes}")
                if (p.quickUnfreezes > 0) add("5分内秒醒 ${p.quickUnfreezes}")
                if (p.peakPssMb > 0) add("峰值 ${p.peakPssMb}MB")
                if (p.peakHours.isNotEmpty()) add("常用 ${p.peakHours.joinToString("/") { "${it}点" }}")
            }
            Text(
                metrics.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )

            if (p.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    p.tags.forEach { tag ->
                        val tint = when (tag) {
                            "疑似误冻摩擦" -> ext.amber
                            "后台活跃", "高内存" -> ext.rose
                            "高频主力" -> ext.emerald
                            else -> ext.frost
                        }
                        NoctisPillBadge(tag, tint)
                    }
                }
            }
        }
    }
}
