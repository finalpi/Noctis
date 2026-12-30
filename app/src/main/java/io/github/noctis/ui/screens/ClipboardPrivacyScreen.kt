package io.github.noctis.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPasteOff
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.model.ClipboardAuditRecord
import io.github.noctis.model.ClipboardPrivacyMode
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.UserPkg
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSegmentedControl
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.NoctisUniformChipGrid
import io.github.noctis.ui.theme.UniformChipItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CLIPBOARD_HELPER_HINTS = listOf(
    "unic", "clip", "sms", "otp", "code", "verif", "kdeconnect", "syncthing", "push", "keyboard", "ime", "inputmethod"
)

@Composable
fun ClipboardPrivacyScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val runtime = state.runtimeStatus
    val hookStatus = runtime?.hooks?.get("ClipboardService")
    val hookReady = hookStatus != null && hookStatus.startsWith("OK")
    val auditRecords = runtime?.clipboardRecords.orEmpty()

    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var listMode by rememberSaveable { mutableIntStateOf(0) } // 0 = whitelist, 1 = blockRead
    var query by remember { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }

    val appsByPkg = remember(state.apps) {
        state.apps.associateBy { it.userPkg }
    }

    val summaryLine = remember(cfg, runtime) {
        val blocked = runtime?.clipboardBlockedCount ?: 0
        val passed = runtime?.clipboardWhitelistPassCount ?: 0
        "白名单 ${cfg.clipboardWhitelistPkgs.size} · 禁读 ${cfg.clipboardBlockReadPkgs.size} · 放行 $passed / 已拦 $blocked"
    }

    Column(Modifier.fillMaxSize()) {
        // Master toggle header
        NoctisCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            cornerRadius = 18.dp
        ) {
            Column {
                NoctisSwitchRow(
                    title = "剪贴板隐私与白名单",
                    subtitle = summaryLine,
                    checked = cfg.clipboardGuardEnabled,
                    onCheckedChange = { enabled ->
                        vm.updateConfig { it.copy(clipboardGuardEnabled = enabled) }
                    }
                )
                if (cfg.clipboardGuardEnabled && !hookReady) {
                    NoctisDivider(Modifier.padding(horizontal = 14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (state.lspEngineActive) "新版本 ClipboardService Hook 需重启一次生效" else "需在 LSPosed 勾选「系统框架」并重启生效",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.amber,
                            modifier = Modifier.weight(1f)
                        )
                        NoctisPillBadge("待激活", ext.amber)
                    }
                }
            }
        }

        NoctisSegmentedControl(
            items = listOf(
                "策略与清理",
                "应用名单 (${cfg.clipboardWhitelistPkgs.size + cfg.clipboardBlockReadPkgs.size})",
                "审计 (${auditRecords.size})"
            ),
            selectedIndex = activeTab,
            onSelect = { activeTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )

        when (activeTab) {
            0 -> ClipboardPolicyTab(state = state, vm = vm, bottomInset = bottomInset)
            1 -> ClipboardAppListTab(
                state = state,
                vm = vm,
                listMode = listMode,
                onSelectListMode = { listMode = it },
                query = query,
                onQueryChange = { query = it },
                showSystem = showSystem,
                onToggleSystem = { showSystem = !showSystem },
                bottomInset = bottomInset
            )
            else -> ClipboardAuditTab(
                records = auditRecords,
                appsByPkg = appsByPkg,
                whitelist = cfg.clipboardWhitelistPkgs,
                blocklist = cfg.clipboardBlockReadPkgs,
                onAddWhitelist = { up ->
                    vm.updateConfig { c ->
                        c.copy(
                            clipboardWhitelistPkgs = c.clipboardWhitelistPkgs + up,
                            clipboardBlockReadPkgs = c.clipboardBlockReadPkgs - up
                        )
                    }
                },
                onAddBlocklist = { up ->
                    vm.updateConfig { c ->
                        c.copy(
                            clipboardBlockReadPkgs = c.clipboardBlockReadPkgs + up,
                            clipboardWhitelistPkgs = c.clipboardWhitelistPkgs - up
                        )
                    }
                },
                bottomInset = bottomInset
            )
        }
    }
}

