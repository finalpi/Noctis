package io.github.noctis.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.model.GithubAutoUpdateConfig
import io.github.noctis.model.GithubRepoParser
import io.github.noctis.model.GithubSourceRuntimeState
import io.github.noctis.model.GithubUpdateHistoryEntry
import io.github.noctis.model.GithubUpdateSource
import io.github.noctis.model.GithubUpdateStatus
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.service.GithubAutoUpdateEngine
import io.github.noctis.service.GithubAutoUpdateScheduler
import io.github.noctis.service.GithubSourcePreview
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.AuroraGlassCard
import io.github.noctis.ui.theme.BreathingStatusDot
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.NoctisUniformChipGrid
import io.github.noctis.ui.theme.UniformChipItem
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun GithubAutoUpdateScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val ghCfg = state.config.githubAutoUpdate
    val store = state.githubUpdaterStore
    val scanProgress by GithubAutoUpdateEngine.progress.collectAsState()

    val effectiveSources = remember(ghCfg) { ghCfg.effectiveSources() }
    val enabledCount = remember(effectiveSources) { effectiveSources.count { it.enabled } }
    val jobScheduled = remember(ghCfg, store.lastFullScanAtMs) {
        GithubAutoUpdateScheduler.isScheduled(context)
    }

    var editingSource by remember { mutableStateOf<GithubUpdateSource?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showStrategyExpanded by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        vm.refreshGithubUpdaterStore()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp + bottomInset),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Hero status & scan controls
        item(key = "gh_hero") {
            AuroraGlassCard(
                primaryGlow = if (ghCfg.enabled) ext.emerald else MaterialTheme.colorScheme.primary,
                secondaryGlow = ext.frost,
                pulseActive = ghCfg.enabled || scanProgress.running
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BreathingStatusDot(
                                active = scanProgress.running || (ghCfg.enabled && jobScheduled),
                                activeColor = when {
                                    scanProgress.running -> ext.frost
                                    ghCfg.enabled && jobScheduled -> ext.emerald
                                    else -> ext.amber
                                }
                            )
                            Text(
                                text = when {
                                    scanProgress.running -> "正在扫描更新..."
                                    ghCfg.enabled -> "后台自动更新已开启"
                                    else -> "仅手动扫描模式"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        NoctisPillBadge(
                            text = "网页直连 · 免 API 限流",
                            tint = ext.frost
                        )
                    }

                    Text(
                        text = buildString {
                            append("已启用 $enabledCount/${effectiveSources.size} 个源")
                            append(" · ")
                            append(if (ghCfg.wifiOnly) "仅 Wi-Fi" else "不限网络")
                            append(" · 每 ${ghCfg.intervalHours} 小时")
                            if (ghCfg.skipForeground) append(" · 跳过前台")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (store.lastFullScanAtMs > 0L) {
                        Text(
                            text = "上次全量扫描：${formatTimestamp(store.lastFullScanAtMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = scanProgress.running) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = scanProgress.stageText.ifBlank { "正在扫描..." },
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.frost,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val frac = scanProgress.downloadFraction
                            if (frac != null) {
                                LinearProgressIndicator(
                                    progress = { frac },
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp))
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp))
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { vm.runGithubAutoUpdateAll() },
                            enabled = !scanProgress.running && enabledCount > 0,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (scanProgress.running) "扫描中..." else "立即扫描更新")
                        }
                        FilledTonalButton(
                            onClick = { showAddDialog = true },
                            enabled = !scanProgress.running,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("添加源")
                        }
                    }
                }
            }
        }

        // 2. Global Auto-Update Strategy
        item(key = "gh_strategy_hdr") {
            NoctisSectionHeader(
                title = "自动扫描与静默策略",
                trailingText = if (showStrategyExpanded) "收起" else "展开",
                onTrailingClick = { showStrategyExpanded = !showStrategyExpanded }
            )
        }

        if (showStrategyExpanded) {
            item(key = "gh_strategy_card") {
                NoctisCard {
                    NoctisSwitchRow(
                        title = "定时后台自动扫描与静默更新",
                        subtitle = "通过系统 JobScheduler 低功耗定时触发，更新完成后发送通知",
                        checked = ghCfg.enabled,
                        icon = Icons.Outlined.Schedule,
                        iconTint = ext.emerald,
                        onCheckedChange = { on ->
                            vm.updateGithubAutoUpdate { it.copy(enabled = on) }
                        }
                    )
                    NoctisDivider()
                    NoctisSwitchRow(
                        title = "仅 Wi-Fi / 非计费网络下自动扫描",
                        subtitle = "关闭后移动数据也会执行后台扫描与静默下载",
                        checked = ghCfg.wifiOnly,
                        icon = Icons.Outlined.Wifi,
                        iconTint = ext.frost,
                        onCheckedChange = { on ->
                            vm.updateGithubAutoUpdate { it.copy(wifiOnly = on) }
                        }
                    )
                    NoctisDivider()
                    NoctisSwitchRow(
                        title = "跳过前台正在使用的应用",
                        subtitle = "检测到目标应用位于前台时自动延后，避免闪退打断使用",
                        checked = ghCfg.skipForeground,
                        icon = Icons.Outlined.Shield,
                        iconTint = ext.amber,
                        onCheckedChange = { on ->
                            vm.updateGithubAutoUpdate { it.copy(skipForeground = on) }
                        }
                    )
                    NoctisDivider()
                    NoctisSwitchRow(
                        title = "更新后保持原冻结状态",
                        subtitle = "已冻结应用静默升级后自动恢复冻结，防止后台被唤醒",
                        checked = ghCfg.preserveFreezeState,
                        icon = Icons.Outlined.Security,
                        iconTint = ext.frost,
                        onCheckedChange = { on ->
                            vm.updateGithubAutoUpdate { it.copy(preserveFreezeState = on) }
                        }
                    )
                    NoctisDivider()
                    NoctisSwitchRow(
                        title = "接入 Noctis 自身更新",
                        subtitle = "将 finalpi/Noctis 纳入统一扫描与静默更新（批次末尾自动升级并通知）",
                        checked = ghCfg.includeSelfUpdate,
                        icon = Icons.Outlined.SystemUpdateAlt,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onCheckedChange = { on ->
                            vm.updateGithubAutoUpdate { it.copy(includeSelfUpdate = on) }
                        }
                    )
                    NoctisDivider()
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "后台自动扫描周期",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        NoctisUniformChipGrid(
                            items = GithubAutoUpdateConfig.ALLOWED_INTERVAL_HOURS.map { hours ->
                                UniformChipItem(
                                    label = "${hours} 小时",
                                    selected = ghCfg.intervalHours == hours,
                                    onClick = {
                                        vm.updateGithubAutoUpdate { it.copy(intervalHours = hours) }
                                    }
                                )
                            },
                            columns = 4
                        )
                    }
                }
            }
        }

        // 3. Configured Sources
        item(key = "gh_sources_hdr") {
            NoctisSectionHeader(
                title = "已配置的 GitHub 更新源 (${effectiveSources.size})",
                trailingText = "添加源",
                onTrailingClick = { showAddDialog = true }
            )
        }

        if (effectiveSources.isEmpty()) {
            item(key = "gh_sources_empty") {
                NoctisEmptyState(
                    title = "还没有配置 GitHub 更新源",
                    subtitle = "点击右上角「添加源」，选择已安装的应用并填写 GitHub 仓库即可开始自动静默更新",
                    icon = Icons.Outlined.CloudDownload
                )
            }
        } else {
            items(effectiveSources, key = { it.id }) { source ->
                val runtime = store.sourceStates[source.id]
                val installedVer = remember(source.packageName, store.lastFullScanAtMs, runtime?.lastCheckedAtMs) {
                    GithubAutoUpdateEngine.getInstalledVersionLabel(context, source.packageName)
                }
                val label = remember(source.packageName, source.displayName) {
                    GithubAutoUpdateEngine.resolveAppLabel(context, source)
                }
                GithubSourceItemCard(
                    source = source,
                    appLabel = label,
                    installedVersion = installedVer,
                    runtime = runtime,
                    busy = scanProgress.running,
                    onToggleEnabled = { enabled ->
                        vm.upsertGithubUpdateSource(source.copy(enabled = enabled))
                    },
                    onCheckNow = { forceInstall ->
                        vm.runGithubAutoUpdateSingle(source, forceInstall = forceInstall)
                    },
                    onEdit = { editingSource = source },
                    onOpenRelease = {
                        val url = runtime?.lastReleaseUrl?.takeIf { it.startsWith("http") }
                            ?: "https://github.com/${source.repo}/releases"
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    onDelete = if (!source.isSelfSource) {
                        { vm.removeGithubUpdateSource(source.id) }
                    } else null
                )
            }
        }

        // 4. Update History
        if (store.history.isNotEmpty()) {
            item(key = "gh_history_hdr") {
                NoctisSectionHeader(
                    title = "最近更新记录 (${store.history.size})",
                    trailingText = "清空",
                    onTrailingClick = { vm.clearGithubUpdateHistory() }
                )
            }
            item(key = "gh_history_card") {
                NoctisCard {
                    store.history.take(15).forEachIndexed { idx, entry ->
                        if (idx > 0) NoctisDivider()
                        GithubHistoryRow(entry)
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        GithubSourceEditorDialog(
            initial = null,
            installedApps = state.apps,
            existingPackages = effectiveSources.map { it.packageName }.toSet(),
            onDismiss = { showAddDialog = false },
            onSave = { newSource ->
                vm.upsertGithubUpdateSource(newSource)
                showAddDialog = false
            }
        )
    }

    editingSource?.let { src ->
        GithubSourceEditorDialog(
            initial = src,
            installedApps = state.apps,
            existingPackages = effectiveSources.filter { it.id != src.id }.map { it.packageName }.toSet(),
            onDismiss = { editingSource = null },
            onSave = { updated ->
                vm.upsertGithubUpdateSource(updated)
                editingSource = null
            }
        )
    }
}

@Composable
private fun GithubSourceItemCard(
    source: GithubUpdateSource,
    appLabel: String,
    installedVersion: String?,
    runtime: GithubSourceRuntimeState?,
    busy: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onCheckNow: (forceInstall: Boolean) -> Unit,
    onEdit: () -> Unit,
    onOpenRelease: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val statusTint = when (runtime?.status) {
        GithubUpdateStatus.UPDATED, GithubUpdateStatus.UP_TO_DATE -> ext.emerald
        GithubUpdateStatus.UPDATE_AVAILABLE -> ext.frost
        GithubUpdateStatus.DEFERRED_FOREGROUND, GithubUpdateStatus.BLOCKED_PREVENT_UPDATE -> ext.amber
        GithubUpdateStatus.SIGNATURE_MISMATCH, GithubUpdateStatus.ERROR, GithubUpdateStatus.NOT_INSTALLED -> ext.rose
        else -> cs.onSurfaceVariant
    }
    val statusLabel = when (runtime?.status) {
        GithubUpdateStatus.UPDATED -> "已静默更新"
        GithubUpdateStatus.UP_TO_DATE -> "已是最新"
        GithubUpdateStatus.UPDATE_AVAILABLE -> "发现新版 ${runtime.lastTagName}"
        GithubUpdateStatus.DEFERRED_FOREGROUND -> "前台延后"
        GithubUpdateStatus.BLOCKED_PREVENT_UPDATE -> "阻止更新保护"
        GithubUpdateStatus.SIGNATURE_MISMATCH -> "签名不一致"
        GithubUpdateStatus.NOT_INSTALLED -> "未安装"
        GithubUpdateStatus.ERROR -> "检查异常"
        else -> "待扫描"
    }

    NoctisCard {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppIconImage(
                    packageName = source.packageName,
                    label = appLabel,
                    isFrozen = false,
                    size = 42.dp
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = appLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (source.isSelfSource) {
                            NoctisPillBadge(text = "内置", tint = cs.primary)
                        }
                    }
                    Text(
                        text = "${source.repo} · ${installedVersion?.let { "v$it" } ?: "未安装"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = source.enabled,
                    onCheckedChange = onToggleEnabled
                )
            }

            // Rule badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NoctisPillBadge(text = statusLabel, tint = statusTint)
                NoctisPillBadge(
                    text = if (source.autoInstall) "静默更新" else "仅通知",
                    tint = if (source.autoInstall) ext.frost else ext.amber
                )
                if (source.includePrerelease) {
                    NoctisPillBadge(text = "含 Pre-release", tint = ext.amber)
                }
                if (source.assetRegex.isNotBlank()) {
                    NoctisPillBadge(text = "正则", tint = cs.primary)
                }
            }

            if (source.assetRegex.isNotBlank()) {
                Text(
                    text = "文件名正则：${source.assetRegex}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (runtime != null && runtime.statusMessage.isNotBlank()) {
                Text(
                    text = buildString {
                        append(runtime.statusMessage)
                        if (runtime.lastCheckedAtMs > 0L) {
                            append(" · ")
                            append(formatShortTime(runtime.lastCheckedAtMs))
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (runtime.status == GithubUpdateStatus.ERROR || runtime.status == GithubUpdateStatus.SIGNATURE_MISMATCH) {
                        ext.rose
                    } else cs.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    onClick = { onCheckNow(runtime?.status == GithubUpdateStatus.UPDATE_AVAILABLE) },
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        if (runtime?.status == GithubUpdateStatus.UPDATE_AVAILABLE) Icons.Outlined.CloudDownload else Icons.Outlined.PlayArrow,
                        null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (runtime?.status == GithubUpdateStatus.UPDATE_AVAILABLE) "立即静默装" else "检查更新",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                OutlinedButton(
                    onClick = onEdit,
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("规则", style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onOpenRelease, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, "打开 GitHub", modifier = Modifier.size(18.dp))
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete, enabled = !busy, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.DeleteOutline, "删除", tint = ext.rose, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun GithubHistoryRow(entry: GithubUpdateHistoryEntry) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (entry.success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = if (entry.success) ext.emerald else ext.rose,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${entry.appLabel} ${entry.fromVersion} → ${entry.toVersion}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatShortTime(entry.timestampMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
            }
            Text(
                text = "${entry.assetName.ifBlank { entry.tagName }} · ${entry.message}",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GithubSourceEditorDialog(
    initial: GithubUpdateSource?,
    installedApps: List<ManagedAppInfo>,
    existingPackages: Set<String>,
    onDismiss: () -> Unit,
    onSave: (GithubUpdateSource) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var selectedPkg by remember { mutableStateOf(initial?.packageName.orEmpty()) }
    var selectedLabel by remember {
        mutableStateOf(
            initial?.let { GithubAutoUpdateEngine.resolveAppLabel(context, it) }.orEmpty()
        )
    }
    var repoText by remember { mutableStateOf(initial?.repo.orEmpty()) }
    var assetRegex by remember { mutableStateOf(initial?.assetRegex.orEmpty()) }
    var autoInstall by remember { mutableStateOf(initial?.autoInstall ?: true) }
    var includePrerelease by remember { mutableStateOf(initial?.includePrerelease ?: false) }

    var showAppPicker by remember { mutableStateOf(false) }
    var previewing by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<GithubSourcePreview?>(null) }

    val canonicalRepo = remember(repoText) { GithubRepoParser.normalize(repoText) }
    val regexError = remember(assetRegex) {
        if (assetRegex.isBlank()) null
        else runCatching { Regex(assetRegex.trim(), RegexOption.IGNORE_CASE) }.exceptionOrNull()?.message
    }
    val canSave = selectedPkg.isNotBlank() && canonicalRepo != null && regexError == null

    val regexPresets = remember {
        listOf(
            "智能默认" to "",
            "arm64" to "arm64|aarch64",
            "universal" to "universal|all",
            "foss" to "foss",
            "release" to "release"
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when {
                    initial?.isSelfSource == true -> "编辑 Noctis 更新规则"
                    initial != null -> "编辑 GitHub 更新源"
                    else -> "添加 GitHub 更新源"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Target App selector (locked for built-in self source)
                if (initial?.isSelfSource == true) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AppIconImage(selectedPkg, selectedLabel.ifBlank { "Noctis" }, false, size = 34.dp)
                            Column {
                                Text("Noctis", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(selectedPkg, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = { showAppPicker = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (selectedPkg.isBlank()) {
                            Text("选择要追踪的已安装应用")
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AppIconImage(selectedPkg, selectedLabel.ifBlank { selectedPkg }, false, size = 24.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(selectedLabel.ifBlank { selectedPkg }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(selectedPkg, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text("更换", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                // 2. GitHub Repo URL / owner/repo
                OutlinedTextField(
                    value = repoText,
                    onValueChange = {
                        repoText = it
                        preview = null
                    },
                    label = { Text("GitHub 仓库（owner/repo 或完整链接）") },
                    placeholder = { Text("例如 mihonapp/mihon 或 https://github.com/...") },
                    singleLine = true,
                    enabled = initial?.isSelfSource != true,
                    isError = repoText.isNotBlank() && canonicalRepo == null,
                    supportingText = {
                        when {
                            repoText.isBlank() -> Text("默认直接解析 GitHub Release 网页，不消耗 API 限额")
                            canonicalRepo != null -> Text("已识别仓库：$canonicalRepo", color = ext.emerald)
                            else -> Text("格式无效，请输入 owner/repo 或 GitHub 仓库链接", color = ext.rose)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                // 3. Custom APK filename Regex + Smart presets
                OutlinedTextField(
                    value = assetRegex,
                    onValueChange = {
                        assetRegex = it
                        preview = null
                    },
                    label = { Text("APK 文件名匹配正则（可选，留空智能匹配）") },
                    placeholder = { Text("留空自动适配 ${Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"} / universal") },
                    singleLine = true,
                    isError = regexError != null,
                    leadingIcon = { Icon(Icons.Outlined.FilterAlt, null, modifier = Modifier.size(18.dp)) },
                    supportingText = {
                        if (regexError != null) {
                            Text("正则语法错误：$regexError", color = ext.rose)
                        } else {
                            Text("支持正则（不区分大小写），多匹配时自动按本机架构优选")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                NoctisUniformChipGrid(
                    items = regexPresets.map { (label, pattern) ->
                        UniformChipItem(
                            label = label,
                            selected = assetRegex.trim().equals(pattern, ignoreCase = true),
                            onClick = {
                                assetRegex = pattern
                                preview = null
                            }
                        )
                    },
                    columns = 3,
                    itemHeight = 32.dp,
                    spacing = 6.dp
                )

                // 4. Per-source options
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { autoInstall = !autoInstall }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("发现新版本自动静默安装", style = MaterialTheme.typography.bodyMedium)
                        Text("关闭则仅发通知提醒，不自动下载安装", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    }
                    Switch(checked = autoInstall, onCheckedChange = { autoInstall = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        includePrerelease = !includePrerelease
                        preview = null
                    }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("包含预发布版 (Pre-release)", style = MaterialTheme.typography.bodyMedium)
                        Text("开启后会追踪最新测试/Beta Release", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    }
                    Switch(checked = includePrerelease, onCheckedChange = {
                        includePrerelease = it
                        preview = null
                    })
                }

                // 5. Live Web Preview Test Button
                FilledTonalButton(
                    onClick = {
                        val repo = canonicalRepo ?: return@FilledTonalButton
                        previewing = true
                        preview = null
                        scope.launch {
                            preview = GithubAutoUpdateEngine.previewSource(
                                repoInput = repo,
                                includePrerelease = includePrerelease,
                                assetRegex = assetRegex.trim()
                            )
                            previewing = false
                        }
                    },
                    enabled = canonicalRepo != null && regexError == null && !previewing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (previewing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("正在直连 GitHub 页面试探...")
                    } else {
                        Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("试探最新 Release 并预览匹配 APK")
                    }
                }

                // Preview output card
                preview?.let { pv ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainerHigh,
                        border = BorderStroke(
                            0.8.dp,
                            if (pv.error.isBlank() && pv.match.matchedApk != null) ext.emerald.copy(alpha = 0.5f)
                            else ext.rose.copy(alpha = 0.5f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (pv.tagName.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "最新标签：${pv.tagName}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (pv.fetchMode.startsWith("web")) "网页免 API" else "API 回退",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.frost
                                    )
                                }
                            }
                            if (pv.error.isNotBlank()) {
                                Text(pv.error, style = MaterialTheme.typography.bodySmall, color = ext.rose)
                            } else if (pv.match.matchedApk != null) {
                                Text(
                                    text = "命中：${pv.match.matchedApk.name}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = ext.emerald,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = buildString {
                                        append(pv.match.reason)
                                        if (pv.match.matchedApk.sizeBytes > 0L) {
                                            append(" · ${String.format("%.1f MB", pv.match.matchedApk.sizeBytes / (1024f * 1024f))}")
                                        }
                                        if (pv.match.companionSha256 != null) {
                                            append(" · 含 SHA-256")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            if (pv.match.candidateApks.size > 1) {
                                Text(
                                    text = "该版本全部 APK (${pv.match.candidateApks.size})：",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                                pv.match.candidateApks.take(8).forEach { cand ->
                                    val isChosen = cand.name == pv.match.matchedApk?.name
                                    Text(
                                        text = "${if (isChosen) "✓ " else "• "}${cand.name}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = if (isChosen) ext.emerald else cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val repo = canonicalRepo ?: return@Button
                    val src = GithubUpdateSource(
                        id = initial?.id ?: UUID.randomUUID().toString(),
                        packageName = selectedPkg.trim(),
                        repo = repo,
                        enabled = initial?.enabled ?: true,
                        autoInstall = autoInstall,
                        includePrerelease = includePrerelease,
                        assetRegex = assetRegex.trim(),
                        displayName = selectedLabel.trim()
                    )
                    onSave(src)
                },
                enabled = canSave
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )

    if (showAppPicker) {
        GithubTargetAppPickerDialog(
            apps = installedApps,
            existingPackages = existingPackages,
            onDismiss = { showAppPicker = false },
            onPick = { app ->
                selectedPkg = app.userPkg.packageName
                selectedLabel = app.label
                showAppPicker = false
            }
        )
    }
}

@Composable
private fun GithubTargetAppPickerDialog(
    apps: List<ManagedAppInfo>,
    existingPackages: Set<String>,
    onDismiss: () -> Unit,
    onPick: (ManagedAppInfo) -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    val candidates = remember(apps, query, existingPackages) {
        val q = query.trim().lowercase(Locale.ROOT)
        apps.asSequence()
            .filter { it.userPkg.userId == 0 && !it.isSystem }
            .distinctBy { it.userPkg.packageName }
            .filter { app ->
                q.isEmpty() ||
                    app.label.lowercase(Locale.ROOT).contains(q) ||
                    app.userPkg.packageName.lowercase(Locale.ROOT).contains(q)
            }
            .sortedWith(compareBy<ManagedAppInfo> { it.userPkg.packageName in existingPackages }.thenBy { it.label.lowercase(Locale.ROOT) })
            .toList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择要自动更新的应用", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().height(420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NoctisSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "搜索应用名或包名"
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(candidates, key = { it.userPkg.packageName }) { app ->
                        val ver = remember(app.userPkg.packageName) {
                            GithubAutoUpdateEngine.getInstalledVersionLabel(context, app.userPkg.packageName)
                        }
                        val alreadyAdded = app.userPkg.packageName in existingPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPick(app) }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isDisabled || app.isSuspended, size = 34.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = "${app.userPkg.packageName}${ver?.let { " · v$it" } ?: ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (alreadyAdded) {
                                NoctisPillBadge(text = "已添加", tint = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

private fun formatTimestamp(ms: Long): String {
    if (ms <= 0L) return "从未"
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ms))
}

private fun formatShortTime(ms: Long): String {
    if (ms <= 0L) return ""
    return SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date(ms))
}
