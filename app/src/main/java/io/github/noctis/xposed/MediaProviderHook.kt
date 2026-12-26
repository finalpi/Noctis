package io.github.noctis.xposed

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.CancellationSignal
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.VirtualGalleryPolicy
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure-LSP Global Virtual Gallery Hook inside Android MediaProvider
 * (`com.android.providers.media.module` / `com.google.android.providers.media.module`).
 *
 * Intercepts MediaStore image/video/files queries and injects a strict-grammar-safe SQL filter
 * so isolated apps only see:
 * 1. Globally allowed folders (e.g. Pictures/Screenshots, DCIM/Screenshots)
 * 2. Temporarily shared single/multi photos (zero-copy by _id / _data, auto-expiring)
 * 3. Optionally, photos owned/created by the calling app itself
 */
class MediaProviderHook(
    private val xposed: XposedInterface,
    private val classLoader: ClassLoader
) {
    private data class CallerMeta(val pkg: String, val isSystem: Boolean)

    @Volatile
    private var config: NoctisConfig = NoctisConfig()

    @Volatile
    private var remotePrefs: SharedPreferences? = null

    @Volatile
    private var lastDiskCheckMs: Long = 0L

    private val callerCache = ConcurrentHashMap<Int, CallerMeta>()
    private val queryGuard = ThreadLocal.withInitial { false }

    // Keep strong reference so RemotePreferences does not GC the listener
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == null || key == ConfigCodec.KEY_CONFIG_JSON) {
            reloadFromRemotePrefs(prefs, "live_update")
        }
    }

    fun install() {
        loadInitialConfig()
        hookMediaProviderQuery()
    }

    private fun loadInitialConfig() {
        runCatching {
            val prefs = xposed.getRemotePreferences(ConfigCodec.PREF_GROUP)
            remotePrefs = prefs
            prefs.registerOnSharedPreferenceChangeListener(prefsListener)
            reloadFromRemotePrefs(prefs, "startup")
        }.onFailure {
            xposed.log(Log.WARN, TAG, "RemotePreferences unavailable in MediaProvider", it)
        }
        maybeReloadFromDisk(force = true)
    }

    private fun reloadFromRemotePrefs(prefs: SharedPreferences, reason: String) {
        runCatching {
            val raw = prefs.getString(ConfigCodec.KEY_CONFIG_JSON, null)
            if (!raw.isNullOrBlank()) {
                val decoded = ConfigCodec.decodeConfig(raw)
                if (decoded.updatedAtMs >= config.updatedAtMs) {
                    config = decoded
                    xposed.log(
                        Log.INFO,
                        TAG,
                        "VirtualGallery config reloaded ($reason): enabled=${decoded.virtualGalleryEnabled}, folders=${decoded.virtualGalleryAllowedFolders.size}, temp=${decoded.virtualGalleryTempItems.size}"
                    )
                }
            }
        }
    }

    private fun maybeReloadFromDisk(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastDiskCheckMs < 4000L) return
        lastDiskCheckMs = now
        runCatching {
            val f = File(ConfigCodec.SYSTEM_CONFIG_PATH)
            if (f.isFile && f.canRead()) {
                val decoded = ConfigCodec.decodeConfig(f.readText(Charsets.UTF_8))
                if (decoded.updatedAtMs > config.updatedAtMs) {
                    config = decoded
                }
            }
        }
    }

    private fun hookMediaProviderQuery() {
        runCatching {
            val clazz = Class.forName("com.android.providers.media.MediaProvider", false, classLoader)
            var hooked = 0

            // 1. Primary Android 11-16 query(Uri, String[], Bundle, CancellationSignal)
            clazz.declaredMethods
                .filter {
                    it.name == "query" &&
                        it.parameterTypes.size == 4 &&
                        it.parameterTypes[0] == Uri::class.java &&
                        it.parameterTypes[2] == Bundle::class.java
                }
                .forEach { method ->
                    xposed.hook(method).intercept { chain ->
                        if (queryGuard.get() == true) return@intercept chain.proceed()
                        val cfg = getLatestConfig()
                        if (!cfg.virtualGalleryEnabled) return@intercept chain.proceed()

                        val uri = chain.args.getOrNull(0) as? Uri ?: return@intercept chain.proceed()
                        val kind = VirtualGalleryPolicy.classifyMediaUri(uri.toString())
                        if (kind == VirtualGalleryPolicy.MediaUriKind.IGNORE) return@intercept chain.proceed()

                        val provider = chain.thisObject as? ContentProvider ?: return@intercept chain.proceed()
                        val callingUid = Binder.getCallingUid()
                        val caller = resolveCaller(provider, callingUid) ?: return@intercept chain.proceed()
                        if (!VirtualGalleryPolicy.shouldIsolateCaller(cfg, callingUid, caller.pkg, caller.isSystem)) {
                            return@intercept chain.proceed()
                        }

                        val filter = VirtualGalleryPolicy.buildSqlFilter(cfg, caller.pkg, kind)
                        val oldArgs = chain.args.getOrNull(2) as? Bundle
                        val nextBundle = if (oldArgs != null) Bundle(oldArgs) else Bundle()
                        val existingSel = nextBundle.getString(ContentResolver.QUERY_ARG_SQL_SELECTION)
                        val existingSelArgs = nextBundle.getStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS)
                        val (mergedSel, mergedSelArgs) = VirtualGalleryPolicy.mergeSelection(existingSel, existingSelArgs, filter)
                        nextBundle.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, mergedSel)
                        nextBundle.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, mergedSelArgs)

                        val newParams = chain.args.toTypedArray()
                        newParams[2] = nextBundle
                        queryGuard.set(true)
                        try {
                            chain.proceed(newParams)
                        } finally {
                            queryGuard.set(false)
                        }
                    }
                    hooked++
                }

            // 2. Legacy 5-arg query(Uri, String[], String, String[], String) fallback
            clazz.declaredMethods
                .filter {
                    it.name == "query" &&
                        it.parameterTypes.size == 5 &&
                        it.parameterTypes[0] == Uri::class.java &&
                        it.parameterTypes[2] == String::class.java
                }
                .forEach { method ->
                    xposed.hook(method).intercept { chain ->
                        if (queryGuard.get() == true) return@intercept chain.proceed()
                        val cfg = getLatestConfig()
                        if (!cfg.virtualGalleryEnabled) return@intercept chain.proceed()

                        val uri = chain.args.getOrNull(0) as? Uri ?: return@intercept chain.proceed()
                        val kind = VirtualGalleryPolicy.classifyMediaUri(uri.toString())
                        if (kind == VirtualGalleryPolicy.MediaUriKind.IGNORE) return@intercept chain.proceed()

                        val provider = chain.thisObject as? ContentProvider ?: return@intercept chain.proceed()
                        val callingUid = Binder.getCallingUid()
                        val caller = resolveCaller(provider, callingUid) ?: return@intercept chain.proceed()
                        if (!VirtualGalleryPolicy.shouldIsolateCaller(cfg, callingUid, caller.pkg, caller.isSystem)) {
                            return@intercept chain.proceed()
                        }

                        val filter = VirtualGalleryPolicy.buildSqlFilter(cfg, caller.pkg, kind)
                        val existingSel = chain.args.getOrNull(2) as? String
                        @Suppress("UNCHECKED_CAST")
                        val existingSelArgs = chain.args.getOrNull(3) as? Array<String>
                        val (mergedSel, mergedSelArgs) = VirtualGalleryPolicy.mergeSelection(existingSel, existingSelArgs, filter)

                        val newParams = chain.args.toTypedArray()
                        newParams[2] = mergedSel
                        newParams[3] = mergedSelArgs
                        queryGuard.set(true)
                        try {
                            chain.proceed(newParams)
                        } finally {
                            queryGuard.set(false)
                        }
                    }
                    hooked++
                }

            xposed.log(Log.INFO, TAG, "MediaProvider VirtualGallery hook installed: count=$hooked")
        }.onFailure {
            xposed.log(Log.WARN, TAG, "Failed to hook MediaProvider", it)
        }
    }

    private fun getLatestConfig(): NoctisConfig {
        maybeReloadFromDisk(force = false)
        return config
    }

    private fun resolveCaller(provider: ContentProvider, callingUid: Int): CallerMeta? {
        if (callingUid < 10000) return null
        callerCache[callingUid]?.let { return it }
        val ctx = provider.context ?: return null
        val pm = ctx.packageManager ?: return null
        val pkg = runCatching { pm.getPackagesForUid(callingUid)?.firstOrNull() }.getOrNull()
            ?: runCatching { provider.callingPackage }.getOrNull()
            ?: return null
        val isSystem = runCatching {
            val ai = pm.getApplicationInfo(pkg, 0)
            (ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
        }.getOrDefault(false)
        val meta = CallerMeta(pkg, isSystem)
        if (callerCache.size > 512) callerCache.clear()
        callerCache[callingUid] = meta
        return meta
    }

    companion object {
        private const val TAG = "Noctis-Media"
    }
}
