package io.github.noctis.service

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.LegacyImportResult
import io.github.noctis.config.NoctisRpcProtocol
import io.github.noctis.model.AppTrafficItem
import io.github.noctis.model.ArtAppStatus
import io.github.noctis.model.ArtCompileResult
import io.github.noctis.model.ChildProcessCleanResult
import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.HistoricalAppTraffic
import io.github.noctis.model.MemoryGentleTrimResult
import io.github.noctis.model.MemoryOptSnapshot
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.ParasiticChildEntry
import io.github.noctis.model.RuntimeStatus
import io.github.noctis.model.StorageMaintenanceResult
import io.github.noctis.model.SystemTuningSnapshot
import io.github.noctis.model.TrafficHistoryRange
import io.github.noctis.model.TrafficHistoryReport
import io.github.noctis.model.TrafficNetworkFilter
import io.github.noctis.model.TrafficSnapshot
import io.github.noctis.model.TrafficTrendBucket
import io.github.noctis.model.UserPkg
import io.github.noctis.root.AndroidUserRecord
import io.github.noctis.root.AppComponentItem
import io.github.noctis.root.AppOpEntry
import io.github.noctis.root.BoostResult
import io.github.noctis.root.ComponentType
import io.github.noctis.root.ExactProcessMem
import io.github.noctis.root.FreezeBatchResult
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.root.ProcessSnapshot
import io.github.noctis.root.RecentUsageItem
import io.github.noctis.root.RootAdvancedController
import io.github.noctis.root.RootProcessController
import io.github.noctis.root.RunningAppGroup
import io.github.noctis.root.RunningProcessEntry
import io.github.noctis.root.RunningServiceEntry
import io.github.noctis.root.SystemOverviewStats
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SystemIpcPingInfo(
    val active: Boolean = false,
    val frameworkName: String = "",
    val frameworkVersion: String = "",
    val apiVersion: Int = 0,
    val sdkInt: Int = 0,
    val systemServerPid: Int = 0,
    val systemReady: Boolean = false,
    val lastError: String = ""
)

/**
 * system_server Binder IPC client.
 * Communicates directly with Noctis SystemServerIpc inside system_server via content://settings NOCTIS_RPC.
 */
object SystemRpcClient {

    private val settingsUri: Uri = Uri.parse(NoctisRpcProtocol.SETTINGS_URI)

    @Volatile
    var lastPing: SystemIpcPingInfo = SystemIpcPingInfo()
        private set

    val isAvailable: Boolean get() = lastPing.active

    private fun call(context: Context, cmd: String, args: Bundle = Bundle.EMPTY): Bundle? {
        return runCatching {
            val res = context.applicationContext.contentResolver.call(
                settingsUri,
                NoctisRpcProtocol.METHOD_NOCTIS_RPC,
                cmd,
                args
            )
            if (res != null && res.containsKey(NoctisRpcProtocol.KEY_OK)) res else null
        }.getOrNull()
    }

    fun ping(context: Context): SystemIpcPingInfo {
        var failureReason = ""
        val raw = try {
            context.applicationContext.contentResolver.call(
                settingsUri,
                NoctisRpcProtocol.METHOD_NOCTIS_RPC,
                NoctisRpcProtocol.CMD_PING,
                Bundle.EMPTY
            )
        } catch (t: Throwable) {
            failureReason = "${t.javaClass.simpleName}: ${t.message ?: "unknown"}"
            null
        }
        val info = if (raw != null && raw.getBoolean(NoctisRpcProtocol.KEY_OK, false)) {
            SystemIpcPingInfo(
                active = raw.getBoolean(NoctisRpcProtocol.KEY_ACTIVE, false),
                frameworkName = raw.getString(NoctisRpcProtocol.KEY_FRAMEWORK_NAME).orEmpty(),
                frameworkVersion = raw.getString(NoctisRpcProtocol.KEY_FRAMEWORK_VERSION).orEmpty(),
                apiVersion = raw.getInt(NoctisRpcProtocol.KEY_API_VERSION, 0),
                sdkInt = raw.getInt(NoctisRpcProtocol.KEY_SDK_INT, 0),
                systemServerPid = raw.getInt(NoctisRpcProtocol.KEY_PID, 0),
                systemReady = raw.getBoolean(NoctisRpcProtocol.KEY_SYSTEM_READY, false),
                lastError = ""
            )
        } else {
            val err = when {
                failureReason.isNotBlank() -> failureReason
                raw == null -> "IPC 未被 system_server 拦截（返回 null）"
                raw.containsKey(NoctisRpcProtocol.KEY_ERROR) -> "IPC 返回错误: ${raw.getString(NoctisRpcProtocol.KEY_ERROR)}"
                else -> "IPC 返回异常 Bundle (keys=${raw.keySet().joinToString()})"
            }
            SystemIpcPingInfo(lastError = err)
        }
        lastPing = info
        return info
    }

    fun getRuntimeStatus(context: Context): RuntimeStatus? {
        val res = call(context, NoctisRpcProtocol.CMD_GET_STATUS) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        return ConfigCodec.decodeStatus(res.getString(NoctisRpcProtocol.KEY_JSON))
    }

