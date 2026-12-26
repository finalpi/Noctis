package io.github.noctis.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.LocalNoctisBottomInset
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisPillBadge
import io.github.noctis.ui.theme.NoctisSectionHeader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LogsScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    val bottomInset = LocalNoctisBottomInset.current
    val status = state.runtimeStatus
    val timeFmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = { vm.refreshRuntimeStatusOnly() },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Refresh, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("刷新内核状态", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("NoctisConfig", vm.exportConfigJson()))
                        Toast.makeText(context, "已复制配置 JSON 到剪贴板", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("复制配置 JSON", maxLines = 1)
                }
            }
        }

        item {
            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("system_server 诊断摘要", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        NoctisPillBadge(
                            text = if (state.lspEngineActive) "纯 LSP · IPC 直连" else if (state.rootAvailable) "Root 回退" else "待激活",
                            tint = if (state.lspEngineActive) ext.emerald else if (state.rootAvailable) ext.frost else ext.amber
                        )
                    }
                    if (status == null) {
                        val xs = state.xposedState
                        Text(
                            text = buildString {
                                appendLine("尚未连接到 system_server 内核 IPC。")
                                appendLine("• LSPosed 服务：${if (xs.connected) "已连接 (${xs.frameworkName} ${xs.frameworkVersion}, API ${xs.apiVersion})" else "未连接"}")
                                appendLine("• 模块作用域：${if (xs.scope.isNotEmpty()) xs.scope.joinToString(", ") else "空"}")
                                appendLine("• system_server 注入状态：${if (xs.runningSystemServer) "已加载到 system_server" else "未检测到 system_server 进程"}")
                                appendLine("• IPC Ping 结果：${state.ipcPing.lastError.ifBlank { "无响应" }}")
                                append("• Root 回退：${if (state.rootAvailable) "可用" else "未授权"}")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val pidNote = if (state.ipcPing.systemServerPid > 0) " · PID ${state.ipcPing.systemServerPid}" else ""
                        Text(
                            text = "框架：${status.frameworkName} ${status.frameworkVersion} (API ${status.apiVersion}) · SDK ${status.sdkInt}$pidNote\n" +
                                "模式：${if (state.lspEngineActive) "纯 LSP Binder IPC" else "文件读取"} · 配置源：${status.configSource}\n" +
                                "启动于 ${timeFmt.format(Date(status.bootTimeMs))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        NoctisDivider()
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            NoctisPillBadge("解冻 ${status.unfreezeCount}", ext.frost)
                            NoctisPillBadge("冻结 ${status.freezeCount}", ext.frost)
                            NoctisPillBadge("强停 ${status.forceStopCount}", ext.rose)
                            NoctisPillBadge("自启拦截 ${status.startBlockedCount}", ext.amber)
                            NoctisPillBadge("唤醒锁 ${status.wakelockBlockedCount}", ext.amber)
                            NoctisPillBadge("跳应用 ${status.launchOtherBlockedCount}", ext.violet)
                            NoctisPillBadge("应用锁 ${status.appLockInterceptCount}", ext.emerald)
                            NoctisPillBadge("移花接木 ${status.trampolineCount}", ext.violet)
                            NoctisPillBadge("防删改 ${status.preventProtectCount}", ext.emerald)
                            NoctisPillBadge("隐私提醒 ${status.privacyRemindCount}", ext.amber)
                            NoctisPillBadge("快捷净化 ${status.shortcutFilterCount}", ext.frost)
                            NoctisPillBadge("情景触发 ${status.profileTriggerCount}", ext.violet)
                            NoctisPillBadge("乖巧 ${status.standbyCount}", ext.teal)
                        }
                        NoctisDivider()
                        Text("已挂载切点", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        status.hooks.forEach { (hookName, hookState) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(hookName, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                Text(
                                    text = hookState,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = if (hookState.startsWith("OK")) ext.emerald else ext.rose
                                )
                            }
                        }
                    }
                }
            }
        }

        if (status != null && status.events.isNotEmpty()) {
            item {
                NoctisSectionHeader("最近内核事件 (${status.events.size})")
            }
            items(status.events) { ev ->
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "[${ev.type}] ${ev.target}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = timeFmt.format(Date(ev.timestampMs)),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (ev.detail.isNotBlank()) {
                            Text(
                                text = ev.detail,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
