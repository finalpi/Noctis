package io.github.noctis.ui.screens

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
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.model.FreezeGroup
import io.github.noctis.model.UserPkg
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.NoctisMultiAppPickerSheet
import io.github.noctis.ui.NoctisSingleAppPickerSheet
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisEmptyState
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSegmentedControl

/**
 * Clean ModalBottomSheet for Freeze Dependencies (e.g. ReVanced -> microG auto-unfreeze)
 * and Freeze Groups (one-tap group freeze/unfreeze + optional companion wake).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreezeGroupsAndDepsSheet(
    state: MainUiState,
    vm: MainViewModel,
    initialMainAppForDep: ManagedAppInfo? = null,
    onDismiss: () -> Unit
) {
    val cfg = state.config
    val ext = LocalNoctisColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by remember { mutableIntStateOf(0) } // 0 = 依赖关联, 1 = 冻结分组

    var editingDepMainApp by remember(initialMainAppForDep) { mutableStateOf(initialMainAppForDep) }
    var pickingDepMainApp by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<FreezeGroup?>(null) }
    var creatingNewGroup by remember { mutableStateOf(false) }

    val appByKey = remember(state.apps) { state.apps.associateBy { it.userPkg } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            Text("冻结分组与依赖", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            NoctisSegmentedControl(
                items = listOf(
                    "应用依赖 (${cfg.freezeDependencies.size})",
                    "冻结分组 (${cfg.freezeGroups.size})"
                ),
                selectedIndex = tab,
                onSelect = { tab = it }
            )

            if (tab == 0) {
                Text(
                    "打开主应用时自动先解冻其依赖框架（如 YouTube Morphe / ReVanced → MicroG RE），且主应用活跃时不会误冻依赖。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { pickingDepMainApp = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("添加依赖", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { vm.autoDetectFreezeDependencies() },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("自动识别套件", maxLines = 1)
                    }
                }

                if (cfg.freezeDependencies.isEmpty()) {
                    NoctisEmptyState(
                        title = "暂未配置应用依赖",
                        subtitle = "点击「自动识别套件」（支持 Morphe / ReVanced / Vanced + MicroG RE）或手动添加",
                        icon = Icons.Outlined.Link
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(cfg.freezeDependencies.entries.toList(), key = { "dep_${it.key.toKey()}" }) { (mainKey, deps) ->
                            val mainApp = appByKey[mainKey]
                            val mainLabel = mainApp?.label ?: mainKey.packageName
                            val depLabels = deps.joinToString("、") { appByKey[it]?.label ?: it.packageName }
                            NoctisCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 14.dp,
                                onClick = { if (mainApp != null) editingDepMainApp = mainApp }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppIconImage(mainKey.packageName, mainLabel, mainApp?.isFrozen == true, size = 38.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(mainLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "依赖：$depLabels",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (mainApp != null) {
                                        IconButton(onClick = { editingDepMainApp = mainApp }) {
                                            Icon(Icons.Outlined.Edit, "编辑依赖", Modifier.size(19.dp))
                                        }
                                    }
                                    IconButton(onClick = { vm.setAppDependencies(mainKey, emptySet(), alsoAddToFreezeList = false) }) {
                                        Icon(Icons.Outlined.DeleteOutline, "删除依赖", tint = ext.rose, modifier = Modifier.size(19.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    "将关联应用编为一组：支持一键冻结/解冻整组，开启「联动唤醒」后启动组内任一应用将自动解冻同组成员。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FilledTonalButton(
                    onClick = { creatingNewGroup = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("新建冻结分组")
                }

                if (cfg.freezeGroups.isEmpty()) {
                    NoctisEmptyState(
                        title = "暂无冻结分组",
                        subtitle = "例如建立「Morphe 套件」「办公应用」「购物组」",
                        icon = Icons.Outlined.FolderOpen
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(cfg.freezeGroups, key = { it.id }) { grp ->
                            val preview = grp.packages.take(4).joinToString("、") { appByKey[it]?.label ?: it.packageName } +
                                if (grp.packages.size > 4) " 等 ${grp.packages.size} 项" else ""
                            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(grp.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                NoctisPillBadge("${grp.packages.size} 个", MaterialTheme.colorScheme.primary)
                                                if (grp.autoUnfreezeTogether) NoctisPillBadge("联动唤醒", ext.emerald)
                                            }
                                            Text(
                                                preview.ifBlank { "空分组" },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { editingGroup = grp }) {
                                            Icon(Icons.Outlined.Edit, "编辑分组", Modifier.size(19.dp))
                                        }
                                        IconButton(onClick = { vm.deleteFreezeGroup(grp.id) }) {
                                            Icon(Icons.Outlined.DeleteOutline, "删除分组", tint = ext.rose, modifier = Modifier.size(19.dp))
                                        }
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(
                                            onClick = { vm.freezeGroupNow(grp) },
                                            enabled = !state.busy && grp.packages.isNotEmpty(),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(vertical = 6.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Outlined.AcUnit, null, Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("冻结本组", style = MaterialTheme.typography.labelMedium)
                                        }
                                        OutlinedButton(
                                            onClick = { vm.unfreezeGroupNow(grp) },
                                            enabled = !state.busy && grp.packages.isNotEmpty(),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(vertical = 6.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Outlined.WbSunny, null, Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("解冻本组", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }

    // Step 1: Pick Main App for Dependency (unified picker)
    if (pickingDepMainApp) {
        NoctisSingleAppPickerSheet(
            title = "选择主应用（如 YouTube Morphe / ReVanced）",
            apps = state.apps,
            onDismiss = { pickingDepMainApp = false },
            onSelect = { app ->
                pickingDepMainApp = false
                editingDepMainApp = app
            }
        )
    }

    // Step 2: Pick Dependency Apps for Selected Main App (unified picker)
    editingDepMainApp?.let { mainApp ->
        NoctisMultiAppPickerSheet(
            title = "为「${mainApp.label}」选择依赖应用",
            apps = state.apps,
            initialSelected = cfg.freezeDependencies[mainApp.userPkg].orEmpty(),
            exclude = setOf(mainApp.userPkg),
            confirmLabel = { n -> "保存依赖 ($n)" },
            onDismiss = { editingDepMainApp = null },
            onConfirm = { selectedDeps ->
                vm.setAppDependencies(mainApp.userPkg, selectedDeps)
                editingDepMainApp = null
            }
        )
    }

    // Create / Edit Freeze Group Dialog
    val activeGroupEdit = editingGroup ?: if (creatingNewGroup) {
        FreezeGroup(id = "fg_${System.currentTimeMillis()}", name = "", packages = emptySet(), autoUnfreezeTogether = true)
    } else null

    activeGroupEdit?.let { initGroup ->
        var groupName by remember(initGroup.id) { mutableStateOf(initGroup.name) }
        var selectedPkgs by remember(initGroup.id) { mutableStateOf(initGroup.packages) }
        var autoWake by remember(initGroup.id) { mutableStateOf(initGroup.autoUnfreezeTogether) }
        var showGroupMembersPicker by remember(initGroup.id) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = {
                editingGroup = null
                creatingNewGroup = false
            },
            title = { Text(if (creatingNewGroup) "新建冻结分组" else "编辑冻结分组") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { groupName = it },
                        label = { Text("分组名称（如 Morphe / ReVanced 套件）") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("组内联动自动解冻", style = MaterialTheme.typography.bodyMedium)
                            Text("打开任一成员时自动解冻同组应用", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = autoWake, onCheckedChange = { autoWake = it })
                    }
                    NoctisDivider()
                    FilledTonalButton(
                        onClick = { showGroupMembersPicker = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("选择分组成员应用（已选 ${selectedPkgs.size} 个）")
                    }
                    if (selectedPkgs.isNotEmpty()) {
                        val previewApps = remember(state.apps, selectedPkgs) {
                            selectedPkgs.mapNotNull { key -> state.apps.firstOrNull { it.userPkg == key } }
                        }
                        LazyColumn(Modifier.heightIn(max = 180.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(previewApps, key = { "gp_pv_${it.userPkg.toKey()}" }) { app ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppIconImage(app.userPkg.packageName, app.label, app.isFrozen, size = 30.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(app.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(app.userPkg.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                        vm.saveFreezeGroup(
                            initGroup.copy(
                                name = groupName.trim().ifBlank { "未命名分组" },
                                packages = selectedPkgs,
                                autoUnfreezeTogether = autoWake
                            )
                        )
                        editingGroup = null
                        creatingNewGroup = false
                    },
                    enabled = selectedPkgs.isNotEmpty()
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = {
                    editingGroup = null
                    creatingNewGroup = false
                }) { Text("取消") }
            }
        )

        if (showGroupMembersPicker) {
            NoctisMultiAppPickerSheet(
                title = "选择冻结分组成员",
                apps = state.apps,
                initialSelected = selectedPkgs,
                confirmLabel = { n -> "确定成员 ($n)" },
                onDismiss = { showGroupMembersPicker = false },
                onConfirm = { picked ->
                    selectedPkgs = picked
                    showGroupMembersPicker = false
                }
            )
        }
    }
}
