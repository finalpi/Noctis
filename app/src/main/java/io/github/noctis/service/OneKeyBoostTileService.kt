package io.github.noctis.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import io.github.noctis.config.ConfigRepository
import io.github.noctis.root.RootAdvancedController
import io.github.noctis.root.RootAppController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android Quick Settings Tile for safe One-Key Boost (system_server IPC first, Root fallback).
 */
class OneKeyBoostTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.state = Tile.STATE_INACTIVE
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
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
            }
        }
    }
}
