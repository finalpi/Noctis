package io.github.noctis.ui

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import io.github.noctis.config.ConfigRepository
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.UserPkg
import io.github.noctis.root.RootAdvancedController
import io.github.noctis.root.RootAppController
import io.github.noctis.service.ImPushDelegateReceiver
import io.github.noctis.service.SystemRpcClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Transparent trampoline for native pinned shortcuts (system_server IPC first, Root fallback):
 * - ACTION_LAUNCH_FROZEN: instantly unfreezes and launches target UserPkg (User 0 or User 999)
 * - ACTION_FREEZE_ALL: freezes active smartFreezePkgs in one tap
 * - ACTION_ONE_KEY_BOOST: safe One-Key Boost (+ optional Smart Freeze)
 */
class ShortcutLaunchActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val action = intent?.action

        when (action) {
            ACTION_ONE_KEY_BOOST -> {
                CoroutineScope(Dispatchers.IO).launch {
                    val res = SystemRpcClient.performOneKeyBoost(applicationContext) ?: run {
                        val cfg = ConfigRepository(applicationContext).load()
                        val apps = RootAppController.loadManagedApps(applicationContext, rootAvailable = true)
                        RootAdvancedController.performOneKeyBoost(apps, cfg)
                    }
                    val freezePart = if (res.frozenCount > 0) "、冻结 ${res.frozenCount} 个" else ""
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            applicationContext,
                            "Noctis 加速：强停 ${res.stoppedCount} 个$freezePart，释放 +${res.freedMb} MB",
                            Toast.LENGTH_SHORT
                        ).show()
                        finish()
                    }
                }
            }
            ACTION_FREEZE_ALL -> {
                CoroutineScope(Dispatchers.IO).launch {
                    val cfg = ConfigRepository(applicationContext).load()
                    val res = SystemRpcClient.freezeActiveOnly(applicationContext, null, cfg.freezeMethod) ?: run {
                        val targets = PolicyEngine.packagesToFreezeOnScreenOff(
                            cfg.copy(smartFreezeScreenOffEnabled = true),
                            null,
                            emptySet()
                        )
                        RootAppController.freezeActiveOnly(targets, cfg.freezeMethod, applicationContext)
                    }
                    val msg = if (res.frozenCount > 0) {
                        "Noctis 已冻结 ${res.frozenCount} 个已激活应用"
                    } else {
                        "当前无已激活应用（${res.totalCandidates} 个均已冻结）"
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
            }
            ACTION_LAUNCH_FROZEN -> {
                val pkg = intent?.getStringExtra(EXTRA_PACKAGE_NAME)
                val userId = intent?.getIntExtra(EXTRA_USER_ID, 0) ?: 0
                if (pkg.isNullOrBlank()) {
                    finish()
                    return
                }
                CoroutineScope(Dispatchers.IO).launch {
                    ImPushDelegateReceiver.clearDelegatedNotification(applicationContext, pkg, userId)
                    val target = UserPkg(userId, pkg)
                    val ok = SystemRpcClient.unfreezeAndLaunch(applicationContext, target)
                        ?: RootAppController.unfreezeAndLaunch(applicationContext, target)
                    withContext(Dispatchers.Main) {
                        if (!ok) {
                            Toast.makeText(applicationContext, "解冻启动失败: $pkg", Toast.LENGTH_SHORT).show()
                        }
                        finish()
                    }
                }
            }
            else -> finish()
        }
    }

    companion object {
        const val ACTION_LAUNCH_FROZEN = "io.github.noctis.ACTION_LAUNCH_FROZEN"
        const val ACTION_FREEZE_ALL = "io.github.noctis.ACTION_FREEZE_ALL"
        const val ACTION_ONE_KEY_BOOST = "io.github.noctis.ACTION_ONE_KEY_BOOST"
        const val EXTRA_PACKAGE_NAME = "pkg"
        const val EXTRA_USER_ID = "user_id"
    }
}
