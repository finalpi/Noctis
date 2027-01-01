package io.github.noctis.xposed

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.LegacyConfigImporter
import io.github.noctis.config.NoctisRpcProtocol
import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.MemoryOptPolicy
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.UserPkg
import io.github.libxposed.api.XposedInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.lang.reflect.Executable
import kotlin.math.roundToInt

/**
 * system_server Binder IPC engine:
 * Hooks ContentProvider$Transport.call (and SettingsProvider.call fallback) inside system_server
 * to provide an SELinux-clean, UID-authenticated RPC channel exclusively for io.github.noctis.
 */
class SystemServerIpc(
    private val xposed: XposedInterface,
    private val classLoader: ClassLoader,
    private val bridge: SystemBridge,
    private val statusWriter: RuntimeStatusWriter,
    private val configProvider: () -> NoctisConfig,
    private val configUpdater: (NoctisConfig, String) -> Unit,
    private val amsProvider: () -> Any?,
    private val atmsProvider: () -> Any?,
    private val contextProvider: () -> Context?,
    private val mediaFocusProvider: () -> Any?,
    private val handlerProvider: () -> Handler? = { null },
    private val onUnlockToken: (String) -> Unit,
    private val onLaunchAllowToken: (String) -> Unit,
    private val onTriggerImRelayPulse: () -> Int = { 0 },
    private val telemetry: BehaviorTelemetryCollector? = null,
    private val onTrafficSnapshot: () -> String = { "{}" },
    private val onTrafficHistory: (range: String?, netFilter: String?, startMs: Long, endMs: Long) -> String = { _, _, _, _ -> "{}" },
    private val onSystemUiTrafficSync: (attached: Boolean, slot: String) -> String = { _, _ -> "{}" },
    private val onNonRpcTransportCall: (XposedInterface.Chain) -> Any? = { it.proceed() },
    private val onNonRpcSettingsCall: (XposedInterface.Chain) -> Any? = { it.proceed() },
    private val registerHook: (Executable, XposedInterface.Hooker) -> Unit
) {
    private data class CpuSample(val total: Long, val idle: Long)

    @Volatile
    private var prevCpu: CpuSample? = null

    @Volatile
    private var prevPidTicks: Map<Int, Long> = emptyMap()

    @Volatile
    private var prevCpuTotalForPids: Long = 0L

    @Volatile
    private var transportHookInstalled = false

    @Volatile
    private var lastSavedRawConfigJson: String? = null

    fun invalidateSavedRawConfig() {
        lastSavedRawConfigJson = null
    }

    private val componentPkgRegex = Regex("""([a-zA-Z][a-zA-Z0-9_]*\.[a-zA-Z0-9_.]+)/""")

    private fun deoptimizeMethodByName(className: String, methodName: String): Int {
        var count = 0
        runCatching {
            val clazz = Class.forName(className, false, classLoader)
            clazz.declaredMethods.filter { it.name == methodName }.forEach { m ->
                if (runCatching { xposed.deoptimize(m) }.getOrDefault(false)) count++
            }
        }
        return count
    }

    fun installTransportHook() {
        val hookName = "SystemServerIPC.transport"
        runCatching {
            // Deoptimize boot-image ContentProviderNative.onTransact so ART AOT/JIT inlining
            // cannot bypass our ContentProvider$Transport.call / query hooks inside system_server.
            val deopt = deoptimizeMethodByName("android.content.ContentProviderNative", "onTransact")
            val clazz = Class.forName("android.content.ContentProvider\$Transport", false, classLoader)
            val methods = clazz.declaredMethods.filter { it.name == "call" }
            if (methods.isEmpty()) {
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            methods.forEach { m ->
                registerHook(m) { chain ->
                    val call = NoctisRpcProtocol.extractRpcCall(chain.args)
                    if (call != null) {
                        handleInterceptedCall(call.cmd, chain.args.getOrNull(call.extrasIndex) as? Bundle)
                    } else {
                        onNonRpcTransportCall(chain)
                    }
                }
            }
            transportHookInstalled = true
            statusWriter.recordHook(hookName, "OK(${methods.size},deopt=$deopt)")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    fun installSettingsProviderFallback(settingsClassLoader: ClassLoader) {
        val hookName = "SystemServerIPC.settings"
        runCatching {
            // Deoptimize framework callers along the Binder -> ContentProvider -> SettingsProvider path
            deoptimizeMethodByName("android.content.ContentProviderNative", "onTransact")
            deoptimizeMethodByName("android.content.ContentProvider\$Transport", "call")
            deoptimizeMethodByName("android.content.ContentProvider", "call")
            val clazz = Class.forName("com.android.providers.settings.SettingsProvider", false, settingsClassLoader)
            val methods = clazz.declaredMethods.filter { it.name == "call" && it.parameterTypes.size >= 3 }
            methods.forEach { m ->
                registerHook(m) { chain ->
                    val call = NoctisRpcProtocol.extractRpcCall(chain.args)
                    if (call != null) {
                        handleInterceptedCall(call.cmd, chain.args.getOrNull(call.extrasIndex) as? Bundle)
                    } else {
                        onNonRpcSettingsCall(chain)
                    }
                }
            }
            if (methods.isNotEmpty()) {
                statusWriter.recordHook(hookName, "OK(${methods.size})")
            } else {
                statusWriter.recordHook(hookName, "NOT_FOUND")
            }
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun handleInterceptedCall(cmd: String, extras: Bundle?): Bundle {
        val callingUid = Binder.getCallingUid()
        val pkgs = if (callingUid >= 10000) {
            val fromBridge = bridge.getPackagesForUid(callingUid)
            if (fromBridge.isNotEmpty()) {
                fromBridge
            } else {
                runCatching { contextProvider()?.packageManager?.getPackagesForUid(callingUid) }
                    .getOrNull()
                    ?: emptyArray()
            }
        } else emptyArray()
        val isPrimaryAuthorized = NoctisRpcProtocol.isAuthorizedCaller(callingUid, pkgs)
        val isMediaAuthorized = !isPrimaryAuthorized &&
            NoctisRpcProtocol.isAuthorizedMediaProvider(pkgs) &&
            (cmd == NoctisRpcProtocol.CMD_GET_CONFIG || cmd == NoctisRpcProtocol.CMD_REPORT_MEDIA_HOOK)
        val isSystemUiAuthorized = !isPrimaryAuthorized &&
            NoctisRpcProtocol.isAuthorizedSystemUi(pkgs) &&
            (cmd == NoctisRpcProtocol.CMD_GET_TRAFFIC_STATE || cmd == NoctisRpcProtocol.CMD_REPORT_SYSTEMUI_TRAFFIC)
        if (!isPrimaryAuthorized && !isMediaAuthorized && !isSystemUiAuthorized) {
            xposed.log(Log.WARN, TAG, "IPC unauthorized cmd=$cmd uid=$callingUid pkgs=${pkgs.joinToString()}")
            return errBundle("unauthorized uid=$callingUid pkgs=${pkgs.joinToString()}")
        }
        val token = Binder.clearCallingIdentity()
        return try {
            dispatch(cmd, extras ?: Bundle.EMPTY)
        } catch (t: Throwable) {
            xposed.log(Log.WARN, TAG, "IPC cmd=$cmd failed", t)
            errBundle(t.message ?: t.javaClass.simpleName)
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun dispatch(cmd: String, args: Bundle): Bundle {
        return when (cmd) {
            NoctisRpcProtocol.CMD_PING -> handlePing()
            NoctisRpcProtocol.CMD_GET_STATUS -> okJson(ConfigCodec.encodeStatus(statusWriter.buildSnapshot()))
            NoctisRpcProtocol.CMD_GET_CONFIG -> okJson(lastSavedRawConfigJson ?: ConfigCodec.encodeConfig(configProvider()))
            NoctisRpcProtocol.CMD_SAVE_CONFIG -> handleSaveConfig(args)
            NoctisRpcProtocol.CMD_LIST_USERS -> handleListUsers()
            NoctisRpcProtocol.CMD_CREATE_CLONE_USER -> handleCreateCloneUser(args)
            NoctisRpcProtocol.CMD_CLONE_APP -> handleCloneApp(args)
            NoctisRpcProtocol.CMD_REMOVE_CLONED_APP -> handleRemoveClonedApp(args)
            NoctisRpcProtocol.CMD_LIST_APPS -> handleListApps()
            NoctisRpcProtocol.CMD_QUERY_DISABLED -> handleQueryDisabled(args)
            NoctisRpcProtocol.CMD_FREEZE_SINGLE -> handleFreezeSingle(args)
            NoctisRpcProtocol.CMD_UNFREEZE_SINGLE -> handleUnfreezeSingle(args)
            NoctisRpcProtocol.CMD_FREEZE_ACTIVE -> handleFreezeActive(args)
            NoctisRpcProtocol.CMD_UNFREEZE_ALL -> handleUnfreezeAll(args)
            NoctisRpcProtocol.CMD_UNFREEZE_AND_LAUNCH -> handleUnfreezeAndLaunch(args)
            NoctisRpcProtocol.CMD_FORCE_STOP -> handleForceStop(args)
            NoctisRpcProtocol.CMD_FORCE_STOP_ALL -> handleForceStopAll(args)
            NoctisRpcProtocol.CMD_ONE_KEY_BOOST -> handleOneKeyBoost()
            NoctisRpcProtocol.CMD_READ_OVERVIEW -> okJson(encodeOverview(readSystemOverview()))
            NoctisRpcProtocol.CMD_PROCESS_SNAPSHOT -> handleProcessSnapshot()
            NoctisRpcProtocol.CMD_EXACT_MEM -> handleExactMem(args)
            NoctisRpcProtocol.CMD_KILL_PROCESS -> handleKillProcess(args)
            NoctisRpcProtocol.CMD_STOP_SERVICE -> handleStopService(args)
            NoctisRpcProtocol.CMD_LIST_COMPONENTS -> handleListComponents(args)
            NoctisRpcProtocol.CMD_SET_COMPONENT -> handleSetComponent(args)
            NoctisRpcProtocol.CMD_RESTORE_COMPONENTS -> handleRestoreComponents(args)
            NoctisRpcProtocol.CMD_GET_APP_OPS -> handleGetAppOps(args)
            NoctisRpcProtocol.CMD_SET_APP_OP -> handleSetAppOp(args)
            NoctisRpcProtocol.CMD_QUERY_OP_MATRIX -> handleQueryOpMatrix(args)
            NoctisRpcProtocol.CMD_RECENT_USAGE -> handleRecentUsage()
            NoctisRpcProtocol.CMD_APPLY_STANDBY -> handleApplyStandby(args)
            NoctisRpcProtocol.CMD_WHITELIST_BATTERY -> handleWhitelistBattery(args)
            NoctisRpcProtocol.CMD_CLEAR_CACHE -> handleClearCache(args)
            NoctisRpcProtocol.CMD_UNLOCK_APPLOCK -> {
                val t = args.getString(NoctisRpcProtocol.KEY_TOKEN).orEmpty()
                if (t.isNotBlank()) onUnlockToken(t)
                okBundle()
            }
            NoctisRpcProtocol.CMD_ALLOW_LAUNCH_OTHER -> {
                val t = args.getString(NoctisRpcProtocol.KEY_TOKEN).orEmpty()
                if (t.isNotBlank()) onLaunchAllowToken(t)
                okBundle()
            }
            NoctisRpcProtocol.CMD_SCAN_LEGACY_CONFIG -> handleScanLegacyConfig()
            NoctisRpcProtocol.CMD_INSTALL_PROXY_APK -> handleInstallProxyApk(args)
            NoctisRpcProtocol.CMD_UNINSTALL_PROXY_APK -> handleUninstallProxyApk(args)
            NoctisRpcProtocol.CMD_INSTALL_SELF_UPDATE -> handleInstallSelfUpdate(args)
            NoctisRpcProtocol.CMD_IM_RELAY_PULSE_NOW -> okBundle().apply {
                putInt(NoctisRpcProtocol.KEY_COUNT, onTriggerImRelayPulse())
            }
            NoctisRpcProtocol.CMD_REPORT_MEDIA_HOOK -> {
                val statusText = args.getString(NoctisRpcProtocol.KEY_JSON).orEmpty().ifBlank { "OK" }
                statusWriter.recordHook("MediaProvider.virtualGallery", statusText)
                okBundle()
            }
            NoctisRpcProtocol.CMD_MEM_SNAPSHOT -> handleMemorySnapshot()
            NoctisRpcProtocol.CMD_MEM_GENTLE_TRIM -> handleGentleMemoryTrim()
            NoctisRpcProtocol.CMD_MEM_CLEAN_CHILDREN -> handleCleanParasiticChildren(args)
            NoctisRpcProtocol.CMD_MEM_DEXOPT -> handleArtDexOpt(args)
            NoctisRpcProtocol.CMD_MEM_ART_STATUS -> handleArtStatus(args)
            NoctisRpcProtocol.CMD_SYS_TUNING_SNAPSHOT -> handleSysTuningSnapshot()
            NoctisRpcProtocol.CMD_SYS_SET_FREEZER -> handleSysSetFreezer(args)
            NoctisRpcProtocol.CMD_SYS_TRIM_CACHES -> handleSysTrimCaches()
            NoctisRpcProtocol.CMD_SYS_FSTRIM -> handleSysFsTrim()
            NoctisRpcProtocol.CMD_DRAIN_TELEMETRY -> handleDrainTelemetry(args)
            NoctisRpcProtocol.CMD_TRAFFIC_SNAPSHOT -> okJson(onTrafficSnapshot())
            NoctisRpcProtocol.CMD_TRAFFIC_HISTORY -> {
                val range = args.getString(NoctisRpcProtocol.KEY_RANGE)
                val netFilter = args.getString(NoctisRpcProtocol.KEY_NET_FILTER)
                val startMs = args.getLong(NoctisRpcProtocol.KEY_START_MS, 0L)
                val endMs = args.getLong(NoctisRpcProtocol.KEY_END_MS, 0L)
                okJson(onTrafficHistory(range, netFilter, startMs, endMs))
            }
            NoctisRpcProtocol.CMD_GET_TRAFFIC_STATE,
            NoctisRpcProtocol.CMD_REPORT_SYSTEMUI_TRAFFIC -> {
                val active = args.getBoolean(NoctisRpcProtocol.KEY_ACTIVE, false)
                val slot = args.getString(NoctisRpcProtocol.KEY_MODE).orEmpty().ifBlank { "NONE" }
                statusWriter.recordHook("SystemUI.statusBarTraffic", if (active) "OK($slot)" else "STANDBY")
                okJson(onSystemUiTrafficSync(active, slot))
            }
            else -> errBundle("unknown cmd: $cmd")
        }
    }

    private fun handlePing(): Bundle = Bundle().apply {
        putBoolean(NoctisRpcProtocol.KEY_OK, true)
        putBoolean(NoctisRpcProtocol.KEY_ACTIVE, true)
        putString(NoctisRpcProtocol.KEY_FRAMEWORK_NAME, runCatching { xposed.frameworkName }.getOrDefault("LSPosed"))
        putString(NoctisRpcProtocol.KEY_FRAMEWORK_VERSION, runCatching { xposed.frameworkVersion }.getOrDefault("unknown"))
        putInt(NoctisRpcProtocol.KEY_API_VERSION, runCatching { xposed.apiVersion }.getOrDefault(XposedInterface.API_102))
        putInt(NoctisRpcProtocol.KEY_SDK_INT, Build.VERSION.SDK_INT)
        putInt(NoctisRpcProtocol.KEY_PID, Process.myPid())
        putBoolean(NoctisRpcProtocol.KEY_SYSTEM_READY, amsProvider() != null)
    }

    private fun handleSaveConfig(args: Bundle): Bundle {
        val json = args.getString(NoctisRpcProtocol.KEY_JSON) ?: return errBundle("missing json")
        lastSavedRawConfigJson = json
        val decoded = ConfigCodec.decodeConfig(json)
        configUpdater(decoded, "ipc_live")
        runCatching {
            val dir = File(ConfigCodec.SYSTEM_DIR)
            if (!dir.exists()) dir.mkdirs()
            val tmp = File(ConfigCodec.SYSTEM_DIR, "config.json.tmp")
            val dst = File(ConfigCodec.SYSTEM_CONFIG_PATH)
            tmp.writeText(json, Charsets.UTF_8)
            tmp.setReadable(true, false)
            if (!tmp.renameTo(dst)) {
                dst.writeText(json, Charsets.UTF_8)
                dst.setReadable(true, false)
                tmp.delete()
            }
        }
        return okBundle()
    }

    private fun handleListUsers(): Bundle {
        val users = bridge.listUsers(amsProvider())
        val arr = JSONArray()
        for (u in users) {
            arr.put(JSONObject().apply {
                put("id", u.id)
                put("name", u.name)
                put("running", u.running)
            })
        }
        return okJson(arr.toString())
    }

    private fun handleCreateCloneUser(args: Bundle): Bundle {
        val name = args.getString(NoctisRpcProtocol.KEY_NAME).orEmpty().ifBlank { "NoctisDual" }
        val (ok, detail) = bridge.createCloneUser(name)
        return if (ok) okBundle().apply { putString(NoctisRpcProtocol.KEY_JSON, detail) } else errBundle(detail)
    }

    private fun handleCloneApp(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        bridge.startUserInBackground(amsProvider(), uid)
        val ok = bridge.installExistingPackageAsUser(pkg, uid)
        return if (ok) okBundle() else errBundle("installExistingPackageAsUser failed")
    }

    private fun handleRemoveClonedApp(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        if (uid == 0) return errBundle("refusing user 0 uninstall")
        val ok = bridge.deletePackageAsUser(pkg, uid)
        return if (ok) okBundle() else errBundle("deletePackageAsUser failed")
    }

    private fun handleListApps(): Bundle {
        val users = bridge.listUsers(amsProvider()).map { it.id }
        val runningSet = hashSetOf<UserPkg>()
        for (proc in bridge.getRunningAppProcesses(amsProvider())) {
            val uid = proc.uid / 100000
            proc.pkgList?.forEach { p -> runningSet += UserPkg(uid, p) }
            val mainPkg = proc.processName?.substringBefore(':')
            if (!mainPkg.isNullOrBlank()) runningSet += UserPkg(uid, mainPkg)
        }

        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        val arr = JSONArray()
        val seen = hashSetOf<UserPkg>()
        for (uid in users) {
            val pkgs = bridge.getInstalledPackages(flags, uid)
            for (pi in pkgs) {
                val pkg = pi.packageName
                if (pkg.isBlank() || pkg == PolicyEngine.SELF_PACKAGE || pkg.startsWith("io.github.noctis.proxy.")) continue
                val appInfo = pi.applicationInfo ?: continue
                val up = UserPkg(uid, pkg)
                if (!seen.add(up)) continue
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isDisabled = !appInfo.enabled || bridge.isPackageDisabled(pkg, uid)
                val isSuspended = bridge.isPackageSuspended(pkg, uid)
                arr.put(JSONObject().apply {
                    put("u", uid)
                    put("p", pkg)
                    put("s", isSystem)
                    put("d", isDisabled)
                    put("su", isSuspended)
                    put("r", up in runningSet)
                })
            }
        }
        return okJson(arr.toString())
    }

    private fun handleQueryDisabled(args: Bundle): Bundle {
        val userIds = args.getIntArray(NoctisRpcProtocol.KEY_USER_IDS)?.toList()
            ?: bridge.listUsers(amsProvider()).map { it.id }
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        val arr = JSONArray()
        for (uid in userIds.distinct()) {
            for (pi in bridge.getInstalledPackages(flags, uid)) {
                val pkg = pi.packageName
                if (pkg.isBlank()) continue
                val appInfo = pi.applicationInfo ?: continue
                if (!appInfo.enabled || bridge.isPackageDisabled(pkg, uid) || bridge.isPackageSuspended(pkg, uid)) {
                    arr.put(UserPkg(uid, pkg).toKey())
                }
            }
        }
        return okJson(arr.toString())
    }

    private fun handleFreezeSingle(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        val method = FreezeMethod.fromName(args.getString(NoctisRpcProtocol.KEY_METHOD))
        if (PolicyEngine.isProtectedCorePackage(pkg)) return errBundle("protected core package")
        val ok = freezePackageDirect(UserPkg(uid, pkg), method, "manual_ipc")
        return if (ok) okBundle() else errBundle("freeze failed")
    }

    private fun handleUnfreezeSingle(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        val target = UserPkg(uid, pkg)
        for (dep in PolicyEngine.dependenciesToUnfreezeWith(configProvider(), target)) {
            unfreezePackageDirect(dep, "dep_of:${target.packageName}")
        }
        val ok = unfreezePackageDirect(target, "manual_ipc")
        return if (ok) okBundle() else errBundle("unfreeze failed")
    }

    private fun handleFreezeActive(args: Bundle): Bundle {
        val cfg = configProvider()
        val method = FreezeMethod.fromName(args.getString(NoctisRpcProtocol.KEY_METHOD) ?: cfg.freezeMethod.name)
        val rawTargets = args.getStringArray(NoctisRpcProtocol.KEY_TARGETS)
            ?.mapNotNull { UserPkg.parse(it) }
            ?: run {
                val audio = if (cfg.smartFreezeSkipAudio) bridge.getActiveAudioFocusPackages(mediaFocusProvider()) else emptySet()
                PolicyEngine.packagesToFreezeOnScreenOff(
                    cfg.copy(smartFreezeScreenOffEnabled = true),
                    foreground = null,
                    audioFocusPkgs = audio
                )
            }
        val candidates = rawTargets.filterNot { PolicyEngine.isProtectedCorePackage(it.packageName) }.distinct()
        val runningSet = hashSetOf<UserPkg>()
        amsProvider()?.let { ams ->
            for (proc in bridge.getRunningAppProcesses(ams)) {
                val uid = proc.uid / 100000
                proc.pkgList?.forEach { p -> runningSet += UserPkg(uid, p) }
                proc.processName?.substringBefore(':')?.takeIf { it.isNotBlank() }?.let { runningSet += UserPkg(uid, it) }
            }
        }
        val alreadyFrozen = hashSetOf<UserPkg>()
        for (t in candidates) {
            val isDis = bridge.isPackageDisabled(t.packageName, t.userId)
            val isSus = bridge.isPackageSuspended(t.packageName, t.userId)
            // A suspended app that is STILL occupying RAM is not fully frozen — re-kill it to reclaim memory
            if (isDis || (isSus && t !in runningSet)) {
                alreadyFrozen += t
            }
        }
        val activeOnly = PolicyEngine.filterActiveToFreeze(candidates, alreadyFrozen)
        val frozen = mutableListOf<String>()
        for (t in activeOnly) {
            if (freezePackageDirect(t, method, "manual_active_ipc")) {
                frozen += t.toKey()
            }
        }
        val res = JSONObject().apply {
            put("frozenCount", frozen.size)
            put("skippedAlreadyFrozen", candidates.size - activeOnly.size)
            put("totalCandidates", candidates.size)
            put("frozenPackages", JSONArray(frozen))
        }
        return okJson(res.toString())
    }

    private fun handleUnfreezeAll(args: Bundle): Bundle {
        val targets = args.getStringArray(NoctisRpcProtocol.KEY_TARGETS)
            ?.mapNotNull { UserPkg.parse(it) }
            ?: configProvider().smartFreezePkgs.toList()
        var count = 0
        for (t in targets) {
            if (bridge.isPackageDisabled(t.packageName, t.userId) || bridge.isPackageSuspended(t.packageName, t.userId)) {
                if (unfreezePackageDirect(t, "manual_unfreeze_all")) count++
            }
        }
        return okBundle().apply { putInt(NoctisRpcProtocol.KEY_COUNT, count) }
    }

    private fun handleUnfreezeAndLaunch(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        val target = UserPkg(uid, pkg)
        for (dep in PolicyEngine.dependenciesToUnfreezeWith(configProvider(), target)) {
            if (bridge.isPackageDisabled(dep.packageName, dep.userId) || bridge.isPackageSuspended(dep.packageName, dep.userId)) {
                unfreezePackageDirect(dep, "dep_launch:${target.packageName}")
            }
        }
        if (bridge.isPackageDisabled(pkg, uid) || bridge.isPackageSuspended(pkg, uid)) {
            unfreezePackageDirect(target, "drawer_launch")
        }
        if (uid != 0) bridge.startUserInBackground(amsProvider(), uid)
        val launched = bridge.launchAppAsUser(contextProvider(), pkg, uid)
        return if (launched) okBundle() else errBundle("launch failed for $pkg u$uid")
    }

    private fun handleForceStop(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        if (PolicyEngine.isProtectedCorePackage(pkg)) return errBundle("protected core package")
        val ams = amsProvider() ?: return errBundle("AMS unavailable")
        val ok = bridge.forceStopPackage(ams, pkg, uid)
        if (ok) statusWriter.recordEvent(RuntimeStatusWriter.EVENT_FORCE_STOP, "$uid:$pkg", "manual_ipc")
        return if (ok) okBundle() else errBundle("forceStopPackage failed")
    }

    private fun handleForceStopAll(args: Bundle): Bundle {
        val ams = amsProvider() ?: return errBundle("AMS unavailable")
        val targets = args.getStringArray(NoctisRpcProtocol.KEY_TARGETS)
            ?.mapNotNull { UserPkg.parse(it) }
            ?: emptyList()
        var count = 0
        for (t in targets) {
            if (!PolicyEngine.isProtectedCorePackage(t.packageName) && bridge.forceStopPackage(ams, t.packageName, t.userId)) {
                statusWriter.recordEvent(RuntimeStatusWriter.EVENT_FORCE_STOP, t.toKey(), "batch_ipc")
                count++
            }
        }
        return okBundle().apply { putInt(NoctisRpcProtocol.KEY_COUNT, count) }
    }

    private fun handleOneKeyBoost(): Bundle {
        val ams = amsProvider() ?: return errBundle("AMS unavailable")
        val cfg = configProvider()
        val memBefore = readMemInfo()
        val protectedPkgs = collectProtectedPackages(ams)
        val runningSet = hashSetOf<UserPkg>()
        for (p in bridge.getRunningAppProcesses(ams)) {
            val uid = p.uid / 100000
            p.pkgList?.forEach { runningSet += UserPkg(uid, it) }
            p.processName?.substringBefore(':')?.takeIf { it.isNotBlank() }?.let { runningSet += UserPkg(uid, it) }
        }
        val targets = PolicyEngine.packagesForOneKeyBoost(cfg, runningSet, protectedPkgs)
        val stoppedPkgs = mutableListOf<String>()
        for (t in targets) {
            if (bridge.forceStopPackage(ams, t.packageName, t.userId)) {
                stoppedPkgs += t.toKey()
                statusWriter.recordEvent(RuntimeStatusWriter.EVENT_FORCE_STOP, t.toKey(), "boost_ipc")
            }
        }
        var frozenCount = 0
        if (cfg.oneKeyBoostFreezeAppEnabled && cfg.smartFreezePkgs.isNotEmpty()) {
            val freezeCandidates = cfg.smartFreezePkgs
                .filterNot { PolicyEngine.isProtectedCorePackage(it.packageName) }
                .filterNot { it in cfg.residentPkgs }
                .filterNot { it.packageName in protectedPkgs }
            for (t in freezeCandidates) {
                if (!bridge.isPackageDisabled(t.packageName, t.userId) && !bridge.isPackageSuspended(t.packageName, t.userId)) {
                    if (freezePackageDirect(t, cfg.freezeMethod, "boost_freeze_ipc")) frozenCount++
                }
            }
        }
        bridge.killAllBackgroundProcesses(ams)
        runCatching { Thread.sleep(200) }
        val memAfter = readMemInfo()
        val availBefore = memBefore.availMb
        val availAfter = memAfter.availMb
        val obj = JSONObject().apply {
            put("stoppedCount", stoppedPkgs.size)
            put("stoppedPackages", JSONArray(stoppedPkgs))
            put("frozenCount", frozenCount)
            put("protectedCount", protectedPkgs.size + cfg.residentPkgs.size)
            put("bgListEmpty", cfg.bgRestrictPkgs.isEmpty())
            put("freedMb", (availAfter - availBefore).coerceAtLeast(0))
            put("availBeforeMb", availBefore)
            put("availAfterMb", availAfter)
            put("totalMb", memAfter.totalMb)
        }
        return okJson(obj.toString())
    }

    private fun handleMemorySnapshot(): Bundle {
        val ams = amsProvider() ?: return errBundle("AMS unavailable")
        val cfg = configProvider()
        val mem = readMemInfo()
        val protectedPkgs = collectProtectedPackages(ams)
        val procs = bridge.getRunningAppProcesses(ams)
        val childProcs = mutableListOf<Pair<ActivityManager.RunningAppProcessInfo, String>>()
        for (p in procs) {
            val pname = p.processName ?: continue
            val userId = p.uid / 100000
            if (MemoryOptPolicy.isSafeToCleanChild(pname, p.uid, userId, cfg, protectedPkgs)) {
                val cat = MemoryOptPolicy.classifyParasiticChild(pname) ?: continue
                childProcs += p to cat
            }
        }
        val pids = childProcs.map { it.first.pid }.toIntArray()
        val memInfos = if (pids.isNotEmpty()) bridge.getProcessMemoryInfo(ams, pids) else emptyArray()
        val childrenArr = JSONArray()
        childProcs.forEachIndexed { idx, (proc, cat) ->
            val pssKb = memInfos.getOrNull(idx)?.totalPss?.toLong()
                ?: readProcMemKb(proc.pid).first
            val basePkg = proc.processName.substringBefore(':')
            telemetry?.recordPeakPssMb(basePkg, (pssKb / 1024L).toInt())
            childrenArr.put(
                JSONObject().apply {
                    put("pid", proc.pid)
                    put("uid", proc.uid)
                    put("userId", proc.uid / 100000)
                    put("pkg", basePkg)
                    put("proc", proc.processName)
                    put("pssKb", pssKb)
                    put("cat", cat)
                }
            )
        }
        val obj = JSONObject().apply {
            put("memTotal", mem.totalMb)
            put("memUsed", mem.usedMb)
            put("memAvail", mem.availMb)
            put("memPct", mem.usedPct)
            put("swapTotal", mem.swapTotalMb)
            put("swapUsed", mem.swapUsedMb)
            put("swapPct", mem.swapUsedPct)
            put("compactorAvail", bridge.isCachedCompactorAvailable(ams))
            put("children", childrenArr)
            put("ts", System.currentTimeMillis())
        }
        return okJson(obj.toString())
    }

    private fun handleGentleMemoryTrim(): Bundle {
        val ams = amsProvider() ?: return errBundle("AMS unavailable")
        val cfg = configProvider()
        val memBefore = readMemInfo()
        val protectedPkgs = collectProtectedPackages(ams)

        // 1. Send TRIM_MEMORY_COMPLETE (80) directly via IApplicationThread.scheduleTrimMemory (NO kill!)
        val trimmed = bridge.trimBackgroundProcesses(
            ams = ams,
            protectedPkgs = protectedPkgs,
            residentPkgs = cfg.residentPkgs,
            level = 80
        )

        // 2. Trigger native CachedAppOptimizer ZRAM compaction (MADV_PAGEOUT) on background/cached processes
        val (compacted, compactorSupported) = bridge.compactBackgroundProcesses(
            ams = ams,
            protectedPkgs = protectedPkgs,
            residentPkgs = cfg.residentPkgs
        )

        // Wait briefly for apps to drop image/WebView caches & compaction queue to start
        runCatching { Thread.sleep(450) }
        val memAfter = readMemInfo()
        val freedMb = (memAfter.availMb - memBefore.availMb).coerceAtLeast(0)
        telemetry?.recordTrimSession(freedMb)
        statusWriter.recordEvent(
            RuntimeStatusWriter.EVENT_SYSTEM,
            "mem_trim",
            "trimmed=$trimmed, compacted=$compacted, freed=${freedMb}MB"
        )
        val obj = JSONObject().apply {
            put("trimmedCount", trimmed)
            put("compactedCount", compacted)
            put("compactorSupported", compactorSupported)
            put("freedMb", freedMb)
            put("availBeforeMb", memBefore.availMb)
            put("availAfterMb", memAfter.availMb)
            put("swapBeforeMb", memBefore.swapUsedMb)
            put("swapAfterMb", memAfter.swapUsedMb)
        }
        return okJson(obj.toString())
    }

    private fun handleCleanParasiticChildren(args: Bundle): Bundle {
        val ams = amsProvider() ?: return errBundle("AMS unavailable")
        val cfg = configProvider()
        val memBefore = readMemInfo()
        val protectedPkgs = collectProtectedPackages(ams)
        val singleProc = args.getString(NoctisRpcProtocol.KEY_PROCESS_NAME)?.takeIf { it.isNotBlank() }

        val killed = mutableListOf<String>()
        for (p in bridge.getRunningAppProcesses(ams)) {
            val pname = p.processName ?: continue
            if (singleProc != null && pname != singleProc) continue
            val userId = p.uid / 100000
            if (!MemoryOptPolicy.isSafeToCleanChild(pname, p.uid, userId, cfg, protectedPkgs)) continue
            if (bridge.killApplicationProcess(ams, pname, p.uid)) {
                killed += pname
                telemetry?.recordChildCleaned(pname.substringBefore(':'))
            }
        }
        if (killed.isNotEmpty()) {
            runCatching { Thread.sleep(250) }
            statusWriter.recordEvent(
                RuntimeStatusWriter.EVENT_SYSTEM,
                "mem_child_clean",
                "killed=${killed.size}"
            )
        }
        val memAfter = readMemInfo()
        val freedMb = (memAfter.availMb - memBefore.availMb).coerceAtLeast(0)
        val obj = JSONObject().apply {
            put("killedCount", killed.size)
            put("freedMb", freedMb)
            put("killedProcesses", JSONArray(killed))
        }
        return okJson(obj.toString())
    }

    private fun handleArtDexOpt(args: Bundle): Bundle {
        val rawMode = args.getString(NoctisRpcProtocol.KEY_MODE).orEmpty()
        val mode = MemoryOptPolicy.sanitizeCompilerFilter(rawMode)
            ?: return errBundle("unsupported compiler filter: $rawMode")
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG).orEmpty()
        if (mode != "bg-dexopt" && pkg.isBlank()) {
            return errBundle("missing package name")
        }
        val force = args.getBoolean(NoctisRpcProtocol.KEY_FORCE, false)
        val result = bridge.performDexOptDetailed(pkg, mode, force)
        statusWriter.recordEvent(
            RuntimeStatusWriter.EVENT_SYSTEM,
            if (mode == "bg-dexopt") "art:bg-dexopt" else "art:$pkg",
            "$mode -> ${if (result.ok) (if (result.skipped) "SKIP" else "OK") else "FAIL"} (${result.detail})"
        )
        val obj = JSONObject().apply {
            put("pkg", pkg)
            put("mode", mode)
            put("ok", result.ok)
            put("detail", result.detail)
            put("skipped", result.skipped)
            put("beforeFilter", result.beforeFilter)
            put("afterFilter", result.afterFilter)
            put("beforeOatBytes", result.beforeOatBytes)
            put("afterOatBytes", result.afterOatBytes)
            put("elapsedMs", result.elapsedMs)
            put("channel", result.channel)
        }
        return okJson(obj.toString())
    }

    private fun handleArtStatus(args: Bundle): Bundle {
        val raw = args.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()
        val pkgs = mutableListOf<String>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let { pkgs += it }
            }
        }
        val map = bridge.probeArtStatuses(pkgs.distinct().take(400))
        val out = JSONObject()
        map.forEach { (pkg, st) ->
            out.put(pkg, JSONObject().put("filter", st.compilerFilter).put("bytes", st.oatBytes))
        }
        return okJson(out.toString())
    }

    private fun handleSysTuningSnapshot(): Bundle {
        val t = bridge.readSystemTuningSnapshot(amsProvider())
        val obj = JSONObject()
            .put("zramAlgorithm", t.zramAlgorithm)
            .put("swappiness", t.swappiness)
            .put("pageCluster", t.pageCluster)
            .put("watermarkScaleFactor", t.watermarkScaleFactor)
            .put("freezerSetting", t.freezerSetting)
            .put("cgroupFreezerSupported", t.cgroupFreezerSupported)
            .put("freezerActive", t.freezerActive)
            .put("dataFreeMb", t.dataFreeMb)
            .put("dataTotalMb", t.dataTotalMb)
            .put("updatedAtMs", t.updatedAtMs)
        return okJson(obj.toString())
    }

    private fun handleSysSetFreezer(args: Bundle): Bundle {
        val enabled = args.getBoolean(NoctisRpcProtocol.KEY_ACTIVE, false)
        val (ok, detail) = bridge.setCachedAppsFreezer(enabled)
        return okJson(JSONObject().put("ok", ok).put("detail", detail).toString())
    }

    private fun handleSysTrimCaches(): Bundle {
        val r = bridge.trimCachesViaSystem()
        val obj = JSONObject()
            .put("action", r.action)
            .put("ok", r.ok)
            .put("freedMb", r.freedMb)
            .put("elapsedMs", r.elapsedMs)
            .put("detail", r.detail)
        return okJson(obj.toString())
    }

    private fun handleSysFsTrim(): Bundle {
        val r = bridge.runFsTrimViaSystem()
        val obj = JSONObject()
            .put("action", r.action)
            .put("ok", r.ok)
            .put("freedMb", r.freedMb)
            .put("elapsedMs", r.elapsedMs)
            .put("detail", r.detail)
        return okJson(obj.toString())
    }

    private fun handleDrainTelemetry(args: Bundle): Bundle {
        val clearOnly = args.getBoolean("clear", false)
        if (clearOnly) {
            telemetry?.clearAll()
            return okJson("{}")
        }
        val json = telemetry?.drainDeltaJson() ?: "{}"
        return okJson(json)
    }

    private fun handleProcessSnapshot(): Bundle {
        val ams = amsProvider() ?: return errBundle("AMS unavailable")
        val overview = readSystemOverview()
        val uptimeSec = SystemClock.elapsedRealtime() / 1000L
        val curCpuTotal = readCpuSample()?.total ?: 0L
        val cpuTotalDelta = (curCpuTotal - prevCpuTotalForPids).coerceAtLeast(1L)
        val prevTicksSnapshot = prevPidTicks
        val newTicksMap = hashMapOf<Int, Long>()

        val audioPkgs = bridge.getActiveAudioFocusPackages(mediaFocusProvider()).map { it.packageName }.toSet()
        val services = bridge.getRunningServices(ams, 250)
        val servicesByPid = hashMapOf<Int, MutableList<JSONObject>>()
        for (svc in services) {
            val comp = svc.service ?: continue
            val uid = svc.uid / 100000
            val elapsedSec = ((SystemClock.elapsedRealtime() - svc.activeSince) / 1000L).coerceAtLeast(0L)
            val obj = JSONObject().apply {
                put("pid", svc.pid)
                put("uid", uid)
                put("short", comp.flattenToShortString())
                put("pkg", comp.packageName)
                put("cls", comp.className)
                put("fg", svc.foreground)
                put("ct", if (elapsedSec > 0L) "${elapsedSec}s" else "")
            }
            servicesByPid.getOrPut(svc.pid) { mutableListOf() } += obj
        }

        val procs = bridge.getRunningAppProcesses(ams)
        val rssMap = hashMapOf<Int, Long>()
        val swapMap = hashMapOf<Int, Long>()
        val needMemInfoPids = mutableListOf<Int>()

        for (p in procs) {
            val (rss, swap) = readProcMemKb(p.pid)
            if (rss > 0L) {
                rssMap[p.pid] = rss
                swapMap[p.pid] = swap
            } else {
                needMemInfoPids += p.pid
            }
        }
        if (needMemInfoPids.isNotEmpty()) {
            val pidArr = needMemInfoPids.take(80).toIntArray()
            val infos = bridge.getProcessMemoryInfo(ams, pidArr)
            for (i in pidArr.indices) {
                val info = infos.getOrNull(i) ?: continue
                rssMap[pidArr[i]] = info.totalPss.toLong().coerceAtLeast(0L)
                swapMap[pidArr[i]] = info.getMemoryStat("summary.total-swap")?.toLongOrNull() ?: 0L
            }
        }

        val procArr = JSONArray()
        val seenPids = hashSetOf<Int>()
        for (p in procs) {
            seenPids += p.pid
            val uid = p.uid / 100000
            val pkg = p.pkgList?.firstOrNull() ?: p.processName?.substringBefore(':') ?: continue
            if (pkg.isBlank() || pkg == PolicyEngine.SELF_PACKAGE) continue
            val (ticks, startTicks) = readProcStatTicks(p.pid)
            if (ticks >= 0L) newTicksMap[p.pid] = ticks
            val cpuPct = if (ticks >= 0L && prevCpuTotalForPids > 0L && prevTicksSnapshot.containsKey(p.pid)) {
                val dt = (ticks - (prevTicksSnapshot[p.pid] ?: ticks)).coerceAtLeast(0L)
                ((dt.toFloat() / cpuTotalDelta.toFloat()) * 100f).coerceIn(0f, 100f)
            } else 0f
            val runningSec = if (startTicks > 0L) (uptimeSec - startTicks / 100L).coerceAtLeast(0L) else 0L
            val isCached = p.importance >= ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED
            val stateLabel = importanceToState(p.importance)
            val svcArr = JSONArray()
            servicesByPid[p.pid]?.forEach { svcArr.put(it) }

            procArr.put(JSONObject().apply {
                put("pid", p.pid)
                put("uid", uid)
                put("luid", p.uid)
                put("pkg", pkg)
                put("name", p.processName ?: pkg)
                put("adj", stateLabel)
                put("st", stateLabel)
                put("cch", isCached)
                put("nat", false)
                put("mem", rssMap[p.pid] ?: 0L)
                put("sw", swapMap[p.pid] ?: 0L)
                put("cpu", cpuPct.toDouble())
                put("sec", runningSec)
                put("svcs", svcArr)
            })
        }

        // Also scan /proc for readable native/background userspace processes not managed by AMS
        scanNativeProcEntries(
            seenPids = seenPids,
            uptimeSec = uptimeSec,
            prevTicksSnapshot = prevTicksSnapshot,
            cpuTotalDelta = cpuTotalDelta,
            newTicksMap = newTicksMap,
            outArr = procArr
        )

        prevPidTicks = newTicksMap
        prevCpuTotalForPids = curCpuTotal

        val out = JSONObject().apply {
            put("overview", encodeOverviewObj(overview))
            put("audio", JSONArray(audioPkgs.toList()))
            put("procs", procArr)
        }
        return okJson(out.toString())
    }

    private fun handleExactMem(args: Bundle): Bundle {
        val ams = amsProvider() ?: return errBundle("AMS unavailable")
        val pids = args.getIntArray(NoctisRpcProtocol.KEY_PIDS) ?: return okJson("{}")
        val infos = bridge.getProcessMemoryInfo(ams, pids)
        val obj = JSONObject()
        for (i in pids.indices) {
            val info = infos.getOrNull(i) ?: continue
            val pss = info.totalPss.toLong().coerceAtLeast(0L)
            val swapPss = info.getMemoryStat("summary.total-swap")?.toLongOrNull()
                ?: info.totalSwappablePss.toLong().coerceAtLeast(0L)
            val rss = (info.totalPrivateDirty + info.totalSharedDirty).toLong().coerceAtLeast(pss)
            obj.put(pids[i].toString(), JSONObject().apply {
                put("pss", pss)
                put("swap", swapPss)
                put("rss", rss)
            })
        }
        return okJson(obj.toString())
    }

    private fun handleKillProcess(args: Bundle): Bundle {
        val ams = amsProvider() ?: return errBundle("AMS unavailable")
        val pid = args.getInt(NoctisRpcProtocol.KEY_PID, -1)
        val procName = args.getString(NoctisRpcProtocol.KEY_PROCESS_NAME).orEmpty()
        var targetUid = -1
        for (p in bridge.getRunningAppProcesses(ams)) {
            if (p.pid == pid || (procName.isNotBlank() && p.processName == procName)) {
                targetUid = p.uid
                break
            }
        }
        val ok = if (procName.isNotBlank() && targetUid >= 10000) {
            bridge.killApplicationProcess(ams, procName, targetUid)
        } else if (pid > 0) {
            runCatching { Process.killProcess(pid); true }.getOrDefault(false)
        } else false
        return if (ok) okBundle() else errBundle("kill process failed")
    }

    private fun handleStopService(args: Bundle): Bundle {
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        val compStr = args.getString(NoctisRpcProtocol.KEY_COMPONENT) ?: return errBundle("missing component")
        val comp = ComponentName.unflattenFromString(compStr) ?: return errBundle("invalid component")
        val ok = bridge.stopServiceComponent(contextProvider(), comp, uid)
        return if (ok) okBundle() else errBundle("stopService failed")
    }

    private fun handleListComponents(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        val flags = PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            PackageManager.MATCH_DISABLED_COMPONENTS or
            PackageManager.MATCH_UNINSTALLED_PACKAGES
        val pi = bridge.getPackageInfo(pkg, flags, uid) ?: return okJson("[]")
        val arr = JSONArray()

        fun addItems(infos: Array<out android.content.pm.ComponentInfo>?, type: String) {
            infos?.forEach { ci ->
                val cls = ci.name ?: return@forEach
                val setting = bridge.getComponentEnabledSetting(ComponentName(pkg, cls), uid)
                val enabled = when (setting) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
                    else -> ci.enabled
                }
                arr.put(JSONObject().apply {
                    put("cls", cls)
                    put("type", type)
                    put("en", enabled)
                })
            }
        }
        addItems(pi.activities, "ACTIVITY")
        addItems(pi.services, "SERVICE")
        addItems(pi.receivers, "RECEIVER")
        addItems(pi.providers, "PROVIDER")
        return okJson(arr.toString())
    }

    private fun handleSetComponent(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        val cls = args.getString(NoctisRpcProtocol.KEY_COMPONENT) ?: return errBundle("missing component")
        val enabled = args.getBoolean(NoctisRpcProtocol.KEY_ENABLED, true)
        val state = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val ok = bridge.setComponentEnabledSetting(ComponentName(pkg, cls), state, uid)
        return if (ok) okBundle() else errBundle("setComponentEnabledSetting failed")
    }

    private fun handleRestoreComponents(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        val comps = args.getStringArray(NoctisRpcProtocol.KEY_TARGETS) ?: return okBundle().apply { putInt(NoctisRpcProtocol.KEY_COUNT, 0) }
        var restored = 0
        for (cls in comps) {
            if (bridge.setComponentEnabledSetting(ComponentName(pkg, cls), PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, uid)) {
                restored++
            }
        }
        return okBundle().apply { putInt(NoctisRpcProtocol.KEY_COUNT, restored) }
    }

    private fun handleGetAppOps(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        val opNames = args.getStringArray(NoctisRpcProtocol.KEY_TARGETS) ?: return okJson("{}")
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        val pi = bridge.getPackageInfo(pkg, flags, uid)
        val appUid = pi?.applicationInfo?.uid ?: return okJson("{}")
        val nameToCode = linkedMapOf<String, Int>()
        for (name in opNames) {
            val code = bridge.strOpToOpCode(name)
            if (code >= 0) nameToCode[name] = code
        }
        val storedMap = if (nameToCode.isNotEmpty()) {
            bridge.getAppOpModes(nameToCode.values.distinct().toIntArray(), appUid, pkg)
        } else emptyMap()
        val obj = JSONObject()
        for (name in opNames) {
            val code = nameToCode[name] ?: -1
            val modeInt = if (code >= 0) {
                storedMap[code] ?: AppOpsManager.MODE_DEFAULT
            } else {
                AppOpsManager.MODE_DEFAULT
            }
            obj.put(name, opModeIntToString(modeInt))
        }
        return okJson(obj.toString())
    }

    private fun handleSetAppOp(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        val opName = args.getString(NoctisRpcProtocol.KEY_OP_NAME) ?: return errBundle("missing op")
        val modeStr = args.getString(NoctisRpcProtocol.KEY_MODE) ?: "default"
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        val pi = bridge.getPackageInfo(pkg, flags, uid)
        val appUid = pi?.applicationInfo?.uid ?: return errBundle("uid not found for $pkg")
        val code = bridge.strOpToOpCode(opName)
        if (code < 0) return errBundle("unknown op: $opName")
        val ok = bridge.setAppOpMode(code, appUid, pkg, opModeStringToInt(modeStr))
        return if (ok) okBundle() else errBundle("setAppOpMode failed")
    }

    private fun handleQueryOpMatrix(args: Bundle): Bundle {
        val opName = args.getString(NoctisRpcProtocol.KEY_OP_NAME) ?: return errBundle("missing op")
        val pkgs = args.getStringArray(NoctisRpcProtocol.KEY_TARGETS) ?: return okJson("{}")
        val code = bridge.strOpToOpCode(opName)
        if (code < 0) return okJson("{}")
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        val singleCode = intArrayOf(code)
        val obj = JSONObject()
        for (pkg in pkgs) {
            val pi = bridge.getPackageInfo(pkg, flags, 0) ?: continue
            val appUid = pi.applicationInfo?.uid ?: continue
            val stored = bridge.getAppOpModes(singleCode, appUid, pkg)[code] ?: AppOpsManager.MODE_DEFAULT
            val mode = opModeIntToString(stored)
            if (mode != "default") {
                obj.put(pkg, mode)
            }
        }
        return okJson(obj.toString())
    }

    private fun handleRecentUsage(): Bundle {
        val stats = bridge.queryRecentUsageStats(contextProvider(), daysBack = 7)
        val merged = linkedMapOf<String, Pair<Long, Long>>() // pkg -> (lastUsedMs, totalFgMs)
        for (s in stats) {
            val pkg = s.packageName ?: continue
            val last = s.lastTimeUsed
            if (last <= 0L) continue
            val fg = s.totalTimeInForeground.coerceAtLeast(0L)
            val prev = merged[pkg]
            if (prev == null) {
                merged[pkg] = last to fg
            } else {
                merged[pkg] = maxOf(prev.first, last) to (prev.second + fg)
            }
        }
        val arr = JSONArray()
        merged.entries.sortedByDescending { it.value.first }.take(100).forEach { (pkg, pair) ->
            arr.put(JSONObject().apply {
                put("pkg", pkg)
                put("last", pair.first)
                put("fg", pair.second)
            })
        }
        return okJson(arr.toString())
    }

    private fun handleApplyStandby(args: Bundle): Bundle {
        val targets = args.getStringArray(NoctisRpcProtocol.KEY_TARGETS)
            ?.mapNotNull { UserPkg.parse(it) }
            ?: configProvider().smartStandbyPkgs.toList()
        val cfg = configProvider()
        val ams = amsProvider()
        val ctx = contextProvider()
        val skipFgSvc = cfg.standbyBypassNotification
        var count = 0
        for (t in targets) {
            if (PolicyEngine.isProtectedCorePackage(t.packageName)) continue
            if (t in cfg.residentPkgs) continue
            if (cfg.standbyUnbindService) bridge.unbindServicesForPackage(ams, t, cfg, skipForeground = skipFgSvc)
            if (cfg.standbyStopService) bridge.stopServicesForPackage(ams, ctx, t, cfg, skipForeground = skipFgSvc)
            if (cfg.standbySetInactive) bridge.setAppInactive(t.packageName, true, t.userId)
            count++
        }
        return okBundle().apply { putInt(NoctisRpcProtocol.KEY_COUNT, count) }
    }

    private fun handleWhitelistBattery(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val ok = bridge.addPowerSaveWhitelistApp(pkg)
        return if (ok) okBundle() else errBundle("addPowerSaveWhitelistApp failed")
    }

    private fun handleClearCache(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        val uid = args.getInt(NoctisRpcProtocol.KEY_USER_ID, 0)
        val ok = bridge.deleteApplicationCacheFiles(pkg, uid)
        return if (ok) okBundle() else errBundle("deleteApplicationCacheFiles failed")
    }

    private fun handleScanLegacyConfig(): Bundle {
        val res = LegacyConfigImporter.scanDirectFromFilesystem() ?: return errBundle("not found")
        val obj = JSONObject().apply {
            put("sourceDir", res.sourceDir)
            put("detectedUsers", JSONArray(res.detectedUsers))
            put("smartFreezePkgs", JSONArray(res.smartFreezePkgs.map { it.toKey() }))
            put("enableOnLaunchPkgs", JSONArray(res.enableOnLaunchPkgs.map { it.toKey() }))
            put("bgRestrictPkgs", JSONArray(res.bgRestrictPkgs.map { it.toKey() }))
            put("residentPkgs", JSONArray(res.residentPkgs.map { it.toKey() }))
            put("remindingOpCodes", JSONArray(res.remindingOpCodes.toList()))
            put("bgRestrictEnabled", res.bgRestrictEnabled)
            put("smartFreezeScreenOffEnabled", res.smartFreezeScreenOffEnabled)
        }
        return okJson(obj.toString())
    }

    private fun handleInstallProxyApk(args: Bundle): Bundle {
        val bytes = args.getByteArray(NoctisRpcProtocol.KEY_APK_BYTES) ?: return errBundle("missing apk_bytes")
        if (bytes.size !in 1024..512_000) return errBundle("invalid proxy apk size: ${bytes.size}")
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG).orEmpty().trim()
        if (pkg.isNotEmpty() && !pkg.startsWith("io.github.noctis.proxy.")) {
            return errBundle("refusing non-proxy install: $pkg")
        }
        val (ok, detail) = bridge.installApkBytesSilently(contextProvider(), bytes, pkg)
        return if (ok) okBundle() else errBundle(detail)
    }

    private fun handleUninstallProxyApk(args: Bundle): Bundle {
        val pkg = args.getString(NoctisRpcProtocol.KEY_PKG) ?: return errBundle("missing pkg")
        if (!pkg.startsWith("io.github.noctis.proxy.")) return errBundle("refusing non-proxy uninstall: $pkg")
        val ok = bridge.deletePackageAsUser(pkg, 0)
        return if (ok) okBundle() else errBundle("deletePackageAsUser failed")
    }

    private fun handleInstallSelfUpdate(args: Bundle): Bundle {
        val pfd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            args.getParcelable(NoctisRpcProtocol.KEY_APK_FD, ParcelFileDescriptor::class.java)
        } else {
            @Suppress("DEPRECATION")
            args.getParcelable(NoctisRpcProtocol.KEY_APK_FD)
        } ?: return errBundle("missing apk_fd")
        val expectedSize = args.getLong(NoctisRpcProtocol.KEY_APK_SIZE, -1L)
        val relaunch = args.getBoolean(NoctisRpcProtocol.KEY_RELAUNCH, true)
        val callingUserId = (Binder.getCallingUid() / 100_000).coerceAtLeast(0)
        val (ok, detail) = bridge.installSelfUpdateFromFd(
            context = contextProvider(),
            pfd = pfd,
            expectedSizeBytes = expectedSize,
            expectedPkg = PolicyEngine.SELF_PACKAGE,
            callingUserId = callingUserId,
            relaunch = relaunch
        )
        statusWriter.recordEvent("SELF_UPDATE", PolicyEngine.SELF_PACKAGE, if (ok) "silent_ok" else detail)
        return if (ok) okBundle() else errBundle(detail)
    }

    private fun freezePackageDirect(target: UserPkg, method: FreezeMethod, reason: String): Boolean {
        val ok = when (method) {
            FreezeMethod.DISABLE -> {
                val dis = bridge.setApplicationEnabledSetting(
                    target.packageName,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                    target.userId
                )
                if (dis) amsProvider()?.let { ams -> bridge.forceStopPackage(ams, target.packageName, target.userId) }
                dis
            }
            FreezeMethod.SUSPEND -> {
                val alreadySus = bridge.isPackageSuspended(target.packageName, target.userId)
                val sus = alreadySus || bridge.setPackageSuspended(target.packageName, true, target.userId)
                if (sus) {
                    amsProvider()?.let { ams -> bridge.forceStopPackage(ams, target.packageName, target.userId) }
                    bridge.setAppInactive(target.packageName, true, target.userId)
                    // Neutralize async ACTION_MY_PACKAGE_SUSPENDED respawn race
                    handlerProvider()?.postDelayed({
                        val ams = amsProvider() ?: return@postDelayed
                        if (bridge.isPackageSuspended(target.packageName, target.userId) && bridge.isPackageRunning(ams, target)) {
                            bridge.forceStopPackage(ams, target.packageName, target.userId)
                        }
                    }, 700L)
                }
                sus
            }
        }
        if (ok) statusWriter.recordEvent(RuntimeStatusWriter.EVENT_FREEZE, target.toKey(), reason)
        return ok
    }

    private fun unfreezePackageDirect(target: UserPkg, reason: String): Boolean {
        var ok = false
        if (bridge.isPackageDisabled(target.packageName, target.userId)) {
            if (bridge.setApplicationEnabledSetting(target.packageName, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, target.userId)) ok = true
        }
        if (bridge.isPackageSuspended(target.packageName, target.userId)) {
            if (bridge.setPackageSuspended(target.packageName, false, target.userId)) ok = true
        }
        if (!ok) {
            ok = bridge.setApplicationEnabledSetting(target.packageName, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, target.userId)
        }
        if (ok) statusWriter.recordEvent(RuntimeStatusWriter.EVENT_UNFREEZE, target.toKey(), reason)
        return ok
    }

    private fun collectProtectedPackages(ams: Any): Set<String> {
        val out = linkedSetOf<String>()
        bridge.getForegroundPackage(ams, atmsProvider())?.let { out += it.packageName }
        bridge.getActiveAudioFocusPackages(mediaFocusProvider()).forEach { out += it.packageName }
        bridge.getRunningServices(ams, 250).forEach { svc ->
            if (svc.foreground) svc.service?.packageName?.let { out += it }
        }
        val ctx = contextProvider()
        if (ctx != null) {
            runCatching {
                val cr = ctx.contentResolver
                for (key in listOf("default_input_method", "enabled_accessibility_services", "enabled_notification_listeners")) {
                    val v = Settings.Secure.getString(cr, key) ?: continue
                    componentPkgRegex.findAll(v).forEach { m -> out += m.groupValues[1] }
                }
            }
            runCatching {
                WallpaperManager.getInstance(ctx).wallpaperInfo?.packageName?.let { out += it }
            }
        }
        return out
    }

    private data class MemSummary(
        val totalMb: Int,
        val availMb: Int,
        val usedMb: Int,
        val usedPct: Int,
        val swapTotalMb: Int,
        val swapUsedMb: Int,
        val swapUsedPct: Int
    )

    private fun readMemInfo(): MemSummary {
        var totalKb = 0L
        var availKb = 0L
        var swapTotalKb = 0L
        var swapFreeKb = 0L
        runCatching {
            File("/proc/meminfo").forEachLine { line ->
                when {
                    line.startsWith("MemTotal:") -> totalKb = extractKb(line)
                    line.startsWith("MemAvailable:") -> availKb = extractKb(line)
                    line.startsWith("SwapTotal:") -> swapTotalKb = extractKb(line)
                    line.startsWith("SwapFree:") -> swapFreeKb = extractKb(line)
                }
            }
        }
        val totalMb = (totalKb / 1024L).toInt()
        val availMb = (availKb / 1024L).toInt()
        val usedMb = (totalMb - availMb).coerceAtLeast(0)
        val usedPct = if (totalMb > 0) ((usedMb * 100f) / totalMb).roundToInt().coerceIn(0, 100) else 0
        val swapTotalMb = (swapTotalKb / 1024L).toInt()
        val swapUsedMb = ((swapTotalKb - swapFreeKb).coerceAtLeast(0L) / 1024L).toInt()
        val swapPct = if (swapTotalMb > 0) ((swapUsedMb * 100f) / swapTotalMb).roundToInt().coerceIn(0, 100) else 0
        return MemSummary(totalMb, availMb, usedMb, usedPct, swapTotalMb, swapUsedMb, swapPct)
    }

    private fun readCpuSample(): CpuSample? {
        return runCatching {
            val first = File("/proc/stat").useLines { it.firstOrNull() } ?: return null
            if (!first.startsWith("cpu ")) return null
            val parts = first.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (parts.size < 4) return null
            val total = parts.sum()
            val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
            CpuSample(total, idle)
        }.getOrNull()
    }

    private data class OverviewData(val cpuPct: Int, val mem: MemSummary)

    private fun readSystemOverview(): OverviewData {
        val mem = readMemInfo()
        val cur = readCpuSample()
        val prev = prevCpu
        val cpuPct = if (cur != null && prev != null && cur.total > prev.total) {
            val dt = cur.total - prev.total
            val di = (cur.idle - prev.idle).coerceAtLeast(0L)
            (((dt - di) * 100f) / dt).roundToInt().coerceIn(0, 100)
        } else 0
        if (cur != null) prevCpu = cur
        return OverviewData(cpuPct, mem)
    }

    private fun encodeOverviewObj(ov: OverviewData): JSONObject = JSONObject().apply {
        put("cpu", ov.cpuPct)
        put("memUsed", ov.mem.usedMb)
        put("memAvail", ov.mem.availMb)
        put("memTotal", ov.mem.totalMb)
        put("memPct", ov.mem.usedPct)
        put("swapEn", ov.mem.swapTotalMb > 0)
        put("swapUsed", ov.mem.swapUsedMb)
        put("swapTotal", ov.mem.swapTotalMb)
        put("swapPct", ov.mem.swapUsedPct)
    }

    private fun encodeOverview(ov: OverviewData): String = encodeOverviewObj(ov).toString()

    private fun readProcMemKb(pid: Int): Pair<Long, Long> {
        var rss = 0L
        var swap = 0L
        runCatching {
            File("/proc/$pid/status").forEachLine { line ->
                when {
                    line.startsWith("VmRSS:") -> rss = extractKb(line)
                    line.startsWith("VmSwap:") -> swap = extractKb(line)
                }
            }
        }
        return rss to swap
    }

    private fun scanNativeProcEntries(
        seenPids: Set<Int>,
        uptimeSec: Long,
        prevTicksSnapshot: Map<Int, Long>,
        cpuTotalDelta: Long,
        newTicksMap: MutableMap<Int, Long>,
        outArr: JSONArray
    ) {
        val entries = runCatching { File("/proc").listFiles() }.getOrNull() ?: return
        var added = 0
        for (dir in entries) {
            if (added >= 160) break
            val pid = dir.name.toIntOrNull() ?: continue
            if (pid in seenPids) continue
            val cmdRaw = runCatching { File(dir, "cmdline").readBytes() }.getOrNull() ?: continue
            if (cmdRaw.isEmpty()) continue // kernel thread
            val cmdline = String(cmdRaw, Charsets.UTF_8).replace('\u0000', ' ').trim()
            if (cmdline.isBlank() || cmdline.startsWith(PolicyEngine.SELF_PACKAGE)) continue

            var comm = ""
            var linuxUid = 0
            var anon = 0L
            var shmem = 0L
            var swap = 0L
            var rss = 0L
            runCatching {
                File(dir, "status").forEachLine { line ->
                    when {
                        line.startsWith("Name:") -> comm = line.substringAfter(':').trim()
                        line.startsWith("Uid:") -> linuxUid = line.substringAfter(':').trim().substringBefore('\t').substringBefore(' ').toIntOrNull() ?: 0
                        line.startsWith("RssAnon:") -> anon = extractKb(line)
                        line.startsWith("RssShmem:") -> shmem = extractKb(line)
                        line.startsWith("VmSwap:") -> swap = extractKb(line)
                        line.startsWith("VmRSS:") -> rss = extractKb(line)
                    }
                }
            }
            val memKb = (anon + shmem + swap).takeIf { it > 0L } ?: rss
            if (memKb <= 0L) continue

            val (ticks, startTicks) = readProcStatTicks(pid)
            if (ticks >= 0L) newTicksMap[pid] = ticks
            val cpuPct = if (ticks >= 0L && prevCpuTotalForPids > 0L && prevTicksSnapshot.containsKey(pid)) {
                val dt = (ticks - (prevTicksSnapshot[pid] ?: ticks)).coerceAtLeast(0L)
                ((dt.toFloat() / cpuTotalDelta.toFloat()) * 100f).coerceIn(0f, 100f)
            } else 0f
            val runningSec = if (startTicks > 0L) (uptimeSec - startTicks / 100L).coerceAtLeast(0L) else 0L

            val displayName = extractNativeLabel(comm, cmdline)
            val pkgKey = "native:${displayName.lowercase()}"
            val userId = if (linuxUid >= 100_000) linuxUid / 100_000 else 0
            outArr.put(JSONObject().apply {
                put("pid", pid)
                put("uid", userId)
                put("luid", linuxUid)
                put("pkg", pkgKey)
                put("lbl", displayName)
                put("name", cmdline.take(180))
                put("cmd", cmdline.take(260))
                put("adj", if (linuxUid == 0) "ROOT" else "NAT")
                put("st", "NAT")
                put("cch", false)
                put("nat", true)
                put("mem", memKb)
                put("sw", swap)
                put("cpu", cpuPct.toDouble())
                put("sec", runningSec)
                put("svcs", JSONArray())
            })
            added++
        }
    }

    private fun extractNativeLabel(comm: String, cmdline: String): String {
        val firstToken = cmdline.substringBefore(' ').trim()
        val base = firstToken.substringAfterLast('/').trim()
        val generic = base in setOf("app_process", "app_process64", "app_process32", "sh", "busybox", "toybox", "su", "python", "python3", "node")
        if (generic) {
            val arg = cmdline.split(Regex("\\s+")).drop(1).firstOrNull { !it.startsWith("-") && it != "/system/bin" }
            if (!arg.isNullOrBlank()) return arg.substringAfterLast('/').take(48)
        }
        return base.takeIf { it.isNotBlank() && it.length <= 48 } ?: comm.ifBlank { "native" }
    }

    private fun readProcStatTicks(pid: Int): Pair<Long, Long> {
        return runCatching {
            val raw = File("/proc/$pid/stat").readText()
            val rparen = raw.lastIndexOf(')')
            if (rparen <= 0) return -1L to 0L
            val fields = raw.substring(rparen + 2).trim().split(' ')
            // After ") ": index 0 is state (field 3), utime=11 (field 14), stime=12 (field 15), starttime=19 (field 22)
            val utime = fields.getOrNull(11)?.toLongOrNull() ?: return -1L to 0L
            val stime = fields.getOrNull(12)?.toLongOrNull() ?: 0L
            val start = fields.getOrNull(19)?.toLongOrNull() ?: 0L
            (utime + stime) to start
        }.getOrDefault(-1L to 0L)
    }

    private fun extractKb(line: String): Long {
        val parts = line.trim().split(Regex("\\s+"))
        return parts.getOrNull(1)?.toLongOrNull() ?: 0L
    }

    private fun importanceToState(imp: Int): String = when {
        imp <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "TOP"
        imp <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "FGS"
        imp <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "VIS"
        imp <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "PER"
        imp <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "SVC"
        else -> "CAC"
    }

    private fun opModeIntToString(mode: Int): String = when (mode) {
        AppOpsManager.MODE_ALLOWED -> "allow"
        AppOpsManager.MODE_IGNORED -> "ignore"
        AppOpsManager.MODE_ERRORED -> "deny"
        AppOpsManager.MODE_FOREGROUND -> "foreground"
        else -> "default"
    }

    private fun opModeStringToInt(mode: String): Int = when (mode.lowercase()) {
        "allow" -> AppOpsManager.MODE_ALLOWED
        "ignore" -> AppOpsManager.MODE_IGNORED
        "deny" -> AppOpsManager.MODE_ERRORED
        "foreground" -> AppOpsManager.MODE_FOREGROUND
        else -> AppOpsManager.MODE_DEFAULT
    }

    private fun okBundle(): Bundle = Bundle().apply { putBoolean(NoctisRpcProtocol.KEY_OK, true) }
    private fun okJson(json: String): Bundle = okBundle().apply { putString(NoctisRpcProtocol.KEY_JSON, json) }
    private fun errBundle(msg: String): Bundle = Bundle().apply {
        putBoolean(NoctisRpcProtocol.KEY_OK, false)
        putString(NoctisRpcProtocol.KEY_ERROR, msg)
    }

    companion object {
        private const val TAG = "Noctis-IPC"
    }
}
