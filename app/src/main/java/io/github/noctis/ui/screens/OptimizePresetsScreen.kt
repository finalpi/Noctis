package io.github.noctis.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.model.CustomOptimizationTemplate
import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.OptimizationPreset
import io.github.noctis.model.OptimizationPresets
import io.github.noctis.model.OptimizationTemplate
import io.github.noctis.model.ParsedImportPlan
import io.github.noctis.model.TemplateRuleAction
import io.github.noctis.model.UserPkg
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.NoctisFirstTimeGuide
import io.github.noctis.ui.RouteHelpRegistry
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisActionRow
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisInlineOptionRow
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSearchBar
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSegmentedControl

private sealed class ApplyTarget {
    data class Builtin(val preset: OptimizationPreset, val defaultTemplate: OptimizationTemplate) : ApplyTarget()
    data class Custom(val template: CustomOptimizationTemplate) : ApplyTarget()
}

private data class EditorDraft(
    val existingId: String? = null,
    val initialName: String = "",
    val initialNote: String = "",
    val initialActions: Set<TemplateRuleAction> = linkedSetOf(
        TemplateRuleAction.SENSOR_OFF_ON_START,
        TemplateRuleAction.START_BLOCK,
        TemplateRuleAction.BG_RESTRICT
    ),
    val initialPackages: Set<UserPkg> = emptySet(),
    val initialFreezeMethod: FreezeMethod? = null
)

