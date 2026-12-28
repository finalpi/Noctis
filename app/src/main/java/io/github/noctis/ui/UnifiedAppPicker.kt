package io.github.noctis.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import io.github.noctis.model.UserPkg
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSegmentedControl

/**
 * Unified Multi-App Picker BottomSheet used across Noctis.
 * Always displays App Icon + Display Name + Package Name + Dual-User badge,
 * with stable ordering (checking an item never causes the list to jump).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoctisMultiAppPickerSheet(
    title: String,
    apps: List<ManagedAppInfo>,
    initialSelected: Set<UserPkg>,
    exclude: Set<UserPkg> = emptySet(),
    onlyUserZero: Boolean = false,
    allowEmptyConfirm: Boolean = true,
    confirmLabel: ((Int) -> String)? = null,
    onDismiss: () -> Unit,
    onConfirm: (Set<UserPkg>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var filterTab by remember { mutableIntStateOf(0) } // 0 = 第三方, 1 = 已选, 2 = 含系统
    var selected by remember { mutableStateOf(initialSelected) }
    val pinnedInitial = remember { initialSelected }

    val baseApps = remember(apps, exclude, onlyUserZero) {
        val list = apps.asSequence()
            .filter { it.userPkg !in exclude }
            .filter { !onlyUserZero || it.userPkg.userId == 0 }
        if (onlyUserZero) list.distinctBy { it.userPkg.packageName }.toList() else list.toList()
    }

    val filtered = remember(baseApps, query, filterTab, selected, pinnedInitial) {
        val q = query.trim().lowercase()
        baseApps.asSequence()
            .filter { app ->
                when (filterTab) {
                    0 -> !app.isSystem || app.userPkg in selected
                    1 -> app.userPkg in selected
                    else -> true
                }
            }
            .filter { app ->
                q.isEmpty() ||
                    app.label.lowercase().contains(q) ||
                    app.userPkg.packageName.lowercase().contains(q)
            }
            .sortedWith(
                compareByDescending<ManagedAppInfo> { it.userPkg in pinnedInitial }
                    .thenBy { it.isSystem }
                    .thenBy { it.label.lowercase() }
                    .thenBy { it.userPkg.userId }
            )
            .toList()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (filtered.isNotEmpty() && filterTab != 1) {
                        val allVisibleSelected = filtered.all { it.userPkg in selected }
                        TextButton(
                            onClick = {
                                selected = if (allVisibleSelected) {
                                    selected - filtered.map { it.userPkg }.toSet()
                                } else {
                                    selected + filtered.map { it.userPkg }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text(
                                if (allVisibleSelected) "反选当前" else "全选当前",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    if (selected.isNotEmpty()) {
                        TextButton(
                            onClick = { selected = emptySet() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("清空 (${selected.size})", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            NoctisSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "搜索应用名或包名…"
            )

            NoctisSegmentedControl(
                items = listOf("第三方应用", "仅已选 (${selected.size})", "全部含系统"),
                selectedIndex = filterTab,
                onSelect = { filterTab = it }
            )

            if (filtered.isEmpty()) {
                BoxEmptyState(
                    title = if (filterTab == 1) "尚未选择任何应用" else "没有匹配的应用",
                    subtitle = if (query.isNotBlank()) "换个关键词或切换「全部含系统」试试" else ""
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(filtered, key = { it.userPkg.toKey() }) { app ->
                        val checked = app.userPkg in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selected = if (checked) selected - app.userPkg else selected + app.userPkg
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 38.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (app.userPkg.userId != 0) {
                                        NoctisPillBadge("分身 ${app.userPkg.userId}", MaterialTheme.colorScheme.secondary)
                                    }
                                    if (app.isFrozen) {
                                        NoctisPillBadge("已冻结", LocalNoctisColors.current.frost)
                                    }
                                }
                                Text(
                                    text = app.userPkg.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selected = if (checked) selected - app.userPkg else selected + app.userPkg
                                }
                            )
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) { Text("取消") }
                Button(
                    onClick = { onConfirm(selected) },
                    enabled = allowEmptyConfirm || selected.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.3f)
                ) {
                    Text(confirmLabel?.invoke(selected.size) ?: "确定（已选 ${selected.size} 个）")
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

/**
 * Unified Single-App Picker BottomSheet used across Noctis.
 * Always displays App Icon + Display Name + Package Name + Dual-User badge.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoctisSingleAppPickerSheet(
    title: String,
    apps: List<ManagedAppInfo>,
    exclude: Set<UserPkg> = emptySet(),
    onlyUserZero: Boolean = false,
    allowWildcardAll: Boolean = false,
    wildcardLabel: String = "全部应用 (*)",
    onDismiss: () -> Unit,
    onSelectWildcard: (() -> Unit)? = null,
    onSelect: (ManagedAppInfo) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var filterTab by remember { mutableIntStateOf(0) } // 0 = 第三方, 1 = 全部含系统

    val baseApps = remember(apps, exclude, onlyUserZero) {
        val list = apps.asSequence()
            .filter { it.userPkg !in exclude }
            .filter { !onlyUserZero || it.userPkg.userId == 0 }
        if (onlyUserZero) list.distinctBy { it.userPkg.packageName }.toList() else list.toList()
    }

    val filtered = remember(baseApps, query, filterTab) {
        val q = query.trim().lowercase()
        baseApps.asSequence()
            .filter { app -> filterTab == 1 || !app.isSystem }
            .filter { app ->
                q.isEmpty() ||
                    app.label.lowercase().contains(q) ||
                    app.userPkg.packageName.lowercase().contains(q)
            }
            .sortedWith(
                compareBy<ManagedAppInfo> { it.isSystem }
                    .thenBy { it.label.lowercase() }
                    .thenBy { it.userPkg.userId }
            )
            .toList()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            NoctisSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "搜索应用名或包名…"
            )

            NoctisSegmentedControl(
                items = listOf("第三方应用", "全部含系统"),
                selectedIndex = filterTab,
                onSelect = { filterTab = it }
            )

            if (allowWildcardAll && onSelectWildcard != null) {
                NoctisCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 12.dp,
                    onClick = onSelectWildcard
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Apps,
                            contentDescription = null,
                            tint = LocalNoctisColors.current.frost,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(wildcardLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("匹配所有应用", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (filtered.isEmpty()) {
                BoxEmptyState(
                    title = "没有匹配的应用",
                    subtitle = "换个关键词或切换「全部含系统」试试"
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(filtered, key = { it.userPkg.toKey() }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelect(app) }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 38.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (app.userPkg.userId != 0) {
                                        NoctisPillBadge("分身 ${app.userPkg.userId}", MaterialTheme.colorScheme.secondary)
                                    }
                                    if (app.isFrozen) {
                                        NoctisPillBadge("已冻结", LocalNoctisColors.current.frost)
                                    }
                                }
                                Text(
                                    text = app.userPkg.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) { Text("取消") }
            Spacer(Modifier.height(6.dp))
        }
    }
}

/**
 * Compact clickable app selector field showing App Icon + Display Name + Package Name,
 * replacing raw package-name-only text fields in rule creation dialogs.
 */
@Composable
fun NoctisSelectedAppField(
    label: String,
    selectedApp: ManagedAppInfo?,
    fallbackText: String,
    placeholder: String = "点击选择应用（图标 + 名称）",
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    NoctisCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 12.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedApp != null) {
                AppIconImage(selectedApp.userPkg.packageName, selectedApp.label, selectedApp.isFrozen, size = 34.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        selectedApp.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        selectedApp.userPkg.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Icon(
                    Icons.Outlined.Apps,
                    contentDescription = null,
                    tint = LocalNoctisColors.current.frost,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        fallbackText.ifBlank { placeholder },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (fallbackText.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = "选择应用",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun BoxEmptyState(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp)
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        NoctisEmptyState(title = title, subtitle = subtitle)
    }
}
