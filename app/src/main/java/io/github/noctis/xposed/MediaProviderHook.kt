package io.github.noctis.xposed

import android.content.ContentProvider
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteQueryBuilder
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.NoctisRpcProtocol
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.VirtualGalleryPolicy
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure-LSP Global Virtual Gallery Hook inside Android MediaProvider
 * (`com.android.providers.media.module` / `com.google.android.providers.media.module`).
 *
 * Uses a two-stage trusted hook:
 * 1. `MediaProvider.query(...)` identifies the caller UID/package & URI kind and stores an
 *    [ActiveQueryContext] in a ThreadLocal WITHOUT mutating user `queryArgs` / `selection`.
 * 2. `SQLiteQueryBuilder.query(...)` injects our WHERE clause via `qb.appendWhereStandalone(...)`
 *    into MediaProvider's trusted `mWhereClause` — zero `SecurityException`, zero `strictGrammar`
 *    rejection, and 100% compatible with WeChat/TG `GROUP BY` / `LIMIT` queries!
 */
class MediaProviderHook(
    private val xposed: XposedInterface,
    private val classLoader: ClassLoader,
    private val hostPackageName: String
) {
    private data class CallerMeta(val pkg: String, val isSystem: Boolean)

    private class ActiveQueryContext(
        val config: NoctisConfig,
        val callerPkg: String,
        val uriKind: VirtualGalleryPolicy.MediaUriKind
    ) {
        val appliedQbs: MutableSet<SQLiteQueryBuilder> =
            Collections.newSetFromMap(IdentityHashMap())
        var didFilter: Boolean = false
        var lastTable: String = ""
    }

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
    private var lastFilteredCallers: String = ""

    @Volatile
    private var lastError: String = ""

    private val filteredCount = AtomicInteger(0)
    private val recentCallers = LinkedHashSet<String>()
    private val callerCache = ConcurrentHashMap<Int, CallerMeta>()
    private val activeQuery = ThreadLocal<ActiveQueryContext?>()

    // Keep strong reference so RemotePreferences does not GC the listener
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == null || key == ConfigCodec.KEY_CONFIG_JSON) {
            reloadFromRemotePrefs(prefs, "remote_live")
        }
    }

    fun install() {
        loadRemotePrefs()
        hookMediaProviderAndQueryBuilder()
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

    private fun recordCaller(pkg: String) {
        synchronized(recentCallers) {
            recentCallers.remove(pkg)
            recentCallers.add(pkg)
            while (recentCallers.size > 3) {
                val first = recentCallers.iterator().next()
                recentCallers.remove(first)
            }
            lastFilteredCallers = recentCallers.reversed().joinToString(",")
        }
    }

    private fun reportStatusToSystemIpc(context: Context?, force: Boolean = false) {
        val ctx = context ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastReportMs < 2500L) return
        lastReportMs = now

        val summary = buildString {
            append("OK($hookCount) ")
            append(hostPackageName.substringAfterLast('.'))
            append(" · cfg=$configSource")
            append(" · en=${if (config.virtualGalleryEnabled) "on" else "off"}")
            append(" · filt=${filteredCount.get()}")
            if (lastFilteredCallers.isNotBlank()) append(" · last=$lastFilteredCallers")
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

    private fun hookMediaProviderAndQueryBuilder() {
        var count = 0
        runCatching {
            val mpClass = Class.forName("com.android.providers.media.MediaProvider", false, classLoader)

            // 0. Hook onCreate so we immediately pull config and report readiness
            mpClass.declaredMethods.firstOrNull { it.name == "onCreate" && it.parameterTypes.isEmpty() }?.let { m ->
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

            // 1. Hook MediaProvider.query(Uri, String[], Bundle, CancellationSignal) & 5-arg query(...)
            val queryMethods = (mpClass.declaredMethods.toList() + mpClass.methods.toList())
                .distinct()
                .filter {
                    it.name == "query" &&
                        it.parameterTypes.size in 4..5 &&
                        it.parameterTypes[0] == Uri::class.java
                }
            queryMethods.forEach { method ->
                xposed.hook(method).intercept { chain ->
                    handleMediaProviderQuery(chain)
                }
                count++
            }
        }.onFailure {
            lastError = "mp:${it.javaClass.simpleName}"
            xposed.log(Log.WARN, TAG, "Failed to hook MediaProvider in $hostPackageName", it)
        }

        // 2. Hook SQLiteQueryBuilder.query(SQLiteDatabase, ...) inside MediaProvider process
        runCatching {
            val qbClass = SQLiteQueryBuilder::class.java
            val qbQueryMethods = qbClass.declaredMethods.filter {
                it.name == "query" &&
                    it.parameterTypes.isNotEmpty() &&
                    it.parameterTypes[0] == SQLiteDatabase::class.java
            }
            qbQueryMethods.forEach { method ->
                xposed.hook(method).intercept { chain ->
                    val ctx = activeQuery.get()
                    if (ctx != null) {
                        val qb = chain.thisObject as? SQLiteQueryBuilder
                        if (qb != null && ctx.appliedQbs.add(qb)) {
                            val tables = qb.tables?.lowercase().orEmpty()
                            if (isTargetMediaTable(tables)) {
                                val effectiveKind = if (tables.contains("files")) {
                                    VirtualGalleryPolicy.MediaUriKind.FILES_TABLE
                                } else {
                                    VirtualGalleryPolicy.MediaUriKind.IMAGES_OR_VIDEO
                                }
                                val clause = VirtualGalleryPolicy.buildStandaloneWhereClause(
                                    config = ctx.config,
                                    callingPkg = ctx.callerPkg,
                                    uriKind = effectiveKind
                                )
                                runCatching {
                                    qb.appendWhereStandalone(clause)
                                    ctx.didFilter = true
                                    ctx.lastTable = tables
                                }.onFailure { err ->
                                    lastError = "qb:${err.javaClass.simpleName}"
                                    xposed.log(Log.WARN, TAG, "appendWhereStandalone failed for ${ctx.callerPkg}", err)
                                }
                            }
                        }
                    }
                    chain.proceed()
                }
                count++
            }
        }.onFailure {
            lastError = "qb_hook:${it.javaClass.simpleName}"
            xposed.log(Log.WARN, TAG, "Failed to hook SQLiteQueryBuilder", it)
        }

        hookCount = count
        xposed.log(Log.INFO, TAG, "MediaProvider+QB VirtualGallery hooks installed in $hostPackageName: count=$count")
    }

    private fun handleMediaProviderQuery(chain: XposedInterface.Chain): Any? {
        if (activeQuery.get() != null) return chain.proceed()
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

        val qCtx = ActiveQueryContext(cfg, caller.pkg, kind)
        activeQuery.set(qCtx)
        return try {
            val result = chain.proceed()
            if (qCtx.didFilter) {
                filteredCount.incrementAndGet()
                recordCaller(caller.pkg)
                lastError = ""
            }
            reportStatusToSystemIpc(provider.context, force = false)
            result
        } catch (t: Throwable) {
            lastError = "q:${t.javaClass.simpleName}"
            reportStatusToSystemIpc(provider.context, force = false)
            throw t
        } finally {
            activeQuery.remove()
        }
    }

    private fun isTargetMediaTable(tables: String): Boolean {
        if (tables.isEmpty()) return false
        if (tables.contains("picker") || tables.contains("media_grants") || tables.contains("local_metadata")) {
            return false
        }
        return tables == "files" ||
            tables == "images" ||
            tables == "video" ||
            tables.startsWith("files ") ||
            tables.startsWith("images ") ||
            tables.startsWith("video ") ||
            tables.contains("files_view") ||
            tables.contains("images_view") ||
            tables.contains("video_view")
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