@Composable
private fun ClipboardPolicyTab(
    state: MainUiState,
    vm: MainViewModel,
    bottomInset: androidx.compose.ui.unit.Dp
) {
    val cfg = state.config
    val ext = LocalNoctisColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomInset + 22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "privacy_mode") {
            NoctisSectionHeader("读取隐私策略")
            Spacer(Modifier.height(6.dp))
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NoctisUniformChipGrid(
                        items = ClipboardPrivacyMode.entries.map { mode ->
                            UniformChipItem(
                                label = mode.label,
                                selected = cfg.clipboardPrivacyMode == mode,
                                accent = if (mode == ClipboardPrivacyMode.STRICT_WHITELIST) ext.rose else null,
                                onClick = {
                                    vm.updateConfig { it.copy(clipboardPrivacyMode = mode) }
                                }
                            )
                        },
                        columns = 3
                    )
                    Text(
                        text = cfg.clipboardPrivacyMode.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "whitelist_caps") {
            NoctisSectionHeader("白名单底层放行")
            Spacer(Modifier.height(6.dp))
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column {
                    NoctisSwitchRow(
                        title = "允许白名单在锁屏读写与监听",
                        subtitle = "锁屏自动复制验证码 · 白名单应用后台/锁屏同步文字与图片",
                        checked = cfg.clipboardAllowLockscreenForWhitelist,
                        onCheckedChange = { v ->
                            vm.updateConfig { it.copy(clipboardAllowLockscreenForWhitelist = v) }
                        }
                    )
                    NoctisDivider(Modifier.padding(horizontal = 14.dp))
                    NoctisSwitchRow(
                        title = "新截图自动写入剪贴板",
                        subtitle = "截屏落盘后自动复制图片 URI 到系统剪贴板，供同步工具或任意应用粘贴",
                        checked = cfg.clipboardAutoCopyScreenshots,
                        onCheckedChange = { v ->
                            vm.updateConfig { it.copy(clipboardAutoCopyScreenshots = v) }
                        }
                    )
                    NoctisDivider(Modifier.padding(horizontal = 14.dp))
                    NoctisSwitchRow(
                        title = "隐藏白名单「已从剪贴板粘贴」提示",
                        subtitle = "拦截系统弹窗 Toast，避免后台同步频繁打扰",
                        checked = cfg.clipboardHideToastForWhitelist,
                        onCheckedChange = { v ->
                            vm.updateConfig { it.copy(clipboardHideToastForWhitelist = v) }
                        }
                    )
                    NoctisDivider(Modifier.padding(horizontal = 14.dp))
                    NoctisSwitchRow(
                        title = "记录剪贴板访问审计",
                        subtitle = "仅记录包名、动作与策略结果，绝不保存剪贴板明文",
                        checked = cfg.clipboardAuditEnabled,
                        onCheckedChange = { v ->
                            vm.updateConfig { it.copy(clipboardAuditEnabled = v) }
                        }
                    )
                }
            }
        }

        item(key = "auto_clear") {
            NoctisSectionHeader("定时自动清空")
            Spacer(Modifier.height(6.dp))
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "复制后延时清空",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        val copyPresets = listOf(
                            0 to "关闭",
                            30 to "30 秒",
                            60 to "60 秒",
                            120 to "2 分钟",
                            300 to "5 分钟"
                        )
                        NoctisUniformChipGrid(
                            items = copyPresets.map { (sec, label) ->
                                UniformChipItem(
                                    label = label,
                                    selected = cfg.clipboardAutoClearAfterCopySeconds == sec,
                                    onClick = {
                                        vm.updateConfig { it.copy(clipboardAutoClearAfterCopySeconds = sec) }
                                    }
                                )
                            },
                            columns = 5
                        )
                        Text(
                            text = "给白名单同步工具留出同步窗口后自动清空，若有新复制则自动顺延。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    NoctisDivider()

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "息屏 / 锁屏后自动清空",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "仅清理锁屏前旧内容，绝不误清锁屏新复制的验证码",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = cfg.clipboardClearOnScreenOffEnabled,
                                onCheckedChange = { v ->
                                    vm.updateConfig { it.copy(clipboardClearOnScreenOffEnabled = v) }
                                }
                            )
                        }
                        if (cfg.clipboardClearOnScreenOffEnabled) {
                            val offPresets = listOf(
                                0 to "立即",
                                15 to "15 秒",
                                30 to "30 秒",
                                60 to "60 秒"
                            )
                            NoctisUniformChipGrid(
                                items = offPresets.map { (sec, label) ->
                                    UniformChipItem(
                                        label = label,
                                        selected = cfg.clipboardClearOnScreenOffDelaySeconds == sec,
                                        onClick = {
                                            vm.updateConfig { it.copy(clipboardClearOnScreenOffDelaySeconds = sec) }
                                        }
                                    )
                                },
                                columns = 4
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClipboardAppListTab(
    state: MainUiState,
    vm: MainViewModel,
    listMode: Int,
    onSelectListMode: (Int) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    showSystem: Boolean,
    onToggleSystem: () -> Unit,
    bottomInset: androidx.compose.ui.unit.Dp
) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val isWhitelistMode = listMode == 0
    val activeSet = if (isWhitelistMode) cfg.clipboardWhitelistPkgs else cfg.clipboardBlockReadPkgs

    val filteredApps = remember(state.apps, activeSet, query, showSystem, isWhitelistMode) {
        val q = query.trim().lowercase()
        state.apps
            .asSequence()
            .filter { app ->
                !PolicyEngine.isProtectedCorePackage(app.userPkg.packageName) &&
                    (showSystem || !app.isSystem || app.userPkg in activeSet) &&
                    (q.isEmpty() ||
                        app.label.lowercase().contains(q) ||
                        app.userPkg.packageName.lowercase().contains(q))
            }
            .sortedWith(
                compareByDescending<ManagedAppInfo> { it.userPkg in activeSet }
                    .thenByDescending { app ->
                        isWhitelistMode && isLikelyClipboardHelper(app)
                    }
                    .thenBy { it.label.lowercase() }
            )
            .toList()
    }

    Column(Modifier.fillMaxSize()) {
        // Sub-selector: Whitelist vs Blocklist
        NoctisUniformChipGrid(
            items = listOf(
                UniformChipItem(
                    label = "白名单 · 后台/锁屏放行 (${cfg.clipboardWhitelistPkgs.size})",
                    selected = isWhitelistMode,
                    accent = ext.emerald,
                    onClick = { onSelectListMode(0) }
                ),
                UniformChipItem(
                    label = "禁止读取 (${cfg.clipboardBlockReadPkgs.size})",
                    selected = !isWhitelistMode,
                    accent = ext.rose,
                    onClick = { onSelectListMode(1) }
                )
            ),
            columns = 2,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        if (!isWhitelistMode && cfg.clipboardPrivacyMode == ClipboardPrivacyMode.STRICT_WHITELIST) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(
                    text = "当前为「严格仅白名单」模式，所有未加入白名单的非输入法应用均已被拦截。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NoctisSearchBar(
                query = query,
                onQueryChange = onQueryChange,
                placeholder = if (isWhitelistMode) "搜索同步工具、验证码助手、输入法…" else "搜索要禁止读取剪贴板的应用…",
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (showSystem) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                onClick = onToggleSystem
            ) {
                IconButton(onClick = onToggleSystem, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.FilterList,
                        contentDescription = if (showSystem) "隐藏系统应用" else "显示系统应用",
                        tint = if (showSystem) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomInset + 22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (filteredApps.isEmpty()) {
                item {
                    NoctisEmptyState(
                        title = "没有匹配的应用",
                        subtitle = if (!showSystem) "若要选择系统组件或输入法，可点搜索框右侧按钮显示系统应用" else "换个关键词试试",
                        icon = if (isWhitelistMode) Icons.Outlined.VerifiedUser else Icons.Outlined.ContentPasteOff
                    )
                }
            }
            items(filteredApps, key = { "${listMode}_${it.userPkg.toKey()}" }) { app ->
                val checked = app.userPkg in activeSet
                val inOpposite = if (isWhitelistMode) {
                    app.userPkg in cfg.clipboardBlockReadPkgs
                } else {
                    app.userPkg in cfg.clipboardWhitelistPkgs
                }
                val isSuggested = isWhitelistMode && !checked && isLikelyClipboardHelper(app)

                NoctisCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    containerColor = if (checked) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    onClick = {
                        vm.updateConfig { c ->
                            if (isWhitelistMode) {
                                val nextWhite = if (checked) c.clipboardWhitelistPkgs - app.userPkg else c.clipboardWhitelistPkgs + app.userPkg
                                val nextBlock = if (!checked) c.clipboardBlockReadPkgs - app.userPkg else c.clipboardBlockReadPkgs
                                c.copy(clipboardWhitelistPkgs = nextWhite, clipboardBlockReadPkgs = nextBlock)
                            } else {
                                val nextBlock = if (checked) c.clipboardBlockReadPkgs - app.userPkg else c.clipboardBlockReadPkgs + app.userPkg
                                val nextWhite = if (!checked) c.clipboardWhitelistPkgs - app.userPkg else c.clipboardWhitelistPkgs
                                c.copy(clipboardWhitelistPkgs = nextWhite, clipboardBlockReadPkgs = nextBlock)
                            }
                        }
                    }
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (app.userPkg.userId != 0) {
                                    NoctisPillBadge("U${app.userPkg.userId}", ext.frost)
                                }
                                if (isSuggested) {
                                    NoctisPillBadge("推荐", ext.emerald)
                                } else if (inOpposite) {
                                    NoctisPillBadge(
                                        if (isWhitelistMode) "已禁读" else "白名单",
                                        if (isWhitelistMode) ext.rose else ext.emerald
                                    )
                                }
                            }
                            Text(
                                text = app.userPkg.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(checked = checked, onCheckedChange = null)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClipboardAuditTab(
    records: List<ClipboardAuditRecord>,
    appsByPkg: Map<UserPkg, ManagedAppInfo>,
    whitelist: Set<UserPkg>,
    blocklist: Set<UserPkg>,
    onAddWhitelist: (UserPkg) -> Unit,
    onAddBlocklist: (UserPkg) -> Unit,
    bottomInset: androidx.compose.ui.unit.Dp
) {
    val ext = LocalNoctisColors.current
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 22.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (records.isEmpty()) {
            item {
                NoctisEmptyState(
                    title = "暂无剪贴板访问审计记录",
                    subtitle = "开启引擎并在 LSPosed 激活后，白名单放行、隐私拦截与自动清空记录会在此展示（绝不保存剪贴板内容）",
                    icon = Icons.Outlined.History
                )
            }
        }
        items(records, key = { "${it.timestampMs}_${it.userId}_${it.packageName}_${it.action}_${it.outcome}" }) { rec ->
            val target = UserPkg(rec.userId, rec.packageName)
            val app = appsByPkg[target] ?: appsByPkg[UserPkg(0, rec.packageName)]
            val displayLabel = app?.label ?: if (rec.packageName == PolicyEngine.SELF_PACKAGE) {
                if (rec.action == "auto_copy") "Noctis 截图自动复制" else "Noctis 自动清空"
            } else {
                rec.packageName
            }
            val (badgeText, badgeColor) = when (rec.outcome) {
                "whitelist_lock" -> "锁屏放行" to ext.emerald
                "whitelist_bg" -> "后台放行" to ext.frost
                "blocked_blacklist" -> "已拦·黑名单" to ext.rose
                "blocked_strict" -> "已拦·严格" to ext.rose
                "cleared_copy" -> "延时清空" to ext.amber
                "cleared_screen_off" -> "息屏清空" to ext.amber
                "screenshot_copied" -> "新截图" to ext.emerald
                else -> rec.outcome to MaterialTheme.colorScheme.primary
            }
            val actionLabel = when (rec.action) {
                "read" -> "读取"
                "write" -> "写入"
                "listen" -> "监听"
                "auto_clear" -> "清空"
                "auto_copy" -> "自动复制"
                else -> rec.action
            }
            val isSystemClear = rec.action == "auto_clear" || rec.action == "auto_copy" || rec.packageName == PolicyEngine.SELF_PACKAGE

            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIconImage(rec.packageName, displayLabel, app?.isFrozen == true, size = 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = displayLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            NoctisPillBadge("$actionLabel · $badgeText", badgeColor)
                        }
                        Text(
                            text = "${fmt.format(Date(rec.timestampMs))} · ${rec.packageName}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!isSystemClear) {
                        val isWhite = target in whitelist
                        val isBlock = target in blocklist
                        if (!isWhite && rec.outcome.startsWith("blocked")) {
                            TextButton(
                                onClick = { onAddWhitelist(target) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("加白", style = MaterialTheme.typography.labelMedium)
                            }
                        } else if (!isBlock && rec.outcome.startsWith("whitelist")) {
                            TextButton(
                                onClick = { onAddBlocklist(target) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("禁读", style = MaterialTheme.typography.labelMedium, color = ext.rose)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun isLikelyClipboardHelper(app: ManagedAppInfo): Boolean {
    val haystack = "${app.userPkg.packageName} ${app.label}".lowercase()
    return CLIPBOARD_HELPER_HINTS.any { haystack.contains(it) }
}
