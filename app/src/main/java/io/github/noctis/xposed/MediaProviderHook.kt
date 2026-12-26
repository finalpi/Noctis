package io.github.noctis.xposed

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.NoctisRpcProtocol
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.VirtualGalleryPolicy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure-LSP Global Virtual Gallery Hook inside Android MediaProvider
 * (`com.android.providers.media.module` / `com.google.android.providers.media.module`).
 *
 * Syncs live config directly from system_server via Pure-LSP IPC (`content://settings` ->
 * `CMD_GET_CONFIG`) AND libxposed `RemotePreferences`, so it works reliably on every LSPosed
 * build without requiring Root or SELinux file access.
 */
class MediaProviderHook(
    private val xposed: XposedInterface,
    private val classLoader: ClassLoader,
    private val hostPackageName: String
) {
    private data class CallerMeta(val pkg: String, val isSystem: Boolean)

    @Volatile
    private var config: NoctisConfig = NoctisConfig()

    @Volatile
    private var configSource: String = "init"

    @Volatile
    private var remotePrefs: SharedPreferences? = null

    @Volatile
    private var lastIpcSyncMs: Long = 0L

    @Volatile
    private var lastReportMs: Long = 0L

    @Volatile
    private var hookCount: Int = 0

    @Volatile
    private var lastFilteredCaller: String = ""

    @Volatile
    private var lastError: String = ""

    private val filteredCount = AtomicInteger(0)
    private val callerCache = ConcurrentHashMap<Int, CallerMeta>()
    private val queryGuard = ThreadLocal.withInitial { false }

    // Keep strong reference so RemotePreferences does not GC the listener
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == null || key == ConfigCodec.KEY_CONFIG_JSON) {
            reloadFromRemotePrefs(prefs, "remote_live")
        }
    }

    fun install() {
        loadRemotePrefs()
        hookMediaProvider()
    }

    private fun loadRemotePrefs() {
        runCatching {
            val prefs = xposed.getRemotePreferences(ConfigCodec.PREF_GROUP)
            remotePrefs = prefs
            prefs.registerOnSharedPreferenceChangeListener(prefsListener)
            reloadFromRemotePrefs(prefs, "remote_init")
        }.onFailure {
            xposed.log(Log.WARN, TAG, "RemotePreferences unavailable in MediaProvider", it)
        }
    }

    private fun reloadFromRemotePrefs(prefs: SharedPreferences, source: String) {
        runCatching {
            val raw = prefs.getString(ConfigCodec.KEY_CONFIG_JSON, null)
            if (!raw.isNullOrBlank()) {
                val decoded = ConfigCodec.decodeConfig(raw)
                if (decoded.updatedAtMs >= config.updatedAtMs) {
                    config = decoded
                    configSource = source
                }
            }
        }
    }

    /**
     * Pulls live config directly from system_server via Pure-LSP IPC (`content://settings`).
     * Always runs with cleared Binder calling identity so original caller UID is preserved.
     */
    private fun maybeSyncFromSystemIpc(context: Context?, force: Boolean = false) {
        val ctx = context ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastIpcSyncMs < 1500L) return
        lastIpcSyncMs = now

        val token = Binder.clearCallingIdentity()
        try {
            val res = ctx.contentResolver.call(
                Uri.parse(NoctisRpcProtocol.SETTINGS_URI),
                NoctisRpcProtocol.METHOD_NOCTIS_RPC,
                NoctisRpcProtocol.CMD_GET_CONFIG,
                null
            )
            if (res != null && res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) {
                val json = res.getString(NoctisRpcProtocol.KEY_JSON)
                if (!json.isNullOrBlank()) {
                    val decoded = ConfigCodec.decodeConfig(json)
                    if (decoded.updatedAtMs >= config.updatedAtMs) {
                        config = decoded
                        configSource = "ipc"
                    }
                }
            }
        } catch (t: Throwable) {
            lastError = "ipc_cfg:${t.javaClass.simpleName}"
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun reportStatusToSystemIpc(context: Context?, force: Boolean = false) {
        val ctx = context ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastReportMs < 3000L) return
        lastReportMs = now

        val summary = buildString {
            append("OK($hookCount) ")
            append(hostPackageName.substringAfterLast('.'))
            append(" · cfg=$configSource")
            append(" · en=${if (config.virtualGalleryEnabled) "on" else "off"}")
            append(" · filt=${filteredCount.get()}")
            if (lastFilteredCaller.isNotBlank()) append(" · last=$lastFilteredCaller")
            if (lastError.isNotBlank()) append(" · err=$lastError")
        }
        val token = Binder.clearCallingIdentity()
        try {
            ctx.contentResolver.call(
                Uri.parse(NoctisRpcProtocol.SETTINGS_URI),
                NoctisRpcProtocol.METHOD_NOCTIS_RPC,
                NoctisRpcProtocol.CMD_REPORT_MEDIA_HOOK,
                Bundle().apply { putString(NoctisRpcProtocol.KEY_JSON, summary) }
            )
        } catch (_: Throwable) {
            // Non-fatal diagnostic heartbeat
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun hookMediaProvider() {
        runCatching {
            val clazz = Class.forName("com.android.providers.media.MediaProvider", false, classLoader)
            var count = 0

            // 0. Hook onCreate so we immediately pull config and report live readiness to system_server
            clazz.declaredMethods.firstOrNull { it.name == "onCreate" && it.parameterTypes.isEmpty() }?.let { m ->
                xposed.hook(m).intercept { chain ->
                    val res = chain.proceed()
                    val provider = chain.thisObject as? ContentProvider
                    if (provider != null) {
                        maybeSyncFromSystemIpc(provider.context, force = true)
                        reportStatusToSystemIpc(provider.context, force = true)
                    }
                    res
                }
                count++
            }

            // 1. Primary Android 11-16 query(Uri, String[], Bundle, CancellationSignal)
            val bundleQueryMethods = (clazz.declaredMethods.toList() + clazz.methods.toList())
                .distinct()
                .filter {
                    it.name == "query" &&
                        it.parameterTypes.size == 4 &&
                        it.parameterTypes[0] == Uri::class.java &&
                        it.parameterTypes[2] == Bundle::class.java
                }
            bundleQueryMethods.forEach { method ->
                xposed.hook(method).intercept { chain ->
                    handleBundleQuery(chain)
                }
                count++
            }

            // 2. Legacy 5-arg query(Uri, String[], String, String[], String) fallback
            val legacyQueryMethods = (clazz.declaredMethods.toList() + clazz.methods.toList())
                .distinct()
                .filter {
                    it.name == "query" &&
                        it.parameterTypes.size == 5 &&
                        it.parameterTypes[0] == Uri::class.java &&
                        it.parameterTypes[2] == String::class.java
                }
            legacyQueryMethods.forEach { method ->
                xposed.hook(method).intercept { chain ->
                    handleLegacyQuery(chain)
                }
                count++
            }

            hookCount = count
            xposed.log(Log.INFO, TAG, "MediaProvider VirtualGallery hook installed in $hostPackageName: count=$count")
        }.onFailure {
            lastError = "hook:${it.javaClass.simpleName}"
            xposed.log(Log.WARN, TAG, "Failed to hook MediaProvider in $hostPackageName", it)
        }
    }

    private fun handleBundleQuery(chain: XposedInterface.Chain): Any? {
        if (queryGuard.get() == true) return chain.proceed()
        val provider = chain.thisObject as? ContentProvider ?: return chain.proceed()
        val callingUid = Binder.getCallingUid()
        val callingPkgHint = runCatching { provider.callingPackage }.getOrNull()

        maybeSyncFromSystemIpc(provider.context, force = false)
        val cfg = config
        if (!cfg.virtualGalleryEnabled) {
            reportStatusToSystemIpc(provider.context, force = false)
            return chain.proceed()
        }

        val uri = chain.args.getOrNull(0) as? Uri ?: return chain.proceed()
        val kind = VirtualGalleryPolicy.classifyMediaUri(uri.toString())
        if (kind == VirtualGalleryPolicy.MediaUriKind.IGNORE) return chain.proceed()

        val caller = resolveCaller(provider, callingUid, callingPkgHint) ?: return chain.proceed()
        if (!VirtualGalleryPolicy.shouldIsolateCaller(cfg, callingUid, caller.pkg, caller.isSystem)) {
            return chain.proceed()
        }

        val oldArgs = chain.args.getOrNull(2) as? Bundle
        val existingSel = oldArgs?.getString(ContentResolver.QUERY_ARG_SQL_SELECTION)
        val existingSelArgs = oldArgs?.getStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS)

        fun buildParams(strictSafeOnly: Boolean): Array<Any?> {
            val filter = VirtualGalleryPolicy.buildSqlFilter(cfg, caller.pkg, kind, strictSafeOnly = strictSafeOnly)
            val nextBundle = if (oldArgs != null) Bundle(oldArgs) else Bundle()
            val (mergedSel, mergedSelArgs) = VirtualGalleryPolicy.mergeSelection(existingSel, existingSelArgs, filter)
            nextBundle.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, mergedSel)
            nextBundle.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, mergedSelArgs)
            val newParams = chain.args.toTypedArray()
            newParams[2] = nextBundle
            return newParams
        }

        queryGuard.set(true)
        return try {
            val res = runCatching { chain.proceed(buildParams(strictSafeOnly = false)) }
                .getOrElse { primaryErr ->
                    lastError = "sql1:${primaryErr.javaClass.simpleName}"
                    xposed.log(Log.WARN, TAG, "Primary SQL filter failed for ${caller.pkg}, retrying strictSafeOnly", primaryErr)
                    chain.proceed(buildParams(strictSafeOnly = true))
                }
            filteredCount.incrementAndGet()
            lastFilteredCaller = caller.pkg
            reportStatusToSystemIpc(provider.context, force = false)
            res
        } finally {
            queryGuard.set(false)
        }
    }

    private fun handleLegacyQuery(chain: XposedInterface.Chain): Any? {
        if (queryGuard.get() == true) return chain.proceed()
        val provider = chain.thisObject as? ContentProvider ?: return chain.proceed()
        val callingUid = Binder.getCallingUid()
        val callingPkgHint = runCatching { provider.callingPackage }.getOrNull()

        maybeSyncFromSystemIpc(provider.context, force = false)
        val cfg = config
        if (!cfg.virtualGalleryEnabled) return chain.proceed()

        val uri = chain.args.getOrNull(0) as? Uri ?: return chain.proceed()
        val kind = VirtualGalleryPolicy.classifyMediaUri(uri.toString())
        if (kind == VirtualGalleryPolicy.MediaUriKind.IGNORE) return chain.proceed()

        val caller = resolveCaller(provider, callingUid, callingPkgHint) ?: return chain.proceed()
        if (!VirtualGalleryPolicy.shouldIsolateCaller(cfg, callingUid, caller.pkg, caller.isSystem)) {
            return chain.proceed()
        }

        val existingSel = chain.args.getOrNull(2) as? String
        @Suppress("UNCHECKED_CAST")
        val existingSelArgs = chain.args.getOrNull(3) as? Array<String>

        fun buildParams(strictSafeOnly: Boolean): Array<Any?> {
            val filter = VirtualGalleryPolicy.buildSqlFilter(cfg, caller.pkg, kind, strictSafeOnly = strictSafeOnly)
            val (mergedSel, mergedSelArgs) = VirtualGalleryPolicy.mergeSelection(existingSel, existingSelArgs, filter)
            val newParams = chain.args.toTypedArray()
            newParams[2] = mergedSel
            newParams[3] = mergedSelArgs
            return newParams
        }

        queryGuard.set(true)
        return try {
            val res = runCatching { chain.proceed(buildParams(strictSafeOnly = false)) }
                .getOrElse { primaryErr ->
                    lastError = "sql5:${primaryErr.javaClass.simpleName}"
                    chain.proceed(buildParams(strictSafeOnly = true))
                }
            filteredCount.incrementAndGet()
            lastFilteredCaller = caller.pkg
            reportStatusToSystemIpc(provider.context, force = false)
            res
        } finally {
            queryGuard.set(false)
        }
    }

    private fun resolveCaller(provider: ContentProvider, callingUid: Int, callingPkgHint: String?): CallerMeta? {
        if (callingUid < 10000) return null
        callerCache[callingUid]?.let { return it }
        val ctx = provider.context ?: return null
        val pm = ctx.packageManager ?: return null
        val pkg = callingPkgHint?.takeIf { it.isNotBlank() }
            ?: runCatching { pm.getPackagesForUid(callingUid)?.firstOrNull() }.getOrNull()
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
