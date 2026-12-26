package io.github.noctis.xposed

import android.content.ContentProvider
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.NoctisRpcProtocol
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.VirtualGalleryPolicy
import java.lang.reflect.Method
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure-LSP Global Virtual Gallery Hook inside Android MediaProvider
 * (`com.android.providers.media.module` / `com.google.android.providers.media.module`).
 *
 * Android 11-17 MediaProvider APEX uses its own shaded `com.android.providers.media.util.SQLiteQueryBuilder`
 * (NOT `android.database.sqlite.SQLiteQueryBuilder`). We hook BOTH:
 * 1. `MediaProvider.getQueryBuilder(...)` (class-agnostic: catches the exact returned QB on Android 11-17!)
 * 2. `com.android.providers.media.util.SQLiteQueryBuilder.query(...)` (+ framework fallback)
 * and inject our trusted WHERE clause via `appendWhereStandalone(...)` — zero SecurityException,
 * zero strictGrammar rejection, and 100% compatible with WeChat/TG GROUP BY & LIMIT queries.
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
        val appliedQbs: MutableSet<Any> = Collections.newSetFromMap(IdentityHashMap())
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
    private var hookSummary: String = "0"

    @Volatile
    private var nativeScopedHooksActive: Boolean = false

    @Volatile
    private var lastFilteredCallers: String = ""

    @Volatile
    private var lastTable: String = ""

    @Volatile
    private var lastRows: Int = -1

    @Volatile
    private var lastError: String = ""

    @Volatile
    private var ipcHandler: Handler? = null

    private val seenIsolatedQueries = AtomicInteger(0)
    private val filteredCount = AtomicInteger(0)
    private val fuseFilteredCount = AtomicInteger(0)
    private val userSelectedExpandCount = AtomicInteger(0)
    private val recentCallers = LinkedHashSet<String>()
    private val callerCache = ConcurrentHashMap<Int, CallerMeta>()
    private val hookedQbClasses = Collections.newSetFromMap(ConcurrentHashMap<Class<*>, Boolean>())
    private val getTablesMethodCache = ConcurrentHashMap<Class<*>, Method>()
    private val appendWhereMethodCache = ConcurrentHashMap<Class<*>, Method>()
    private val activeQuery = ThreadLocal<ActiveQueryContext?>()

    // Keep strong reference so RemotePreferences does not GC the listener
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == null || key == ConfigCodec.KEY_CONFIG_JSON) {
            reloadFromRemotePrefs(prefs, "remote_live")
        }
    }

    fun install() {
        loadRemotePrefs()
        hookMediaProviderAndQueryBuilders()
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

    private fun ensureIpcHandler(): Handler {
        ipcHandler?.let { return it }
        synchronized(this) {
            ipcHandler?.let { return it }
            val ht = HandlerThread("NoctisMediaIpc").apply { start() }
            return Handler(ht.looper).also { ipcHandler = it }
        }
    }

    /**
     * NEVER performs Binder.clearCallingIdentity() or ContentResolver.call() on MediaProvider's
     * Binder thread (doing so corrupts Android 14-17 calling UID/AttributionSource and causes
     * `SecurityException: Package X does not belong to <mediaUid>`!). Always dispatches asynchronously
     * onto a dedicated background HandlerThread.
     */
    private fun scheduleSyncFromSystemIpc(context: Context?, force: Boolean = false) {
        val ctx = context?.applicationContext ?: context ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastIpcSyncMs < 1500L) return
        lastIpcSyncMs = now

        ensureIpcHandler().post {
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
            }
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

    private fun scheduleReportStatusToSystemIpc(context: Context?, force: Boolean = false) {
        val ctx = context?.applicationContext ?: context ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastReportMs < 2000L) return
        lastReportMs = now

        val summary = buildString {
            append("OK($hookSummary) ")
            append(hostPackageName.substringAfterLast('.'))
            append(" · cfg=$configSource")
            append(" · en=${if (config.virtualGalleryEnabled) "on" else "off"}")
            append(" · dirs=${config.virtualGalleryAllowedFolders.size}/tmp=${config.virtualGalleryTempItems.count { it.isActive() }}")
            append(" · seen=${seenIsolatedQueries.get()}/filt=${filteredCount.get()}/fuse=${fuseFilteredCount.get()}/sel=${userSelectedExpandCount.get()}")
            if (lastRows >= 0) append(" · rows=$lastRows")
            if (lastTable.isNotBlank()) append(" · tbl=$lastTable")
            if (lastFilteredCallers.isNotBlank()) append(" · last=$lastFilteredCallers")
            if (lastError.isNotBlank()) append(" · err=$lastError")
        }
        ensureIpcHandler().post {
            try {
                ctx.contentResolver.call(
                    Uri.parse(NoctisRpcProtocol.SETTINGS_URI),
                    NoctisRpcProtocol.METHOD_NOCTIS_RPC,
                    NoctisRpcProtocol.CMD_REPORT_MEDIA_HOOK,
                    Bundle().apply { putString(NoctisRpcProtocol.KEY_JSON, summary) }
                )
            } catch (_: Throwable) {
                // Non-fatal diagnostic heartbeat
            }
        }
    }

    private fun hookMediaProviderAndQueryBuilders() {
        var mpCount = 0
        var getQbCount = 0
        var mediaQbCount = 0
        var fwQbCount = 0
        var accessCheckerCount = 0
        var identityCount = 0

        runCatching {
            val mpClass = Class.forName("com.android.providers.media.MediaProvider", false, classLoader)

            // 0. Hook onCreate so we immediately pull config and report readiness
            mpClass.declaredMethods.firstOrNull { it.name == "onCreate" && it.parameterTypes.isEmpty() }?.let { m ->
                xposed.hook(m).intercept { chain ->
                    val res = chain.proceed()
                    val provider = chain.thisObject as? ContentProvider
                    if (provider != null) {
                        scheduleSyncFromSystemIpc(provider.context, force = true)
                        scheduleReportStatusToSystemIpc(provider.context, force = true)
                    }
                    res
                }
                mpCount++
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
                mpCount++
            }

            // 2. Hook MediaProvider.getQueryBuilder(...) ONLY to discover any custom/OEM SQLiteQueryBuilder class
            // and dynamically hook its query(...) methods. NEVER mutate mWhereClause inside getQueryBuilder(),
            // because MediaProvider subsequently calls raw qb.appendWhere(...) assuming mWhereClause is empty,
            // which would otherwise produce invalid SQL syntax and return 0 photos!
            mpClass.declaredMethods
                .filter { it.name == "getQueryBuilder" }
                .forEach { method ->
                    xposed.hook(method).intercept { chain ->
                        val qb = chain.proceed()
                        if (qb != null) {
                            ensureQbClassHooked(qb.javaClass)
                        }
                        qb
                    }
                    getQbCount++
                }

            // 2b. Hook FUSE directory listing (`getFilesInDirectoryForFuse`) dynamically handling
            // both AOSP (int uid, String path) and OEM (String path, int uid), and filtering BOTH
            // List<DirectoryEntry> (Android 14-17 ArrayList) AND Array (DirectoryEntry[] / String[]).
            mpClass.declaredMethods
                .filter { it.name == "getFilesInDirectoryForFuse" && it.parameterTypes.size >= 2 }
                .forEach { method ->
                    val pathIdx = method.parameterTypes.indexOfFirst { it == String::class.java }
                    val uidIdx = method.parameterTypes.indexOfFirst { it == Int::class.javaPrimitiveType }
                    if (pathIdx < 0 || uidIdx < 0) return@forEach
                    xposed.hook(method).intercept { chain ->
                        val path = chain.args.getOrNull(pathIdx) as? String
                        val uid = (chain.args.getOrNull(uidIdx) as? Int) ?: -1
                        val provider = chain.thisObject as? ContentProvider
                        val rawResult = chain.proceed()
                        if (rawResult != null && (rawResult is List<*> || rawResult.javaClass.isArray) &&
                            provider != null && !path.isNullOrBlank() && uid >= 10000
                        ) {
                            scheduleSyncFromSystemIpc(provider.context, force = false)
                            val cfg = config
                            if (cfg.virtualGalleryEnabled) {
                                val caller = resolveCaller(provider, uid, null)
                                if (caller != null &&
                                    VirtualGalleryPolicy.shouldIsolateCaller(cfg, uid, caller.pkg, caller.isSystem) &&
                                    VirtualGalleryPolicy.isRestrictedMediaAlbumForFuse(cfg, path)
                                ) {
                                    fuseFilteredCount.incrementAndGet()
                                    recordCaller(caller.pkg)
                                    scheduleReportStatusToSystemIpc(provider.context, force = false)
                                    val allowedNames = VirtualGalleryPolicy.tempFilenamesInFolder(cfg, caller.pkg, path)
                                        .map { it.lowercase() }
                                        .toSet()
                                    return@intercept if (rawResult is List<*>) {
                                        filterFuseDirectoryList(rawResult, allowedNames)
                                    } else {
                                        filterFuseDirectoryArray(rawResult, allowedNames)
                                    }
                                }
                            }
                        }
                        rawResult
                    }
                    mpCount++
                }
        }.onFailure {
            lastError = "mp:${it.javaClass.simpleName}"
            xposed.log(Log.WARN, TAG, "Failed to hook MediaProvider in $hostPackageName", it)
        }

        // 3. Hook MediaProvider's shaded SQLiteQueryBuilder (`com.android.providers.media.util.SQLiteQueryBuilder`)
        runCatching {
            val mediaQbClass = Class.forName("com.android.providers.media.util.SQLiteQueryBuilder", false, classLoader)
            mediaQbCount = ensureQbClassHooked(mediaQbClass)
        }.onFailure {
            xposed.log(Log.INFO, TAG, "media.util.SQLiteQueryBuilder not present (${it.javaClass.simpleName})")
        }

        // 4. Also hook framework `android.database.sqlite.SQLiteQueryBuilder` as fallback
        runCatching {
            fwQbCount = ensureQbClassHooked(android.database.sqlite.SQLiteQueryBuilder::class.java)
        }

        // 5. Android 14-17 Native Scoped Selected-Photos Engine (100% unified across MediaStore AND FUSE!):
        // Downgrades isolated apps from blanket READ_MEDIA_IMAGES / READ_MEDIA_VIDEO / LEGACY_READ / FUSE-bypass
        // into Android's own native "Selected Photos" (`READ_MEDIA_VISUAL_USER_SELECTED`) mode, then expands
        // `AccessChecker.getWhereForUserSelectedMatch` to dynamically expose Screenshots + NoctisShare + temp items!
        runCatching {
            val lciClass = Class.forName("com.android.providers.media.LocalCallingIdentity", false, classLoader)

            lciClass.declaredMethods
                .filter { it.name == "checkCallingPermissionImages" || it.name == "checkCallingPermissionVideo" }
                .forEach { method ->
                    xposed.hook(method).intercept { chain ->
                        val forWrite = (chain.args.getOrNull(0) as? Boolean) == true
                        if (!forWrite) {
                            val cfg = config
                            if (cfg.virtualGalleryEnabled) {
                                val idObj = chain.thisObject
                                val (uid, pkg) = (if (idObj != null) extractLocalCallingIdentity(idObj) else null) ?: return@intercept chain.proceed()
                                if (VirtualGalleryPolicy.shouldIsolateCaller(cfg, uid, pkg, isSystemApp = false)) {
                                    return@intercept false
                                }
                            }
                        }
                        chain.proceed()
                    }
                    identityCount++
                }

            lciClass.declaredMethods
                .filter { it.name == "checkCallingPermissionUserSelected" }
                .forEach { method ->
                    xposed.hook(method).intercept { chain ->
                        val cfg = config
                        if (cfg.virtualGalleryEnabled) {
                            val idObj = chain.thisObject
                            val (uid, pkg) = (if (idObj != null) extractLocalCallingIdentity(idObj) else null) ?: return@intercept chain.proceed()
                            if (VirtualGalleryPolicy.shouldIsolateCaller(cfg, uid, pkg, isSystemApp = false)) {
                                return@intercept true
                            }
                        }
                        chain.proceed()
                    }
                    identityCount++
                }

            lciClass.declaredMethods
                .filter { it.name == "isLegacyReadInternal" || it.name == "shouldBypassDatabaseInternal" }
                .forEach { method ->
                    xposed.hook(method).intercept { chain ->
                        val forWrite = (chain.args.getOrNull(0) as? Boolean) == true
                        if (!forWrite) {
                            val cfg = config
                            if (cfg.virtualGalleryEnabled) {
                                val idObj = chain.thisObject
                                val (uid, pkg) = (if (idObj != null) extractLocalCallingIdentity(idObj) else null) ?: return@intercept chain.proceed()
                                if (VirtualGalleryPolicy.shouldIsolateCaller(cfg, uid, pkg, isSystemApp = false)) {
                                    return@intercept false
                                }
                            }
                        }
                        chain.proceed()
                    }
                    identityCount++
                }
        }.onFailure {
            xposed.log(Log.INFO, TAG, "LocalCallingIdentity hooks unavailable (${it.javaClass.simpleName})")
        }

        runCatching {
            val acClass = Class.forName("com.android.providers.media.AccessChecker", false, classLoader)
            acClass.declaredMethods
                .filter { it.name == "getWhereForUserSelectedMatch" && it.parameterTypes.size >= 2 }
                .forEach { method ->
                    xposed.hook(method).intercept { chain ->
                        val orig = chain.proceed() as? String ?: return@intercept null
                        val cfg = config
                        if (!cfg.virtualGalleryEnabled) return@intercept orig
                        val identity = chain.args.getOrNull(0) ?: return@intercept orig
                        val idArg = (chain.args.getOrNull(1) as? String).orEmpty()
                        val (uid, pkg) = extractLocalCallingIdentity(identity) ?: return@intercept orig
                        if (!VirtualGalleryPolicy.shouldIsolateCaller(cfg, uid, pkg, isSystemApp = false)) {
                            return@intercept orig
                        }
                        userSelectedExpandCount.incrementAndGet()
                        recordCaller(pkg)
                        val isThumbnailId = idArg == "image_id" || idArg == "video_id" ||
                            idArg.endsWith(".image_id") || idArg.endsWith(".video_id")
                        if (isThumbnailId) {
                            val extraSub = VirtualGalleryPolicy.buildStandaloneWhereClause(
                                config = cfg,
                                callingPkg = pkg,
                                uriKind = VirtualGalleryPolicy.MediaUriKind.IMAGES_OR_VIDEO,
                                tablePrefix = ""
                            )
                            "(($orig) OR ($idArg IN (SELECT _id FROM files WHERE $extraSub)))"
                        } else {
                            val prefix = if (idArg.contains('.')) idArg.substringBeforeLast('.') + "." else ""
                            val extra = VirtualGalleryPolicy.buildStandaloneWhereClause(
                                config = cfg,
                                callingPkg = pkg,
                                uriKind = VirtualGalleryPolicy.MediaUriKind.IMAGES_OR_VIDEO,
                                tablePrefix = prefix
                            )
                            "(($orig) OR ($extra))"
                        }
                    }
                    accessCheckerCount++
                }
        }.onFailure {
            xposed.log(Log.INFO, TAG, "AccessChecker.getWhereForUserSelectedMatch not present (${it.javaClass.simpleName})")
        }

        nativeScopedHooksActive = accessCheckerCount > 0 && identityCount >= 3
        hookSummary = "mp=$mpCount,gqb=$getQbCount,mqb=$mediaQbCount,fqb=$fwQbCount,ac=$accessCheckerCount,lci=$identityCount"
        xposed.log(Log.INFO, TAG, "VirtualGallery hooks installed in $hostPackageName: $hookSummary")
    }

    private fun ensureQbClassHooked(qbClass: Class<*>): Int {
        if (!hookedQbClasses.add(qbClass)) return 0
        var count = 0
        runCatching {
            qbClass.declaredMethods
                .filter { it.name == "query" && it.parameterTypes.isNotEmpty() }
                .forEach { method ->
                    xposed.hook(method).intercept { chain ->
                        val qb = chain.thisObject
                        if (qb != null) {
                            activeQuery.get()?.let { ctx -> applyWhereToQueryBuilder(qb, ctx) }
                        }
                        chain.proceed()
                    }
                    count++
                }
        }.onFailure {
            xposed.log(Log.WARN, TAG, "Failed to hook SQLiteQueryBuilder.query on ${qbClass.name}", it)
        }
        return count
    }

    private fun applyWhereToQueryBuilder(qb: Any, ctx: ActiveQueryContext) {
        if (nativeScopedHooksActive) return
        if (!ctx.appliedQbs.add(qb)) return
        val cls = qb.javaClass
        val tables = runCatching {
            val m = getTablesMethodCache.computeIfAbsent(cls) { c ->
                c.getMethod("getTables").apply { isAccessible = true }
            }
            (m.invoke(qb) as? String)?.lowercase().orEmpty()
        }.getOrDefault("")
        if (!isTargetMediaTable(tables)) return

        val effectiveKind = if (tables.contains("files")) {
            VirtualGalleryPolicy.MediaUriKind.FILES_TABLE
        } else {
            VirtualGalleryPolicy.MediaUriKind.IMAGES_OR_VIDEO
        }
        val tablePrefix = VirtualGalleryPolicy.extractPrimaryTablePrefix(tables)
        val clause = VirtualGalleryPolicy.buildStandaloneWhereClause(
            config = ctx.config,
            callingPkg = ctx.callerPkg,
            uriKind = effectiveKind,
            tablePrefix = tablePrefix
        )
        runCatching {
            val appendMethod = appendWhereMethodCache.computeIfAbsent(cls) { c ->
                c.methods.firstOrNull {
                    it.name == "appendWhereStandalone" && it.parameterTypes.size == 1
                }?.apply { isAccessible = true }
                    ?: c.declaredMethods.firstOrNull {
                        it.name == "appendWhereStandalone" && it.parameterTypes.size == 1
                    }?.apply { isAccessible = true }
                    ?: c.methods.first { it.name == "appendWhere" && it.parameterTypes.size == 1 }
                        .apply { isAccessible = true }
            }
            appendMethod.invoke(qb, clause)
            ctx.didFilter = true
            ctx.lastTable = tables.take(20)
        }.onFailure { err ->
            lastError = "qb:${err.cause?.javaClass?.simpleName ?: err.javaClass.simpleName}"
            xposed.log(Log.WARN, TAG, "appendWhereStandalone failed on ${cls.name} for ${ctx.callerPkg}", err)
        }
    }

    private fun handleMediaProviderQuery(chain: XposedInterface.Chain): Any? {
        if (activeQuery.get() != null) return chain.proceed()
        val provider = chain.thisObject as? ContentProvider ?: return chain.proceed()
        val callingUid = Binder.getCallingUid()
        val callingPkgHint = runCatching { provider.callingPackage }.getOrNull()

        scheduleSyncFromSystemIpc(provider.context, force = false)
        val cfg = config
        if (!cfg.virtualGalleryEnabled) {
            scheduleReportStatusToSystemIpc(provider.context, force = false)
            return chain.proceed()
        }

        val uri = chain.args.getOrNull(0) as? Uri ?: return chain.proceed()
        val kind = VirtualGalleryPolicy.classifyMediaUri(uri.toString())
        if (kind == VirtualGalleryPolicy.MediaUriKind.IGNORE) return chain.proceed()

        val caller = resolveCaller(provider, callingUid, callingPkgHint) ?: return chain.proceed()
        if (!VirtualGalleryPolicy.shouldIsolateCaller(cfg, callingUid, caller.pkg, caller.isSystem)) {
            return chain.proceed()
        }

        seenIsolatedQueries.incrementAndGet()
        val qCtx = ActiveQueryContext(cfg, caller.pkg, kind)
        activeQuery.set(qCtx)
        return try {
            val result = chain.proceed()
            if (qCtx.didFilter || nativeScopedHooksActive) {
                filteredCount.incrementAndGet()
                recordCaller(caller.pkg)
                if (qCtx.lastTable.isNotBlank()) lastTable = qCtx.lastTable
                if (result is Cursor) {
                    runCatching { lastRows = result.count }
                }
                lastError = ""
            }
            scheduleReportStatusToSystemIpc(provider.context, force = false)
            result
        } catch (t: Throwable) {
            val detail = (t.cause?.message ?: t.message).orEmpty().replace('\n', ' ').take(48)
            lastError = "q:${t.javaClass.simpleName}($detail)[c=$callingUid,m=${Process.myUid()}]"
            scheduleReportStatusToSystemIpc(provider.context, force = true)
            throw t
        } finally {
            activeQuery.remove()
        }
    }

    private fun filterFuseDirectoryList(listObj: List<*>, allowedLowerNames: Set<String>): List<Any?> {
        return runCatching {
            val out = ArrayList<Any?>(allowedLowerNames.size + 2)
            for (entry in listObj) {
                if (entry == null) continue
                val name = when (entry) {
                    is String -> entry
                    else -> extractEntryName(entry)
                }
                if (name == "." || name == ".." || (name != null && name.lowercase() in allowedLowerNames)) {
                    out += entry
                }
            }
            out
        }.getOrDefault(listObj)
    }

    private fun extractLocalCallingIdentity(identity: Any): Pair<Int, String>? {
        return runCatching {
            val cls = identity.javaClass
            val uid = (cls.declaredFields.firstOrNull { it.name == "uid" }?.apply { isAccessible = true }?.get(identity) as? Int)
                ?: (cls.methods.firstOrNull { it.name == "getUid" && it.parameterTypes.isEmpty() }?.invoke(identity) as? Int)
                ?: return@runCatching null
            if (uid < 10000 || uid == Process.myUid()) return@runCatching null
            val pkg = (cls.declaredFields.firstOrNull { it.name == "packageName" }?.apply { isAccessible = true }?.get(identity) as? String)
                ?.takeIf { it.isNotBlank() }
                ?: (cls.declaredFields.firstOrNull { it.name == "packageNameUnchecked" }?.apply { isAccessible = true }?.get(identity) as? String)
                    ?.takeIf { it.isNotBlank() }
                ?: (cls.methods.firstOrNull { it.name == "getPackageName" && it.parameterTypes.isEmpty() }?.invoke(identity) as? String)
                ?: return@runCatching null
            if (pkg.isBlank()) null else uid to pkg
        }.getOrNull()
    }

    private fun filterFuseDirectoryArray(arrayObj: Any, allowedLowerNames: Set<String>): Any {
        return runCatching {
            val compType = arrayObj.javaClass.componentType ?: return arrayObj
            val len = java.lang.reflect.Array.getLength(arrayObj)
            val kept = ArrayList<Any?>(allowedLowerNames.size + 2)
            for (i in 0 until len) {
                val entry = java.lang.reflect.Array.get(arrayObj, i) ?: continue
                val name = when (entry) {
                    is String -> entry
                    else -> extractEntryName(entry)
                }
                if (name == "." || name == ".." || (name != null && name.lowercase() in allowedLowerNames)) {
                    kept += entry
                }
            }
            val out = java.lang.reflect.Array.newInstance(compType, kept.size)
            for (i in kept.indices) {
                java.lang.reflect.Array.set(out, i, kept[i])
            }
            out
        }.getOrDefault(arrayObj)
    }

    private fun extractEntryName(entry: Any): String? {
        return runCatching {
            val f = entry.javaClass.declaredFields.firstOrNull {
                it.type == String::class.java && (it.name == "dName" || it.name == "name" || it.name == "mName")
            } ?: entry.javaClass.declaredFields.firstOrNull { it.type == String::class.java }
            f?.isAccessible = true
            f?.get(entry) as? String
        }.getOrNull()
    }

    private fun isTargetMediaTable(tables: String): Boolean {
        if (tables.isEmpty()) return false
        if (tables.contains("picker") ||
            tables.contains("media_grants") ||
            tables.contains("local_metadata") ||
            tables.contains("audio") ||
            tables.contains("thumbnail") ||
            tables.contains("deleted_media")
        ) {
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
        if (callingUid < 10000 || callingUid == Process.myUid()) return null
        callerCache[callingUid]?.let { return it }
        val ctx = provider.context ?: return null
        val pm = ctx.packageManager ?: return null
        val uidPkgs = runCatching { pm.getPackagesForUid(callingUid) }.getOrNull()
        val pkg = when {
            !callingPkgHint.isNullOrBlank() && uidPkgs != null && callingPkgHint in uidPkgs -> callingPkgHint
            !uidPkgs.isNullOrEmpty() -> uidPkgs[0]
            !callingPkgHint.isNullOrBlank() -> callingPkgHint
            else -> return null
        }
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
