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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
    val status = state.runtimeStatus
    val timeFmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = { vm.refreshRuntimeStatusOnly() },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("刷新内核状态")
                }
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("NoctisConfig", vm.exportConfigJson()))
                        Toast.makeText(context, "已复制配置 JSON 到剪贴板", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("复制配置 JSON")
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("system_server 诊断摘要", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        MiniTag(
                            if (state.lspEngineActive) "纯 LSP 零 Root · IPC 直连"
                            else if (state.rootAvailable) "Root 回退模式"
                            else "待重启激活"
                        )
                    }
                    if (status == null) {
                        Text(
                            text = "尚未连接到 system_server 内核 IPC。\n纯 LSP 模式无需授予 Root 权限：请先在 LSPosed 中启用「Noctis」（作用域已锁定为系统框架 system）并重启一次手机；重启后所有 29 项功能与实时诊断将通过系统级 Binder IPC 零 Root 接管。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val pidNote = if (state.ipcPing.systemServerPid > 0) " · PID ${state.ipcPing.systemServerPid}" else ""
                        Text(
                            text = "框架：${status.frameworkName} ${status.frameworkVersion} (API ${status.apiVersion}) · SDK ${status.sdkInt}$pidNote\n" +
                                "运行模式：${if (state.lspEngineActive) "纯 LSP Binder IPC（零 Root）" else "文件读取"} · 配置源：${status.configSource}\n" +
                                "启动于 ${timeFmt.format(Date(status.bootTimeMs))}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniTag("解冻 ${status.unfreezeCount}")
                            MiniTag("冻结 ${status.freezeCount}")
                            MiniTag("强停 ${status.forceStopCount}")
                            MiniTag("自启拦截 ${status.startBlockedCount}")
                            MiniTag("唤醒锁 ${status.wakelockBlockedCount}")
                            MiniTag("跳应用拦截 ${status.launchOtherBlockedCount}")
                            MiniTag("应用锁 ${status.appLockInterceptCount}")
                            MiniTag("移花接木 ${status.trampolineCount}")
                            MiniTag("防删改 ${status.preventProtectCount}")
                            MiniTag("隐私提醒 ${status.privacyRemindCount}")
                            MiniTag("快捷净化 ${status.shortcutFilterCount}")
                            MiniTag("情景触发 ${status.profileTriggerCount}")
                            MiniTag("乖巧 ${status.standbyCount}")
                        }
                        Text("已挂载切点", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
                                    color = if (hookState.startsWith("OK")) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (status != null && status.events.isNotEmpty()) {
            item {
                Text(
                    "最近内核事件（最新 ${status.events.size} 条）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            items(status.events) { ev ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "[${ev.type}] ${ev.target}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = timeFmt.format(Date(ev.timestampMs)),
                                style = MaterialTheme.typography.labelSmall,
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
