package io.github.noctis.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.noctis.config.ConfigRepository
import io.github.noctis.model.LaunchOtherAppMode
import io.github.noctis.model.LaunchOtherAppRule
import io.github.noctis.model.UserPkg
import io.github.noctis.root.RootAdvancedController
import io.github.noctis.root.RootAppController
import io.github.noctis.root.RootShell
import io.github.noctis.service.SystemRpcClient
import io.github.noctis.service.XposedBridgeClient
import io.github.noctis.ui.theme.NoctisTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Launch-Other-App interactive confirmation dialog:
 * Displays caller -> target app, Intent URI copy, "Remember" option, and Allow / Deny actions.
 */
class LaunchOtherAppAskActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        XposedBridgeClient.init()

        val callerPkg = intent?.getStringExtra("caller_pkg").orEmpty()
        val callerUserId = intent?.getIntExtra("caller_user_id", 0) ?: 0
        val targetPkg = intent?.getStringExtra("target_pkg").orEmpty()
        val targetUserId = intent?.getIntExtra("target_user_id", 0) ?: 0
        val intentUri = intent?.getStringExtra("intent_uri").orEmpty()
        @Suppress("DEPRECATION")
        val originalIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra("original_intent", Intent::class.java)
        } else {
            intent?.getParcelableExtra("original_intent")
        }

        if (callerPkg.isBlank() || targetPkg.isBlank()) {
            finish()
            return
        }

        val callerLabel = resolveLabel(callerPkg)
        val targetLabel = resolveLabel(targetPkg)
        val callerKey = UserPkg(callerUserId, callerPkg)

        setContent {
            NoctisTheme {
                val scope = rememberCoroutineScope()
                var rememberChoice by remember { mutableStateOf(false) }

                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text("打开其他应用确认", fontWeight = FontWeight.SemiBold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "「$callerLabel」正在请求跳转到「$targetLabel」，是否放行？",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "$callerPkg -> $targetPkg",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (intentUri.isNotBlank()) {
                                Text(
                                    text = intentUri,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(checked = rememberChoice, onCheckedChange = { rememberChoice = it })
                                Spacer(Modifier.width(4.dp))
                                Text("记住此选择（下次不再询问）", style = MaterialTheme.typography.bodySmall)
                            }
                            if (intentUri.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("IntentURI", intentUri))
                                        Toast.makeText(applicationContext, "已复制 Intent URI", Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Text("复制 Intent URI")
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(onClick = {
                            scope.launch {
                                val expiry = System.currentTimeMillis() + 15_000L
                                val token = "$callerPkg|$targetPkg|$expiry"
                                val targetUp = UserPkg(targetUserId, targetPkg)
                                withContext(Dispatchers.IO) {
                                    val pushedIpc = SystemRpcClient.pushLaunchOtherAllow(applicationContext, token)
                                    XposedBridgeClient.pushLaunchOtherAllowToken(token)
                                    if (!pushedIpc) {
                                        RootAdvancedController.writeLaunchOtherAllowToken(token)
                                    }
                                    if (rememberChoice) {
                                        val repo = ConfigRepository(applicationContext)
                                        val cfg = repo.load()
                                        val existing = cfg.launchOtherAppRules[callerKey]
                                            ?: LaunchOtherAppRule(LaunchOtherAppMode.ASK)
                                        val updatedRule = existing.copy(allowedTargets = existing.allowedTargets + targetPkg)
                                        val nextMap = cfg.launchOtherAppRules.toMutableMap().apply {
                                            put(callerKey, updatedRule)
                                        }
                                        repo.save(cfg.copy(launchOtherAppRules = nextMap), mirrorToSystemViaRoot = !pushedIpc && RootShell.isRootAvailable())
                                    }
                                }
                                if (originalIntent != null && targetUserId == 0) {
                                    originalIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { startActivity(originalIntent) }
                                        .onFailure {
                                            withContext(Dispatchers.IO) {
                                                SystemRpcClient.unfreezeAndLaunch(applicationContext, targetUp)
                                                    ?: RootAppController.unfreezeAndLaunch(applicationContext, targetUp)
                                            }
                                        }
                                } else {
                                    withContext(Dispatchers.IO) {
                                        SystemRpcClient.unfreezeAndLaunch(applicationContext, targetUp)
                                            ?: RootAppController.unfreezeAndLaunch(applicationContext, targetUp)
                                    }
                                }
                                finish()
                            }
                        }) { Text("允许") }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            if (rememberChoice) {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        val repo = ConfigRepository(applicationContext)
                                        val cfg = repo.load()
                                        val existing = cfg.launchOtherAppRules[callerKey]
                                        val kept = (existing?.allowedTargets ?: emptySet()) - targetPkg
                                        val nextMode = if (kept.isEmpty()) LaunchOtherAppMode.BLOCK_ALL else LaunchOtherAppMode.ALLOW_WHITELIST
                                        val nextMap = cfg.launchOtherAppRules.toMutableMap().apply {
                                            put(callerKey, LaunchOtherAppRule(nextMode, kept))
                                        }
                                        repo.save(cfg.copy(launchOtherAppRules = nextMap), mirrorToSystemViaRoot = RootShell.isRootAvailable())
                                    }
                                    Toast.makeText(applicationContext, "已记住拒绝 $callerLabel -> $targetLabel", Toast.LENGTH_SHORT).show()
                                    finish()
                                }
                            } else {
                                finish()
                            }
                        }) { Text("拒绝") }
                    }
                )
            }
        }
    }

    private fun resolveLabel(pkg: String): String = runCatching {
        val info = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(info).toString()
    }.getOrDefault(pkg)
}
