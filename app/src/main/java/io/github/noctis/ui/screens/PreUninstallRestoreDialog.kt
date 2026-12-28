package io.github.noctis.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.LocalNoctisColors

/**
 * Shared Pre-Uninstall Safety Restore Dialog (accessible from Home Settings & Toolbox).
 * Ensures users never accidentally leave apps suspended/disabled, sensors stuck, or prevent-uninstall
 * enabled when uninstalling Noctis or disabling the module.
 */
@Composable
fun PreUninstallRestoreDialog(
    state: MainUiState,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val frozenUserCount = remember(state.apps) { state.apps.count { !it.isSystem && it.isFrozen } }
    val proxyCount = state.installedProxyApps.size
    val tempShareCount = state.config.virtualGalleryTempItems.size

    var includeAllFrozen by remember { mutableStateOf(true) }
    var uninstallProxies by remember { mutableStateOf(proxyCount > 0) }
    var clearTempShares by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("卸载前一键安全恢复", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "将在卸载或停用 Noctis 前自动解冻全部已挂起/停用的应用，关闭应用锁、传感器拦截、防卸载与虚拟相册限制，避免卸载后应用残留异常。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                RestoreOptionRow(
                    title = "恢复全部已冻结的第三方应用（当前 $frozenUserCount 个）",
                    subtitle = "解除挂起（暗色图标）与停用（隐藏图标）状态",
                    checked = includeAllFrozen,
                    onCheckedChange = { includeAllFrozen = it }
                )

                if (proxyCount > 0) {
                    RestoreOptionRow(
                        title = "同时卸载 Noctis 创建的代理应用（$proxyCount 个）",
                        subtitle = "清理桌面「xx代理」独立快捷安装包",
                        checked = uninstallProxies,
                        onCheckedChange = { uninstallProxies = it }
                    )
                }

                RestoreOptionRow(
                    title = "清理虚拟相册临时映射（当前 $tempShareCount 项）",
                    subtitle = "仅清理 Pictures/NoctisShare 映射，绝不删除原图",
                    checked = clearTempShares,
                    onCheckedChange = { clearTempShares = it }
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            vm.restoreAllBeforeUninstall(
                                includeAllFrozenUserApps = includeAllFrozen,
                                uninstallProxies = uninstallProxies,
                                clearVirtualGalleryShares = clearTempShares,
                                launchSystemUninstallAfter = false
                            )
                        },
                        enabled = !state.busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("仅恢复全部状态（暂不卸载）")
                    }
                    Button(
                        onClick = {
                            onDismiss()
                            vm.restoreAllBeforeUninstall(
                                includeAllFrozenUserApps = includeAllFrozen,
                                uninstallProxies = uninstallProxies,
                                clearVirtualGalleryShares = clearTempShares,
                                launchSystemUninstallAfter = true
                            )
                        },
                        enabled = !state.busy,
                        colors = ButtonDefaults.buttonColors(containerColor = ext.rose),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("恢复全部并前往卸载 Noctis")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun RestoreOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
