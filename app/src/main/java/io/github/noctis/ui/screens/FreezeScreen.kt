package io.github.noctis.ui.screens

import android.content.Intent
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
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.model.FreezeMethod
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.FreezeDrawerActivity
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FreezeScreen(
    state: MainUiState,
    vm: MainViewModel
) {
    val context = LocalContext.current
    val cfg = state.config
    var query by remember { mutableStateOf("") }
    var onlySelected by remember { mutableStateOf(false) }
    var showSystem by remember { mutableStateOf(false) }
    var onlyDualUsers by remember { mutableStateOf(false) }

    val freezeSet = cfg.smartFreezePkgs
    val activeFreezeCount = remember(state.apps, freezeSet) {
        state.apps.count { it.userPkg in freezeSet && !it.isFrozen }
    }
    val filtered = remember(state.apps, freezeSet, query, onlySelected, showSystem, onlyDualUsers) {
        val q = query.trim().lowercase()
        state.apps
            .asSequence()
            .filter { showSystem || !it.isSystem || it.userPkg in freezeSet }
            .filter { !onlySelected || it.userPkg in freezeSet }
            .filter { !onlyDualUsers || it.userPkg.userId != 0 }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
            .sortedWith(
                compareByDescending<ManagedAppInfo> { it.userPkg in freezeSet }
                    .thenByDescending { it.isFrozen }
                    .thenBy { it.userPkg.userId }
                    .thenBy { it.label.lowercase() }
            )
            .toList()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("熄屏自动冻结", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(checked = cfg.smartFreezeScreenOffEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(smartFreezeScreenOffEnabled = v) } })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("按需自动解冻启动（智能唤醒，含深链/支付跳转）", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = cfg.enableOnLaunchEnabled, onCheckedChange = { v -> vm.updateConfig { it.copy(enableOnLaunchEnabled = v) } })
                    }
                    Text("冻结保护与触发策略", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = cfg.smartFreezeSkipForeground,
                            onClick = { vm.updateConfig { it.copy(smartFreezeSkipForeground = !it.smartFreezeSkipForeground) } },
                            label = { Text("前台不冻结") }
                        )
                        FilterChip(
                            selected = cfg.smartFreezeSkipAudio,
                            onClick = { vm.updateConfig { it.copy(smartFreezeSkipAudio = !it.smartFreezeSkipAudio) } },
                            label = { Text("播放音频不冻结") }
                        )
                        FilterChip(
                            selected = cfg.smartFreezeSkipNotification,
                            onClick = { vm.updateConfig { it.copy(smartFreezeSkipNotification = !it.smartFreezeSkipNotification) } },
                            label = { Text("有通知不冻结") }
                        )
                        FilterChip(
                            selected = cfg.smartFreezeOnTaskRemovedEnabled,
                            onClick = { vm.updateConfig { it.copy(smartFreezeOnTaskRemovedEnabled = !it.smartFreezeOnTaskRemovedEnabled) } },
                            label = { Text("划卡自动冻结") }
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = cfg.enableOnLaunchByDefault,
                            onClick = { vm.updateConfig { it.copy(enableOnLaunchByDefault = !it.enableOnLaunchByDefault) } },
                            label = { Text("加入冻结默认开启智能唤醒") }
                        )
                        FilterChip(
                            selected = cfg.smartFreezeShowTips,
                            onClick = { vm.updateConfig { it.copy(smartFreezeShowTips = !it.smartFreezeShowTips) } },
                            label = { Text("冻结/解冻弹出提示") }
                        )
                    }
                    DelayChipRow("熄屏冻结延迟", cfg.smartFreezeDelaySeconds) { sec ->
                        vm.updateConfig { it.copy(smartFreezeDelaySeconds = sec) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("模式", style = MaterialTheme.typography.labelMedium)
                        FilterChip(
                            selected = cfg.freezeMethod == FreezeMethod.DISABLE,
                            onClick = { vm.updateConfig { it.copy(freezeMethod = FreezeMethod.DISABLE) } },
                            label = { Text("停用 (彻底隔离)") }
                        )
                        FilterChip(
                            selected = cfg.freezeMethod == FreezeMethod.SUSPEND,
                            onClick = { vm.updateConfig { it.copy(freezeMethod = FreezeMethod.SUSPEND) } },
                            label = { Text("挂起 (保留灰图标)") }
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { vm.freezeAllSmartFreeze() }, enabled = !state.busy, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.AcUnit, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (activeFreezeCount > 0) "冻结已激活 ($activeFreezeCount)" else "冻结已激活")
                        }
                        OutlinedButton(onClick = { vm.unfreezeAllSmartFreeze() }, enabled = !state.busy, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.WbSunny, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("解冻全部")
                        }
                        OutlinedButton(onClick = { context.startActivity(Intent(context, FreezeDrawerActivity::class.java)) }) {
                            Icon(Icons.Outlined.Apps, null, Modifier.size(16.dp))
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = { vm.pinDrawerShortcut() }, label = { Text("固定冻结抽屉") }, leadingIcon = { Icon(Icons.Outlined.PushPin, null, Modifier.size(16.dp)) })
                        AssistChip(onClick = { vm.pinFreezeAllShortcut() }, label = { Text("固定一键冻结") }, leadingIcon = { Icon(Icons.Outlined.PushPin, null, Modifier.size(16.dp)) })
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索应用（${filtered.size} / 已冻结名单 ${freezeSet.size}）") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = onlySelected, onClick = { onlySelected = !onlySelected }, label = { Text("已加入冻结 (${freezeSet.size})") })
                    FilterChip(selected = onlyDualUsers, onClick = { onlyDualUsers = !onlyDualUsers }, label = { Text("仅双开用户") })
                    FilterChip(selected = showSystem, onClick = { showSystem = !showSystem }, label = { Text("显示系统应用") })
                }
            }
        }

        items(filtered, key = { it.userPkg.toKey() }) { app ->
            val inFreeze = app.userPkg in freezeSet
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = if (inFreeze) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)) else CardDefaults.cardColors()
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIconImage(app.userPkg.packageName, app.label, app.isFrozen)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (app.userPkg.userId != 0) MiniTag("双开${app.userPkg.userId}")
                                if (app.isFrozen) MiniTag(if (app.isSuspended) "已挂起" else "已冻结")
                                else if (app.isRunning) MiniTag("运行中")
                            }
                            Text(app.userPkg.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Switch(checked = inFreeze, onCheckedChange = { vm.toggleSmartFreeze(app.userPkg) })
                    }
                    if (inFreeze || app.isFrozen) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (cfg.enableOnLaunchEnabled && inFreeze) {
                                MiniTag("智能唤醒")
                            } else {
                                Spacer(Modifier.width(1.dp))
                            }
                            Row {
                                IconButton(onClick = { vm.launchApp(app) }) { Icon(Icons.Outlined.PlayArrow, "解冻并启动") }
                                IconButton(onClick = { if (app.isFrozen) vm.unfreezeSingle(app) else vm.freezeSingle(app) }) {
                                    Icon(if (app.isFrozen) Icons.Outlined.WbSunny else Icons.Outlined.AcUnit, if (app.isFrozen) "解冻" else "冻结")
                                }
                                IconButton(onClick = { vm.pinAppShortcut(app) }) { Icon(Icons.Outlined.PushPin, "创建桌面快捷方式") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MiniTag(text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
