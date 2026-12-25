package io.github.noctis.config

import android.content.Context
import io.github.noctis.model.NoctisConfig
import io.github.noctis.root.RootAppController
import io.github.noctis.service.XposedBridgeClient

class ConfigRepository(context: Context) {

    private val localPrefs = context.applicationContext
        .getSharedPreferences(ConfigCodec.PREF_GROUP, Context.MODE_PRIVATE)

    fun load(rootFallback: Boolean = false): NoctisConfig {
        val remoteJson = XposedBridgeClient.readRemoteConfig()
        val localJson = localPrefs.getString(ConfigCodec.KEY_CONFIG_JSON, null)
        val remoteCfg = if (!remoteJson.isNullOrBlank()) ConfigCodec.decodeConfig(remoteJson) else null
        val localCfg = if (!localJson.isNullOrBlank()) ConfigCodec.decodeConfig(localJson) else null

        val chosen = when {
            remoteCfg != null && localCfg != null ->
                if (remoteCfg.updatedAtMs >= localCfg.updatedAtMs) remoteCfg else localCfg
            remoteCfg != null -> remoteCfg
            localCfg != null -> localCfg
            rootFallback -> {
                val sysJson = RootAppController.readSystemConfigJson()
                if (!sysJson.isNullOrBlank()) {
                    localPrefs.edit().putString(ConfigCodec.KEY_CONFIG_JSON, sysJson).apply()
                    XposedBridgeClient.syncConfig(sysJson)
                    ConfigCodec.decodeConfig(sysJson)
                } else {
                    NoctisConfig()
                }
            }
            else -> NoctisConfig()
        }
        return chosen
    }

    fun save(config: NoctisConfig, mirrorToSystemViaRoot: Boolean): SaveResult {
        val stamped = config.copy(updatedAtMs = System.currentTimeMillis())
        val json = ConfigCodec.encodeConfig(stamped)
        localPrefs.edit().putString(ConfigCodec.KEY_CONFIG_JSON, json).apply()
        val syncedRemote = XposedBridgeClient.syncConfig(json)
        val mirroredRoot = if (mirrorToSystemViaRoot) {
            RootAppController.mirrorSystemConfig(json)
        } else {
            false
        }
        return SaveResult(stamped, syncedRemote, mirroredRoot)
    }

    data class SaveResult(
        val config: NoctisConfig,
        val syncedToRemotePrefs: Boolean,
        val mirroredToSystemFile: Boolean
    )
}
