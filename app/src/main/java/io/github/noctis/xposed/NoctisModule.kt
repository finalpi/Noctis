package io.github.noctis.xposed

import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

class NoctisModule : XposedModule() {

    @Volatile
    private var engine: SystemServerEngine? = null

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        log(Log.INFO, TAG, "Loaded in process=${param.processName}, isSystemServer=${param.isSystemServer}")
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        val instance = SystemServerEngine(this, param.classLoader)
        engine = instance
        instance.start()
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        if (param.packageName == "com.android.providers.settings") {
            engine?.onSettingsProviderReady(param.classLoader)
        }
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        log(Log.INFO, TAG, "Hot reloading requested; preserving system_server references")
        engine?.let {
            param.setSavedInstanceState(it.captureState())
            it.stop()
        }
        engine = null
        return true
    }

    @Suppress("UNCHECKED_CAST")
    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        log(Log.INFO, TAG, "Hot reload complete in process=${param.processName}")
        if (param.isSystemServer) {
            val saved = param.savedInstanceState as? Map<String, Any?>
            val cl = (saved?.get("classLoader") as? ClassLoader)
                ?: Thread.currentThread().contextClassLoader
                ?: ClassLoader.getSystemClassLoader()
            val instance = SystemServerEngine(this, cl)
            engine = instance
            instance.start(saved)
        }
    }

    companion object {
        private const val TAG = "Noctis"
    }
}
