package io.github.noctis.ui.screens

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import io.github.noctis.model.GithubAssetMatcher
import io.github.noctis.model.GithubAutoUpdateConfig
import io.github.noctis.model.GithubRepoParser
import io.github.noctis.model.GithubSourceRuntimeState
import io.github.noctis.model.GithubUpdateHistoryEntry
import io.github.noctis.model.GithubUpdateSource
import io.github.noctis.model.GithubUpdateStatus
import io.github.noctis.model.GithubVersionComparator
import io.github.noctis.model.GithubVersionCompareState
import io.github.noctis.model.KnownGithubRepos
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

@OptIn(ExperimentalMaterial3Api::class)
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

    var showStrategySheet by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var editingSource by remember { mutableStateOf<GithubUpdateSource?>(null) }

    LaunchedEffect(Unit) {
        vm.refreshGithubUpdaterStore()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp + bottomInset),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Clean Surface Hero: Auto-update toggle + compact policy chip + 2 main buttons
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            BreathingStatusDot(
                                active = scanProgress.running || (ghCfg.enabled && jobScheduled),
                                activeColor = if (scanProgress.running) ext.frost else ext.emerald
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (scanProgress.running) "正在扫描更新..." else "后台自动静默更新",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = buildString {
                                        append(if (ghCfg.wifiOnly) "仅 Wi-Fi" else "不限网络")
                                        append(" · 每 ${ghCfg.intervalHours}h")
                                        if (ghCfg.skipForeground) append(" · 跳过前台")
                                        if (store.lastFullScanAtMs > 0L) {
                                            append(" · ${formatShortTime(store.lastFullScanAtMs)}")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Switch(
                            checked = ghCfg.enabled,
                            onCheckedChange = { on -> vm.updateGithubAutoUpdate { it.copy(enabled = on) } }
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { vm.runGithubAutoUpdateAll() },
                            enabled = !scanProgress.running && enabledCount > 0,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (scanProgress.running) "扫描中..." else "立即扫描")
                        }
                        FilledTonalButton(
                            onClick = { showAddSheet = true },
                            enabled = !scanProgress.running,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("添加应用")
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.7.dp, ext.cardBorder),
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showStrategySheet = true }
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Outlined.Tune,
                                    contentDescription = "扫描策略",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. App Sources (front and center!)
        item(key = "gh_sources_hdr") {
            NoctisSectionHeader(
                title = "已追踪应用 (${effectiveSources.size})",
                trailingText = "网页免 API",
                onTrailingClick = { showStrategySheet = true }
            )
        }

        if (effectiveSources.isEmpty()) {
            item(key = "gh_sources_empty") {
                NoctisEmptyState(
                    title = "还没有添加追踪应用",
                    subtitle = "点上方「添加应用」，选手机里的开源 App 即可自动识别仓库并预览版本差异",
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
                GithubSourceCard(
                    source = source,
                    appLabel = label,
                    installedVersion = installedVer,
                    runtime = runtime,
                    busy = scanProgress.running,
                    onToggleEnabled = { enabled ->
                        vm.upsertGithubUpdateSource(source.copy(enabled = enabled), runImmediately = false)
                    },
                    onPrimaryAction = { forceInstall ->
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

        // 3. Compact Update History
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
                    store.history.take(12).forEachIndexed { idx, entry ->
                        if (idx > 0) NoctisDivider()
                        GithubHistoryRow(entry)
                    }
                }
            }
        }
    }

    // Strategy Settings Sheet (keeps main screen clean!)
    if (showStrategySheet) {
        GithubStrategyBottomSheet(
            config = ghCfg,
            onDismiss = { showStrategySheet = false },
            onUpdate = { transform -> vm.updateGithubAutoUpdate(transform) }
        )
    }

    // Unified Add App Flow Sheet (Step 1 Pick App -> Step 2 Repo + Version Diff Preview)
    if (showAddSheet) {
        GithubSourceFlowSheet(
            initial = null,
            installedApps = state.apps,
            existingPackages = effectiveSources.map { it.packageName }.toSet(),
            onDismiss = { showAddSheet = false },
            onSave = { source, runNow ->
                vm.upsertGithubUpdateSource(source, runImmediately = runNow)
                showAddSheet = false
            }
        )
    }

    // Unified Edit Source Sheet (opens straight to Step 2 with instant live version preview!)
    editingSource?.let { src ->
        GithubSourceFlowSheet(
            initial = src,
            installedApps = state.apps,
            existingPackages = effectiveSources.filter { it.id != src.id }.map { it.packageName }.toSet(),
            onDismiss = { editingSource = null },
            onSave = { updated, runNow ->
                vm.upsertGithubUpdateSource(updated, runImmediately = runNow)
                editingSource = null
            }
        )
    }
}

@Composable
private fun GithubSourceCard(
    source: GithubUpdateSource,
    appLabel: String,
    installedVersion: String?,
    runtime: GithubSourceRuntimeState?,
    busy: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onPrimaryAction: (forceInstall: Boolean) -> Unit,
    onEdit: () -> Unit,
    onOpenRelease: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme

    val targetTag = runtime?.lastTagName.orEmpty()
    val versionDiff = remember(installedVersion, targetTag) {
        if (targetTag.isNotBlank()) GithubVersionComparator.compare(installedVersion, targetTag) else null
    }
    val hasUpdateReady = runtime?.status == GithubUpdateStatus.UPDATE_AVAILABLE ||
        runtime?.status == GithubUpdateStatus.DEFERRED_FOREGROUND ||
        versionDiff?.state == GithubVersionCompareState.UPDATE_AVAILABLE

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
        GithubUpdateStatus.UPDATE_AVAILABLE -> "可更新"
        GithubUpdateStatus.DEFERRED_FOREGROUND -> "前台延后"
        GithubUpdateStatus.BLOCKED_PREVENT_UPDATE -> "阻止更新"
        GithubUpdateStatus.SIGNATURE_MISMATCH -> "签名不一致"
        GithubUpdateStatus.NOT_INSTALLED -> "未安装"
        GithubUpdateStatus.ERROR -> "检查异常"
        else -> "待检查"
    }

    NoctisCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !busy, onClick = onEdit)
                .padding(14.dp),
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
                        if (!source.autoInstall) {
                            NoctisPillBadge(text = "仅通知", tint = ext.amber)
                        }
                    }
                    Text(
                        text = source.repo,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(checked = source.enabled, onCheckedChange = onToggleEnabled)
            }

            // Crisp Version Comparison Strip: Current -> Target
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = cs.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = installedVersion?.let { "v${GithubVersionComparator.normalize(it).ifBlank { it }}" } ?: "未安装",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (targetTag.isNotBlank()) targetTag else "未检测",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (hasUpdateReady) ext.frost else cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    NoctisPillBadge(text = statusLabel, tint = statusTint)
                }
            }

            if (runtime != null && runtime.statusMessage.isNotBlank() &&
                (runtime.status == GithubUpdateStatus.ERROR ||
                    runtime.status == GithubUpdateStatus.SIGNATURE_MISMATCH ||
                    runtime.status == GithubUpdateStatus.DEFERRED_FOREGROUND ||
                    runtime.status == GithubUpdateStatus.BLOCKED_PREVENT_UPDATE)
            ) {
                Text(
                    text = runtime.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (runtime.status == GithubUpdateStatus.ERROR || runtime.status == GithubUpdateStatus.SIGNATURE_MISMATCH) {
                        ext.rose
                    } else ext.amber,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (runtime != null && runtime.lastAssetName.isNotBlank()) {
                Text(
                    text = buildString {
                        append(runtime.lastAssetName)
                        if (source.assetRegex.isNotBlank()) append(" · 自定义正则")
                        if (runtime.lastCheckedAtMs > 0L) {
                            append(" · ${formatShortTime(runtime.lastCheckedAtMs)}")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { onPrimaryAction(hasUpdateReady) },
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        if (hasUpdateReady) Icons.Outlined.CloudDownload else Icons.Outlined.PlayArrow,
                        null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (hasUpdateReady) "立即静默更新" else "检查更新",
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
                    Text("配置", style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onOpenRelease, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, "打开 GitHub", modifier = Modifier.size(17.dp))
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete, enabled = !busy, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.DeleteOutline, "删除", tint = ext.rose, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GithubStrategyBottomSheet(
    config: GithubAutoUpdateConfig,
    onDismiss: () -> Unit,
    onUpdate: ((GithubAutoUpdateConfig) -> GithubAutoUpdateConfig) -> Unit
) {
    val ext = LocalNoctisColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "自动扫描与静默策略",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            NoctisCard {
                NoctisSwitchRow(
                    title = "仅 Wi-Fi / 非计费网络",
                    subtitle = "关闭后移动数据也会执行后台扫描与静默下载",
                    checked = config.wifiOnly,
                    icon = Icons.Outlined.Wifi,
                    iconTint = ext.frost,
                    onCheckedChange = { on -> onUpdate { it.copy(wifiOnly = on) } }
                )
                NoctisDivider()
                NoctisSwitchRow(
                    title = "跳过前台正在使用的应用",
                    subtitle = "避免看一半突然被更新重启闪退",
                    checked = config.skipForeground,
                    icon = Icons.Outlined.Shield,
                    iconTint = ext.amber,
                    onCheckedChange = { on -> onUpdate { it.copy(skipForeground = on) } }
                )
                NoctisDivider()
                NoctisSwitchRow(
                    title = "更新后保持原冻结状态",
                    subtitle = "已冻结应用静默更新后自动维持冻结",
                    checked = config.preserveFreezeState,
                    icon = Icons.Outlined.Security,
                    iconTint = ext.emerald,
                    onCheckedChange = { on -> onUpdate { it.copy(preserveFreezeState = on) } }
                )
                NoctisDivider()
                NoctisSwitchRow(
                    title = "接入 Noctis 自身更新",
                    subtitle = "将 finalpi/Noctis 纳入同一自动更新队列",
                    checked = config.includeSelfUpdate,
                    icon = Icons.Outlined.SystemUpdateAlt,
                    iconTint = MaterialTheme.colorScheme.primary,
                    onCheckedChange = { on -> onUpdate { it.copy(includeSelfUpdate = on) } }
                )
                NoctisDivider()
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.Schedule, null, tint = ext.frost, modifier = Modifier.size(16.dp))
                        Text("自动扫描周期", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                    NoctisUniformChipGrid(
                        items = GithubAutoUpdateConfig.ALLOWED_INTERVAL_HOURS.map { hours ->
                            UniformChipItem(
                                label = "${hours} 小时",
                                selected = config.intervalHours == hours,
                                onClick = { onUpdate { it.copy(intervalHours = hours) } }
                            )
                        },
                        columns = 4
                    )
                }
            }
        }
    }
}

private enum class SourceFlowStep { PICK_APP, CONFIGURE }

/**
 * Simplified 2-step progressive-disclosure BottomSheet:
 * - Step 1 (Add mode): Single flat app list with auto-recognized open-source badges; 1 tap moves to Step 2.
 * - Step 2: 1 Repo input + instant visual "当前版本 → 目标版本" comparison preview card;
 *   all advanced options (regex, pre-release, notify-only) stay tucked cleanly in a collapsible accordion!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GithubSourceFlowSheet(
    initial: GithubUpdateSource?,
    installedApps: List<ManagedAppInfo>,
    existingPackages: Set<String>,
    onDismiss: () -> Unit,
    onSave: (source: GithubUpdateSource, runImmediately: Boolean) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var step by remember {
        mutableStateOf(if (initial == null) SourceFlowStep.PICK_APP else SourceFlowStep.CONFIGURE)
    }
    var selectedPkg by remember { mutableStateOf(initial?.packageName.orEmpty()) }
    var selectedLabel by remember {
        mutableStateOf(initial?.let { GithubAutoUpdateEngine.resolveAppLabel(context, it) }.orEmpty())
    }
    var repoText by remember { mutableStateOf(initial?.repo.orEmpty()) }
    var assetRegex by remember { mutableStateOf(initial?.assetRegex.orEmpty()) }
    var autoInstall by remember { mutableStateOf(initial?.autoInstall ?: true) }
    var includePrerelease by remember { mutableStateOf(initial?.includePrerelease ?: false) }

    var showAdvanced by remember {
        mutableStateOf(
            initial != null && (initial.assetRegex.isNotBlank() || initial.includePrerelease || !initial.autoInstall)
        )
    }
    var showCandidatePicker by remember { mutableStateOf(false) }

    var previewing by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<GithubSourcePreview?>(null) }

    // Detect clipboard GitHub URL once on sheet open for 1-tap paste
    val clipboardRepo = remember {
        runCatching {
            val cm = context.getSystemService(ClipboardManager::class.java)
            val txt = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            if (txt.contains("github.com", ignoreCase = true)) GithubRepoParser.normalize(txt) else null
        }.getOrNull()
    }

    val installedVer = remember(selectedPkg) {
        if (selectedPkg.isBlank()) null
        else GithubAutoUpdateEngine.getInstalledVersionLabel(context, selectedPkg)
    }
    val canonicalRepo = remember(repoText) { GithubRepoParser.normalize(repoText) }
    val regexError = remember(assetRegex) {
        if (assetRegex.isBlank()) null
        else runCatching { Regex(assetRegex.trim(), RegexOption.IGNORE_CASE) }.exceptionOrNull()?.message
    }

    // Recompute APK match instantaneously in memory whenever regex changes on already-fetched assets!
    val liveMatch = remember(preview, assetRegex) {
        val pv = preview ?: return@remember null
        if (pv.allAssets.isEmpty()) pv.match
        else GithubAssetMatcher.selectBestApk(
            assets = pv.allAssets,
            deviceAbis = Build.SUPPORTED_ABIS.toList(),
            customRegex = assetRegex.trim()
        )
    }

    val versionComparison = remember(installedVer, preview?.tagName) {
        val tag = preview?.tagName.orEmpty()
        if (tag.isBlank()) null else GithubVersionComparator.compare(installedVer, tag)
    }

    fun triggerProbe(repoOverride: String? = null, prereleaseOverride: Boolean? = null) {
        val targetRepo = GithubRepoParser.normalize(repoOverride ?: repoText) ?: return
        val pre = prereleaseOverride ?: includePrerelease
        previewing = true
        preview = null
        scope.launch {
            preview = GithubAutoUpdateEngine.previewSource(
                repoInput = targetRepo,
                includePrerelease = pre,
                assetRegex = assetRegex.trim()
            )
            previewing = false
        }
    }

    // Auto-probe when opening an existing source in edit mode!
    LaunchedEffect(initial?.id) {
        if (initial != null && canonicalRepo != null) {
            triggerProbe(canonicalRepo, includePrerelease)
        }
    }

    val canSave = selectedPkg.isNotBlank() && canonicalRepo != null && regexError == null
    val canSaveAndUpdate = canSave && autoInstall && liveMatch?.matchedApk != null &&
        (versionComparison?.state == GithubVersionCompareState.UPDATE_AVAILABLE ||
            versionComparison?.state == GithubVersionCompareState.NON_SEMVER_TAG)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "gh_source_flow",
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
        ) { currentStep ->
            when (currentStep) {
                SourceFlowStep.PICK_APP -> {
                    PickInstalledAppStep(
                        apps = installedApps,
                        existingPackages = existingPackages,
                        onPick = { app ->
                            selectedPkg = app.userPkg.packageName
                            selectedLabel = app.label
                            val suggested = KnownGithubRepos.suggestForPackage(app.userPkg.packageName)
                            if (suggested != null) {
                                repoText = suggested
                                step = SourceFlowStep.CONFIGURE
                                triggerProbe(suggested, false)
                            } else {
                                repoText = ""
                                preview = null
                                step = SourceFlowStep.CONFIGURE
                            }
                        }
                    )
                }

                SourceFlowStep.CONFIGURE -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 620.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Selected App Header Strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AppIconImage(selectedPkg, selectedLabel.ifBlank { selectedPkg }, false, size = 40.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = selectedLabel.ifBlank { selectedPkg },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(selectedPkg)
                                        installedVer?.let { append(" · 当前 v${GithubVersionComparator.normalize(it).ifBlank { it }}") }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (initial == null) {
                                TextButton(
                                    onClick = { step = SourceFlowStep.PICK_APP },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Icon(Icons.Outlined.SwapHoriz, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("换应用")
                                }
                            }
                        }

                        // Surface Input: Single clean GitHub Repo field + Detect button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = repoText,
                                onValueChange = {
                                    repoText = it
                                    if (preview?.repo != GithubRepoParser.normalize(it)) preview = null
                                },
                                label = { Text("GitHub 仓库") },
                                placeholder = { Text("owner/repo 或粘贴链接") },
                                singleLine = true,
                                enabled = initial?.isSelfSource != true,
                                isError = repoText.isNotBlank() && canonicalRepo == null,
                                supportingText = {
                                    if (repoText.isNotBlank() && canonicalRepo == null) {
                                        Text("请输入 owner/repo 或 github.com 链接", color = ext.rose)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = { triggerProbe() },
                                enabled = canonicalRepo != null && !previewing,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.padding(top = 6.dp).height(52.dp)
                            ) {
                                if (previewing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("检测")
                                }
                            }
                        }

                        // 1-tap Clipboard Suggestion if a GitHub URL is sitting on the clipboard!
                        if (initial?.isSelfSource != true &&
                            clipboardRepo != null &&
                            !clipboardRepo.equals(canonicalRepo, ignoreCase = true)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ext.frost.copy(alpha = 0.12f),
                                border = BorderStroke(0.7.dp, ext.frost.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        repoText = clipboardRepo
                                        triggerProbe(clipboardRepo, includePrerelease)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentPaste, null, tint = ext.frost, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = "一键填入剪贴板仓库：$clipboardRepo",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.frost
                                    )
                                }
                            }
                        }

                        // Live Visual "当前版本 → 目标版本" Preview Card
                        if (previewing) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = "正在直连 GitHub 网页拉取最新版本信息...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                            }
                        } else if (preview != null) {
                            val pv = preview!!
                            val effectiveError = liveMatch?.error?.takeIf { it.isNotBlank() } ?: pv.error
                            val matchedApk = liveMatch?.matchedApk
                            val diff = versionComparison
                            val accent = when {
                                effectiveError.isNotBlank() -> ext.rose
                                diff?.state == GithubVersionCompareState.UPDATE_AVAILABLE -> ext.frost
                                diff?.state == GithubVersionCompareState.UP_TO_DATE -> ext.emerald
                                else -> cs.primary
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerHigh,
                                border = BorderStroke(0.9.dp, accent.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (diff != null) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column {
                                                Text("当前版本", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                                Text(
                                                    text = if (diff.currentVersion == "未安装") "未安装" else "v${diff.currentVersion}",
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        fontFeatureSettings = "tnum"
                                                    )
                                                )
                                            }
                                            Icon(
                                                Icons.AutoMirrored.Outlined.ArrowForward,
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text("目标版本", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                                Text(
                                                    text = diff.targetTag.ifBlank { "未知" },
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        fontFeatureSettings = "tnum"
                                                    ),
                                                    color = accent
                                                )
                                            }
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            NoctisPillBadge(text = diff.badgeText, tint = accent)
                                            NoctisPillBadge(
                                                text = if (pv.fetchMode.startsWith("web")) "网页免 API" else "API 回退",
                                                tint = cs.onSurfaceVariant
                                            )
                                        }
                                    }

                                    if (effectiveError.isNotBlank()) {
                                        Text(
                                            text = effectiveError,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.rose
                                        )
                                    } else if (matchedApk != null) {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "匹配安装包：${matchedApk.name}",
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = ext.emerald,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = buildString {
                                                    append(liveMatch.reason)
                                                    if (matchedApk.sizeBytes > 0L) {
                                                        append(" · ${String.format("%.1f MB", matchedApk.sizeBytes / (1024f * 1024f))}")
                                                    }
                                                    if (liveMatch.companionSha256 != null) append(" · 含 SHA-256")
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant
                                            )
                                        }
                                    }

                                    val cands = liveMatch?.candidateApks.orEmpty()
                                    if (cands.size > 1) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { showCandidatePicker = !showCandidatePicker }
                                                .padding(vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "该版本共 ${cands.size} 个 APK，点选可直接生成匹配规则",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ext.frost
                                            )
                                            Icon(
                                                if (showCandidatePicker) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                                null,
                                                tint = ext.frost,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        AnimatedVisibility(visible = showCandidatePicker) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                cands.take(10).forEach { cand ->
                                                    val isChosen = cand.name == matchedApk?.name
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = if (isChosen) ext.emerald.copy(alpha = 0.14f) else cs.surfaceContainer,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .clickable {
                                                                assetRegex = GithubAssetMatcher.suggestRegexForAsset(cand.name)
                                                                showAdvanced = true
                                                            }
                                                    ) {
                                                        Text(
                                                            text = "${if (isChosen) "✓ " else "  "}${cand.name}",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                            color = if (isChosen) ext.emerald else cs.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Collapsed Advanced Options Accordion (Power tucked cleanly below surface!)
                        NoctisCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showAdvanced = !showAdvanced }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "高级选项",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = buildString {
                                            append(if (assetRegex.isBlank()) "智能匹配架构" else "正则：$assetRegex")
                                            append(" · ")
                                            append(if (autoInstall) "自动静默安装" else "仅通知")
                                            if (includePrerelease) append(" · 含预发布")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    if (showAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = null,
                                    tint = cs.onSurfaceVariant
                                )
                            }

                            AnimatedVisibility(visible = showAdvanced) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    NoctisDivider()
                                    OutlinedTextField(
                                        value = assetRegex,
                                        onValueChange = { assetRegex = it },
                                        label = { Text("APK 文件名匹配正则（留空自动匹配）") },
                                        placeholder = { Text("例如 foss 或 arm64.*release") },
                                        singleLine = true,
                                        isError = regexError != null,
                                        leadingIcon = { Icon(Icons.Outlined.FilterAlt, null, modifier = Modifier.size(18.dp)) },
                                        supportingText = {
                                            if (regexError != null) {
                                                Text("正则语法错误：$regexError", color = ext.rose)
                                            } else {
                                                Text("修改后上方匹配预览会即时刷新，无需重新联网")
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    NoctisUniformChipGrid(
                                        items = listOf(
                                            "智能默认" to "",
                                            "arm64" to "arm64|aarch64",
                                            "universal" to "universal|all",
                                            "foss" to "foss"
                                        ).map { (lbl, pat) ->
                                            UniformChipItem(
                                                label = lbl,
                                                selected = assetRegex.trim().equals(pat, ignoreCase = true),
                                                onClick = { assetRegex = pat }
                                            )
                                        },
                                        columns = 4,
                                        itemHeight = 32.dp,
                                        spacing = 6.dp
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { autoInstall = !autoInstall }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("自动静默安装", style = MaterialTheme.typography.bodyMedium)
                                            Text("关闭后仅发现新版本时发通知", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                        }
                                        Switch(checked = autoInstall, onCheckedChange = { autoInstall = it })
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val next = !includePrerelease
                                                includePrerelease = next
                                                if (canonicalRepo != null) triggerProbe(canonicalRepo, next)
                                            }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("包含预发布版 (Pre-release)", style = MaterialTheme.typography.bodyMedium)
                                            Text("追踪最新测试/Beta Release", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                        }
                                        Switch(
                                            checked = includePrerelease,
                                            onCheckedChange = { next ->
                                                includePrerelease = next
                                                if (canonicalRepo != null) triggerProbe(canonicalRepo, next)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Bottom CTA row: Save, or Save & Update Now when an update is already available!
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (canSaveAndUpdate) {
                                OutlinedButton(
                                    onClick = {
                                        val repo = canonicalRepo ?: return@OutlinedButton
                                        onSave(
                                            GithubUpdateSource(
                                                id = initial?.id ?: UUID.randomUUID().toString(),
                                                packageName = selectedPkg.trim(),
                                                repo = repo,
                                                enabled = initial?.enabled ?: true,
                                                autoInstall = autoInstall,
                                                includePrerelease = includePrerelease,
                                                assetRegex = assetRegex.trim(),
                                                displayName = selectedLabel.trim()
                                            ),
                                            false
                                        )
                                    },
                                    modifier = Modifier.weight(0.42f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("仅保存")
                                }
                                Button(
                                    onClick = {
                                        val repo = canonicalRepo ?: return@Button
                                        onSave(
                                            GithubUpdateSource(
                                                id = initial?.id ?: UUID.randomUUID().toString(),
                                                packageName = selectedPkg.trim(),
                                                repo = repo,
                                                enabled = initial?.enabled ?: true,
                                                autoInstall = autoInstall,
                                                includePrerelease = includePrerelease,
                                                assetRegex = assetRegex.trim(),
                                                displayName = selectedLabel.trim()
                                            ),
                                            true
                                        )
                                    },
                                    modifier = Modifier.weight(0.58f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Outlined.CloudDownload, null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("保存并静默更新")
                                }
                            } else {
                                Button(
                                    onClick = {
                                        val repo = canonicalRepo ?: return@Button
                                        onSave(
                                            GithubUpdateSource(
                                                id = initial?.id ?: UUID.randomUUID().toString(),
                                                packageName = selectedPkg.trim(),
                                                repo = repo,
                                                enabled = initial?.enabled ?: true,
                                                autoInstall = autoInstall,
                                                includePrerelease = includePrerelease,
                                                assetRegex = assetRegex.trim(),
                                                displayName = selectedLabel.trim()
                                            ),
                                            false
                                        )
                                    },
                                    enabled = canSave,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("保存更新源")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickInstalledAppStep(
    apps: List<ManagedAppInfo>,
    existingPackages: Set<String>,
    onPick: (ManagedAppInfo) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }

    val candidates = remember(apps, query, existingPackages) {
        val q = query.trim().lowercase(Locale.ROOT)
        apps.asSequence()
            .filter { it.userPkg.userId == 0 && !it.isSystem }
            .distinctBy { it.userPkg.packageName }
            .filter { app ->
                val knownRepo = KnownGithubRepos.suggestForPackage(app.userPkg.packageName).orEmpty()
                q.isEmpty() ||
                    app.label.lowercase(Locale.ROOT).contains(q) ||
                    app.userPkg.packageName.lowercase(Locale.ROOT).contains(q) ||
                    knownRepo.lowercase(Locale.ROOT).contains(q)
            }
            .sortedWith(
                compareBy<ManagedAppInfo> { it.userPkg.packageName in existingPackages }
                    .thenBy { KnownGithubRepos.suggestForPackage(it.userPkg.packageName) == null }
                    .thenBy { it.label.lowercase(Locale.ROOT) }
            )
            .toList()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(520.dp)
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "选择要追踪的应用",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "已识别的常见开源应用点击即自动填入仓库并预览版本差异",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )
        }
        NoctisSearchBar(
            query = query,
            onQueryChange = { query = it },
            placeholder = "搜索应用名、包名或仓库"
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(candidates, key = { it.userPkg.packageName }) { app ->
                val knownRepo = remember(app.userPkg.packageName) {
                    KnownGithubRepos.suggestForPackage(app.userPkg.packageName)
                }
                val ver = remember(app.userPkg.packageName) {
                    GithubAutoUpdateEngine.getInstalledVersionLabel(context, app.userPkg.packageName)
                }
                val alreadyAdded = app.userPkg.packageName in existingPackages
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPick(app) }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppIconImage(app.userPkg.packageName, app.label, app.isDisabled || app.isSuspended, size = 38.dp)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = knownRepo?.let { "$it${ver?.let { v -> " · v${GithubVersionComparator.normalize(v).ifBlank { v }}" } ?: ""}" }
                                ?: "${app.userPkg.packageName}${ver?.let { v -> " · v${GithubVersionComparator.normalize(v).ifBlank { v }}" } ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    when {
                        alreadyAdded -> NoctisPillBadge(text = "已添加", tint = cs.onSurfaceVariant)
                        knownRepo != null -> NoctisPillBadge(text = "一键识别", tint = ext.emerald)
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
            modifier = Modifier.size(19.dp)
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

private fun formatShortTime(ms: Long): String {
    if (ms <= 0L) return ""
    return SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date(ms))
}
