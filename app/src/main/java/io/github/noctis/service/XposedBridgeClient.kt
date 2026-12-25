package io.github.noctis.service

import io.github.noctis.config.ConfigCodec
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class XposedConnectionState(
    val connected: Boolean = false,
    val frameworkName: String = "",
    val frameworkVersion: String = "",
    val apiVersion: Int = 0,
    val scope: List<String> = emptyList(),
    val runningSystemServer: Boolean = false
) {
    val hasSystemScope: Boolean get() = "android" in scope || "system" in scope
}

object XposedBridgeClient {

    @Volatile
    private var service: XposedService? = null

    @Volatile
    private var registered = false

    private val _state = MutableStateFlow(XposedConnectionState())
    val state: StateFlow<XposedConnectionState> = _state.asStateFlow()

    @Volatile
    private var pendingConfigJson: String? = null

    fun init() {
        if (registered) return
        registered = true
        runCatching {
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(svc: XposedService) {
                    service = svc
                    refreshState(svc)
                    pendingConfigJson?.let { json ->
                        writeRemoteConfig(svc, json)
                    }
                }

                override fun onServiceDied(svc: XposedService) {
                    service = null
                    _state.value = XposedConnectionState(connected = false)
                }
            })
        }
    }

    fun refresh() {
        service?.let { refreshState(it) }
    }

    fun syncConfig(configJson: String): Boolean {
        pendingConfigJson = configJson
        val svc = service ?: return false
        return writeRemoteConfig(svc, configJson)
    }

    fun pushUnlockToken(token: String): Boolean {
        val svc = service ?: return false
        return runCatching {
            svc.getRemotePreferences(ConfigCodec.PREF_GROUP)
                .edit()
                .putString(ConfigCodec.KEY_APPLOCK_UNLOCK, token)
                .apply()
            true
        }.getOrDefault(false)
    }

    fun pushLaunchOtherAllowToken(token: String): Boolean {
        val svc = service ?: return false
        return runCatching {
            svc.getRemotePreferences(ConfigCodec.PREF_GROUP)
                .edit()
                .putString(ConfigCodec.KEY_LAUNCH_OTHER_ALLOW, token)
                .apply()
            true
        }.getOrDefault(false)
    }

    fun readRemoteConfig(): String? {
        val svc = service ?: return null
        return runCatching {
            svc.getRemotePreferences(ConfigCodec.PREF_GROUP)
                .getString(ConfigCodec.KEY_CONFIG_JSON, null)
        }.getOrNull()
    }

    private fun writeRemoteConfig(svc: XposedService, configJson: String): Boolean {
        return runCatching {
            val prefs = svc.getRemotePreferences(ConfigCodec.PREF_GROUP)
            prefs.edit().putString(ConfigCodec.KEY_CONFIG_JSON, configJson).apply()
            true
        }.getOrDefault(false)
    }

    private fun refreshState(svc: XposedService) {
        val scope = runCatching { svc.scope }.getOrDefault(emptyList())
        val targets = runCatching { svc.runningTargets }.getOrDefault(emptyList())
        val sysRunning = targets.any {
            it.processName == "system" || it.processName == "android" || it.processName == "system_server"
        }
        _state.value = XposedConnectionState(
            connected = true,
            frameworkName = runCatching { svc.frameworkName }.getOrDefault("LSPosed"),
            frameworkVersion = runCatching { svc.frameworkVersion }.getOrDefault(""),
            apiVersion = runCatching { svc.apiVersion }.getOrDefault(0),
            scope = scope,
            runningSystemServer = sysRunning
        )
    }
}