/**
 * One-Click Optimization Presets, User Custom Templates & AI-Friendly JSON Config Import/Export Screen.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OptimizePresetsScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    var subTab by remember { mutableIntStateOf(0) } // 0 = 优化模板, 1 = AI / JSON 配置

    val installedUserPkgs = remember(state.apps) { state.apps.map { it.userPkg } }
    val appByKey = remember(state.apps) { state.apps.associateBy { it.userPkg } }
    val presets = remember { OptimizationPresets.allPresets() }
    val customTemplates = state.config.customTemplates

    var applyTarget by remember { mutableStateOf<ApplyTarget?>(null) }
    var editorDraft by remember { mutableStateOf<EditorDraft?>(null) }
    var showJsonImportSheet by remember { mutableStateOf(false) }
    var jsonInput by remember { mutableStateOf("") }

    fun copyToClipboard(label: String, text: String, toastMsg: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
    }

    fun readClipboard(): String {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
    }

    // SAF export to .json file
    val exportFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val content = vm.exportReadableTemplateJson()
            context.contentResolver.openOutputStream(uri)?.use { os ->
                os.write(content.toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(context, "已导出配置模板到文件", Toast.LENGTH_SHORT).show()
        }.onFailure { err ->
            Toast.makeText(context, "导出失败：${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    // SAF import from .json file
    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (text.isBlank()) {
                Toast.makeText(context, "文件内容为空", Toast.LENGTH_SHORT).show()
            } else {
                jsonInput = text
                showJsonImportSheet = true
            }
        }.onFailure { err ->
            Toast.makeText(context, "读取失败：${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    Column(Modifier.fillMaxSize()) {
        NoctisSegmentedControl(
            items = listOf("优化模板", "AI 定制 / 配置文件"),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (subTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomInset + 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "presets_first_guide") {
                    RouteHelpRegistry.guideFor(FeatureRoute.OPTIMIZE_PRESETS)?.let { g ->
                        NoctisFirstTimeGuide(guide = g)
                    }
                }

                // --- Section 1: User Custom Templates ---
                item(key = "custom_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "我的自定义模板 (${customTemplates.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FilledTonalButton(
                            onClick = { editorDraft = EditorDraft() },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("新建模板", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                if (customTemplates.isEmpty()) {
                    item(key = "custom_empty") {
                        NoctisCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 18.dp,
                            onClick = { editorDraft = EditorDraft() }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Tune,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        "创建自己的优化模板",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "自由组合规则，随时绑定或临时选应用",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(customTemplates, key = { "custom_${it.id}" }) { custom ->
                        NoctisCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 18.dp,
                            onClick = { applyTarget = ApplyTarget.Custom(custom) }
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = custom.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    NoctisPillBadge(
                                        text = if (custom.packages.isNotEmpty()) "已绑 ${custom.packages.size} 个" else "应用时自选",
                                        tint = if (custom.packages.isNotEmpty()) ext.emerald else ext.frost
                                    )
                                }
                                if (custom.note.isNotBlank()) {
                                    Text(
                                        text = custom.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    custom.actions.forEach { act ->
                                        NoctisPillBadge(act.shortLabel, MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilledTonalButton(
                                        onClick = { applyTarget = ApplyTarget.Custom(custom) },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("选应用 / 应用", style = MaterialTheme.typography.labelMedium)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = {
                                            editorDraft = EditorDraft(
                                                existingId = custom.id,
                                                initialName = custom.name,
                                                initialNote = custom.note,
                                                initialActions = custom.actions,
                                                initialPackages = custom.packages,
                                                initialFreezeMethod = custom.freezeMethod
                                            )
                                        }) {
                                            Icon(Icons.Outlined.Edit, "编辑模板", Modifier.size(19.dp))
                                        }
                                        IconButton(onClick = {
                                            val json = OptimizationPresets.exportCustomTemplateAsJson(custom)
                                            copyToClipboard("NoctisCustomTpl", json, "已复制模板「${custom.name}」的 JSON")
                                        }) {
                                            Icon(Icons.Outlined.ContentCopy, "复制 JSON", Modifier.size(19.dp))
                                        }
                                        IconButton(onClick = { vm.deleteCustomTemplate(custom.id) }) {
                                            Icon(Icons.Outlined.DeleteOutline, "删除模板", tint = ext.rose, modifier = Modifier.size(19.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // --- Section 2: Default Curated Presets ---
                item(key = "preset_header") {
                    Column(
                        modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "默认推荐模板 (${presets.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "点开默认勾选本机推荐应用，也可自由增删手机上任意应用，或另存为自己的模板。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                items(presets, key = { it.id }) { preset ->
                    val tpl = remember(preset, installedUserPkgs) { preset.buildTemplate(installedUserPkgs) }
                    val matchedCount = remember(tpl) { tpl.allReferencedPackages().size }

                    NoctisCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp,
                        onClick = { applyTarget = ApplyTarget.Builtin(preset, tpl) }
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = preset.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                NoctisPillBadge(
                                    text = if (matchedCount > 0) "推荐 $matchedCount 个" else "可自选应用",
                                    tint = if (matchedCount > 0) ext.emerald else ext.frost
                                )
                            }
                            Text(
                                text = preset.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                preset.tags.forEach { tag ->
                                    NoctisPillBadge(tag, MaterialTheme.colorScheme.primary)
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "ai_workflow") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Outlined.SmartToy, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                                Column {
                                    Text("让 AI 帮你定制优化配置", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("自动打包本机已装第三方应用清单 + JSON 规范", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Text(
                                text = "1. 点击下方「复制给 AI 定制」\n2. 发给任意 AI 并说出你的习惯（如：保微信/QQ、狠杀购物软件）\n3. 把 AI 回复的内容直接粘回 Noctis 一键应用（自动剥离 Markdown 代码块）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        val prompt = vm.buildAiOptimizationPrompt()
                                        copyToClipboard("NoctisAiPrompt", prompt, "已复制 AI 定制提示词与已装应用清单")
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("复制给 AI 定制", maxLines = 1)
                                }
                                FilledTonalButton(
                                    onClick = {
                                        val clip = readClipboard()
                                        if (clip.contains("{")) jsonInput = clip
                                        showJsonImportSheet = true
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.ContentPaste, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("粘贴 JSON 导入", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                item(key = "file_section") {
                    NoctisSectionHeader("配置文件导入与导出")
                }

                item(key = "file_actions") {
                    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        NoctisActionRow(
                            title = "复制当前可读模板 JSON",
                            subtitle = "导出为干净易读的 noctis_template_v1 格式，方便手动或让 AI 修改",
                            icon = Icons.Outlined.ContentCopy,
                            iconTint = ext.frost,
                            onClick = {
                                copyToClipboard("NoctisTemplate", vm.exportReadableTemplateJson(), "已复制可读配置模板 JSON")
                            }
                        )
                        NoctisDivider(insetStart = 60.dp)
                        NoctisActionRow(
                            title = "导出为 .json 文件",
                            subtitle = "保存到手机下载目录，支持备份、分享或外部编辑",
                            icon = Icons.Outlined.FileUpload,
                            iconTint = ext.emerald,
                            onClick = { exportFileLauncher.launch("noctis-template.json") }
                        )
                        NoctisDivider(insetStart = 60.dp)
                        NoctisActionRow(
                            title = "从 .json 文件导入",
                            subtitle = "支持 noctis_template_v1 模板及完整备份 JSON",
                            icon = Icons.Outlined.FileDownload,
                            iconTint = ext.violet,
                            onClick = { importFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
                        )
                    }
                }
            }
        }
    }

    // --- Template Apply & App Selection BottomSheet (works for both Built-in & Custom) ---
    applyTarget?.let { target ->
        TemplateApplySheet(
            target = target,
            apps = state.apps,
            appByKey = appByKey,
            installedUserPkgs = installedUserPkgs,
            onDismiss = { applyTarget = null },
            onApply = { resolvedTpl, mode, updatedCustom ->
                if (updatedCustom != null) {
                    vm.saveCustomTemplate(updatedCustom)
                }
                vm.applyOptimizationTemplate(resolvedTpl, overrideMode = mode)
                applyTarget = null
            },
            onSaveAsCustom = { name, note, actions, selectedPkgs, freezeMethod ->
                applyTarget = null
                editorDraft = EditorDraft(
                    existingId = null,
                    initialName = name,
                    initialNote = note,
                    initialActions = actions,
                    initialPackages = selectedPkgs,
                    initialFreezeMethod = freezeMethod
                )
            }
        )
    }

    // --- Create / Edit Custom Template BottomSheet ---
    editorDraft?.let { draft ->
        CustomTemplateEditorSheet(
            draft = draft,
            apps = state.apps,
            appByKey = appByKey,
            onDismiss = { editorDraft = null },
            onSave = { saved, applyNow ->
                vm.saveCustomTemplate(saved)
                if (applyNow && saved.packages.isNotEmpty()) {
                    vm.applyOptimizationTemplate(OptimizationPresets.fromCustomTemplate(saved), overrideMode = "merge")
                }
                editorDraft = null
            }
        )
    }

    // --- Paste / Edit / Validate JSON Import BottomSheet ---
    if (showJsonImportSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var importModeIdx by remember { mutableIntStateOf(0) } // 0 = merge, 1 = replace
        val parsedResult = remember(jsonInput) {
            if (jsonInput.isBlank()) null else OptimizationPresets.parseImportJson(jsonInput)
        }

        ModalBottomSheet(
            onDismissRequest = { showJsonImportSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("粘贴 / 编辑配置 JSON", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    FilledTonalButton(
                        onClick = { jsonInput = readClipboard() },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Outlined.ContentPaste, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("粘贴剪贴板", style = MaterialTheme.typography.labelSmall)
                    }
                }

                OutlinedTextField(
                    value = jsonInput,
                    onValueChange = { jsonInput = it },
                    placeholder = { Text("直接粘贴 AI 回复的 JSON（支持含 ```json 代码块）或配置文件内容") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 240.dp)
                )

                NoctisSegmentedControl(
                    items = listOf("合并到现有配置（推荐）", "覆盖替换原配置"),
                    selectedIndex = importModeIdx,
                    onSelect = { importModeIdx = it }
                )

                parsedResult?.fold(
                    onSuccess = { plan ->
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                when (plan) {
                                    is ParsedImportPlan.FromTemplate -> {
                                        Text(
                                            "校验通过 · 方案「${plan.template.name}」",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = ext.emerald
                                        )
                                        val lines = buildTemplateSummaryLines(plan.template)
                                        if (lines.isEmpty()) {
                                            Text("仅包含开关设置修改，不含应用名单。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        } else {
                                            lines.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                                        }
                                    }
                                    is ParsedImportPlan.FromFullConfig -> {
                                        val c = plan.config
                                        Text("校验通过 · Noctis 完整配置备份", style = MaterialTheme.typography.labelLarge, color = ext.emerald)
                                        Text(
                                            "智能冻结 ${c.smartFreezePkgs.size} · 后台限制 ${c.bgRestrictPkgs.size} · 自启拦截 ${c.startBlockPkgs.size} · 推送代收 ${c.imRelayPkgs.size}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    },
                    onFailure = { err ->
                        Text(
                            text = "解析失败：${err.message ?: "JSON 格式错误"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.rose
                        )
                    }
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { showJsonImportSheet = false },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("取消") }
                    Button(
                        onClick = {
                            parsedResult?.getOrNull()?.let { plan ->
                                when (plan) {
                                    is ParsedImportPlan.FromTemplate -> vm.applyOptimizationTemplate(
                                        plan.template,
                                        overrideMode = if (importModeIdx == 1) "replace" else "merge"
                                    )
                                    is ParsedImportPlan.FromFullConfig -> vm.applyImportedFullConfig(plan.config)
                                }
                                showJsonImportSheet = false
                            }
                        },
                        enabled = parsedResult?.isSuccess == true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f)
                    ) { Text("确认应用") }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TemplateApplySheet(
    target: ApplyTarget,
    apps: List<ManagedAppInfo>,
    appByKey: Map<UserPkg, ManagedAppInfo>,
    installedUserPkgs: List<UserPkg>,
    onDismiss: () -> Unit,
    onApply: (resolved: OptimizationTemplate, mode: String, updatedCustom: CustomOptimizationTemplate?) -> Unit,
    onSaveAsCustom: (name: String, note: String, actions: Set<TemplateRuleAction>, pkgs: Set<UserPkg>, freezeMethod: FreezeMethod?) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val initialPkgs = remember(target) {
        when (target) {
            is ApplyTarget.Builtin -> target.defaultTemplate.allReferencedPackages()
            is ApplyTarget.Custom -> target.template.packages
        }
    }
    val initialActions = remember(target) {
        when (target) {
            is ApplyTarget.Builtin -> target.preset.defaultActions
            is ApplyTarget.Custom -> target.template.actions
        }
    }
    val title = when (target) {
        is ApplyTarget.Builtin -> target.preset.title
        is ApplyTarget.Custom -> target.template.name
    }
    val subtitle = when (target) {
        is ApplyTarget.Builtin -> target.preset.subtitle
        is ApplyTarget.Custom -> target.template.note.ifBlank { "将下方选中的优化规则批量应用到所选应用。" }
    }

    var selectedPkgs by remember(target) { mutableStateOf(initialPkgs) }
    var selectedActions by remember(target) { mutableStateOf(initialActions) }
    var showAllActions by remember(target) { mutableStateOf(false) }
    var applyModeIdx by remember(target) { mutableIntStateOf(0) } // 0 = merge, 1 = replace
    var syncBackToCustom by remember(target) { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }

    val resolvedTpl = remember(target, selectedPkgs, selectedActions, applyModeIdx, installedUserPkgs) {
        val mode = if (applyModeIdx == 1) "replace" else "merge"
        when (target) {
            is ApplyTarget.Builtin -> OptimizationPresets.buildPresetWithCustomSelection(
                preset = target.preset,
                selectedPackages = selectedPkgs,
                selectedActions = selectedActions,
                installed = installedUserPkgs,
                mode = mode
            )
            is ApplyTarget.Custom -> OptimizationPresets.fromCustomTemplate(
                custom = target.template,
                overridePackages = selectedPkgs,
                overrideActions = selectedActions,
                mode = mode
            )
        }
    }
    val summaryLines = remember(resolvedTpl) { buildTemplateSummaryLines(resolvedTpl) }
    val modifiedCustom = target is ApplyTarget.Custom &&
        (selectedPkgs != target.template.packages || selectedActions != target.template.actions)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            // Interactive rule action chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "包含的优化规则 (${selectedActions.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(
                        onClick = { showAllActions = !showAllActions },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text(if (showAllActions) "收起更多规则" else "增减更多规则", style = MaterialTheme.typography.labelSmall)
                    }
                }
                val visibleActions = if (showAllActions) {
                    TemplateRuleAction.entries
                } else {
                    (initialActions + selectedActions).distinct().ifEmpty { TemplateRuleAction.entries }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    visibleActions.forEach { act ->
                        val checked = act in selectedActions
                        FilterChip(
                            selected = checked,
                            onClick = {
                                selectedActions = if (checked) selectedActions - act else selectedActions + act
                            },
                            label = { Text(act.shortLabel, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            // Selected apps card with picker button
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "适用应用（已选 ${selectedPkgs.size} 个）",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        FilledTonalButton(
                            onClick = { showAppPicker = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Outlined.Apps, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("选择 / 增减应用", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    if (selectedPkgs.isEmpty()) {
                        Text(
                            "尚未选择任何应用，请点击右上角「选择 / 增减应用」挑选本机任意应用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val sorted = remember(selectedPkgs) { selectedPkgs.sorted() }
                        val names = sorted.take(18).joinToString("、") { up ->
                            val lbl = appByKey[up]?.label ?: up.packageName
                            if (up.userId != 0) "$lbl(分身)" else lbl
                        } + if (sorted.size > 18) " 等 ${sorted.size} 个" else ""
                        Text(names, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }

                    if (target is ApplyTarget.Builtin && selectedPkgs != initialPkgs && initialPkgs.isNotEmpty()) {
                        TextButton(
                            onClick = { selectedPkgs = initialPkgs },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text("恢复默认推荐匹配 (${initialPkgs.size} 个)", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            if (summaryLines.isNotEmpty()) {
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("生效预览", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        summaryLines.forEach { line ->
                            Text("• $line", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            NoctisSegmentedControl(
                items = listOf("合并到现有配置（推荐）", "覆盖替换原配置"),
                selectedIndex = applyModeIdx,
                onSelect = { applyModeIdx = it }
            )

            if (modifiedCustom) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { syncBackToCustom = !syncBackToCustom },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = syncBackToCustom, onCheckedChange = { syncBackToCustom = it })
                    Text(
                        "同时把本次修改的规则与应用保存到该模板",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (target is ApplyTarget.Builtin) {
                    OutlinedButton(
                        onClick = {
                            onSaveAsCustom(
                                target.preset.title.removeSuffix("（推荐）") + " (自定)",
                                target.preset.subtitle,
                                selectedActions,
                                selectedPkgs,
                                target.preset.defaultFreezeMethod
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.BookmarkAdd, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("存为模板", maxLines = 1)
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("取消") }
                }
                Button(
                    onClick = {
                        val updatedCustom = if (target is ApplyTarget.Custom && syncBackToCustom) {
                            target.template.copy(actions = selectedActions, packages = selectedPkgs)
                        } else null
                        onApply(resolvedTpl, if (applyModeIdx == 1) "replace" else "merge", updatedCustom)
                    },
                    enabled = selectedActions.isNotEmpty() && selectedPkgs.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.3f)
                ) { Text("应用到 ${selectedPkgs.size} 个应用", maxLines = 1) }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showAppPicker) {
        MultiAppPickerSheet(
            title = "为「$title」选择应用",
            apps = apps,
            initialSelected = selectedPkgs,
            onDismiss = { showAppPicker = false },
            onConfirm = { picked ->
                selectedPkgs = picked
                showAppPicker = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CustomTemplateEditorSheet(
    draft: EditorDraft,
    apps: List<ManagedAppInfo>,
    appByKey: Map<UserPkg, ManagedAppInfo>,
    onDismiss: () -> Unit,
    onSave: (CustomOptimizationTemplate, applyNow: Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(draft) { mutableStateOf(draft.initialName) }
    var note by remember(draft) { mutableStateOf(draft.initialNote) }
    var selectedActions by remember(draft) { mutableStateOf(draft.initialActions) }
    var selectedPkgs by remember(draft) { mutableStateOf(draft.initialPackages) }
    var freezeMethod by remember(draft) { mutableStateOf(draft.initialFreezeMethod ?: FreezeMethod.SUSPEND) }
    var showAppPicker by remember { mutableStateOf(false) }

    val canSave = name.isNotBlank() && selectedActions.isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                if (draft.existingId == null) "新建优化模板" else "编辑优化模板",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("模板名称") },
                placeholder = { Text("例如：日常购物治理 / 游戏免打扰 / 常用工具白名单") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("备注说明（可选）") },
                placeholder = { Text("记录这个模板的用途或适用场景") },
                maxLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "选择优化规则组合（已选 ${selectedActions.size} 项）",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TemplateRuleAction.entries.forEach { act ->
                        val checked = act in selectedActions
                        FilterChip(
                            selected = checked,
                            onClick = {
                                selectedActions = if (checked) selectedActions - act else selectedActions + act
                            },
                            label = { Text(act.shortLabel, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                if (selectedActions.isNotEmpty()) {
                    val descSummary = selectedActions.joinToString("；") { "${it.label}：${it.desc}" }
                    Text(
                        descSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (TemplateRuleAction.SMART_FREEZE in selectedActions) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("冻结方式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    NoctisInlineOptionRow(
                        options = listOf("挂起（暗色图标）", "停用（隐藏图标）"),
                        selectedIndex = if (freezeMethod == FreezeMethod.SUSPEND) 0 else 1,
                        onSelect = { idx ->
                            freezeMethod = if (idx == 0) FreezeMethod.SUSPEND else FreezeMethod.DISABLE
                        }
                    )
                }
            }

            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "绑定应用（已选 ${selectedPkgs.size} 个）",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        FilledTonalButton(
                            onClick = { showAppPicker = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Outlined.Apps, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("选择应用", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (selectedPkgs.isEmpty()) {
                        Text(
                            "可提前绑定常用应用，也可留空在每次应用时再临时选择。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val sorted = remember(selectedPkgs) { selectedPkgs.sorted() }
                        val preview = sorted.take(15).joinToString("、") { up ->
                            val lbl = appByKey[up]?.label ?: up.packageName
                            if (up.userId != 0) "$lbl(分身)" else lbl
                        } + if (sorted.size > 15) " 等 ${sorted.size} 个" else ""
                        Text(preview, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            fun buildResult(): CustomOptimizationTemplate = CustomOptimizationTemplate(
                id = draft.existingId ?: "ctpl_${System.currentTimeMillis()}",
                name = name.trim(),
                note = note.trim(),
                actions = selectedActions,
                packages = selectedPkgs,
                freezeMethod = if (TemplateRuleAction.SMART_FREEZE in selectedActions) freezeMethod else null
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { onSave(buildResult(), false) },
                    enabled = canSave,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) { Text("仅保存模板", maxLines = 1) }
                Button(
                    onClick = { onSave(buildResult(), true) },
                    enabled = canSave && selectedPkgs.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.2f)
                ) { Text("保存并应用", maxLines = 1) }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showAppPicker) {
        MultiAppPickerSheet(
            title = "选择模板适用的应用",
            apps = apps,
            initialSelected = selectedPkgs,
            onDismiss = { showAppPicker = false },
            onConfirm = { picked ->
                selectedPkgs = picked
                showAppPicker = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MultiAppPickerSheet(
    title: String,
    apps: List<ManagedAppInfo>,
    initialSelected: Set<UserPkg>,
    onDismiss: () -> Unit,
    onConfirm: (Set<UserPkg>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var filterTab by remember { mutableIntStateOf(0) } // 0 = 第三方, 1 = 已选, 2 = 含系统
    var selected by remember { mutableStateOf(initialSelected) }
    // Snapshot initial selection for stable ordering so toggling checkboxes never jumps the list
    val pinnedInitial = remember { initialSelected }

    val filtered = remember(apps, query, filterTab, selected, pinnedInitial) {
        val q = query.trim().lowercase()
        apps.asSequence()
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
                if (selected.isNotEmpty()) {
                    TextButton(
                        onClick = { selected = emptySet() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("清空 (${selected.size})", style = MaterialTheme.typography.labelSmall)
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
                            .clickable {
                                selected = if (checked) selected - app.userPkg else selected + app.userPkg
                            }
                            .padding(horizontal = 4.dp, vertical = 8.dp),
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
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (app.userPkg.userId != 0) {
                                    NoctisPillBadge("分身 ${app.userPkg.userId}", MaterialTheme.colorScheme.secondary)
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

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) { Text("取消") }
                Button(
                    onClick = { onConfirm(selected) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.3f)
                ) { Text("确定（已选 ${selected.size} 个）") }
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

private fun buildTemplateSummaryLines(tpl: OptimizationTemplate): List<String> = buildList {
    tpl.freezeMethod?.let { add("冻结方式：${if (it == FreezeMethod.SUSPEND) "挂起（暗色图标）" else "停用（隐藏图标）"}") }
    if (tpl.smartFreeze.isNotEmpty()) add("智能冻结：${tpl.smartFreeze.size} 个应用")
    if (tpl.bgRestrict.isNotEmpty()) add("后台运行限制：${tpl.bgRestrict.size} 个应用")
    if (tpl.startBlock.isNotEmpty()) add("后台启动拦截：${tpl.startBlock.size} 个应用")
    if (tpl.taskClean.isNotEmpty()) add("划卡任务清理：${tpl.taskClean.size} 个应用")
    if (tpl.smartStandby.isNotEmpty()) add("乖巧模式：${tpl.smartStandby.size} 个应用")
    if (tpl.sensorOffOnStart.isNotEmpty()) add("防摇一摇（启动关传感器）：${tpl.sensorOffOnStart.size} 个应用")
    if (tpl.sensorOffAlways.isNotEmpty()) add("始终关闭传感器：${tpl.sensorOffAlways.size} 个应用")
    if (tpl.launchOtherAsk.isNotEmpty()) add("跳转其他应用询问：${tpl.launchOtherAsk.size} 个应用")
    if (tpl.launchOtherBlock.isNotEmpty()) add("静默禁止跳其他应用：${tpl.launchOtherBlock.size} 个应用")
    if (tpl.taskBlur.isNotEmpty()) add("多任务卡片防窥：${tpl.taskBlur.size} 个应用")
    if (tpl.appLock.isNotEmpty()) add("应用锁：${tpl.appLock.size} 个应用")
    if (tpl.imRelay.isNotEmpty()) add("推送代收（实验性，可能丢消息）：${tpl.imRelay.size} 个 IM 应用")
    if (tpl.resident.isNotEmpty()) add("后台保护白名单：${tpl.resident.size} 个应用")
    if (tpl.dependencies.isNotEmpty()) add("自动解冻依赖关联：${tpl.dependencies.size} 组")
    if (tpl.freezeGroups.isNotEmpty()) add("冻结分组：${tpl.freezeGroups.size} 个")
}
