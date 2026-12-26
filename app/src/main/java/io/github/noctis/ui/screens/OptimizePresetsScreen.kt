package io.github.noctis.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import io.github.noctis.model.OptimizationPreset
import io.github.noctis.model.OptimizationPresets
import io.github.noctis.model.OptimizationTemplate
import io.github.noctis.model.ParsedImportPlan
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisActionRow
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSectionHeader
import io.github.noctis.ui.theme.NoctisSegmentedControl

/**
 * One-Click Optimization Presets & AI-Friendly JSON Config Template Import/Export Screen.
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
    var subTab by remember { mutableIntStateOf(0) } // 0 = 一键方案, 1 = AI / JSON 配置

    val installedUserPkgs = remember(state.apps) { state.apps.map { it.userPkg } }
    val appByKey = remember(state.apps) { state.apps.associateBy { it.userPkg } }
    val presets = remember { OptimizationPresets.allPresets() }

    var previewPreset by remember { mutableStateOf<Pair<OptimizationPreset, OptimizationTemplate>?>(null) }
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
            items = listOf("一键优化模板", "AI 定制 / 配置文件"),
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
                item(key = "preset_intro") {
                    Text(
                        text = "自动扫描本机已装应用并匹配规则，合并生效不会清空你原有的白名单与自定义设置。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                items(presets, key = { it.id }) { preset ->
                    val tpl = remember(preset, installedUserPkgs) { preset.buildTemplate(installedUserPkgs) }
                    val matchedCount = remember(tpl) { tpl.allReferencedPackages().size }

                    NoctisCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp,
                        onClick = { previewPreset = preset to tpl }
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
                                    text = if (matchedCount > 0) "匹配 $matchedCount 个" else "无匹配",
                                    tint = if (matchedCount > 0) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant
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

    // Preset Preview & Confirm BottomSheet
    previewPreset?.let { (preset, tpl) ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val matchedPkgs = remember(tpl) { tpl.allReferencedPackages().sorted() }
        val summaryLines = remember(tpl) { buildTemplateSummaryLines(tpl) }

        ModalBottomSheet(
            onDismissRequest = { previewPreset = null },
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
                Text(preset.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(preset.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("将合并以下优化项", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        if (summaryLines.isEmpty()) {
                            Text("本机未检测到此方案匹配的已安装应用。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            summaryLines.forEach { line ->
                                Text("• $line", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                if (matchedPkgs.isNotEmpty()) {
                    val names = matchedPkgs.take(18).joinToString("、") { appByKey[it]?.label ?: it.packageName } +
                        if (matchedPkgs.size > 18) " 等 ${matchedPkgs.size} 个" else ""
                    Text("涉及应用：$names", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { previewPreset = null },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("取消") }
                    Button(
                        onClick = {
                            vm.applyOptimizationTemplate(tpl, overrideMode = "merge")
                            previewPreset = null
                        },
                        enabled = tpl.totalRuleEntries > 0 || summaryLines.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f)
                    ) { Text("一键应用方案") }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Paste / Edit / Validate JSON Import BottomSheet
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

private fun buildTemplateSummaryLines(tpl: OptimizationTemplate): List<String> = buildList {
    tpl.freezeMethod?.let { add("冻结方式：${if (it == io.github.noctis.model.FreezeMethod.SUSPEND) "挂起（暗色图标）" else "停用（隐藏图标）"}") }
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
    if (tpl.imRelay.isNotEmpty()) add("灭霸式推送代收：${tpl.imRelay.size} 个 IM 应用")
    if (tpl.resident.isNotEmpty()) add("后台保护白名单：${tpl.resident.size} 个应用")
    if (tpl.dependencies.isNotEmpty()) add("自动解冻依赖关联：${tpl.dependencies.size} 组")
    if (tpl.freezeGroups.isNotEmpty()) add("冻结分组：${tpl.freezeGroups.size} 个")
}
