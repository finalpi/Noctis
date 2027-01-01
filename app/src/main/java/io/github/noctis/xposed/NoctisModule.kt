package io.github.noctis.xposed

import android.util.Log
import android.view.ViewGroup
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

class NoctisModule : XposedModule() {

    @Volatile
    private var currentProcessName: String = ""

    @Volatile
    private var engine: SystemServerEngine? = null

    @Volatile
    private var mediaHook: MediaProviderHook? = null

    @Volatile
    private var systemUiTrafficHook: SystemUiTrafficHook? = null

    @Volatile
    private var systemUiClassLoader: ClassLoader? = null

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        currentProcessName = param.processName
        log(Log.INFO, TAG, "Loaded in process=${param.processName}, isSystemServer=${param.isSystemServer}")
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        val instance = SystemServerEngine(this, param.classLoader)
        engine = instance
        instance.start()
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        when (param.packageName) {
            "com.android.providers.settings" -> engine?.onSettingsProviderReady(param.classLoader)
            "com.android.providers.media.module",
            "com.google.android.providers.media.module",
            "com.android.providers.media" -> {
                if (mediaHook == null) {
                    mediaHook = MediaProviderHook(this, param.classLoader, param.packageName).also { it.install() }
                }
            }
            "com.android.systemui" -> {
                // Skip ephemeral helper subprocesses such as com.android.systemui:screenshot
                if (currentProcessName.isNotBlank() && currentProcessName != "com.android.systemui") {
                    return
                }
                if (systemUiTrafficHook == null) {
                    systemUiClassLoader = param.classLoader
                    systemUiTrafficHook = SystemUiTrafficHook(this, param.classLoader).also { it.install() }
                }
            }
        }
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        log(Log.INFO, TAG, "Hot reloading requested; preserving runtime references")
        val state = hashMapOf<String, Any?>()
        engine?.let {
            state.putAll(it.captureState())
            it.stop()
        }
        engine = null
        systemUiTrafficHook?.let {
            it.captureStatusBarRoot()?.let { root -> state["statusBarRoot"] = root }
            it.destroy()
        }
        systemUiClassLoader?.let { state["systemUiClassLoader"] = it }
        systemUiTrafficHook = null
        if (state.isNotEmpty()) {
            param.setSavedInstanceState(state)
        }
        return true
    }

    @Suppress("UNCHECKED_CAST")
    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        currentProcessName = param.processName
        log(Log.INFO, TAG, "Hot reload complete in process=${param.processName}")
        val saved = param.savedInstanceState as? Map<String, Any?>
        if (param.isSystemServer) {
            val cl = (saved?.get("classLoader") as? ClassLoader)
                ?: Thread.currentThread().contextClassLoader
                ?: ClassLoader.getSystemClassLoader()
            val instance = SystemServerEngine(this, cl)
            engine = instance
            instance.start(saved)
        } else if (param.processName == "com.android.systemui") {
            val root = saved?.get("statusBarRoot") as? ViewGroup
            // Recover SystemUI's real PathClassLoader even when hot-reloading from an older build
            // that didn't save systemUiClassLoader (PhoneStatusBarView is loaded by SystemUI's ClassLoader).
            val cl = (saved?.get("systemUiClassLoader") as? ClassLoader)
                ?: root?.javaClass?.classLoader
                ?: Thread.currentThread().contextClassLoader
                ?: ClassLoader.getSystemClassLoader()
            systemUiClassLoader = cl
            systemUiTrafficHook = SystemUiTrafficHook(this, cl).also { it.install(root) }
        }
    }

    companion object {
        private const val TAG = "Noctis"
    }
}
