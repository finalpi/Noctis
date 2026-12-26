package io.github.noctis.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.noctis.model.VirtualGalleryPolicy
import io.github.noctis.model.VirtualGalleryTempItem
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.VirtualGalleryMediaHelper
import io.github.noctis.ui.VirtualGalleryPreviewItem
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
 * - Tab 0 (照片预览): Visual 3-column thumbnail browser of temporary shared photos + allowed-folder photos,
 *   plus 1-tap "临时放行照片" and "固定桌面快捷方式".
 * - Tab 1 (规则配置): Live MediaProvider Hook diagnostic card, master toggles, and allowed folders.
 * - Tab 2 (白名单/隔离名单): Per-app scope selector.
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

    var subTab by remember { mutableIntStateOf(0) } // 0 = 照片预览, 1 = 规则配置, 2 = 应用范围
    var ttlIdx by remember { mutableIntStateOf(1) } // 0=5m, 1=30m, 2=2h, 3=手动
    var showAddFolderDialog by remember { mutableStateOf(false) }
    var appQuery by remember { mutableStateOf("") }
    var previewLightbox by remember { mutableStateOf<VirtualGalleryPreviewItem?>(null) }
    var folderMediaRefreshSeq by remember { mutableIntStateOf(0) }
    var folderPhotos by remember { mutableStateOf<List<VirtualGalleryPreviewItem>>(emptyList()) }

    val requiredMediaPerms = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    var hasMediaPerm by remember {
        mutableStateOf(
            requiredMediaPerms.any {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }
    val mediaPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasMediaPerm = result.values.any { it }
        if (hasMediaPerm) folderMediaRefreshSeq++
    }

    LaunchedEffect(Unit) {
        vm.pruneExpiredVirtualGalleryTempItems()
    }

    LaunchedEffect(hasMediaPerm, cfg.virtualGalleryAllowedFolders, folderMediaRefreshSeq, cfg.virtualGalleryTempItems.size) {
        folderPhotos = if (hasMediaPerm) {
            VirtualGalleryMediaHelper.queryAllowedFolderMedia(context, cfg.virtualGalleryAllowedFolders, limit = 90)
        } else emptyList()
    }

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

    // Use OpenMultipleDocuments so Android returns real MediaStore IDs (image:12345), real filenames,
    // and persistable URI read grants for instant thumbnail rendering!
    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        val resolved = uris.mapNotNull { VirtualGalleryShareActivity.resolveUriToTempItem(context, it) }
        if (resolved.isNotEmpty()) {
            vm.addVirtualGalleryTempItems(resolved, ttlOptions[ttlIdx].second, ttlOptions[ttlIdx].first)
        }
    }

    val tempPreviewItems = remember(activeTempItems, now) {
        activeTempItems.mapNotNull { item ->
            val uri = VirtualGalleryMediaHelper.resolveBestUriForTemp(item) ?: return@mapNotNull null
            val ttlText = if (item.expiresAtMs <= 0L) {
                "手动撤销"
            } else {
                val remainMin = ((item.expiresAtMs - now).coerceAtLeast(0L) / 60_000L) + 1L
                if (remainMin >= 60L) "剩${remainMin / 60}h${remainMin % 60}m" else "剩${remainMin}分"
            }
            val modeTag = when (item.mirrorMode) {
                "ln" -> "ln · "
                "mirror" -> "映射 · "
                else -> ""
            }
            val isVid = item.displayName.endsWith(".mp4", true) ||
                item.displayName.endsWith(".mkv", true) ||
                item.displayName.endsWith(".mov", true)
            VirtualGalleryPreviewItem(
                key = "temp_${item.mediaId}_${item.displayName}_${item.mirrorPath}",
                contentUri = uri,
                displayName = item.displayName.ifBlank { "媒体 #${item.mediaId}" },
                subtitle = "$modeTag$ttlText",
                isVideo = isVid,
                tempItem = item
            )
        }
    }

    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf(
                "照片预览",
                "规则配置",
                if (cfg.virtualGalleryGlobalMode) "白名单 (${cfg.virtualGalleryWhitelistPkgs.size})"
                else "隔离 (${cfg.virtualGalleryTargetPkgs.size})"
            ),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        when (subTab) {
            0 -> {
                // --- Tab 0: Visual Photo Gallery Preview + Shortcut + Temp Sharing ---
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomInset + 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "vg_quick_actions") {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { photoPickerLauncher.launch(arrayOf("image/*", "video/*")) },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1.35f)
                                    ) {
                                        Icon(Icons.Outlined.AddPhotoAlternate, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("临时放行照片", maxLines = 1)
                                    }
                                    FilledTonalButton(
                                        onClick = { vm.pinVirtualGalleryShortcut() },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(0.95f)
                                    ) {
                                        Icon(Icons.Outlined.PushPin, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("固定桌面", maxLines = 1)
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (!hasMediaPerm) {
                                            mediaPermLauncher.launch(requiredMediaPerms)
                                        } else {
                                            vm.syncScreenshotsToVirtualAlbum()
                                            folderMediaRefreshSeq++
                                        }
                                    },
                                    enabled = !state.busy,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("同步截图到「NoctisShare」合集相册", maxLines = 1)
                                }
                                NoctisInlineOptionRow(
                                    options = ttlOptions.map { it.first },
                                    selectedIndex = ttlIdx,
                                    onSelect = { ttlIdx = it }
                                )
                                Text(
                                    text = "推荐：在 Android 14–17 系统权限里把微信/TG 设为「仅允许访问选定的照片」，系统原生 100% 隐藏相机私密图，Noctis 会自动放行截图目录与 NoctisShare 合集（新截图自动出现，无需反复手选）。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Section A: Temporarily Shared Photos (visual grid)
                    item(key = "vg_temp_sec_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "临时放行的照片 (${tempPreviewItems.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (tempPreviewItems.isNotEmpty()) {
                                TextButton(
                                    onClick = { vm.clearVirtualGalleryTempItems() },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Icon(Icons.Outlined.DeleteSweep, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("清空全部", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    if (tempPreviewItems.isEmpty()) {
                        item(key = "vg_temp_empty") {
                            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                                Text(
                                    "暂无临时放行照片。点击上方「临时放行照片」或在系统相册点「分享 → 放行到 Noctis 虚拟相册」，将自动通过硬链接 ln（Root 零占用）或临时镜像映射到独立相册「NoctisShare」，微信/TG 打开相册即可直接选择，撤销或到期后自动清除映射、绝不动原图。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        val tempRows = tempPreviewItems.chunked(3)
                        items(tempRows, key = { row -> "trow_${row.first().key}" }) { rowItems ->
                            PhotoThumbnailGridRow(
                                items = rowItems,
                                onItemClick = { previewLightbox = it },
                                onRemoveTemp = { it.tempItem?.let(vm::removeVirtualGalleryTempItem) }
                            )
                        }
                    }

                    // Section B: Allowed Default Folder Photos (e.g. Screenshots!)
                    item(key = "vg_folder_sec_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "默认可见目录照片 (${folderPhotos.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (hasMediaPerm) {
                                IconButton(
                                    onClick = { folderMediaRefreshSeq++ },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Outlined.Refresh, "刷新照片", Modifier.size(17.dp))
                                }
                            }
                        }
                    }

                    if (!hasMediaPerm) {
                        item(key = "vg_need_media_perm") {
                            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "授权读取本机照片后，即可在此直接预览「${cfg.virtualGalleryAllowedFolders.joinToString("、").ifBlank { "默认目录" }}」中的全部截图和照片。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FilledTonalButton(
                                        onClick = { mediaPermLauncher.launch(requiredMediaPerms) },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("授权预览允许目录中的照片")
                                    }
                                }
                            }
                        }
                    } else if (folderPhotos.isEmpty()) {
                        item(key = "vg_folder_empty") {
                            NoctisEmptyState(
                                title = "默认可见目录暂无照片",
                                subtitle = "可在「规则配置」中勾选截图目录或其他相册目录",
                                icon = Icons.Outlined.PhotoLibrary
                            )
                        }
                    } else {
                        val folderRows = folderPhotos.chunked(3)
                        items(folderRows, key = { row -> "frow_${row.first().key}" }) { rowItems ->
                            PhotoThumbnailGridRow(
                                items = rowItems,
                                onItemClick = { previewLightbox = it },
                                onRemoveTemp = null
                            )
                        }
                    }
                }
            }

            1 -> {
                // --- Tab 1: Rules, Live Hook Diagnostics & Default Allowed Folders ---
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "vg_scope_hint") {
                        val mediaHookStatus = state.runtimeStatus?.hooks?.get("MediaProvider.virtualGallery")
                        val hookActive = !mediaHookStatus.isNullOrBlank() && mediaHookStatus.startsWith("OK")
                        NoctisCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 16.dp,
                            containerColor = if (hookActive) ext.emerald.copy(alpha = 0.10f)
                            else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            borderColor = if (hookActive) ext.emerald.copy(alpha = 0.30f) else null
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
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (hookActive) {
                                            IconButton(
                                                onClick = {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                    cm?.setPrimaryClip(ClipData.newPlainText("Noctis MediaHook", mediaHookStatus.orEmpty()))
                                                    Toast.makeText(context, "已复制诊断信息", Toast.LENGTH_SHORT).show()
                                                },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(Icons.Outlined.ContentCopy, "复制诊断信息", Modifier.size(16.dp))
                                            }
                                        }
                                        IconButton(
                                            onClick = { vm.refreshRuntimeStatusOnly() },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(Icons.Outlined.Refresh, "刷新诊断状态", Modifier.size(17.dp))
                                        }
                                    }
                                }
                                if (hookActive) {
                                    SelectionContainer {
                                        Text(
                                            text = mediaHookStatus.orEmpty(),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    SelectionContainer {
                                        Text(
                                            "请打开 LSPosed → Noctis → 右上角菜单勾选「显示系统应用」→ 勾选「媒体存储」(com.android.providers.media.module 或 com.google.android.providers.media.module) → 重启手机即可全机生效。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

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
                                    if (cfg.virtualGalleryGlobalMode) "系统相册、相机、文件管理器自动豁免，可在「白名单」中额外放行信任的应用。"
                                    else "仅对在「隔离」名单中勾选的应用启用虚拟相册。",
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

                    item(key = "vg_folders_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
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
            }

            else -> {
                // --- Tab 2: Whitelist (Global mode) or Target list (App-list mode) ---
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
                        item { NoctisEmptyState(title = "无匹配应用", icon = Icons.Outlined.PhotoLibrary) }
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
    }

    // Lightbox Dialog for full photo inspection
    previewLightbox?.let { item ->
        var fullBitmap by remember(item.key) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(item.key) {
            fullBitmap = VirtualGalleryMediaHelper.loadFullPreview(
                context,
                item.contentUri,
                mediaIdFallback = item.tempItem?.mediaId ?: -1L
            )
        }
        AlertDialog(
            onDismissRequest = { previewLightbox = null },
            title = {
                Text(
                    item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 380.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        if (fullBitmap != null) {
                            Image(
                                bitmap = fullBitmap!!,
                                contentDescription = item.displayName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)
                            )
                        } else {
                            Icon(
                                Icons.Outlined.PhotoLibrary,
                                null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = if (item.tempItem != null) "临时放行 · ${item.subtitle}" else "所属目录 · ${item.subtitle}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                if (item.tempItem != null) {
                    OutlinedButton(
                        onClick = {
                            vm.removeVirtualGalleryTempItem(item.tempItem)
                            previewLightbox = null
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("撤销放行") }
                } else {
                    TextButton(onClick = { previewLightbox = null }) { Text("关闭") }
                }
            },
            dismissButton = {
                if (item.tempItem != null) {
                    TextButton(onClick = { previewLightbox = null }) { Text("关闭") }
                }
            }
        )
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
                        if (normalized.isNotBlank()) vm.addVirtualGalleryFolder(normalized)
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
private fun PhotoThumbnailGridRow(
    items: List<VirtualGalleryPreviewItem>,
    onItemClick: (VirtualGalleryPreviewItem) -> Unit,
    onRemoveTemp: ((VirtualGalleryPreviewItem) -> Unit)?
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            PhotoThumbnailTile(
                item = item,
                modifier = Modifier.weight(1f),
                onClick = { onItemClick(item) },
                onRemove = onRemoveTemp?.let { cb -> { cb(item) } }
            )
        }
        repeat(3 - items.size) {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun PhotoThumbnailTile(
    item: VirtualGalleryPreviewItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?
) {
    val context = LocalContext.current
    var thumb by remember(item.key) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(item.key) {
        thumb = VirtualGalleryMediaHelper.loadThumbnail(
            context,
            item.contentUri,
            mediaIdFallback = item.tempItem?.mediaId ?: -1L,
            sizePx = 280
        )
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb!!,
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Outlined.PhotoLibrary,
                    null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    item.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (item.isVideo) {
            Icon(
                Icons.Outlined.PlayCircleOutline,
                contentDescription = "视频",
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(28.dp)
            )
        }

        if (item.subtitle.isNotBlank()) {
            Surface(
                color = Color.Black.copy(alpha = 0.56f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
            ) {
                Text(
                    text = item.subtitle.substringAfterLast('/'),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        if (onRemove != null) {
            Surface(
                color = Color.Black.copy(alpha = 0.62f),
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(24.dp)
                    .clickable(onClick = onRemove)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Close, "撤销放行", tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}
