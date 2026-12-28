package io.github.noctis.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.service.LanAuditEntry
import io.github.noctis.service.LanConfigServer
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

@Composable
fun LanSyncScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val lan by LanConfigServer.state.collectAsState()
    var portInput by remember(lan.port) { mutableStateOf(lan.port.toString()) }

    LaunchedEffect(Unit) {
        vm.ensureLanServerInitialized()
        LanConfigServer.refreshLanUrls()
    }

    fun copyText(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        vm.postMessage("已复制 $label")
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
            RouteHelpRegistry.guideFor(FeatureRoute.LAN_SYNC)?.let { guide ->
                NoctisFirstTimeGuide(guide = guide)
            }
        }

        // 1. Server Status & Start/Stop Card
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
                                .background(
                                    (if (lan.running) ext.emerald else ext.frost).copy(alpha = 0.14f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.Lan,
                                contentDescription = null,
                                tint = if (lan.running) ext.emerald else ext.frost,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "局域网配置服务",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                NoctisPillBadge(
                                    text = if (lan.running) "运行中" else "已停止",
                                    tint = if (lan.running) ext.emerald else cs.onSurfaceVariant
                                )
                            }
                            Text(
                                if (lan.running) {
                                    "同一 Wi-Fi 下的电脑、AI 助手或浏览器可直接读写配置"
                                } else {
                                    "开启后可通过 HTTP API 让 AI 读取应用与配置并实时下发"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = lan.running,
                            onCheckedChange = { wantRun ->
                                if (wantRun) vm.startLanServer() else vm.stopLanServer()
                            }
                        )
                    }

                    if (lan.lastError.isNotBlank()) {
                        Text(
                            lan.lastError,
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.rose
                        )
                    }

                    if (lan.running && lan.urls.isNotEmpty()) {
                        NoctisDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("局域网访问地址", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            IconButton(
                                onClick = { LanConfigServer.refreshLanUrls() },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Outlined.Refresh, "刷新 IP", modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                            }
                        }
                        lan.urls.forEach { url ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(cs.surfaceVariant.copy(alpha = 0.5f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SelectionContainer(modifier = Modifier.weight(1f)) {
                                    Text(
                                        url,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                        color = ext.frost
                                    )
                                }
                                IconButton(
                                    onClick = { copyText("服务地址", url) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, "复制地址", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    Button(
                        onClick = { copyText("AI 连接指令", LanConfigServer.buildAiConnectPrompt()) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("一键复制给 AI 的连接指令（含地址与 Token）")
                    }

                    if (lan.hasRollbackBackup) {
                        OutlinedButton(
                            onClick = { vm.rollbackLastLanConfig() },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.amber)
                        ) {
                            Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("撤销上次远程修改（恢复备份）")
                        }
                    }
                }
            }
        }

        // 2. Security & Port Settings
        item {
            NoctisSectionHeader("安全与端口设置")
        }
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
                        Column(Modifier.weight(1f)) {
                            Text("启用 Token 认证（推荐）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("所有 /api/* 请求需携带 Bearer Token 或 ?token=", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        Switch(
                            checked = lan.authEnabled,
                            onCheckedChange = { LanConfigServer.setAuthEnabled(context, it) }
                        )
                    }

                    if (lan.authEnabled) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(cs.surfaceVariant.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Key, null, tint = ext.amber, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            SelectionContainer(modifier = Modifier.weight(1f)) {
                                Text(
                                    lan.authToken,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(
                                onClick = { copyText("Token", lan.authToken) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, "复制 Token", modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = {
                                    LanConfigServer.regenerateToken(context)
                                    vm.postMessage("已重新生成访问 Token")
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Outlined.Refresh, "重置 Token", modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    NoctisDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("只读模式", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("开启后仅允许 AI 读取应用与配置，拒绝一切远程写入", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        Switch(
                            checked = lan.readOnly,
                            onCheckedChange = { LanConfigServer.setReadOnly(context, it) }
                        )
                    }

                    NoctisDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = { if (it.length <= 5 && it.all(Char::isDigit)) portInput = it },
                            label = { Text("监听端口 (1024-65535)") },
                            singleLine = true,
                            enabled = !lan.running,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            enabled = !lan.running && (portInput.toIntOrNull() in 1024..65535) && portInput.toIntOrNull() != lan.port,
                            onClick = {
                                portInput.toIntOrNull()?.let { p ->
                                    LanConfigServer.setPort(context, p)
                                    vm.postMessage("监听端口已设为 $p")
                                }
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("保存端口")
                        }
                    }
                }
            }
        }

        // 3. API Quick Reference Card
        item {
            NoctisSectionHeader("支持的 AI 接口")
        }
        item {
            NoctisCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ApiDocRow("GET /api/info", "获取接口说明、设备概览与补丁示例")
                    ApiDocRow("GET /api/apps?thirdParty=1", "读取手机已装应用（含名称、包名、冻结/运行状态）")
                    ApiDocRow("GET /api/insights", "读取本地滚动使用习惯画像、误冻摩擦与 AI 优化线索")
                    ApiDocRow("GET /api/config", "读取当前完整配置（?format=template 可读模板）")
                    ApiDocRow("PATCH /api/config", "局部合并 / add & remove 增删名单 / 直接导入模板")
                    ApiDocRow("PUT /api/config", "整体替换完整 NoctisConfig JSON")
                    ApiDocRow("POST /api/rollback", "回滚至上次远程写入前的自动备份")
                    ApiDocRow("GET /api/status", "读取内核 Hook 状态与实时 RAM/ZRAM")
                }
            }
        }

        // 4. Live Audit Logs
        item {
            NoctisSectionHeader("实时访问记录 (${lan.auditLogs.size})")
        }
        if (lan.auditLogs.isEmpty()) {
            item {
                NoctisCard(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        NoctisEmptyState(
                            title = "暂无局域网请求",
                            subtitle = "开启服务并把连接指令发给 AI 后，这里会实时记录每次读取与修改"
                        )
                    }
                }
            }
        } else {
            items(lan.auditLogs) { entry ->
                AuditEntryRow(entry)
            }
        }
    }
}

@Composable
private fun ApiDocRow(endpoint: String, desc: String) {
    val ext = LocalNoctisColors.current
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            endpoint,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            color = ext.frost,
            fontWeight = FontWeight.Medium
        )
        Text(
            desc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AuditEntryRow(entry: LanAuditEntry) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val statusColor = when {
        entry.status in 200..299 -> ext.emerald
        entry.status in 400..499 -> ext.amber
        else -> ext.rose
    }
    NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 12.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NoctisPillBadge("${entry.status}", statusColor)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${entry.method} ${entry.path}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${entry.timeText} · ${entry.clientIp} · ${entry.detail}",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
