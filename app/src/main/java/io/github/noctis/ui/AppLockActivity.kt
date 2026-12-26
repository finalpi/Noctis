package io.github.noctis.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.noctis.config.ConfigRepository
import io.github.noctis.model.AppLockMethod
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PinHasher
import io.github.noctis.model.UserPkg
import io.github.noctis.root.RootAdvancedController
import io.github.noctis.root.RootAppController
import io.github.noctis.service.SystemRpcClient
import io.github.noctis.service.XposedBridgeClient
import io.github.noctis.ui.theme.NoctisTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen App Lock activity supporting 3 verification methods:
 * - PIN: SHA-256 hashed 4~6 digit PIN
 * - SYSTEM: Native Android KeyguardManager Biometric / Device Credential prompt
 * - TIME_HHMM: Current local time dynamic 4-digit password (HHmm)
 */
class AppLockActivity : ComponentActivity() {

    private var targetPkg: String = ""
    private var targetUserId: Int = 0
    private var appLabel: String = ""
    private var originalIntent: Intent? = null
    private var cfg: NoctisConfig = NoctisConfig()

    private val systemCredentialLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            CoroutineScope(Dispatchers.Main).launch {
                completeUnlock()
            }
        } else {
            cancelAndGoHome()
        }
    }

    private fun cancelAndGoHome() {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        runCatching { startActivity(home) }
        finishAndRemoveTask()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        XposedBridgeClient.init()

        targetPkg = intent?.getStringExtra("target_pkg").orEmpty()
        targetUserId = intent?.getIntExtra("target_user_id", 0) ?: 0
        @Suppress("DEPRECATION")
        originalIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra("original_intent", Intent::class.java)
        } else {
            intent?.getParcelableExtra("original_intent")
        }

        if (targetPkg.isBlank()) {
            finish()
            return
        }

        cfg = ConfigRepository(applicationContext).load()
        appLabel = runCatching {
            val info = packageManager.getApplicationInfo(targetPkg, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(targetPkg)

        var systemPromptAvailable = false
        if (cfg.appLockMethod == AppLockMethod.SYSTEM) {
            systemPromptAvailable = launchSystemCredentialPrompt()
        }

        setContent {
            NoctisTheme {
                BackHandler { cancelAndGoHome() }
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (cfg.appLockMethod == AppLockMethod.SYSTEM && systemPromptAvailable) {
                        SystemLockWaitingScreen(
                            appLabel = appLabel,
                            customHint = cfg.appLockCustomHint,
                            onRetry = { launchSystemCredentialPrompt() },
                            onCancel = { cancelAndGoHome() }
                        )
                    } else {
                        AppLockKeypadScreen(
                            appLabel = appLabel,
                            method = if (cfg.appLockMethod == AppLockMethod.TIME_HHMM) AppLockMethod.TIME_HHMM else AppLockMethod.PIN,
                            storedHash = cfg.appLockPinHash,
                            customHint = cfg.appLockCustomHint,
                            onVerified = { completeUnlock() },
                            onCancel = { cancelAndGoHome() }
                        )
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun launchSystemCredentialPrompt(): Boolean {
        val km = getSystemService(KeyguardManager::class.java) ?: return false
        if (!km.isDeviceSecure) return false
        val hint = cfg.appLockCustomHint.ifBlank { "请验证指纹、面容或系统锁屏密码" }
        val credIntent = km.createConfirmDeviceCredentialIntent("应用锁 · $appLabel", hint) ?: return false
        return runCatching {
            systemCredentialLauncher.launch(credIntent)
            true
        }.getOrDefault(false)
    }

    private suspend fun completeUnlock() {
        val expiry = System.currentTimeMillis() + cfg.appLockTimeoutSeconds * 1000L
        val token = "${UserPkg(targetUserId, targetPkg).toKey()}|$expiry"
        val target = UserPkg(targetUserId, targetPkg)
        withContext(Dispatchers.IO) {
            val pushedIpc = SystemRpcClient.pushAppLockUnlock(applicationContext, token)
            XposedBridgeClient.pushUnlockToken(token)
            if (!pushedIpc) {
                RootAdvancedController.writeAppLockUnlockToken(token)
            }
        }
        val orig = originalIntent
        if (orig != null && targetUserId == 0) {
            orig.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { startActivity(orig) }
                .onFailure {
                    withContext(Dispatchers.IO) {
                        SystemRpcClient.unfreezeAndLaunch(applicationContext, target)
                            ?: RootAppController.unfreezeAndLaunch(applicationContext, target)
                    }
                }
        } else {
            withContext(Dispatchers.IO) {
                SystemRpcClient.unfreezeAndLaunch(applicationContext, target)
                    ?: RootAppController.unfreezeAndLaunch(applicationContext, target)
            }
        }
        Toast.makeText(applicationContext, "已解锁 $appLabel", Toast.LENGTH_SHORT).show()
        finish()
    }

    @Composable
    private fun SystemLockWaitingScreen(
        appLabel: String,
        customHint: String,
        onRetry: () -> Unit,
        onCancel: () -> Unit
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Outlined.Fingerprint, null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(14.dp))
            Text("应用锁 · $appLabel", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(
                text = customHint.ifBlank { "正在调用系统指纹 / 锁屏验证" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onRetry) { Text("重新验证") }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onCancel) { Text("取消") }
        }
    }

    @Composable
    private fun AppLockKeypadScreen(
        appLabel: String,
        method: AppLockMethod,
        storedHash: String,
        customHint: String,
        onVerified: suspend () -> Unit,
        onCancel: () -> Unit
    ) {
        val scope = rememberCoroutineScope()
        var pin by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }

        fun matches(candidate: String): Boolean = when (method) {
            AppLockMethod.TIME_HHMM -> candidate == PinHasher.currentTimePassword()
            else -> PinHasher.verify(candidate, storedHash)
        }

        fun submit(candidate: String) {
            if (!matches(candidate)) {
                error = if (method == AppLockMethod.TIME_HHMM) "时间密码错误（请输入当前 HHmm）" else "PIN 密码错误，请重试"
                pin = ""
                return
            }
            scope.launch { onVerified() }
        }

        val defaultPrompt = if (method == AppLockMethod.TIME_HHMM) {
            "请输入当前 24 小时制时间密码 (HHmm)"
        } else {
            "请输入 4~6 位 PIN 密码解锁"
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Outlined.Lock, null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text("应用锁 · $appLabel", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                text = error ?: customHint.ifBlank { defaultPrompt },
                color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = "•".repeat(pin.length).ifEmpty { "○ ○ ○ ○" },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(24.dp))

            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("C", "0", "OK")
            )
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(0.78f),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { key ->
                        FilledTonalButton(
                            onClick = {
                                error = null
                                when (key) {
                                    "C" -> if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                    "OK" -> if (pin.length >= 4) submit(pin) else error = "至少输入 4 位数字"
                                    else -> {
                                        if (pin.length < 6) {
                                            pin += key
                                            if (pin.length >= 4 && matches(pin)) {
                                                submit(pin)
                                            }
                                        }
                                    }
                                }
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(68.dp)
                        ) {
                            if (key == "C") {
                                Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = "退格")
                            } else {
                                Text(key, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onCancel) {
                Text("取消")
            }
        }
    }
}
