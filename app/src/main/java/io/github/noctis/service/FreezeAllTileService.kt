package io.github.noctis.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import io.github.noctis.config.ConfigRepository
import io.github.noctis.model.PolicyEngine
import io.github.noctis.root.RootAppController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FreezeAllTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "一键冻结"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val repo = ConfigRepository(applicationContext)
            val cfg = repo.load()
            val res = SystemRpcClient.freezeActiveOnly(applicationContext, null, cfg.freezeMethod)
                ?: run {
                    val targets = PolicyEngine.packagesToFreezeOnScreenOff(
                        config = cfg.copy(smartFreezeScreenOffEnabled = true),
                        foreground = null,
                        audioFocusPkgs = emptySet()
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
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