    fun getConfig(context: Context): NoctisConfig? {
        val res = call(context, NoctisRpcProtocol.CMD_GET_CONFIG) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val json = res.getString(NoctisRpcProtocol.KEY_JSON) ?: return null
        return ConfigCodec.decodeConfig(json)
    }

    fun saveConfig(context: Context, json: String): Boolean {
        val res = call(context, NoctisRpcProtocol.CMD_SAVE_CONFIG, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_JSON, json)
        }) ?: return false
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun listUsers(context: Context): List<AndroidUserRecord>? {
        val res = call(context, NoctisRpcProtocol.CMD_LIST_USERS) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val arr = runCatching { JSONArray(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            AndroidUserRecord(o.optInt("id"), o.optString("name", "User"), o.optBoolean("running", false))
        }
    }

    fun createCloneUser(context: Context, name: String = "NoctisDual"): Pair<Boolean, String>? {
        val res = call(context, NoctisRpcProtocol.CMD_CREATE_CLONE_USER, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_NAME, name)
        }) ?: return null
        val ok = res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
        val detail = if (ok) res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty() else res.getString(NoctisRpcProtocol.KEY_ERROR).orEmpty()
        return ok to detail
    }

    fun cloneAppToUser(context: Context, pkg: String, cloneUserId: Int): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_CLONE_APP, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, pkg)
            putInt(NoctisRpcProtocol.KEY_USER_ID, cloneUserId)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun removeClonedApp(context: Context, pkg: String, cloneUserId: Int): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_REMOVE_CLONED_APP, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, pkg)
            putInt(NoctisRpcProtocol.KEY_USER_ID, cloneUserId)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun loadManagedApps(context: Context): List<ManagedAppInfo>? {
        val res = call(context, NoctisRpcProtocol.CMD_LIST_APPS) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val arr = runCatching { JSONArray(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val pm = context.packageManager
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        val labelCache = hashMapOf<String, String>()

        fun labelFor(pkg: String): String = labelCache.getOrPut(pkg) {
            runCatching {
                val ai = pm.getApplicationInfo(pkg, flags)
                pm.getApplicationLabel(ai).toString()
            }.getOrDefault(pkg.substringAfterLast('.'))
        }

        val out = ArrayList<ManagedAppInfo>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val uid = o.optInt("u", 0)
            val pkg = o.optString("p", "")
            if (pkg.isBlank()) continue
            out += ManagedAppInfo(
                userPkg = UserPkg(uid, pkg),
                label = labelFor(pkg),
                isSystem = o.optBoolean("s", false),
                isDisabled = o.optBoolean("d", false),
                isSuspended = o.optBoolean("su", false),
                isRunning = o.optBoolean("r", false)
            )
        }
        return out.sortedWith(
            compareBy<ManagedAppInfo> { it.isSystem }
                .thenBy { it.userPkg.userId }
                .thenBy { it.label.lowercase() }
        )
    }

    fun queryDisabledPackages(context: Context, userIds: Collection<Int>): Set<UserPkg>? {
        val res = call(context, NoctisRpcProtocol.CMD_QUERY_DISABLED, Bundle().apply {
            putIntArray(NoctisRpcProtocol.KEY_USER_IDS, userIds.distinct().toIntArray())
        }) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val arr = runCatching { JSONArray(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val set = hashSetOf<UserPkg>()
        for (i in 0 until arr.length()) {
            UserPkg.parse(arr.optString(i))?.let { set += it }
        }
        return set
    }

    fun freezePackage(context: Context, target: UserPkg, method: FreezeMethod): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_FREEZE_SINGLE, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, target.packageName)
            putInt(NoctisRpcProtocol.KEY_USER_ID, target.userId)
            putString(NoctisRpcProtocol.KEY_METHOD, method.name)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun unfreezePackage(context: Context, target: UserPkg): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_UNFREEZE_SINGLE, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, target.packageName)
            putInt(NoctisRpcProtocol.KEY_USER_ID, target.userId)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun freezeActiveOnly(context: Context, targets: Collection<UserPkg>?, method: FreezeMethod): FreezeBatchResult? {
        val res = call(context, NoctisRpcProtocol.CMD_FREEZE_ACTIVE, Bundle().apply {
            if (targets != null) {
                putStringArray(NoctisRpcProtocol.KEY_TARGETS, targets.map { it.toKey() }.toTypedArray())
            }
            putString(NoctisRpcProtocol.KEY_METHOD, method.name)
        }) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val frozenArr = o.optJSONArray("frozenPackages")
        val pkgs = mutableListOf<UserPkg>()
        if (frozenArr != null) {
            for (i in 0 until frozenArr.length()) {
                UserPkg.parse(frozenArr.optString(i))?.let { pkgs += it }
            }
        }
        return FreezeBatchResult(
            frozenCount = o.optInt("frozenCount", 0),
            skippedAlreadyFrozen = o.optInt("skippedAlreadyFrozen", 0),
            totalCandidates = o.optInt("totalCandidates", 0),
            frozenPackages = pkgs
        )
    }

    fun unfreezeAll(context: Context, targets: Collection<UserPkg>): Int? {
        val res = call(context, NoctisRpcProtocol.CMD_UNFREEZE_ALL, Bundle().apply {
            putStringArray(NoctisRpcProtocol.KEY_TARGETS, targets.map { it.toKey() }.toTypedArray())
        }) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        return res.getInt(NoctisRpcProtocol.KEY_COUNT, 0)
    }

    fun unfreezeAndLaunch(context: Context, target: UserPkg): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_UNFREEZE_AND_LAUNCH, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, target.packageName)
            putInt(NoctisRpcProtocol.KEY_USER_ID, target.userId)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun forceStop(context: Context, target: UserPkg): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_FORCE_STOP, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, target.packageName)
            putInt(NoctisRpcProtocol.KEY_USER_ID, target.userId)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun forceStopAll(context: Context, targets: Collection<UserPkg>): Int? {
        val res = call(context, NoctisRpcProtocol.CMD_FORCE_STOP_ALL, Bundle().apply {
            putStringArray(NoctisRpcProtocol.KEY_TARGETS, targets.map { it.toKey() }.toTypedArray())
        }) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        return res.getInt(NoctisRpcProtocol.KEY_COUNT, 0)
    }

    fun performOneKeyBoost(context: Context): BoostResult? {
        val res = call(context, NoctisRpcProtocol.CMD_ONE_KEY_BOOST) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val arr = o.optJSONArray("stoppedPackages")
        val pkgs = mutableListOf<String>()
        if (arr != null) for (i in 0 until arr.length()) pkgs += arr.optString(i)
        return BoostResult(
            stoppedCount = o.optInt("stoppedCount", 0),
            stoppedPackages = pkgs,
            frozenCount = o.optInt("frozenCount", 0),
            protectedCount = o.optInt("protectedCount", 0),
            bgListEmpty = o.optBoolean("bgListEmpty", false),
            freedMb = o.optInt("freedMb", 0),
            availBeforeMb = o.optInt("availBeforeMb", 0),
            availAfterMb = o.optInt("availAfterMb", 0),
            totalMb = o.optInt("totalMb", 0)
        )
    }

    fun readSystemOverview(context: Context): SystemOverviewStats? {
        val res = call(context, NoctisRpcProtocol.CMD_READ_OVERVIEW) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        return parseOverview(o)
    }

    fun loadProcessSnapshot(context: Context, managedApps: List<ManagedAppInfo>): ProcessSnapshot? {
        val res = call(context, NoctisRpcProtocol.CMD_PROCESS_SNAPSHOT) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val root = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val overview = parseOverview(root.optJSONObject("overview") ?: JSONObject())
        val audioSet = hashSetOf<String>()
        root.optJSONArray("audio")?.let { arr ->
            for (i in 0 until arr.length()) audioSet += arr.optString(i)
        }
        val appByKey = managedApps.associateBy { it.userPkg }
        val appByPkg = managedApps.associateBy { it.userPkg.packageName }

        val grouped = linkedMapOf<UserPkg, MutableList<RunningProcessEntry>>()
        val nativeLabelByKey = hashMapOf<UserPkg, String>()
        val procArr = root.optJSONArray("procs") ?: JSONArray()
        for (i in 0 until procArr.length()) {
            val o = procArr.getJSONObject(i)
            val uid = o.optInt("uid", 0)
            val pkg = o.optString("pkg", "")
            if (pkg.isBlank()) continue
            val isNative = o.optBoolean("nat", pkg.startsWith(RootProcessController.NATIVE_PKG_PREFIX))
            val linuxUid = o.optInt("luid", 0)
            val cmdline = o.optString("cmd", "")
            val lbl = o.optString("lbl", "")
            val svcArr = o.optJSONArray("svcs") ?: JSONArray()
            val svcs = List(svcArr.length()) { sIdx ->
                val so = svcArr.getJSONObject(sIdx)
                RunningServiceEntry(
                    pid = so.optInt("pid"),
                    userId = so.optInt("uid"),
                    componentShort = so.optString("short"),
                    packageName = so.optString("pkg"),
                    className = so.optString("cls"),
                    isForeground = so.optBoolean("fg"),
                    createTimeText = so.optString("ct")
                )
            }
            val entry = RunningProcessEntry(
                pid = o.optInt("pid"),
                userId = uid,
                packageName = pkg,
                processName = o.optString("name", pkg),
                adjLabel = o.optString("adj", "SVC"),
                procState = o.optString("st", "SVC"),
                isCached = o.optBoolean("cch", false),
                memKb = o.optLong("mem", 0L),
                swapKb = o.optLong("sw", 0L),
                cpuPercent = o.optDouble("cpu", 0.0).toFloat(),
                runningSeconds = o.optLong("sec", 0L),
                services = svcs,
                isNative = isNative,
                linuxUid = linuxUid,
                cmdline = cmdline
            )
            val key = UserPkg(uid, pkg)
            if (isNative && lbl.isNotBlank()) nativeLabelByKey.putIfAbsent(key, lbl)
            grouped.getOrPut(key) { mutableListOf() } += entry
        }

        val running = mutableListOf<RunningAppGroup>()
        val cached = mutableListOf<RunningAppGroup>()
        for ((up, list) in grouped) {
            val sortedProcs = list.sortedWith(
                compareByDescending<RunningProcessEntry> { it.isMain }
                    .thenByDescending { it.memKb }
            )
            val isNativeGroup = sortedProcs.any { it.isNative }
            val meta = if (isNativeGroup) null else (appByKey[up] ?: appByPkg[up.packageName])
            val allCached = !isNativeGroup && sortedProcs.all { it.isCached && it.services.isEmpty() }
            val resolvedLabel = when {
                isNativeGroup -> nativeLabelByKey[up] ?: up.packageName.removePrefix(RootProcessController.NATIVE_PKG_PREFIX)
                else -> meta?.label ?: up.packageName.substringAfterLast('.')
            }
            val grp = RunningAppGroup(
                userPkg = up,
                label = resolvedLabel,
                isSystem = isNativeGroup || (meta?.isSystem ?: (up.packageName.startsWith("com.android.") || up.packageName == "android")),
                isFrozen = meta?.isFrozen ?: false,
                isPlayingAudio = !isNativeGroup && up.packageName in audioSet,
                allProcessesCached = allCached,
                totalMemKb = sortedProcs.sumOf { it.memKb },
                totalCpuPercent = sortedProcs.sumOf { it.cpuPercent.toDouble() }.toFloat().coerceIn(0f, 100f),
                maxRunningSeconds = sortedProcs.maxOfOrNull { it.runningSeconds } ?: 0L,
                processes = sortedProcs,
                isNative = isNativeGroup,
                linuxUid = sortedProcs.firstOrNull()?.linuxUid ?: 0
            )
            if (allCached) cached += grp else running += grp
        }
        return ProcessSnapshot(
            overview = overview,
            runningApps = running.sortedByDescending { it.totalMemKb },
            cachedApps = cached.sortedByDescending { it.totalMemKb },
            runningKeys = grouped.keys
        )
    }

    fun readExactMemoryForPids(context: Context, pids: Collection<Int>): Map<Int, ExactProcessMem>? {
        if (pids.isEmpty()) return emptyMap()
        val res = call(context, NoctisRpcProtocol.CMD_EXACT_MEM, Bundle().apply {
            putIntArray(NoctisRpcProtocol.KEY_PIDS, pids.toIntArray())
        }) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val out = hashMapOf<Int, ExactProcessMem>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val pid = k.toIntOrNull() ?: continue
            val item = o.optJSONObject(k) ?: continue
            out[pid] = ExactProcessMem(
                pssKb = item.optLong("pss", 0L),
                swapPssKb = item.optLong("swap", 0L),
                rssKb = item.optLong("rss", 0L)
            )
        }
        return out
    }

    fun killSingleProcess(context: Context, pid: Int, processName: String): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_KILL_PROCESS, Bundle().apply {
            putInt(NoctisRpcProtocol.KEY_PID, pid)
            putString(NoctisRpcProtocol.KEY_PROCESS_NAME, processName)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun stopSingleService(context: Context, service: RunningServiceEntry): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_STOP_SERVICE, Bundle().apply {
            putInt(NoctisRpcProtocol.KEY_USER_ID, service.userId)
            putString(NoctisRpcProtocol.KEY_COMPONENT, service.componentShort)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun loadAppComponents(context: Context, target: UserPkg): List<AppComponentItem>? {
        val res = call(context, NoctisRpcProtocol.CMD_LIST_COMPONENTS, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, target.packageName)
            putInt(NoctisRpcProtocol.KEY_USER_ID, target.userId)
        }) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val arr = runCatching { JSONArray(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val type = runCatching { ComponentType.valueOf(o.optString("type", "ACTIVITY")) }.getOrDefault(ComponentType.ACTIVITY)
            AppComponentItem(
                packageName = target.packageName,
                className = o.optString("cls"),
                type = type,
                enabled = o.optBoolean("en", true)
            )
        }.sortedWith(compareBy<AppComponentItem> { it.type.ordinal }.thenBy { it.className })
    }

    fun setComponentEnabled(context: Context, target: UserPkg, className: String, enabled: Boolean): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_SET_COMPONENT, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, target.packageName)
            putInt(NoctisRpcProtocol.KEY_USER_ID, target.userId)
            putString(NoctisRpcProtocol.KEY_COMPONENT, className)
            putBoolean(NoctisRpcProtocol.KEY_ENABLED, enabled)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun restoreDisabledComponents(context: Context, target: UserPkg, disabledClassNames: List<String>): Int? {
        val res = call(context, NoctisRpcProtocol.CMD_RESTORE_COMPONENTS, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, target.packageName)
            putInt(NoctisRpcProtocol.KEY_USER_ID, target.userId)
            putStringArray(NoctisRpcProtocol.KEY_TARGETS, disabledClassNames.toTypedArray())
        }) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        return res.getInt(NoctisRpcProtocol.KEY_COUNT, 0)
    }

    fun loadAppOps(context: Context, target: UserPkg): List<AppOpEntry>? {
        val opNames = RootAdvancedController.MANAGED_APP_OPS.map { it.opName }.toTypedArray()
        val res = call(context, NoctisRpcProtocol.CMD_GET_APP_OPS, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, target.packageName)
            putInt(NoctisRpcProtocol.KEY_USER_ID, target.userId)
            putStringArray(NoctisRpcProtocol.KEY_TARGETS, opNames)
        }) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        return RootAdvancedController.MANAGED_APP_OPS.map { meta ->
            AppOpEntry(
                opName = meta.opName,
                displayName = meta.displayName,
                mode = o.optString(meta.opName, "default"),
                category = meta.category
            )
        }
    }

    fun setAppOpMode(context: Context, target: UserPkg, opName: String, mode: String): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_SET_APP_OP, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, target.packageName)
            putInt(NoctisRpcProtocol.KEY_USER_ID, target.userId)
            putString(NoctisRpcProtocol.KEY_OP_NAME, opName)
            putString(NoctisRpcProtocol.KEY_MODE, mode)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun queryOpMatrix(context: Context, opName: String, candidatePkgs: List<String>): Map<String, String>? {
        val res = call(context, NoctisRpcProtocol.CMD_QUERY_OP_MATRIX, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_OP_NAME, opName)
            putStringArray(NoctisRpcProtocol.KEY_TARGETS, candidatePkgs.toTypedArray())
        }) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val out = linkedMapOf<String, String>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = o.optString(k, "default")
        }
        return out
    }

    fun loadRecentUsageStats(context: Context): List<RecentUsageItem>? {
        val res = call(context, NoctisRpcProtocol.CMD_RECENT_USAGE) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val arr = runCatching { JSONArray(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val pm = context.packageManager
        val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val pkg = o.optString("pkg")
            val last = o.optLong("last", 0L)
            val fgMs = o.optLong("fg", 0L)
            val label = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS)).toString()
            }.getOrDefault(pkg.substringAfterLast('.'))
            val mins = fgMs / 60_000L
            val fgText = if (mins >= 60) "${mins / 60}h ${mins % 60}m" else if (mins > 0) "${mins}m" else "${fgMs / 1000L}s"
            RecentUsageItem(
                packageName = pkg,
                label = label,
                lastUsedText = fmt.format(Date(last)),
                lastUsedMs = last,
                foregroundText = fgText
            )
        }
    }

    fun applySmartStandbyNow(context: Context, targets: Collection<UserPkg>): Int? {
        val res = call(context, NoctisRpcProtocol.CMD_APPLY_STANDBY, Bundle().apply {
            putStringArray(NoctisRpcProtocol.KEY_TARGETS, targets.map { it.toKey() }.toTypedArray())
        }) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        return res.getInt(NoctisRpcProtocol.KEY_COUNT, 0)
    }

    fun whitelistBatteryOptimization(context: Context, pkg: String): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_WHITELIST_BATTERY, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, pkg)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun clearAppCache(context: Context, target: UserPkg): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_CLEAR_CACHE, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, target.packageName)
            putInt(NoctisRpcProtocol.KEY_USER_ID, target.userId)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun pushAppLockUnlock(context: Context, token: String): Boolean {
        val res = call(context, NoctisRpcProtocol.CMD_UNLOCK_APPLOCK, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_TOKEN, token)
        }) ?: return false
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun pushLaunchOtherAllow(context: Context, token: String): Boolean {
        val res = call(context, NoctisRpcProtocol.CMD_ALLOW_LAUNCH_OTHER, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_TOKEN, token)
        }) ?: return false
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun scanLegacyConfig(context: Context): LegacyImportResult? {
        val res = call(context, NoctisRpcProtocol.CMD_SCAN_LEGACY_CONFIG) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        fun readPkgs(k: String): Set<UserPkg> {
            val s = linkedSetOf<UserPkg>()
            o.optJSONArray(k)?.let { arr ->
                for (i in 0 until arr.length()) UserPkg.parse(arr.optString(i))?.let { s += it }
            }
            return s
        }
        val users = mutableListOf<Int>()
        o.optJSONArray("detectedUsers")?.let { arr -> for (i in 0 until arr.length()) users += arr.optInt(i) }
        val ops = linkedSetOf<Int>()
        o.optJSONArray("remindingOpCodes")?.let { arr -> for (i in 0 until arr.length()) ops += arr.optInt(i) }
        return LegacyImportResult(
            sourceDir = o.optString("sourceDir"),
            detectedUsers = users,
            smartFreezePkgs = readPkgs("smartFreezePkgs"),
            enableOnLaunchPkgs = readPkgs("enableOnLaunchPkgs"),
            bgRestrictPkgs = readPkgs("bgRestrictPkgs"),
            residentPkgs = readPkgs("residentPkgs"),
            remindingOpCodes = ops,
            bgRestrictEnabled = o.optBoolean("bgRestrictEnabled", true),
            smartFreezeScreenOffEnabled = o.optBoolean("smartFreezeScreenOffEnabled", true)
        )
    }

    fun installProxyApk(context: Context, apkBytes: ByteArray, proxyPackageName: String = ""): Pair<Boolean, String>? {
        val res = call(context, NoctisRpcProtocol.CMD_INSTALL_PROXY_APK, Bundle().apply {
            putByteArray(NoctisRpcProtocol.KEY_APK_BYTES, apkBytes)
            if (proxyPackageName.isNotBlank()) {
                putString(NoctisRpcProtocol.KEY_PKG, proxyPackageName)
            }
        }) ?: return null
        val ok = res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
        return ok to res.getString(NoctisRpcProtocol.KEY_ERROR).orEmpty()
    }

    fun uninstallProxyApk(context: Context, proxyPackageName: String): Boolean? {
        val res = call(context, NoctisRpcProtocol.CMD_UNINSTALL_PROXY_APK, Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, proxyPackageName)
        }) ?: return null
        return res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
    }

    fun installSelfUpdate(context: Context, apkFile: File, relaunch: Boolean = true): Pair<Boolean, String>? {
        if (!apkFile.isFile) return false to "安装包不存在"
        val pfd = runCatching {
            ParcelFileDescriptor.open(apkFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrElse {
            return false to "无法打开安装包文件: ${it.message}"
        }
        return pfd.use { fd ->
            val args = Bundle().apply {
                putParcelable(NoctisRpcProtocol.KEY_APK_FD, fd)
                putLong(NoctisRpcProtocol.KEY_APK_SIZE, apkFile.length())
                putBoolean(NoctisRpcProtocol.KEY_RELAUNCH, relaunch)
            }
            val res = call(context, NoctisRpcProtocol.CMD_INSTALL_SELF_UPDATE, args) ?: return@use null
            val ok = res.getBoolean(NoctisRpcProtocol.KEY_OK, false)
            ok to res.getString(NoctisRpcProtocol.KEY_ERROR).orEmpty()
        }
    }

    fun triggerImRelayPulseNow(context: Context): Int? {
        val res = call(context, NoctisRpcProtocol.CMD_IM_RELAY_PULSE_NOW) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        return res.getInt(NoctisRpcProtocol.KEY_COUNT, 0)
    }

    fun fetchMemoryOptSnapshot(context: Context): MemoryOptSnapshot? {
        val res = call(context, NoctisRpcProtocol.CMD_MEM_SNAPSHOT) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val children = mutableListOf<ParasiticChildEntry>()
        o.optJSONArray("children")?.let { arr ->
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                children += ParasiticChildEntry(
                    pid = c.optInt("pid"),
                    uid = c.optInt("uid"),
                    userId = c.optInt("userId"),
                    packageName = c.optString("pkg"),
                    processName = c.optString("proc"),
                    pssKb = c.optLong("pssKb"),
                    category = c.optString("cat")
                )
            }
        }
        return MemoryOptSnapshot(
            memTotalMb = o.optInt("memTotal"),
            memUsedMb = o.optInt("memUsed"),
            memAvailMb = o.optInt("memAvail"),
            memUsedPct = o.optInt("memPct"),
            swapTotalMb = o.optInt("swapTotal"),
            swapUsedMb = o.optInt("swapUsed"),
            swapUsedPct = o.optInt("swapPct"),
            cachedCompactorAvailable = o.optBoolean("compactorAvail", false),
            parasiticChildren = children.sortedByDescending { it.pssKb },
            updatedAtMs = o.optLong("ts", System.currentTimeMillis())
        )
    }

    fun runGentleMemoryTrim(context: Context): MemoryGentleTrimResult? {
        val res = call(context, NoctisRpcProtocol.CMD_MEM_GENTLE_TRIM) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        return MemoryGentleTrimResult(
            trimmedCount = o.optInt("trimmedCount"),
            compactedCount = o.optInt("compactedCount"),
            compactorSupported = o.optBoolean("compactorSupported"),
            freedMb = o.optInt("freedMb"),
            availBeforeMb = o.optInt("availBeforeMb"),
            availAfterMb = o.optInt("availAfterMb"),
            swapBeforeMb = o.optInt("swapBeforeMb"),
            swapAfterMb = o.optInt("swapAfterMb")
        )
    }

    fun runCleanParasiticChildren(context: Context, singleProcessName: String? = null): ChildProcessCleanResult? {
        val args = Bundle().apply {
            if (!singleProcessName.isNullOrBlank()) {
                putString(NoctisRpcProtocol.KEY_PROCESS_NAME, singleProcessName)
            }
        }
        val res = call(context, NoctisRpcProtocol.CMD_MEM_CLEAN_CHILDREN, args) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val killed = mutableListOf<String>()
        o.optJSONArray("killedProcesses")?.let { arr ->
            for (i in 0 until arr.length()) killed += arr.optString(i)
        }
        return ChildProcessCleanResult(
            killedCount = o.optInt("killedCount"),
            freedMb = o.optInt("freedMb"),
            killedProcesses = killed
        )
    }

    fun runArtCompile(context: Context, packageName: String, filter: String, force: Boolean = false): ArtCompileResult? {
        val args = Bundle().apply {
            putString(NoctisRpcProtocol.KEY_PKG, packageName)
            putString(NoctisRpcProtocol.KEY_MODE, filter)
            putBoolean(NoctisRpcProtocol.KEY_FORCE, force)
        }
        val res = call(context, NoctisRpcProtocol.CMD_MEM_DEXOPT, args) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) {
            return ArtCompileResult(
                packageName = packageName,
                mode = filter,
                ok = false,
                detail = res.getString(NoctisRpcProtocol.KEY_ERROR).orEmpty()
            )
        }
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull()
            ?: return ArtCompileResult(packageName, filter, true, "完成")
        return ArtCompileResult(
            packageName = o.optString("pkg", packageName),
            mode = o.optString("mode", filter),
            ok = o.optBoolean("ok", false),
            detail = o.optString("detail"),
            skipped = o.optBoolean("skipped", false),
            beforeFilter = o.optString("beforeFilter", ""),
            afterFilter = o.optString("afterFilter", ""),
            beforeOatBytes = o.optLong("beforeOatBytes", -1L),
            afterOatBytes = o.optLong("afterOatBytes", -1L),
            elapsedMs = o.optLong("elapsedMs", 0L),
            channel = o.optString("channel", "ART服务")
        )
    }

    fun fetchArtStatuses(context: Context, packages: List<String>): Map<String, ArtAppStatus>? {
        if (packages.isEmpty()) return emptyMap()
        val arr = JSONArray()
        packages.distinct().take(400).forEach { arr.put(it) }
        val args = Bundle().apply { putString(NoctisRpcProtocol.KEY_JSON, arr.toString()) }
        val res = call(context, NoctisRpcProtocol.CMD_MEM_ART_STATUS, args) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val out = LinkedHashMap<String, ArtAppStatus>(o.length())
        val keys = o.keys()
        while (keys.hasNext()) {
            val pkg = keys.next()
            val item = o.optJSONObject(pkg) ?: continue
            out[pkg] = ArtAppStatus(
                packageName = pkg,
                compilerFilter = item.optString("filter", ""),
                oatBytes = item.optLong("bytes", -1L)
            )
        }
        return out
    }

    fun fetchSystemTuningSnapshot(context: Context): SystemTuningSnapshot? {
        val res = call(context, NoctisRpcProtocol.CMD_SYS_TUNING_SNAPSHOT) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        return SystemTuningSnapshot(
            zramAlgorithm = o.optString("zramAlgorithm", ""),
            swappiness = o.optInt("swappiness", -1),
            pageCluster = o.optInt("pageCluster", -1),
            watermarkScaleFactor = o.optInt("watermarkScaleFactor", -1),
            freezerSetting = o.optString("freezerSetting", "default"),
            cgroupFreezerSupported = o.optBoolean("cgroupFreezerSupported", false),
            freezerActive = o.optBoolean("freezerActive", false),
            dataFreeMb = o.optLong("dataFreeMb", 0L),
            dataTotalMb = o.optLong("dataTotalMb", 0L),
            updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis())
        )
    }

    fun setCachedAppsFreezer(context: Context, enabled: Boolean): Pair<Boolean, String>? {
        val args = Bundle().apply { putBoolean(NoctisRpcProtocol.KEY_ACTIVE, enabled) }
        val res = call(context, NoctisRpcProtocol.CMD_SYS_SET_FREEZER, args) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        return o.optBoolean("ok", false) to o.optString("detail", "")
    }

    fun runTrimCaches(context: Context): StorageMaintenanceResult? {
        val res = call(context, NoctisRpcProtocol.CMD_SYS_TRIM_CACHES) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        return StorageMaintenanceResult(
            action = o.optString("action", "trim-caches"),
            ok = o.optBoolean("ok", false),
            freedMb = o.optLong("freedMb", 0L),
            elapsedMs = o.optLong("elapsedMs", 0L),
            detail = o.optString("detail", "")
        )
    }

    fun runFsTrim(context: Context): StorageMaintenanceResult? {
        val res = call(context, NoctisRpcProtocol.CMD_SYS_FSTRIM) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        return StorageMaintenanceResult(
            action = o.optString("action", "fstrim"),
            ok = o.optBoolean("ok", false),
            freedMb = o.optLong("freedMb", 0L),
            elapsedMs = o.optLong("elapsedMs", 0L),
            detail = o.optString("detail", "")
        )
    }

    fun drainTelemetryDelta(context: Context, clearOnly: Boolean = false): String? {
        val args = Bundle().apply { putBoolean("clear", clearOnly) }
        val res = call(context, NoctisRpcProtocol.CMD_DRAIN_TELEMETRY, args) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        return res.getString(NoctisRpcProtocol.KEY_JSON)
    }

    fun readTrafficSnapshot(context: Context): TrafficSnapshot? {
        val res = call(context, NoctisRpcProtocol.CMD_TRAFFIC_SNAPSHOT) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val pm = context.packageManager
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        val appsArr = o.optJSONArray("topApps") ?: JSONArray()
        val topApps = ArrayList<AppTrafficItem>(appsArr.length())
        for (i in 0 until appsArr.length()) {
            val a = appsArr.optJSONObject(i) ?: continue
            val pkg = a.optString("pkg", "")
            if (pkg.isBlank()) continue
            val labelFromSys = a.optString("label", "")
            val label = labelFromSys.ifBlank {
                runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, flags)).toString()
                }.getOrDefault(pkg.substringAfterLast('.'))
            }
            topApps += AppTrafficItem(
                uid = a.optInt("uid", 0),
                userId = a.optInt("u", 0),
                packageName = pkg,
                label = label,
                rxBytesPerSec = a.optLong("rxBps", 0L),
                txBytesPerSec = a.optLong("txBps", 0L),
                sessionRxBytes = a.optLong("sRx", 0L),
                sessionTxBytes = a.optLong("sTx", 0L)
            )
        }
        return TrafficSnapshot(
            rxBytesPerSec = o.optLong("rxBps", 0L),
            txBytesPerSec = o.optLong("txBps", 0L),
            todayRxBytes = o.optLong("todayRx", 0L),
            todayTxBytes = o.optLong("todayTx", 0L),
            networkType = o.optString("net", "NONE"),
            overlayAttached = o.optBoolean("attached", false),
            overlayWindowType = o.optInt("winType", 0),
            overlayError = o.optString("err", ""),
            systemUiNativeActive = o.optBoolean("sysUiNative", false),
            statusBarHeightDp = o.optInt("sbH", 0),
            cutoutLeftDp = o.optInt("cutL", 0),
            cutoutRightDp = o.optInt("cutR", 0),
            livePosXDp = o.optInt("posX", -1),
            livePosYDp = o.optInt("posY", -1),
            isLightStatusBar = o.optBoolean("lightSb", false),
            topApps = topApps
        )
    }

    fun readTrafficHistory(
        context: Context,
        range: TrafficHistoryRange,
        networkFilter: TrafficNetworkFilter,
        selectedBucketIndex: Int = -1,
        overrideStartMs: Long = 0L,
        overrideEndMs: Long = 0L
    ): TrafficHistoryReport? {
        val args = Bundle().apply {
            putString(NoctisRpcProtocol.KEY_RANGE, range.name)
            putString(NoctisRpcProtocol.KEY_NET_FILTER, networkFilter.name)
            if (overrideStartMs > 0L && overrideEndMs > overrideStartMs) {
                putLong(NoctisRpcProtocol.KEY_START_MS, overrideStartMs)
                putLong(NoctisRpcProtocol.KEY_END_MS, overrideEndMs)
            }
        }
        val res = call(context, NoctisRpcProtocol.CMD_TRAFFIC_HISTORY, args) ?: return null
        if (!res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) return null
        val o = runCatching { JSONObject(res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()) }.getOrNull() ?: return null
        val err = o.optString("err", "")
        if (err.isNotBlank()) {
            return TrafficHistoryReport(
                range = range,
                networkFilter = networkFilter,
                selectedBucketIndex = selectedBucketIndex,
                error = err
            )
        }

        val bucketsArr = o.optJSONArray("buckets") ?: JSONArray()
        val buckets = ArrayList<TrafficTrendBucket>(bucketsArr.length())
        for (i in 0 until bucketsArr.length()) {
            val b = bucketsArr.optJSONObject(i) ?: continue
            buckets += TrafficTrendBucket(
                label = b.optString("l", ""),
                detailLabel = b.optString("dl", b.optString("l", "")),
                startMs = b.optLong("s", 0L),
                endMs = b.optLong("e", 0L),
                wifiRxBytes = b.optLong("wRx", 0L),
                wifiTxBytes = b.optLong("wTx", 0L),
                mobileRxBytes = b.optLong("mRx", 0L),
                mobileTxBytes = b.optLong("mTx", 0L)
            )
        }

        val pm = context.packageManager
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        val appsArr = o.optJSONArray("apps") ?: JSONArray()
        val apps = ArrayList<HistoricalAppTraffic>(appsArr.length())
        for (i in 0 until appsArr.length()) {
            val a = appsArr.optJSONObject(i) ?: continue
            val pkg = a.optString("pkg", "")
            val isSys = a.optBoolean("sys", false)
            val labelFromSys = a.optString("label", "")
            val label = labelFromSys.ifBlank {
                if (isSys || pkg.isBlank()) pkg
                else runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, flags)).toString()
                }.getOrDefault(pkg.substringAfterLast('.'))
            }
            apps += HistoricalAppTraffic(
                uid = a.optInt("uid", 0),
                userId = a.optInt("u", 0),
                packageName = pkg,
                label = label,
                isSystem = isSys,
                wifiRxBytes = a.optLong("wRx", 0L),
                wifiTxBytes = a.optLong("wTx", 0L),
                mobileRxBytes = a.optLong("mRx", 0L),
                mobileTxBytes = a.optLong("mTx", 0L),
                fgBytes = a.optLong("fg", 0L),
                bgBytes = a.optLong("bg", 0L),
                fromProxyLedger = a.optBoolean("pl", false)
            )
        }

        return TrafficHistoryReport(
            range = TrafficHistoryRange.fromName(o.optString("range", range.name)),
            networkFilter = TrafficNetworkFilter.fromName(o.optString("net", networkFilter.name)),
            startMs = o.optLong("startMs", 0L),
            endMs = o.optLong("endMs", 0L),
            selectedBucketIndex = selectedBucketIndex,
            totalRxBytes = o.optLong("rx", 0L),
            totalTxBytes = o.optLong("tx", 0L),
            wifiTotalBytes = o.optLong("wifi", 0L),
            mobileTotalBytes = o.optLong("mobile", 0L),
            fgTotalBytes = o.optLong("fg", 0L),
            bgTotalBytes = o.optLong("bg", 0L),
            buckets = buckets,
            apps = apps,
            proxyDetected = o.optBoolean("proxy", false),
            proxyRestoredCount = o.optInt("restored", 0),
            generatedAtMs = o.optLong("ts", System.currentTimeMillis())
        )
    }

    private fun parseOverview(o: JSONObject): SystemOverviewStats = SystemOverviewStats(
        cpuPercent = o.optInt("cpu", 0),
        memUsedMb = o.optInt("memUsed", 0),
        memAvailMb = o.optInt("memAvail", 0),
        memTotalMb = o.optInt("memTotal", 0),
        memUsedPercent = o.optInt("memPct", 0),
        swapEnabled = o.optBoolean("swapEn", false),
        swapUsedMb = o.optInt("swapUsed", 0),
        swapTotalMb = o.optInt("swapTotal", 0),
        swapUsedPercent = o.optInt("swapPct", 0)
    )
}
