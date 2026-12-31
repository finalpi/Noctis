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

    fun saveLocalImmediate(config: NoctisConfig, synchronous: Boolean = false) {
        val json = ConfigCodec.encodeConfig(config)
        val editor = localPrefs.edit().putString(ConfigCodec.KEY_CONFIG_JSON, json)
        if (synchronous) editor.commit() else editor.apply()
    }

    fun load(rootFallback: Boolean = false): NoctisConfig {
        val ipcCfg = SystemRpcClient.getConfig(appContext)
        val remoteJson = XposedBridgeClient.readRemoteConfig()
        val localJson = localPrefs.getString(ConfigCodec.KEY_CONFIG_JSON, null)
        val remoteCfg = if (!remoteJson.isNullOrBlank()) ConfigCodec.decodeConfig(remoteJson) else null
        val localCfg = if (!localJson.isNullOrBlank()) ConfigCodec.decodeConfig(localJson) else null

        // Prefer localCfg -> remoteCfg -> ipcCfg on timestamp tie:
        // If APK was updated before a reboot, old system_server may strip newly-added fields while keeping updatedAtMs.
        val best = listOfNotNull(localCfg, remoteCfg, ipcCfg).maxByOrNull { it.updatedAtMs }
        if (best != null) {
            if (ipcCfg != null && (localCfg == null || ipcCfg.updatedAtMs > localCfg.updatedAtMs)) {
                localPrefs.edit().putString(ConfigCodec.KEY_CONFIG_JSON, ConfigCodec.encodeConfig(ipcCfg)).commit()
            } else if (ipcCfg != null && best.updatedAtMs > ipcCfg.updatedAtMs) {
                SystemRpcClient.saveConfig(appContext, ConfigCodec.encodeConfig(best))
            }
            return best
        }

        if (rootFallback) {
            val sysJson = RootAppController.readSystemConfigJson()
            if (!sysJson.isNullOrBlank()) {
                localPrefs.edit().putString(ConfigCodec.KEY_CONFIG_JSON, sysJson).commit()
                XposedBridgeClient.syncConfig(sysJson)
                return ConfigCodec.decodeConfig(sysJson)
            }
        }
        return NoctisConfig()
    }

    fun save(config: NoctisConfig, mirrorToSystemViaRoot: Boolean): SaveResult {
        val stamped = if (config.updatedAtMs > 0L) config else config.copy(updatedAtMs = System.currentTimeMillis())
        val json = ConfigCodec.encodeConfig(stamped)
        localPrefs.edit().putString(ConfigCodec.KEY_CONFIG_JSON, json).commit()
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
