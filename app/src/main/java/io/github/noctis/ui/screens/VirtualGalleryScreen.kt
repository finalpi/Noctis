package io.github.noctis.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import io.github.noctis.model.VirtualGalleryPolicy
import io.github.noctis.model.VirtualGalleryTempItem
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.VirtualGalleryShareActivity
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisInlineOptionRow
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSegmentedControl
import io.github.noctis.ui.theme.NoctisSwitchRow

/**
 * Global Virtual Gallery Screen (MediaProvider Hook):
 * - Default globally visible folders (e.g. Pictures/Screenshots, DCIM/Screenshots)
 * - Zero-copy temporary single/multi photo sharing (via Photo Picker or System Share menu)
 * - Global mode (isolate all 3rd-party apps except whitelist) or App-list mode
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VirtualGalleryScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val cfg = state.config

    var subTab by remember { mutableIntStateOf(0) } // 0 = 虚拟相册配置, 1 = 应用范围
    var ttlIdx by remember { mutableIntStateOf(1) } // 0=5m, 1=30m, 2=2h, 3=手动
    var showAddFolderDialog by remember { mutableStateOf(false) }
    var appQuery by remember { mutableStateOf("") }

    val ttlOptions = listOf(
        "5 分钟" to 5 * 60_000L,
        "30 分钟" to 30 * 60_000L,
        "2 小时" to 120 * 60_000L,
        "手动撤销" to 0L
    )

    val now = System.currentTimeMillis()
    val activeTempItems = remember(cfg.virtualGalleryTempItems, now) {
        cfg.virtualGalleryTempItems.filter { it.isActive(now) }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(20)
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val resolved = uris.mapNotNull { VirtualGalleryShareActivity.resolveUriToTempItem(context, it) }
        if (resolved.isNotEmpty()) {
            vm.addVirtualGalleryTempItems(resolved, ttlOptions[ttlIdx].second, ttlOptions[ttlIdx].first)
        }
    }

    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf(
                "虚拟相册配置",
                if (cfg.virtualGalleryGlobalMode) "豁免白名单 (${cfg.virtualGalleryWhitelistPkgs.size})"
                else "隔离名单 (${cfg.virtualGalleryTargetPkgs.size})"
            ),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (subTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Live MediaProvider Hook diagnostic card
                item(key = "vg_scope_hint") {
                    val mediaHookStatus = state.runtimeStatus?.hooks?.get("MediaProvider.virtualGallery")
                    val hookActive = !mediaHookStatus.isNullOrBlank() && mediaHookStatus.startsWith("OK")
                    NoctisCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
                        containerColor = if (hookActive) ext.emerald.copy(alpha = 0.10f)
                        else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        if (hookActive) Icons.Outlined.CheckCircle else Icons.Outlined.Info,
                                        null,
                                        tint = if (hookActive) ext.emerald else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        if (hookActive) "媒体存储 Hook 已激活" else "尚未检测到「媒体存储」Hook 注入",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (hookActive) ext.emerald else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                IconButton(
                                    onClick = { vm.refreshRuntimeStatusOnly() },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Outlined.Refresh, "刷新诊断状态", Modifier.size(17.dp))
                                }
                            }
                            if (hookActive && mediaHookStatus != null) {
                                Text(
                                    text = mediaHookStatus,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Text(
                                    "请打开 LSPosed → Noctis → 右上角菜单勾选「显示系统应用」→ 勾选「媒体存储」(com.android.providers.media.module 或 com.google.android.providers.media.module) → 重启手机即可全机生效。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Master settings card
                item(key = "vg_master") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        NoctisSwitchRow(
                            title = "启用全局虚拟相册",
                            subtitle = "拦截第三方应用的相册查询，仅展示下方允许的目录与临时放行的照片",
                            checked = cfg.virtualGalleryEnabled,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(virtualGalleryEnabled = v) } }
                        )
                        NoctisDivider(insetStart = 16.dp)
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("隔离范围", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                            NoctisInlineOptionRow(
                                options = listOf("全局所有第三方 App", "仅限勾选名单"),
                                selectedIndex = if (cfg.virtualGalleryGlobalMode) 0 else 1,
                                onSelect = { idx -> vm.updateConfig { it.copy(virtualGalleryGlobalMode = idx == 0) } }
                            )
                            Text(
                                if (cfg.virtualGalleryGlobalMode) "系统相册、相机、文件管理器自动豁免，可在「豁免白名单」中额外放行信任的应用。"
                                else "仅对在「隔离名单」中勾选的应用启用虚拟相册。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        NoctisDivider(insetStart = 16.dp)
                        NoctisSwitchRow(
                            title = "允许应用查看自己保存的照片",
                            subtitle = "避免应用内拍摄或下载图片后自己找不到",
                            checked = cfg.virtualGalleryAllowSelfOwned,
                            onCheckedChange = { v -> vm.updateConfig { it.copy(virtualGalleryAllowSelfOwned = v) } }
                        )
                    }
                }

                // Temporary shared photos (on-demand single/multi photo exposure)
                item(key = "vg_temp_header") {
                    NoctisSectionHeader("临时放行的照片 (${activeTempItems.size})")
                }

                item(key = "vg_temp_card") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "想给微信/小红书发某几张照片时，在此挑选或直接在系统相册点「分享 → 放行到 Noctis 虚拟相册」，零拷贝立即放行，到期自动收回。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            NoctisInlineOptionRow(
                                options = ttlOptions.map { it.first },
                                selectedIndex = ttlIdx,
                                onSelect = { ttlIdx = it }
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                        )
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1.4f)
                                ) {
                                    Icon(Icons.Outlined.AddPhotoAlternate, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("挑选照片临时放行", maxLines = 1)
                                }
                                if (activeTempItems.isNotEmpty()) {
                                    FilledTonalButton(
                                        onClick = { vm.clearVirtualGalleryTempItems() },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(0.75f)
                                    ) {
                                        Icon(Icons.Outlined.DeleteSweep, null, Modifier.size(17.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("清空", maxLines = 1)
                                    }
                                }
                            }

                            if (activeTempItems.isNotEmpty()) {
                                NoctisDivider()
                                activeTempItems.forEach { item ->
                                    TempPhotoRow(
                                        item = item,
                                        nowMs = now,
                                        onRemove = { vm.removeVirtualGalleryTempItem(item) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Default globally allowed folders
                item(key = "vg_folders_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "全局默认可见文件夹 (${cfg.virtualGalleryAllowedFolders.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        FilledTonalButton(
                            onClick = { showAddFolderDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("添加目录", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                item(key = "vg_folders_card") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "勾选的目录会始终显示在虚拟相册中（例如默认放行截图文件夹）。其他未勾选的相册全部隐藏。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                VirtualGalleryPolicy.COMMON_FOLDER_PRESETS.forEach { (folderPath, label) ->
                                    val selected = folderPath in cfg.virtualGalleryAllowedFolders
                                    FilterChip(
                                        selected = selected,
                                        onClick = { vm.toggleVirtualGalleryFolder(folderPath) },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                                // Show any user-added custom folders not in presets
                                val presetPaths = VirtualGalleryPolicy.COMMON_FOLDER_PRESETS.map { it.first }.toSet()
                                cfg.virtualGalleryAllowedFolders.filterNot { it in presetPaths }.sorted().forEach { customPath ->
                                    FilterChip(
                                        selected = true,
                                        onClick = { vm.toggleVirtualGalleryFolder(customPath) },
                                        label = { Text(customPath, style = MaterialTheme.typography.labelSmall) },
                                        trailingIcon = { Icon(Icons.Outlined.Close, null, Modifier.size(14.dp)) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Tab 1: Whitelist (Global mode) or Target list (App-list mode)
            val activeSet = if (cfg.virtualGalleryGlobalMode) cfg.virtualGalleryWhitelistPkgs else cfg.virtualGalleryTargetPkgs
            val pinned = remember(cfg.virtualGalleryGlobalMode) { activeSet }
            val filteredApps = remember(state.apps, appQuery, pinned) {
                val q = appQuery.trim().lowercase()
                state.apps
                    .filter { !it.isSystem || it.userPkg in pinned }
                    .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
                    .sortedWith(
                        compareByDescending<io.github.noctis.root.ManagedAppInfo> { it.userPkg in pinned }
                            .thenBy { it.label.lowercase() }
                    )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "vg_app_desc") {
                    Text(
                        if (cfg.virtualGalleryGlobalMode) {
                            "开启开关的应用将豁免虚拟相册限制（可访问完整相册）。系统相册、相机与文件管理器已默认内置豁免。"
                        } else {
                            "开启开关的应用将受到虚拟相册隔离（仅能看到允许文件夹与临时放行照片）。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
                item(key = "vg_app_search") {
                    NoctisSearchBar(
                        query = appQuery,
                        onQueryChange = { appQuery = it },
                        placeholder = "搜索应用…"
                    )
                }
                if (filteredApps.isEmpty()) {
                    item {
                        NoctisEmptyState(title = "无匹配应用", icon = Icons.Outlined.PhotoLibrary)
                    }
                }
                items(filteredApps, key = { it.userPkg.toKey() }) { app ->
                    val checked = app.userPkg in activeSet
                    NoctisCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
                        onClick = { vm.toggleVirtualGalleryApp(app.userPkg) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (app.userPkg.userId != 0) NoctisPillBadge("分身${app.userPkg.userId}", ext.amber)
                                }
                                Text(
                                    app.userPkg.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = checked,
                                onCheckedChange = { vm.toggleVirtualGalleryApp(app.userPkg) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddFolderDialog) {
        var folderInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddFolderDialog = false },
            title = { Text("添加允许可见的相册目录") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "输入相对于内部存储的路径（例如 Pictures/Telegram 或 DCIM/Share），无需以 /sdcard/ 开头。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = folderInput,
                        onValueChange = { folderInput = it },
                        label = { Text("相对路径") },
                        placeholder = { Text("Pictures/Screenshots") },
                        leadingIcon = { Icon(Icons.Outlined.Folder, null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val normalized = VirtualGalleryPolicy.normalizeFolderPath(folderInput)
                        if (normalized.isNotBlank()) {
                            vm.addVirtualGalleryFolder(normalized)
                        }
                        showAddFolderDialog = false
                    },
                    enabled = VirtualGalleryPolicy.normalizeFolderPath(folderInput).isNotBlank()
                ) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showAddFolderDialog = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun TempPhotoRow(
    item: VirtualGalleryTempItem,
    nowMs: Long,
    onRemove: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val ttlText = if (item.expiresAtMs <= 0L) {
        "手动撤销"
    } else {
        val remainMin = ((item.expiresAtMs - nowMs).coerceAtLeast(0L) / 60_000L) + 1L
        if (remainMin >= 60L) "剩 ${remainMin / 60}h${remainMin % 60}m" else "剩 ${remainMin} 分钟"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                item.displayName.ifBlank { "媒体 #${item.mediaId}" },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.path.isNotBlank()) {
                Text(
                    item.path,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        NoctisPillBadge(ttlText, ext.emerald)
        IconButton(onClick = onRemove) {
            Icon(Icons.Outlined.Close, "撤销放行", Modifier.size(18.dp))
        }
    }
}
