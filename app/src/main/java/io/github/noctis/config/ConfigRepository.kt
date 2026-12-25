package io.github.noctis.config

import android.content.Context
import io.github.noctis.model.NoctisConfig
import io.github.noctis.root.RootAppController
import io.github.noctis.service.SystemRpcClient
import io.github.noctis.service.XposedBridgeClient

class ConfigRepository(context: Context) {

    private val appContext = context.applicationContext
    private val localPrefs = appContext
        .getSharedPreferences(ConfigCodec.PREF_GROUP, Context.MODE_PRIVATE)

    fun load(rootFallback: Boolean = false): NoctisConfig {
        val ipcCfg = SystemRpcClient.getConfig(appContext)
        val remoteJson = XposedBridgeClient.readRemoteConfig()
        val localJson = localPrefs.getString(ConfigCodec.KEY_CONFIG_JSON, null)
        val remoteCfg = if (!remoteJson.isNullOrBlank()) ConfigCodec.decodeConfig(remoteJson) else null
        val localCfg = if (!localJson.isNullOrBlank()) ConfigCodec.decodeConfig(localJson) else null

        val best = listOfNotNull(ipcCfg, remoteCfg, localCfg).maxByOrNull { it.updatedAtMs }
        if (best != null) {
            // Keep localPrefs hydrated from system_server IPC if newer
            if (ipcCfg != null && (localCfg == null || ipcCfg.updatedAtMs > localCfg.updatedAtMs)) {
                localPrefs.edit().putString(ConfigCodec.KEY_CONFIG_JSON, ConfigCodec.encodeConfig(ipcCfg)).apply()
            } else if (ipcCfg != null && best.updatedAtMs > ipcCfg.updatedAtMs) {
                // Hydrate system_server IPC with newer local/remote config saved before reboot
                SystemRpcClient.saveConfig(appContext, ConfigCodec.encodeConfig(best))
            }
            return best
        }

        if (rootFallback) {
            val sysJson = RootAppController.readSystemConfigJson()
            if (!sysJson.isNullOrBlank()) {
                localPrefs.edit().putString(ConfigCodec.KEY_CONFIG_JSON, sysJson).apply()
                XposedBridgeClient.syncConfig(sysJson)
                return ConfigCodec.decodeConfig(sysJson)
            }
        }
        return NoctisConfig()
    }

    fun save(config: NoctisConfig, mirrorToSystemViaRoot: Boolean): SaveResult {
        val stamped = config.copy(updatedAtMs = System.currentTimeMillis())
        val json = ConfigCodec.encodeConfig(stamped)
        localPrefs.edit().putString(ConfigCodec.KEY_CONFIG_JSON, json).apply()
        val syncedIpc = SystemRpcClient.saveConfig(appContext, json)
        val syncedRemote = XposedBridgeClient.syncConfig(json)
        val mirroredRoot = if (!syncedIpc && mirrorToSystemViaRoot) {
            RootAppController.mirrorSystemConfig(json)
        } else {
            syncedIpc
        }
        return SaveResult(stamped, syncedRemote || syncedIpc, mirroredRoot)
    }

    data class SaveResult(
        val config: NoctisConfig,
        val syncedToRemotePrefs: Boolean,
        val mirroredToSystemFile: Boolean
    )
}
