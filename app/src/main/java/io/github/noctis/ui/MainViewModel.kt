package io.github.noctis.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.noctis.config.BehaviorTelemetryRepository
import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.ConfigRepository
import io.github.noctis.config.LegacyConfigImporter
import io.github.noctis.config.LegacyImportResult
import io.github.noctis.model.AccessibilityHideMode
import io.github.noctis.model.AppLockMethod
import io.github.noctis.model.ArtAppStatus
import io.github.noctis.model.ArtCompileMode
import io.github.noctis.model.ArtCompileResult
import io.github.noctis.model.BehaviorInsightHint
import io.github.noctis.model.BehaviorInsightsEngine
import io.github.noctis.model.BehaviorInsightsReport
import io.github.noctis.model.BuiltinProfileTemplates
import io.github.noctis.model.ChildProcessCleanResult
import io.github.noctis.model.CustomOptimizationTemplate
import io.github.noctis.model.FreezeGroup
import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.HomeWidgetId
import io.github.noctis.model.MemoryGentleTrimResult
import io.github.noctis.model.MemoryOptPolicy
import io.github.noctis.model.MemoryOptSnapshot
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.OptimizationPresets
import io.github.noctis.model.OptimizationTemplate
import io.github.noctis.model.LaunchOtherAppMode
import io.github.noctis.model.LaunchOtherAppRule
import io.github.noctis.model.PinHasher
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.PrivacyCheatEntry
import io.github.noctis.model.ProfileRule
import io.github.noctis.model.RuntimeStatus
import io.github.noctis.model.SensorOffMode
import io.github.noctis.model.StorageMaintenanceResult
import io.github.noctis.model.SystemTuningSnapshot
import io.github.noctis.model.TrafficHistoryRange
import io.github.noctis.model.TrafficHistoryReport
import io.github.noctis.model.TrafficNetworkFilter
import io.github.noctis.model.TrafficOverlayConfig
import io.github.noctis.model.TrafficSnapshot
import io.github.noctis.model.TrampolineRule
import io.github.noctis.model.UserPkg
import io.github.noctis.model.VirtualGalleryPolicy
import io.github.noctis.model.VirtualGalleryTempItem
import io.github.noctis.model.ZramTuningPreset
import io.github.noctis.proxy.InstalledProxyApp
import io.github.noctis.proxy.ProxyAppManager
import io.github.noctis.proxy.ProxyBadgePosition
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
import io.github.noctis.root.RootAppController
import io.github.noctis.root.RootProcessController
import io.github.noctis.root.RootShell
import io.github.noctis.root.RunningAppGroup
import io.github.noctis.root.RunningServiceEntry
import io.github.noctis.root.SystemOverviewStats
import io.github.noctis.BuildConfig
import io.github.noctis.service.AppUpdateInfo
import io.github.noctis.service.LanConfigForegroundService
import io.github.noctis.service.LanConfigServer
import io.github.noctis.service.ShortcutHelper
import io.github.noctis.service.SystemIpcPingInfo
import io.github.noctis.service.SystemRpcClient
import io.github.noctis.service.UpdateChecker
import io.github.noctis.service.XposedBridgeClient
import io.github.noctis.service.XposedConnectionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.SecureRandom

enum class UpdateStage {
    IDLE,
    DOWNLOADING,
    VERIFYING,
    INSTALLING,
    ERROR
}

data class UpdateInstallProgress(
    val stage: UpdateStage = UpdateStage.IDLE,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val statusText: String = "",
    val errorMessage: String = ""
) {
    val isRunning: Boolean
        get() = stage == UpdateStage.DOWNLOADING || stage == UpdateStage.VERIFYING || stage == UpdateStage.INSTALLING

    val fraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
}

enum class FreezeModeSwitchAction {
    UNFREEZE_AND_SWITCH,
    MIGRATE_TO_NEW_MODE,
    SWITCH_ONLY
}

data class ArtCompileProgress(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val okCount: Int = 0,
    val performedCount: Int = 0,
    val skippedCount: Int = 0,
    val failedCount: Int = 0,
    val totalElapsedMs: Long = 0L,
    val totalOatDeltaBytes: Long = 0L,
    val currentPkg: String = "",
    val summary: String = "",
    val results: List<ArtCompileResult> = emptyList()
)

data class MainUiState(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val lspEngineActive: Boolean = false,
    val ipcPing: SystemIpcPingInfo = SystemIpcPingInfo(),
    val rootAvailable: Boolean = false,
    val xposedState: XposedConnectionState = XposedConnectionState(),
    val runtimeStatus: RuntimeStatus? = null,
    val config: NoctisConfig = NoctisConfig(),
    val apps: List<ManagedAppInfo> = emptyList(),
    val installedProxyApps: List<InstalledProxyApp> = emptyList(),
    val users: List<AndroidUserRecord> = emptyList(),
    val memAvailMb: Int = 0,
    val memTotalMb: Int = 0,
    val systemOverview: SystemOverviewStats = SystemOverviewStats(),
    val runningApps: List<RunningAppGroup> = emptyList(),
    val cachedApps: List<RunningAppGroup> = emptyList(),
    val loadingProcesses: Boolean = false,
    val selectedRunningAppKey: UserPkg? = null,
    val exactDetailMem: Map<Int, ExactProcessMem> = emptyMap(),
    val boostResult: BoostResult? = null,
    val lastBoostResult: BoostResult? = null,
    val recentUsage: List<RecentUsageItem> = emptyList(),
    val loadingRecentUsage: Boolean = false,
    val selectedApp: ManagedAppInfo? = null,
    val selectedAppComponents: List<AppComponentItem> = emptyList(),
    val selectedAppOps: List<AppOpEntry> = emptyList(),
    val loadingDetail: Boolean = false,
    val selectedMatrixOp: String = "RUN_IN_BACKGROUND",
    val opMatrixModes: Map<String, String> = emptyMap(),
    val loadingOpMatrix: Boolean = false,
    val legacyImportPreview: LegacyImportResult? = null,
    val updateInfo: AppUpdateInfo? = null,
    val showUpdateDialog: Boolean = false,
    val checkingUpdate: Boolean = false,
    val updateProgress: UpdateInstallProgress = UpdateInstallProgress(),
    val memOptSnapshot: MemoryOptSnapshot = MemoryOptSnapshot(),
    val loadingMemOpt: Boolean = false,
    val lastGentleTrimResult: MemoryGentleTrimResult? = null,
    val lastChildCleanResult: ChildProcessCleanResult? = null,
    val artSelectedMode: ArtCompileMode = ArtCompileMode.SPEED_PROFILE,
    val artForceCompile: Boolean = true,
    val artSelectedPackages: Set<String> = emptySet(),
    val artAppStatuses: Map<String, ArtAppStatus> = emptyMap(),
    val loadingArtStatuses: Boolean = false,
    val artCompileProgress: ArtCompileProgress = ArtCompileProgress(),
    val systemTuning: SystemTuningSnapshot = SystemTuningSnapshot(),
    val lastStorageMaintenance: StorageMaintenanceResult? = null,
    val behaviorInsights: BehaviorInsightsReport? = null,
    val behaviorStorageBytes: Long = 0L,
    val loadingInsights: Boolean = false,
    val trafficSnapshot: TrafficSnapshot? = null,
    val trafficHistory: TrafficHistoryReport? = null,
    val loadingTrafficHistory: Boolean = false,
    val message: String? = null
) {
    val hasBackend: Boolean get() = lspEngineActive || rootAvailable
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = ConfigRepository(application)
    private val artPrefs = application.getSharedPreferences("noctis_art_prefs", Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(
        MainUiState(
            artSelectedMode = ArtCompileMode.fromFilter(artPrefs.getString("art_mode", ArtCompileMode.SPEED_PROFILE.filter)),
            artForceCompile = artPrefs.getBoolean("art_force", true),
            artSelectedPackages = loadPersistedArtPackages()
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()
    private val pendingConfigSaves = Channel<NoctisConfig>(Channel.CONFLATED)
    @Volatile
    private var lastSyncedConfigTs: Long = 0L
    private var updateInstallJob: Job? = null
    private var artCompileJob: Job? = null

    private fun loadPersistedArtPackages(): Set<String> {
        val rawJson = artPrefs.getString("art_selected_pkgs_json", null)
        if (!rawJson.isNullOrBlank()) {
            val parsed = runCatching {
                val arr = org.json.JSONArray(rawJson)
                buildSet {
                    for (i in 0 until arr.length()) {
                        arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return artPrefs.getStringSet("art_selected_pkgs", emptySet()).orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    init {
        XposedBridgeClient.init()
        viewModelScope.launch(Dispatchers.IO) {
            UpdateChecker.cleanupStaleUpdateApks(application)
        }
        viewModelScope.launch(Dispatchers.IO) {
            for (cfgToSave in pendingConfigSaves) {
                // Short coalesce for rapid consecutive switch toggles without losing edits on quick exit
                delay(40)
                val latest = pendingConfigSaves.tryReceive().getOrNull() ?: cfgToSave
                runCatching {
                    repo.save(latest, mirrorToSystemViaRoot = _uiState.value.rootAvailable)
                    if (latest.updatedAtMs > lastSyncedConfigTs) {
                        lastSyncedConfigTs = latest.updatedAtMs
                    }
                }
            }
        }
        viewModelScope.launch {
            XposedBridgeClient.state.collect { xState ->
                _uiState.update { it.copy(xposedState = xState) }
                if (xState.connected) {
                    val cfg = _uiState.value.config
                    if (cfg.updatedAtMs > 0L) {
                        withContext(Dispatchers.IO) {
                            XposedBridgeClient.syncConfig(ConfigCodec.encodeConfig(cfg))
                        }
                    }
                }
            }
        }
        refreshAll()
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
    fun dismissLegacyImportPreview() = _uiState.update { it.copy(legacyImportPreview = null) }
    fun dismissBoostResult() = _uiState.update { it.copy(boostResult = null) }

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true) }
            XposedBridgeClient.refresh()
            val ctx = getApplication<Application>()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    // Prefer system_server IPC when active; otherwise check optional Root fallback.
                    val ping = SystemRpcClient.ping(ctx)
                    val lsp = ping.active
                    val root = if (lsp) false else RootShell.isRootAvailable()
                    val cfg = repo.load(rootFallback = root)
                    val apps = if (lsp) {
                        SystemRpcClient.loadManagedApps(ctx) ?: RootAppController.loadManagedApps(ctx, false)
                    } else {
                        RootAppController.loadManagedApps(ctx, root)
                    }
                    val proxyApps = ProxyAppManager.listInstalledProxyApps(ctx)
                    val status = if (lsp) {
                        SystemRpcClient.getRuntimeStatus(ctx)
                    } else if (root) {
                        RootAppController.readSystemRuntimeStatus()
                    } else null
                    val users = if (lsp) {
                        SystemRpcClient.listUsers(ctx) ?: listOf(AndroidUserRecord(0, "主空间", true))
                    } else if (root) {
                        RootAdvancedController.listAndroidUsersDetailed()
                    } else listOf(AndroidUserRecord(0, "主空间", true))
                    val procSnap = loadMergedProcessSnapshot(ctx, apps, lsp, root)
                    val overview = procSnap?.overview ?: SystemOverviewStats()
                    LoadedBundle(
                        lsp = lsp,
                        ping = ping,
                        root = root,
                        cfg = cfg,
                        apps = apps,
                        proxyApps = proxyApps,
                        status = status,
                        users = users,
                        overview = overview,
                        runningApps = procSnap?.runningApps.orEmpty(),
                        cachedApps = procSnap?.cachedApps.orEmpty()
                    )
                }
            }
            result.onSuccess { loaded ->
                var needsResync: NoctisConfig? = null
                _uiState.update { cur ->
                    // Never clobber newer user edits made while refreshAll() was in flight!
                    val mergedCfg = if (cur.config.updatedAtMs > loaded.cfg.updatedAtMs) {
                        needsResync = cur.config
                        cur.config
                    } else {
                        loaded.cfg
                    }
                    cur.copy(
                        loading = false,
                        lspEngineActive = loaded.lsp,
                        ipcPing = loaded.ping,
                        rootAvailable = loaded.root,
                        config = mergedCfg,
                        apps = loaded.apps,
                        installedProxyApps = loaded.proxyApps,
                        runtimeStatus = loaded.status,
                        users = loaded.users,
                        memAvailMb = loaded.overview.memAvailMb,
                        memTotalMb = loaded.overview.memTotalMb,
                        systemOverview = loaded.overview,
                        runningApps = loaded.runningApps,
                        cachedApps = loaded.cachedApps
                    )
                }
                needsResync?.let { pendingConfigSaves.trySend(it) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        loading = false,
                        message = "加载异常: ${err.message ?: err.javaClass.simpleName}"
                    )
                }
            }
        }
    }

    private data class LoadedBundle(
        val lsp: Boolean,
        val ping: SystemIpcPingInfo,
        val root: Boolean,
        val cfg: NoctisConfig,
        val apps: List<ManagedAppInfo>,
        val proxyApps: List<InstalledProxyApp>,
        val status: RuntimeStatus?,
        val users: List<AndroidUserRecord>,
        val overview: SystemOverviewStats,
        val runningApps: List<RunningAppGroup>,
        val cachedApps: List<RunningAppGroup>
    )

    // --- Process Management (system_server Binder IPC first, Root fallback) ---
    fun refreshHomeOverviewOnly() {
        val st = _uiState.value
        if (!st.hasBackend) return
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val overview = withContext(Dispatchers.IO) {
                runCatching {
                    if (st.lspEngineActive) {
                        SystemRpcClient.readSystemOverview(ctx)
                    } else {
                        RootProcessController.readSystemOverview()
                    }
                }.getOrNull()
            } ?: return@launch
            _uiState.update {
                it.copy(
                    systemOverview = overview,
                    memAvailMb = overview.memAvailMb,
                    memTotalMb = overview.memTotalMb
                )
            }
        }
    }

    @Volatile
    private var cachedNativeRootAvailable: Boolean? = null

    private fun isNativeRootSupplementAvailable(rootFallback: Boolean): Boolean {
        if (rootFallback) {
            cachedNativeRootAvailable = true
            return true
        }
        val cached = cachedNativeRootAvailable
        if (cached != null) return cached
        val probed = runCatching { RootShell.isRootAvailable() }.getOrDefault(false)
        cachedNativeRootAvailable = probed
        return probed
    }

    private fun loadMergedProcessSnapshot(
        ctx: Application,
        apps: List<ManagedAppInfo>,
        lsp: Boolean,
        root: Boolean
    ): ProcessSnapshot? {
        val base = if (lsp) {
            SystemRpcClient.loadProcessSnapshot(ctx, apps)
        } else if (root) {
            RootProcessController.loadProcessSnapshot(apps)
        } else null
        if (base == null) return null
        if (!isNativeRootSupplementAvailable(root)) return base
        val existingPids = HashSet<Int>(128)
        base.runningApps.forEach { g -> g.processes.forEach { existingPids += it.pid } }
        base.cachedApps.forEach { g -> g.processes.forEach { existingPids += it.pid } }
        val nativeGroups = runCatching {
            RootProcessController.loadNativeProcessesSupplement(existingPids)
        }.getOrDefault(emptyList())
        return RootProcessController.mergeNativeGroups(base, nativeGroups)
    }

    fun refreshProcessSnapshot(showLoading: Boolean = true) {
        val st = _uiState.value
        if (!st.hasBackend) return
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            if (showLoading) _uiState.update { it.copy(loadingProcesses = true) }
            val snap = withContext(Dispatchers.IO) {
                runCatching {
                    loadMergedProcessSnapshot(ctx, _uiState.value.apps, st.lspEngineActive, st.rootAvailable)
                }.getOrNull()
            }
            if (snap != null) {
                _uiState.update {
                    it.copy(
                        loadingProcesses = false,
                        systemOverview = snap.overview,
                        memAvailMb = snap.overview.memAvailMb,
                        memTotalMb = snap.overview.memTotalMb,
                        runningApps = snap.runningApps,
                        cachedApps = snap.cachedApps
                    )
                }
            } else {
                _uiState.update { it.copy(loadingProcesses = false) }
            }
        }
    }

    fun pollLiveProcessCpu() {
        val st = _uiState.value
        if (!st.hasBackend) return
        val ctx = getApplication<Application>()
        if (st.lspEngineActive) {
            // Binder IPC snapshot + optional root native daemon supplement updates RAM, CPU %, apps & native processes
            viewModelScope.launch {
                val snap = withContext(Dispatchers.IO) {
                    runCatching {
                        loadMergedProcessSnapshot(ctx, _uiState.value.apps, lsp = true, root = st.rootAvailable)
                    }.getOrNull()
                } ?: return@launch
                _uiState.update { cur ->
                    cur.copy(
                        systemOverview = snap.overview,
                        memAvailMb = snap.overview.memAvailMb,
                        memTotalMb = snap.overview.memTotalMb,
                        runningApps = snap.runningApps,
                        cachedApps = snap.cachedApps
                    )
                }
            }
            return
        }
        val pids = (st.runningApps + st.cachedApps).flatMap { g -> g.processes.map { it.pid } }
        if (pids.isEmpty()) return
        viewModelScope.launch {
            val (sysCpu, pidCpuMap) = withContext(Dispatchers.IO) {
                runCatching { RootProcessController.pollLiveCpuPercent(pids) }.getOrDefault(0 to emptyMap())
            }
            if (pidCpuMap.isEmpty() && sysCpu == 0) return@launch
            fun applyCpu(list: List<RunningAppGroup>): List<RunningAppGroup> = list.map { g ->
                val updatedProcs = g.processes.map { p ->
                    val c = pidCpuMap[p.pid]
                    if (c != null) p.copy(cpuPercent = c) else p
                }
                g.copy(
                    processes = updatedProcs,
                    totalCpuPercent = updatedProcs.sumOf { it.cpuPercent.toDouble() }.toFloat()
                )
            }
            _uiState.update { cur ->
                cur.copy(
                    systemOverview = cur.systemOverview.copy(cpuPercent = sysCpu),
                    runningApps = applyCpu(cur.runningApps),
                    cachedApps = applyCpu(cur.cachedApps)
                )
            }
        }
    }

    fun selectRunningApp(group: RunningAppGroup) {
        _uiState.update { it.copy(selectedRunningAppKey = group.userPkg, exactDetailMem = emptyMap()) }
        val pids = group.processes.map { it.pid }
        val st = _uiState.value
        if (st.hasBackend && pids.isNotEmpty()) {
            val ctx = getApplication<Application>()
            viewModelScope.launch {
                val exact = withContext(Dispatchers.IO) {
                    runCatching {
                        if (group.isNative && isNativeRootSupplementAvailable(st.rootAvailable)) {
                            RootProcessController.readExactProcessMemory(pids)
                        } else if (st.lspEngineActive) {
                            SystemRpcClient.readExactMemoryForPids(ctx, pids) ?: emptyMap()
                        } else {
                            RootProcessController.readExactProcessMemory(pids)
                        }
                    }.getOrDefault(emptyMap())
                }
                _uiState.update { it.copy(exactDetailMem = exact) }
            }
        }
    }

    fun killSingleProcess(pid: Int, procName: String) {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val (ok, errMsg) = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    val ipcOk = SystemRpcClient.killSingleProcess(ctx, pid, procName) == true
                    if (ipcOk) {
                        true to ""
                    } else if (isNativeRootSupplementAvailable(st.rootAvailable)) {
                        val rootRes = RootProcessController.killSingleProcess(pid)
                        rootRes.isSuccess to rootRes.stderr.ifBlank { rootRes.stdout }
                    } else {
                        false to "系统拒绝终止或进程已退出"
                    }
                } else {
                    val res = RootProcessController.killSingleProcess(pid)
                    res.isSuccess to res.stderr.ifBlank { res.stdout }
                }
            }
            if (ok) {
                _uiState.update { it.copy(message = "已终止进程 $procName (PID $pid)") }
                refreshProcessSnapshot(showLoading = false)
            } else {
                _uiState.update { it.copy(message = "终止失败: $errMsg") }
            }
        }
    }

    fun stopSingleService(svc: RunningServiceEntry) {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val (ok, errMsg) = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    val res = SystemRpcClient.stopSingleService(ctx, svc) == true
                    res to if (res) "" else "服务可能已停止或被系统绑定"
                } else {
                    val res = RootProcessController.stopSingleService(svc.userId, svc.packageName, svc.className)
                    res.isSuccess to res.stderr.ifBlank { res.stdout }
                }
            }
            if (ok) {
                _uiState.update { it.copy(message = "已请求停止服务 ${svc.className.substringAfterLast('.')}") }
                refreshProcessSnapshot(showLoading = false)
            } else {
                _uiState.update { it.copy(message = "停止服务失败: $errMsg") }
            }
        }
    }

    fun forceStopRunningApp(userPkg: UserPkg, label: String, onDone: (() -> Unit)? = null) {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val (ok, errMsg, snap) = withContext(Dispatchers.IO) {
                if (userPkg.packageName.startsWith(RootProcessController.NATIVE_PKG_PREFIX)) {
                    val targetPids = (_uiState.value.runningApps + _uiState.value.cachedApps)
                        .firstOrNull { it.userPkg == userPkg }
                        ?.processes?.map { it.pid }.orEmpty()
                    var anyKilled = false
                    var lastErr = "进程已退出或权限不足"
                    for (pid in targetPids) {
                        val killed = if (isNativeRootSupplementAvailable(st.rootAvailable)) {
                            val r = RootProcessController.killSingleProcess(pid)
                            if (!r.isSuccess) lastErr = r.stderr.ifBlank { r.stdout }.ifBlank { lastErr }
                            r.isSuccess
                        } else if (st.lspEngineActive) {
                            SystemRpcClient.killSingleProcess(ctx, pid, label) == true
                        } else false
                        if (killed) anyKilled = true
                    }
                    val nextSnap = runCatching {
                        loadMergedProcessSnapshot(ctx, _uiState.value.apps, st.lspEngineActive, st.rootAvailable)
                    }.getOrNull()
                    Triple(anyKilled, if (anyKilled) "" else lastErr, nextSnap)
                } else if (st.lspEngineActive) {
                    val stopped = SystemRpcClient.forceStop(ctx, userPkg) == true
                    val nextSnap = runCatching {
                        loadMergedProcessSnapshot(ctx, _uiState.value.apps, lsp = true, root = st.rootAvailable)
                    }.getOrNull()
                    Triple(stopped, if (stopped) "" else "系统服务返回失败", nextSnap)
                } else {
                    val res = RootAppController.forceStop(userPkg)
                    val nextSnap = runCatching {
                        loadMergedProcessSnapshot(ctx, _uiState.value.apps, lsp = false, root = st.rootAvailable)
                    }.getOrNull()
                    Triple(res.isSuccess, res.stderr, nextSnap)
                }
            }
            _uiState.update { cur ->
                cur.copy(
                    busy = false,
                    systemOverview = snap?.overview ?: cur.systemOverview,
                    memAvailMb = snap?.overview?.memAvailMb ?: cur.memAvailMb,
                    memTotalMb = snap?.overview?.memTotalMb ?: cur.memTotalMb,
                    runningApps = snap?.runningApps ?: cur.runningApps,
                    cachedApps = snap?.cachedApps ?: cur.cachedApps,
                    message = if (ok) "已强行停止 $label" else "强停失败: $errMsg"
                )
            }
            onDone?.invoke()
        }
    }

    fun refreshRuntimeStatusOnly(silent: Boolean = false) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            XposedBridgeClient.refresh()
            val (ping, status) = withContext(Dispatchers.IO) {
                val p = SystemRpcClient.ping(ctx)
                val s = if (p.active) {
                    SystemRpcClient.getRuntimeStatus(ctx)
                } else if (_uiState.value.rootAvailable) {
                    RootAppController.readSystemRuntimeStatus()
                } else null
                p to s
            }
            _uiState.update {
                it.copy(
                    lspEngineActive = ping.active,
                    ipcPing = ping,
                    runtimeStatus = status ?: it.runtimeStatus,
                    message = if (silent) it.message else if (ping.active) "内核状态已通过系统 IPC 刷新" else "内核状态已刷新"
                )
            }
        }
    }

    fun updateConfig(transform: (NoctisConfig) -> NoctisConfig) {
        val updated = _uiState.updateAndGet { cur ->
            val next = transform(cur.config)
            val ts = maxOf(System.currentTimeMillis(), cur.config.updatedAtMs + 1L)
            cur.copy(config = next.copy(updatedAtMs = ts))
        }.config
        // Immediately persist to SharedPreferences so an instant refresh never loses changes
        repo.saveLocalImmediate(updated)
        pendingConfigSaves.trySend(updated)
    }

    /**
     * Synchronously commits any pending config edits to disk and pushes to system_server IPC
     * when the Activity pauses/stops, preventing loss if the user exits immediately after editing.
     */
    fun flushPendingConfigSave() {
        val cur = _uiState.value
        val cfg = cur.config
        if (cfg.updatedAtMs <= 0L || cfg.updatedAtMs <= lastSyncedConfigTs) return
        repo.saveLocalImmediate(cfg, synchronous = true)
        val rootAvail = cur.rootAvailable
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                repo.save(cfg, mirrorToSystemViaRoot = rootAvail)
                if (cfg.updatedAtMs > lastSyncedConfigTs) {
                    lastSyncedConfigTs = cfg.updatedAtMs
                }
            }
        }
    }

    fun togglePkgRule(kind: PkgSetRuleKind, target: UserPkg) {
        updateConfig { cfg ->
            when (kind) {
                PkgSetRuleKind.SMART_FREEZE -> {
                    val adding = target !in cfg.smartFreezePkgs
                    if (adding) {
                        cfg.copy(
                            smartFreezePkgs = cfg.smartFreezePkgs + target,
                            enableOnLaunchPkgs = if (cfg.enableOnLaunchByDefault) cfg.enableOnLaunchPkgs + target else cfg.enableOnLaunchPkgs
                        )
                    } else {
                        cfg.copy(smartFreezePkgs = cfg.smartFreezePkgs - target)
                    }
                }
                PkgSetRuleKind.ENABLE_ON_LAUNCH -> cfg.copy(enableOnLaunchPkgs = toggleIn(cfg.enableOnLaunchPkgs, target))
                PkgSetRuleKind.BG_RESTRICT -> cfg.copy(bgRestrictPkgs = toggleIn(cfg.bgRestrictPkgs, target))
                PkgSetRuleKind.TASK_REMOVAL_CLEAN -> cfg.copy(taskRemovalCleanPkgs = toggleIn(cfg.taskRemovalCleanPkgs, target))
                PkgSetRuleKind.START_BLOCK -> cfg.copy(startBlockPkgs = toggleIn(cfg.startBlockPkgs, target))
                PkgSetRuleKind.RESIDENT -> cfg.copy(residentPkgs = toggleIn(cfg.residentPkgs, target))
                PkgSetRuleKind.SMART_STANDBY -> cfg.copy(smartStandbyPkgs = toggleIn(cfg.smartStandbyPkgs, target))
                PkgSetRuleKind.APP_LOCK -> cfg.copy(appLockPkgs = toggleIn(cfg.appLockPkgs, target))
                PkgSetRuleKind.TASK_BLUR -> cfg.copy(taskBlurPkgs = toggleIn(cfg.taskBlurPkgs, target))
                PkgSetRuleKind.OPS_REMINDER_PKG -> cfg.copy(opsReminderPkgs = toggleIn(cfg.opsReminderPkgs, target))
                PkgSetRuleKind.SENSOR_OFF -> {
                    val cur = cfg.sensorOffModes[target] ?: SensorOffMode.DEFAULT
                    val next = cfg.sensorOffModes.toMutableMap()
                    if (cur == SensorOffMode.DEFAULT) next[target] = SensorOffMode.ALWAYS else next.remove(target)
                    cfg.copy(sensorOffModes = next)
                }
                PkgSetRuleKind.PREVENT_UNINSTALL -> cfg.copy(preventUninstallPkgs = toggleIn(cfg.preventUninstallPkgs, target))
                PkgSetRuleKind.PREVENT_CLEAR_DATA -> cfg.copy(preventClearDataPkgs = toggleIn(cfg.preventClearDataPkgs, target))
                PkgSetRuleKind.PREVENT_UPDATE -> cfg.copy(preventUpdatePkgs = toggleIn(cfg.preventUpdatePkgs, target))
                PkgSetRuleKind.RECENT_EXCLUDE -> {
                    val nextMode = if (target in cfg.recentForceExcludePkgs) {
                        PolicyEngine.RecentTaskExcludeMode.DEFAULT
                    } else {
                        PolicyEngine.RecentTaskExcludeMode.EXCLUDE
                    }
                    PolicyEngine.withRecentTaskMode(cfg, target, nextMode)
                }
                PkgSetRuleKind.RECENT_INCLUDE -> {
                    val nextMode = if (target in cfg.recentForceIncludePkgs) {
                        PolicyEngine.RecentTaskExcludeMode.DEFAULT
                    } else {
                        PolicyEngine.RecentTaskExcludeMode.INCLUDE
                    }
                    PolicyEngine.withRecentTaskMode(cfg, target, nextMode)
                }
                PkgSetRuleKind.LIGHT_ON_NOTIFICATION -> cfg.copy(lightOnNotificationPkgs = toggleIn(cfg.lightOnNotificationPkgs, target))
            }
        }
    }

    fun toggleSmartFreeze(target: UserPkg) = togglePkgRule(PkgSetRuleKind.SMART_FREEZE, target)

    // --- Freeze Groups & Dependency Auto-Unfreeze ---
    fun saveFreezeGroup(group: FreezeGroup, alsoAddToFreezeList: Boolean = true) {
        updateConfig { cfg ->
            val updatedList = if (cfg.freezeGroups.any { it.id == group.id }) {
                cfg.freezeGroups.map { if (it.id == group.id) group else it }
            } else {
                cfg.freezeGroups + group
            }
            val nextFreeze = if (alsoAddToFreezeList) cfg.smartFreezePkgs + group.packages else cfg.smartFreezePkgs
            val nextWake = if (alsoAddToFreezeList && cfg.enableOnLaunchByDefault) cfg.enableOnLaunchPkgs + group.packages else cfg.enableOnLaunchPkgs
            cfg.copy(
                freezeGroups = updatedList,
                smartFreezePkgs = nextFreeze,
                enableOnLaunchPkgs = nextWake
            )
        }
        _uiState.update { it.copy(message = "已保存分组「${group.name}」(${group.packages.size} 个应用)") }
    }

    fun deleteFreezeGroup(groupId: String) {
        updateConfig { cfg -> cfg.copy(freezeGroups = cfg.freezeGroups.filterNot { it.id == groupId }) }
    }

    fun setAppDependencies(mainApp: UserPkg, deps: Set<UserPkg>, alsoAddToFreezeList: Boolean = true) {
        val cleanDeps = deps - mainApp
        updateConfig { cfg ->
            val nextMap = cfg.freezeDependencies.toMutableMap()
            if (cleanDeps.isEmpty()) nextMap.remove(mainApp) else nextMap[mainApp] = cleanDeps
            val allInvolved = if (alsoAddToFreezeList && cleanDeps.isNotEmpty()) cleanDeps + mainApp else emptySet()
            cfg.copy(
                freezeDependencies = nextMap,
                smartFreezePkgs = cfg.smartFreezePkgs + allInvolved,
                enableOnLaunchPkgs = if (cfg.enableOnLaunchByDefault) cfg.enableOnLaunchPkgs + allInvolved else cfg.enableOnLaunchPkgs
            )
        }
        _uiState.update {
            it.copy(
                message = if (cleanDeps.isEmpty()) "已移除该应用的依赖关联" else "已关联 ${cleanDeps.size} 个依赖，启动时自动解冻"
            )
        }
    }

    fun autoDetectFreezeDependencies() {
        val installed = _uiState.value.apps.map { it.userPkg }
        val detected = PolicyEngine.autoDetectFreezeDependencies(installed)
        if (detected.isEmpty()) {
            _uiState.update { it.copy(message = "未检测到 Morphe / ReVanced / Vanced 与 MicroG RE 套件，可手动添加依赖") }
            return
        }
        updateConfig { cfg ->
            val merged = cfg.freezeDependencies.toMutableMap()
            val allPkgs = linkedSetOf<UserPkg>()
            for ((main, deps) in detected) {
                merged[main] = (merged[main].orEmpty()) + deps
                allPkgs += main
                allPkgs += deps
            }
            cfg.copy(
                freezeDependencies = merged,
                smartFreezePkgs = cfg.smartFreezePkgs + allPkgs,
                enableOnLaunchPkgs = if (cfg.enableOnLaunchByDefault) cfg.enableOnLaunchPkgs + allPkgs else cfg.enableOnLaunchPkgs
            )
        }
        _uiState.update { it.copy(message = "已自动关联 ${detected.size} 组 Morphe / ReVanced 与 MicroG RE 依赖") }
    }

    fun freezeGroupNow(group: FreezeGroup) {
        if (group.packages.isEmpty()) return
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val res = withContext(Dispatchers.IO) {
                val method = _uiState.value.config.freezeMethod
                if (st.lspEngineActive) {
                    SystemRpcClient.freezeActiveOnly(ctx, group.packages, method)
                        ?: FreezeBatchResult(0, 0, group.packages.size)
                } else {
                    RootAppController.freezeActiveOnly(group.packages, method, ctx)
                }
            }
            refreshAppsQuietly()
            _uiState.update {
                it.copy(
                    busy = false,
                    message = if (res.frozenCount > 0) "分组「${group.name}」已冻结 ${res.frozenCount} 个应用" else "分组「${group.name}」内应用均已冻结"
                )
            }
        }
    }

    fun unfreezeGroupNow(group: FreezeGroup) {
        if (group.packages.isEmpty()) return
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val count = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    SystemRpcClient.unfreezeAll(ctx, group.packages) ?: 0
                } else {
                    RootAppController.unfreezeAll(group.packages)
                }
            }
            refreshAppsQuietly()
            _uiState.update { it.copy(busy = false, message = "分组「${group.name}」已解冻 $count 个应用") }
        }
    }

    // --- One-Click Optimization Presets & AI/JSON Config Import/Export ---
    fun applyOptimizationTemplate(template: OptimizationTemplate, overrideMode: String? = null) {
        val effective = if (overrideMode != null) template.copy(mode = overrideMode) else template
        updateConfig { cfg -> OptimizationPresets.applyTemplate(cfg, effective) }
        val modeLabel = if (effective.mode.equals("replace", ignoreCase = true)) "覆盖应用" else "合并应用"
        _uiState.update {
            it.copy(message = "已$modeLabel「${effective.name}」（共 ${effective.totalRuleEntries} 项规则）")
        }
    }

    fun saveCustomTemplate(template: CustomOptimizationTemplate) {
        val stamped = template.copy(updatedAtMs = System.currentTimeMillis())
        updateConfig { cfg ->
            val exists = cfg.customTemplates.any { it.id == stamped.id }
            val nextList = if (exists) {
                cfg.customTemplates.map { if (it.id == stamped.id) stamped else it }
            } else {
                listOf(stamped) + cfg.customTemplates
            }
            cfg.copy(customTemplates = nextList)
        }
        _uiState.update {
            it.copy(message = "已保存模板「${stamped.name}」（${stamped.actions.size} 项规则 · ${stamped.packages.size} 个应用）")
        }
    }

    fun deleteCustomTemplate(templateId: String) {
        val targetName = _uiState.value.config.customTemplates.firstOrNull { it.id == templateId }?.name
        updateConfig { cfg ->
            cfg.copy(customTemplates = cfg.customTemplates.filterNot { it.id == templateId })
        }
        if (targetName != null) {
            _uiState.update { it.copy(message = "已删除模板「$targetName」") }
        }
    }

    // --- Global Virtual Gallery (MediaProvider Hook) ---
    fun toggleVirtualGalleryFolder(rawPath: String) {
        val folder = VirtualGalleryPolicy.normalizeFolderPath(rawPath)
        if (folder.isBlank()) return
        updateConfig { cfg ->
            val next = if (folder in cfg.virtualGalleryAllowedFolders) {
                cfg.virtualGalleryAllowedFolders - folder
            } else {
                cfg.virtualGalleryAllowedFolders + folder
            }
            cfg.copy(virtualGalleryAllowedFolders = next)
        }
    }

    fun addVirtualGalleryFolder(rawPath: String) {
        val folder = VirtualGalleryPolicy.normalizeFolderPath(rawPath)
        if (folder.isBlank()) return
        updateConfig { cfg ->
            cfg.copy(virtualGalleryAllowedFolders = cfg.virtualGalleryAllowedFolders + folder)
        }
        _uiState.update { it.copy(message = "已添加允许目录：$folder") }
    }

    fun toggleVirtualGalleryApp(target: UserPkg) {
        updateConfig { cfg ->
            if (cfg.virtualGalleryGlobalMode) {
                cfg.copy(virtualGalleryWhitelistPkgs = toggleIn(cfg.virtualGalleryWhitelistPkgs, target))
            } else {
                cfg.copy(virtualGalleryTargetPkgs = toggleIn(cfg.virtualGalleryTargetPkgs, target))
            }
        }
    }

    fun addVirtualGalleryTempItems(items: List<VirtualGalleryTempItem>, ttlMs: Long, ttlLabel: String) {
        val ctx = getApplication<Application>()
        val rootAvail = _uiState.value.rootAvailable
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val curItems = _uiState.value.config.virtualGalleryTempItems
            val expiredOld = curItems.filterNot { it.isActive(now) }
            val activeOld = curItems.filter { it.isActive(now) }
            expiredOld.forEach { old ->
                VirtualGalleryMediaHelper.deleteMirrorFromVirtualAlbum(ctx, old, rootAvail)
            }
            val mirrored = items.map { raw ->
                val synced = VirtualGalleryMediaHelper.mirrorToVirtualAlbum(ctx, raw, tryHardlinkWithRoot = rootAvail)
                synced.copy(addedAtMs = now, expiresAtMs = if (ttlMs > 0L) now + ttlMs else 0L)
            }
            val lnCount = mirrored.count { it.mirrorMode == "ln" }
            val mirrorCount = mirrored.count { it.mirrorMode == "mirror" }
            updateConfig { cfg ->
                val merged = VirtualGalleryShareActivity.mergeTempItems(activeOld, mirrored)
                cfg.copy(
                    virtualGalleryEnabled = true,
                    virtualGalleryAllowedFolders = cfg.virtualGalleryAllowedFolders + VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER,
                    virtualGalleryTempItems = merged
                )
            }
            val modeDesc = when {
                lnCount > 0 && mirrorCount == 0 -> "已硬链接 ln 到「NoctisShare」相册（零占用）"
                mirrorCount > 0 -> "已映射到「NoctisShare」独立相册（撤销自动清理）"
                else -> "已临时放行到虚拟相册"
            }
            _uiState.update { it.copy(message = "$modeDesc：${mirrored.size} 项（$ttlLabel）") }
        }
    }

    fun removeVirtualGalleryTempItem(item: VirtualGalleryTempItem) {
        val ctx = getApplication<Application>()
        val rootAvail = _uiState.value.rootAvailable
        viewModelScope.launch {
            VirtualGalleryMediaHelper.deleteMirrorFromVirtualAlbum(ctx, item, rootAvail)
        }
        updateConfig { cfg ->
            cfg.copy(
                virtualGalleryTempItems = cfg.virtualGalleryTempItems.filterNot {
                    (item.mediaId > 0L && it.mediaId == item.mediaId) ||
                        (item.path.isNotBlank() && it.path == item.path) ||
                        (item.mirrorUriString.isNotBlank() && it.mirrorUriString == item.mirrorUriString)
                }
            )
        }
    }

    fun clearVirtualGalleryTempItems() {
        val ctx = getApplication<Application>()
        val rootAvail = _uiState.value.rootAvailable
        val existing = _uiState.value.config.virtualGalleryTempItems
        viewModelScope.launch {
            existing.forEach { item ->
                VirtualGalleryMediaHelper.deleteMirrorFromVirtualAlbum(ctx, item, rootAvail)
            }
            VirtualGalleryMediaHelper.purgeAllOwnedMirrorsInVirtualAlbum(ctx)
        }
        updateConfig { cfg -> cfg.copy(virtualGalleryTempItems = emptyList()) }
        _uiState.update { it.copy(message = "已清空全部临时放行照片并清理 NoctisShare 映射") }
    }

    fun pruneExpiredVirtualGalleryTempItems() {
        val now = System.currentTimeMillis()
        val cur = _uiState.value.config.virtualGalleryTempItems
        val expired = cur.filterNot { it.isActive(now) }
        if (expired.isEmpty()) return
        val ctx = getApplication<Application>()
        val rootAvail = _uiState.value.rootAvailable
        viewModelScope.launch {
            expired.forEach { item ->
                VirtualGalleryMediaHelper.deleteMirrorFromVirtualAlbum(ctx, item, rootAvail)
            }
        }
        updateConfig { cfg ->
            cfg.copy(virtualGalleryTempItems = cfg.virtualGalleryTempItems.filter { it.isActive(now) })
        }
    }

    fun syncScreenshotsToVirtualAlbum() {
        val ctx = getApplication<Application>()
        val rootAvail = _uiState.value.rootAvailable
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = "正在同步截图到 NoctisShare 合集相册...") }
            val (added, skipped) = VirtualGalleryMediaHelper.syncScreenshotsToVirtualAlbum(
                context = ctx,
                tryHardlinkWithRoot = rootAvail
            )
            updateConfig { cfg ->
                cfg.copy(virtualGalleryAllowedFolders = cfg.virtualGalleryAllowedFolders + VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER)
            }
            _uiState.update {
                it.copy(
                    busy = false,
                    message = if (added > 0) "已同步 $added 张截图到「NoctisShare」合集相册（跳过已存在 $skipped 张）"
                    else if (skipped > 0) "「NoctisShare」合集已包含全部 $skipped 张最新截图"
                    else "未在截图目录找到新截图（请先授予本机照片读取权限）"
                )
            }
        }
    }

    fun applyImportedFullConfig(newConfig: NoctisConfig) {
        updateConfig { newConfig }
        _uiState.update { it.copy(message = "已完整恢复 Noctis 配置") }
    }

    fun exportReadableTemplateJson(): String =
        OptimizationPresets.exportCurrentAsReadableTemplate(_uiState.value.config)

    fun buildAiOptimizationPrompt(): String {
        val st = _uiState.value
        val thirdParty = st.apps
            .filter { !it.isSystem }
            .sortedWith(compareBy<ManagedAppInfo> { it.userPkg.userId }.thenBy { it.label.lowercase() })
            .map { it.label to it.userPkg }
        return OptimizationPresets.buildAiCustomizationPrompt(thirdParty, st.config)
    }

    // --- Domestic IM Local Smart Push Relay ---
    fun toggleImRelayPkg(target: UserPkg) {
        updateConfig { cfg ->
            val adding = target !in cfg.imRelayPkgs
            val nextSet = if (adding) cfg.imRelayPkgs + target else cfg.imRelayPkgs - target
            cfg.copy(
                imRelayEnabled = if (adding) true else cfg.imRelayEnabled,
                imRelayPkgs = nextSet
            )
        }
    }

    fun triggerImRelayPulseNow() {
        val st = _uiState.value
        val cfg = st.config
        if (cfg.imRelayPkgs.isEmpty()) {
            _uiState.update { it.copy(message = "请先勾选至少一个需要代收的 IM 应用") }
            return
        }
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val woken = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    SystemRpcClient.triggerImRelayPulseNow(ctx) ?: 0
                } else {
                    RootAppController.unfreezeAll(cfg.imRelayPkgs)
                }
            }
            refreshAppsQuietly()
            _uiState.update {
                it.copy(
                    busy = false,
                    message = if (woken > 0) "已唤醒 $woken 个 IM 拉取消息，${cfg.imRelayWakeWindowSeconds} 秒后自动休眠" else "所选 IM 当前均处于活跃状态，无需唤醒"
                )
            }
        }
    }

    // --- Sensor Off (3-mode: live LSP AppOps/SensorService hook + optional Root sensorservice) ---
    fun setSensorOffMode(target: UserPkg, mode: SensorOffMode) {
        updateConfig { cfg ->
            val next = cfg.sensorOffModes.toMutableMap()
            if (mode == SensorOffMode.DEFAULT) next.remove(target) else next[target] = mode
            cfg.copy(sensorOffEnabled = next.isNotEmpty() || cfg.sensorOffEnabled, sensorOffModes = next)
        }
        if (_uiState.value.rootAvailable) {
            viewModelScope.launch(Dispatchers.IO) {
                when (mode) {
                    SensorOffMode.ALWAYS -> RootAdvancedController.setSensorUidState(target, idle = true)
                    SensorOffMode.DEFAULT -> RootAdvancedController.setSensorUidState(target, idle = false)
                    SensorOffMode.ON_START -> RootAdvancedController.setSensorUidState(target, idle = true)
                }
            }
        }
    }

    // --- Start Blocker Custom Rules ---
    fun addStartRule(rule: String) {
        val cleaned = rule.trim()
        if (cleaned.isEmpty()) return
        updateConfig { cfg ->
            if (cleaned in cfg.startRules) cfg else cfg.copy(startBlockerEnabled = true, startRules = cfg.startRules + cleaned)
        }
        _uiState.update { it.copy(message = "已添加自启规则：$cleaned") }
    }

    fun deleteStartRule(rule: String) {
        updateConfig { cfg -> cfg.copy(startRules = cfg.startRules - rule) }
    }

    // --- One-key Boost ---
    fun runOneKeyBoost() {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val res = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    SystemRpcClient.performOneKeyBoost(ctx)
                } else {
                    RootAdvancedController.performOneKeyBoost(_uiState.value.apps, _uiState.value.config)
                }
            }
            refreshAppsQuietly()
            refreshProcessSnapshot(showLoading = false)
            _uiState.update { cur ->
                if (res != null) {
                    val summary = buildString {
                        append("加速完成：释放 +${res.freedMb} MB")
                        if (res.stoppedCount > 0) append("，强停 ${res.stoppedCount} 个应用")
                        if (res.frozenCount > 0) append("，冻结 ${res.frozenCount} 个")
                    }
                    cur.copy(
                        busy = false,
                        boostResult = null,
                        lastBoostResult = res,
                        memAvailMb = res.availAfterMb,
                        memTotalMb = res.totalMb,
                        message = summary
                    )
                } else {
                    cur.copy(busy = false, message = "一键加速调用失败")
                }
            }
        }
    }

    fun updateHomeWidgets(widgets: List<HomeWidgetId>) {
        val sanitized = HomeWidgetId.sanitize(widgets)
        updateConfig { it.copy(homeWidgets = sanitized) }
    }

    fun toggleHomeWidgetWide(id: HomeWidgetId) {
        if (id.alwaysFullWidth) return
        updateConfig { cur ->
            val next = if (id in cur.homeWideWidgets) cur.homeWideWidgets - id else cur.homeWideWidgets + id
            cur.copy(homeWideWidgets = next)
        }
    }

    fun resetHomeDashboard() {
        updateConfig {
            it.copy(
                homeWidgets = HomeWidgetId.DEFAULT_ORDER,
                homeWideWidgets = emptySet()
            )
        }
    }

    // --- Recent Usage ---
    fun loadRecentUsage() {
        val st = _uiState.value
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(loadingRecentUsage = true) }
            val list = withContext(Dispatchers.IO) {
                when {
                    st.lspEngineActive -> SystemRpcClient.loadRecentUsageStats(ctx) ?: emptyList()
                    st.rootAvailable -> RootAdvancedController.loadRecentUsageStats(ctx)
                    else -> emptyList()
                }
            }
            _uiState.update { it.copy(loadingRecentUsage = false, recentUsage = list) }
        }
    }

    // --- App Detail (Components & AppOps) ---
    fun selectAppForDetail(app: ManagedAppInfo) {
        val st = _uiState.value
        val ctx = getApplication<Application>()
        _uiState.update {
            it.copy(selectedApp = app, loadingDetail = true, selectedAppComponents = emptyList(), selectedAppOps = emptyList())
        }
        viewModelScope.launch {
            val (comps, ops) = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    val c = SystemRpcClient.loadAppComponents(ctx, app.userPkg)
                        ?: RootAdvancedController.loadAppComponents(ctx, app.userPkg.packageName, app.userPkg.userId)
                    val o = SystemRpcClient.loadAppOps(ctx, app.userPkg) ?: emptyList()
                    c to o
                } else {
                    val c = RootAdvancedController.loadAppComponents(ctx, app.userPkg.packageName, app.userPkg.userId)
                    val o = if (st.rootAvailable) RootAdvancedController.loadAppOps(app.userPkg) else emptyList()
                    c to o
                }
            }
            _uiState.update { it.copy(loadingDetail = false, selectedAppComponents = comps, selectedAppOps = ops) }
        }
    }

    fun toggleAppComponent(item: AppComponentItem, userId: Int) {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val next = !item.enabled
            val (ok, errMsg) = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    val r = SystemRpcClient.setComponentEnabled(ctx, UserPkg(userId, item.packageName), item.className, next) == true
                    r to if (r) "" else "系统服务返回失败"
                } else {
                    val res = RootAdvancedController.setComponentEnabled(userId, item.packageName, item.className, next)
                    res.isSuccess to res.stderr.ifBlank { res.stdout }
                }
            }
            if (ok) {
                _uiState.update { cur ->
                    cur.copy(
                        selectedAppComponents = cur.selectedAppComponents.map {
                            if (it.className == item.className) it.copy(enabled = next) else it
                        },
                        message = "${if (next) "已启用" else "已禁用"} ${item.className.substringAfterLast('.')}"
                    )
                }
            } else {
                _uiState.update { it.copy(message = "修改失败: $errMsg") }
            }
        }
    }

    fun restoreDisabledComponents(app: ManagedAppInfo) {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val (count, comps) = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    val currentComps = _uiState.value.selectedAppComponents.ifEmpty {
                        SystemRpcClient.loadAppComponents(ctx, app.userPkg).orEmpty()
                    }
                    val disabledNames = currentComps.filterNot { it.enabled }.map { it.className }
                    val c = if (disabledNames.isNotEmpty()) {
                        SystemRpcClient.restoreDisabledComponents(ctx, app.userPkg, disabledNames) ?: 0
                    } else 0
                    val refreshed = SystemRpcClient.loadAppComponents(ctx, app.userPkg) ?: currentComps
                    c to refreshed
                } else {
                    val c = RootAdvancedController.restoreAllDisabledComponents(ctx, app.userPkg)
                    val refreshed = RootAdvancedController.loadAppComponents(ctx, app.userPkg.packageName, app.userPkg.userId)
                    c to refreshed
                }
            }
            _uiState.update {
                it.copy(
                    busy = false,
                    selectedAppComponents = comps,
                    message = "已恢复 ${app.label} 的 $count 个禁用组件为默认状态"
                )
            }
        }
    }

    fun setAppOpMode(target: UserPkg, opName: String, mode: String) {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val (ok, errMsg) = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    val r = SystemRpcClient.setAppOpMode(ctx, target, opName, mode) == true
                    r to if (r) "" else "系统服务返回失败"
                } else {
                    val res = RootAdvancedController.setAppOpMode(target, opName, mode)
                    res.isSuccess to res.stderr
                }
            }
            if (ok) {
                _uiState.update { cur ->
                    cur.copy(
                        selectedAppOps = cur.selectedAppOps.map {
                            if (it.opName == opName) it.copy(mode = mode) else it
                        },
                        opMatrixModes = if (cur.selectedMatrixOp == opName && target.userId == 0) {
                            cur.opMatrixModes + (target.packageName to mode)
                        } else cur.opMatrixModes,
                        message = "$opName -> $mode"
                    )
                }
            } else {
                _uiState.update { it.copy(message = "设置失败: $errMsg") }
            }
        }
    }

    fun loadAppOpMatrix(opName: String) {
        val st = _uiState.value
        val ctx = getApplication<Application>()
        _uiState.update { it.copy(selectedMatrixOp = opName, loadingOpMatrix = true) }
        viewModelScope.launch {
            val map = withContext(Dispatchers.IO) {
                when {
                    st.lspEngineActive -> {
                        val candidatePkgs = _uiState.value.apps
                            .filter { it.userPkg.userId == 0 }
                            .map { it.userPkg.packageName }
                        SystemRpcClient.queryOpMatrix(ctx, opName, candidatePkgs) ?: emptyMap()
                    }
                    st.rootAvailable -> RootAdvancedController.loadAppOpAcrossApps(opName, 0)
                    else -> emptyMap()
                }
            }
            _uiState.update { it.copy(loadingOpMatrix = false, opMatrixModes = map) }
        }
    }

    fun batchSetAppOp(targets: List<UserPkg>, opName: String, mode: String) {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val (count, refreshed) = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    var okCount = 0
                    for (t in targets) {
                        if (SystemRpcClient.setAppOpMode(ctx, t, opName, mode) == true) okCount++
                    }
                    val candidatePkgs = _uiState.value.apps
                        .filter { it.userPkg.userId == 0 }
                        .map { it.userPkg.packageName }
                    val map = SystemRpcClient.queryOpMatrix(ctx, opName, candidatePkgs) ?: emptyMap()
                    okCount to map
                } else {
                    val c = RootAdvancedController.batchSetAppOpMode(targets, opName, mode)
                    val map = RootAdvancedController.loadAppOpAcrossApps(opName, 0)
                    c to map
                }
            }
            _uiState.update {
                it.copy(
                    busy = false,
                    opMatrixModes = refreshed,
                    message = "批量设置 $opName -> $mode 完成 ($count/${targets.size})"
                )
            }
        }
    }

    fun clearAppCache(app: ManagedAppInfo) {
        val ctx = getApplication<Application>()
        runBackendAction(
            loadingHint = "正在清理 ${app.label} 缓存...",
            lspAction = {
                val ok = SystemRpcClient.clearAppCache(ctx, app.userPkg) == true
                if (ok) "已清理 ${app.label} 缓存" else "清理 ${app.label} 缓存失败"
            },
            rootAction = {
                val res = RootAdvancedController.clearAppCache(app.userPkg)
                if (res.isSuccess) "已清理 ${app.label} 缓存" else "清理失败: ${res.stderr}"
            }
        )
    }

    // --- Privacy Cheat ---
    fun setPrivacyCheat(target: UserPkg, entry: PrivacyCheatEntry) {
        updateConfig { cfg ->
            val next = cfg.privacyCheats.toMutableMap()
            if (entry.isActive) next[target] = entry else next.remove(target)
            cfg.copy(
                privacyCheatEnabled = if (entry.isActive) true else cfg.privacyCheatEnabled,
                privacyCheats = next
            )
        }
    }

    fun setGlobalAccessibilityHideMode(mode: AccessibilityHideMode) {
        val safeMode = when (mode) {
            AccessibilityHideMode.HIDE_LIST_ONLY,
            AccessibilityHideMode.HIDE_COMPLETELY -> mode
            else -> AccessibilityHideMode.OFF
        }
        updateConfig { cfg ->
            cfg.copy(
                privacyCheatEnabled = if (safeMode != AccessibilityHideMode.OFF) true else cfg.privacyCheatEnabled,
                globalAccessibilityHideMode = safeMode
            )
        }
    }

    fun generateRandomAndroidId(): String {
        val bytes = ByteArray(8)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun generateRandomPrivacyProfile(hideApps: Boolean = true): PrivacyCheatEntry {
        val r = SecureRandom()
        fun digits(n: Int) = (1..n).map { r.nextInt(10) }.joinToString("")
        fun hex(n: Int) = (1..n).map { "0123456789abcdef"[r.nextInt(16)] }.joinToString("")
        return PrivacyCheatEntry(
            spoofAndroidId = hex(16),
            spoofImei = "86" + digits(13),
            spoofMeid = "A0" + hex(12).uppercase(),
            spoofLine1Number = "138" + digits(8),
            spoofSimSerial = "898600" + digits(13),
            spoofSimCountryIso = "cn",
            spoofSimOperatorName = "CMCC",
            spoofNetCountryIso = "cn",
            spoofNetOperatorName = "CMCC",
            hideInstalledApps = hideApps
        )
    }

    // --- App Lock ---
    fun setAppLockPin(pin: String) {
        val hash = PinHasher.hashPin(pin)
        updateConfig { it.copy(appLockPinHash = hash, appLockEnabled = true) }
        _uiState.update { it.copy(message = "应用锁 PIN 密码已保存并启用") }
    }

    fun setAppLockMethod(method: AppLockMethod) {
        updateConfig { it.copy(appLockMethod = method) }
    }

    fun addAppLockWhitelistComponent(comp: String) {
        val cleaned = comp.trim()
        if (cleaned.isEmpty()) return
        updateConfig { it.copy(appLockWhitelistComponents = it.appLockWhitelistComponents + cleaned) }
        _uiState.update { it.copy(message = "已加入应用锁白名单组件：$cleaned") }
    }

    fun removeAppLockWhitelistComponent(comp: String) {
        updateConfig { it.copy(appLockWhitelistComponents = it.appLockWhitelistComponents - comp) }
    }

    // --- Ops Reminder ---
    fun toggleReminderOpCode(code: Int) {
        updateConfig { cfg ->
            val next = if (code in cfg.opsReminderCodes) cfg.opsReminderCodes - code else cfg.opsReminderCodes + code
            cfg.copy(opsReminderCodes = next)
        }
    }

    // --- Trampoline ---
    fun loadActivitiesForPicker(packageName: String, userId: Int = 0, onResult: (List<String>) -> Unit) {
        val st = _uiState.value
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val acts = withContext(Dispatchers.IO) {
                val comps = if (st.lspEngineActive) {
                    SystemRpcClient.loadAppComponents(ctx, UserPkg(userId, packageName))
                        ?: RootAdvancedController.loadAppComponents(ctx, packageName, userId)
                } else {
                    RootAdvancedController.loadAppComponents(ctx, packageName, userId)
                }
                comps.filter { it.type == ComponentType.ACTIVITY }.map { it.className }
            }
            onResult(acts)
        }
    }

    fun addTrampolineRule(fromPkg: String, fromAct: String, toPkg: String, toAct: String, note: String) {
        val rule = TrampolineRule(
            id = "tr_${System.currentTimeMillis()}",
            fromPackage = fromPkg.trim(),
            fromActivity = fromAct.trim().ifBlank { "*" },
            toPackage = toPkg.trim(),
            toActivity = toAct.trim(),
            enabled = true,
            note = note.trim()
        )
        updateConfig { it.copy(trampolineEnabled = true, trampolineRules = it.trampolineRules + rule) }
        _uiState.update { it.copy(message = "已添加移花接木规则") }
    }

    fun toggleTrampolineRule(id: String) {
        updateConfig { cfg ->
            cfg.copy(trampolineRules = cfg.trampolineRules.map { if (it.id == id) it.copy(enabled = !it.enabled) else it })
        }
    }

    fun deleteTrampolineRule(id: String) {
        updateConfig { cfg -> cfg.copy(trampolineRules = cfg.trampolineRules.filterNot { it.id == id }) }
    }

    // --- Profiles ---
    fun addProfileRule(rule: ProfileRule) {
        updateConfig { it.copy(profileEnabled = true, profileRules = it.profileRules + rule) }
        _uiState.update { it.copy(message = "已添加情景规则：${rule.name}") }
    }

    fun toggleProfileRule(id: String) {
        updateConfig { cfg ->
            cfg.copy(profileRules = cfg.profileRules.map { if (it.id == id) it.copy(enabled = !it.enabled) else it })
        }
    }

    fun deleteProfileRule(id: String) {
        updateConfig { cfg -> cfg.copy(profileRules = cfg.profileRules.filterNot { it.id == id }) }
    }

    fun loadBuiltinProfileTemplates() {
        updateConfig { cfg ->
            val existingIds = cfg.profileRules.map { it.id }.toSet()
            val added = BuiltinProfileTemplates.defaults().filterNot { it.id in existingIds }
            cfg.copy(profileRules = cfg.profileRules + added)
        }
        _uiState.update { it.copy(message = "已导入 7 条内置情景模板（默认关闭，按需开启）") }
    }

    // --- Recent Task 3-state mutually exclusive mode ---
    fun setRecentTaskMode(target: UserPkg, mode: PolicyEngine.RecentTaskExcludeMode) {
        updateConfig { cfg -> PolicyEngine.withRecentTaskMode(cfg, target, mode) }
    }

    // --- Smart Standby KEEP Rules ---
    fun addStandbyRule(rawRule: String) {
        val cleaned = rawRule.trim()
        if (cleaned.isEmpty()) return
        val normalized = if (cleaned.startsWith("KEEP ", ignoreCase = true)) {
            "KEEP " + cleaned.substring(5).trim()
        } else {
            "KEEP $cleaned"
        }
        updateConfig { cfg ->
            if (normalized in cfg.standbyRules) cfg
            else cfg.copy(standbyRules = cfg.standbyRules + normalized)
        }
        _uiState.update { it.copy(message = "已添加乖巧保留规则：$normalized") }
    }

    fun deleteStandbyRule(rule: String) {
        updateConfig { cfg -> cfg.copy(standbyRules = cfg.standbyRules - rule) }
    }

    fun importStandbyRules(lines: List<String>) {
        val cleaned = lines.map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { if (it.startsWith("KEEP ", ignoreCase = true)) "KEEP " + it.substring(5).trim() else "KEEP $it" }
            .distinct()
        if (cleaned.isEmpty()) {
            _uiState.update { it.copy(message = "剪贴板中没有有效的 KEEP 规则") }
            return
        }
        var addedCount = 0
        updateConfig { cfg ->
            val toAdd = cleaned.filterNot { it in cfg.standbyRules }
            addedCount = toAdd.size
            if (toAdd.isEmpty()) cfg else cfg.copy(standbyRules = cfg.standbyRules + toAdd)
        }
        _uiState.update { it.copy(message = "已导入 $addedCount 条乖巧保留规则") }
    }

    // --- Smart Standby ---
    fun applySmartStandbyNow() {
        val ctx = getApplication<Application>()
        runBackendAction(
            loadingHint = "正在应用乖巧模式...",
            lspAction = {
                val cfg = _uiState.value.config
                val count = SystemRpcClient.applySmartStandbyNow(ctx, cfg.smartStandbyPkgs) ?: 0
                "已将 $count 个应用置为乖巧闲置"
            },
            rootAction = {
                val cfg = _uiState.value.config
                val count = RootAdvancedController.applySmartStandbyNow(cfg.smartStandbyPkgs, cfg)
                "已将 $count 个应用置为乖巧闲置"
            }
        )
    }

    // --- WakeLock & Alarm Blocker ---
    fun toggleBlockedWakeLock(key: String) {
        updateConfig { cfg ->
            val next = if (key in cfg.blockedWakelocks) cfg.blockedWakelocks - key else cfg.blockedWakelocks + key
            cfg.copy(blockedWakelocks = next)
        }
    }

    fun toggleBlockedAlarm(key: String) {
        updateConfig { cfg ->
            val next = if (key in cfg.blockedAlarms) cfg.blockedAlarms - key else cfg.blockedAlarms + key
            cfg.copy(blockedAlarms = next, alarmBlockerEnabled = cfg.alarmBlockerEnabled || next.isNotEmpty())
        }
    }

    // --- Launch Other App ---
    fun setLaunchOtherAppRule(target: UserPkg, mode: LaunchOtherAppMode, allowedTargets: Set<String>? = null) {
        updateConfig { cfg ->
            val next = cfg.launchOtherAppRules.toMutableMap()
            if (mode == LaunchOtherAppMode.ALLOW) {
                next.remove(target)
            } else {
                val kept = allowedTargets ?: cfg.launchOtherAppRules[target]?.allowedTargets ?: emptySet()
                next[target] = LaunchOtherAppRule(mode, kept)
            }
            cfg.copy(launchOtherAppRules = next)
        }
    }

    // --- Shortcut Cleaner ---
    fun toggleHiddenShortcut(key: String) {
        updateConfig { cfg ->
            val next = if (key in cfg.hiddenShortcuts) cfg.hiddenShortcuts - key else cfg.hiddenShortcuts + key
            cfg.copy(hiddenShortcuts = next)
        }
    }

    // --- Dual Apps ---
    fun createCloneUser() {
        val ctx = getApplication<Application>()
        runBackendAction(
            loadingHint = "正在创建双开空间...",
            lspAction = {
                val res = SystemRpcClient.createCloneUser(ctx, "NoctisDual")
                if (res != null && res.first) "双开空间已创建：${res.second}" else "创建失败：${res?.second ?: "系统未响应"}"
            },
            rootAction = {
                val res = RootAdvancedController.createCloneUser("NoctisDual")
                if (res.isSuccess) "双开空间已创建：${res.stdout}" else "创建失败：${res.stderr.ifBlank { res.stdout }}"
            }
        )
    }

    fun cloneAppToUser(packageName: String, cloneUserId: Int) {
        val ctx = getApplication<Application>()
        runBackendAction(
            loadingHint = "正在双开 $packageName 到用户 $cloneUserId...",
            lspAction = {
                val ok = SystemRpcClient.cloneAppToUser(ctx, packageName, cloneUserId) == true
                if (ok) "已双开 $packageName 到用户 $cloneUserId" else "双开失败"
            },
            rootAction = {
                val res = RootAdvancedController.cloneAppToUser(packageName, cloneUserId)
                if (res.isSuccess) "已双开 $packageName 到用户 $cloneUserId" else "双开失败：${res.stderr.ifBlank { res.stdout }}"
            }
        )
    }

    fun removeClonedApp(packageName: String, cloneUserId: Int) {
        val ctx = getApplication<Application>()
        runBackendAction(
            loadingHint = "正在移除双开应用 $packageName...",
            lspAction = {
                val ok = SystemRpcClient.removeClonedApp(ctx, packageName, cloneUserId) == true
                if (ok) "已从用户 $cloneUserId 移除 $packageName" else "移除失败"
            },
            rootAction = {
                val res = RootAdvancedController.removeClonedApp(packageName, cloneUserId)
                if (res.isSuccess) "已从用户 $cloneUserId 移除 $packageName" else "移除失败：${res.stderr.ifBlank { res.stdout }}"
            }
        )
    }

    // --- Standard Freeze / ForceStop / Shortcuts / Legacy Migration ---
    fun freezeSingle(app: ManagedAppInfo) {
        val ctx = getApplication<Application>()
        runBackendAction(
            loadingHint = "正在冻结 ${app.label}...",
            lspAction = {
                val ok = SystemRpcClient.freezePackage(ctx, app.userPkg, _uiState.value.config.freezeMethod) == true
                if (ok) "已冻结 ${app.label}" else "冻结 ${app.label} 失败"
            },
            rootAction = {
                val res = RootAppController.freezePackage(app.userPkg, _uiState.value.config.freezeMethod)
                if (res.isSuccess) "已冻结 ${app.label}" else "冻结失败: ${res.stderr.ifBlank { res.stdout }}"
            }
        )
    }

    fun unfreezeSingle(app: ManagedAppInfo) {
        val ctx = getApplication<Application>()
        runBackendAction(
            loadingHint = "正在解冻 ${app.label}...",
            lspAction = {
                val ok = SystemRpcClient.unfreezePackage(ctx, app.userPkg) == true
                if (ok) "已解冻 ${app.label}" else "解冻 ${app.label} 失败"
            },
            rootAction = {
                val res = RootAppController.unfreezePackage(app.userPkg)
                if (res.isSuccess) "已解冻 ${app.label}" else "解冻失败: ${res.stderr.ifBlank { res.stdout }}"
            }
        )
    }

    fun launchApp(app: ManagedAppInfo) {
        val st = _uiState.value
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val ok = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    SystemRpcClient.unfreezeAndLaunch(ctx, app.userPkg) == true
                } else {
                    RootAppController.unfreezeAndLaunch(ctx, app.userPkg)
                }
            }
            refreshAppsQuietly()
            _uiState.update { it.copy(busy = false, message = if (ok) "已启动 ${app.label}" else "启动 ${app.label} 失败") }
        }
    }

    fun forceStopSingle(app: ManagedAppInfo) {
        val ctx = getApplication<Application>()
        runBackendAction(
            loadingHint = "正在强停 ${app.label}...",
            lspAction = {
                val ok = SystemRpcClient.forceStop(ctx, app.userPkg) == true
                if (ok) "已强停 ${app.label}" else "强停 ${app.label} 失败"
            },
            rootAction = {
                val res = RootAppController.forceStop(app.userPkg)
                if (res.isSuccess) "已强停 ${app.label}" else "强停失败: ${res.stderr}"
            }
        )
    }

    fun whitelistBattery(app: ManagedAppInfo) {
        val ctx = getApplication<Application>()
        runBackendAction(
            loadingHint = "设置电池优化白名单...",
            lspAction = {
                val ok = SystemRpcClient.whitelistBatteryOptimization(ctx, app.userPkg.packageName) == true
                if (ok) "已将 ${app.label} 加入系统电池白名单" else "操作失败"
            },
            rootAction = {
                val res = RootAppController.whitelistBatteryOptimization(app.userPkg.packageName)
                if (res.isSuccess) "已将 ${app.label} 加入系统电池白名单" else "操作失败: ${res.stderr}"
            }
        )
    }

    fun freezeAllSmartFreeze() {
        val ctx = getApplication<Application>()
        runBackendAction(
            loadingHint = "正在冻结已激活应用...",
            lspAction = {
                val cfg = _uiState.value.config
                val res = SystemRpcClient.freezeActiveOnly(ctx, targets = null, method = cfg.freezeMethod)
                if (res != null) {
                    if (res.frozenCount > 0) {
                        "已冻结 ${res.frozenCount} 个已激活应用（跳过 ${res.skippedAlreadyFrozen} 个已冻结）"
                    } else {
                        "当前无已激活应用（${res.totalCandidates} 个均已处于冻结状态）"
                    }
                } else {
                    "冻结操作失败"
                }
            },
            rootAction = {
                val cfg = _uiState.value.config
                val audioPkgs = if (cfg.smartFreezeSkipAudio) {
                    RootAdvancedController.collectAudioFocusPackages().map { UserPkg(0, it) }.toSet()
                } else emptySet()
                val targets = PolicyEngine.packagesToFreezeOnScreenOff(
                    cfg.copy(smartFreezeScreenOffEnabled = true),
                    foreground = null,
                    audioFocusPkgs = audioPkgs
                )
                val res = RootAppController.freezeActiveOnly(targets, cfg.freezeMethod, ctx)
                if (res.frozenCount > 0) {
                    "已冻结 ${res.frozenCount} 个已激活应用（跳过 ${res.skippedAlreadyFrozen} 个已冻结）"
                } else {
                    "当前无已激活应用（${res.totalCandidates} 个均已处于冻结状态）"
                }
            }
        )
    }

    fun unfreezeAllSmartFreeze() {
        val ctx = getApplication<Application>()
        runBackendAction(
            loadingHint = "批量解冻中...",
            lspAction = {
                val targets = _uiState.value.config.smartFreezePkgs
                val count = SystemRpcClient.unfreezeAll(ctx, targets) ?: 0
                if (count > 0) "已解冻 $count 个冻结应用" else "当前无处于冻结状态的应用"
            },
            rootAction = {
                val targets = _uiState.value.config.smartFreezePkgs
                val count = RootAppController.unfreezeAll(targets)
                if (count > 0) "已解冻 $count 个冻结应用" else "当前无处于冻结状态的应用"
            }
        )
    }

    /**
     * Switches FreezeMethod (SUSPEND <-> DISABLE) with optional restore/migration of currently frozen apps
     * and optional silent cleanup of installed Noctis Proxy Apps (io.github.noctis.proxy.*).
     */
    fun switchFreezeMethod(
        newMethod: FreezeMethod,
        action: FreezeModeSwitchAction,
        cleanupProxyApps: Boolean = false,
        onFallbackIntent: (Intent) -> Unit = {}
    ) {
        val st = _uiState.value
        val oldMethod = st.config.freezeMethod
        val modeLabel = if (newMethod == FreezeMethod.SUSPEND) {
            if (st.config.suspendKeepIconColorEnabled) "挂起（彩色图标）" else "挂起（暗色图标）"
        } else {
            "停用（隐藏图标）"
        }
        if ((action == FreezeModeSwitchAction.SWITCH_ONLY || !st.hasBackend) && !cleanupProxyApps) {
            updateConfig { it.copy(freezeMethod = newMethod) }
            _uiState.update { it.copy(message = "已切换冻结方式为：$modeLabel") }
            return
        }

        val ctx = getApplication<Application>()
        val cfg = st.config
        val managed = cfg.effectiveEnableOnLaunchPkgs()
        val frozenTargets = if (action == FreezeModeSwitchAction.SWITCH_ONLY || !st.hasBackend) {
            emptyList()
        } else {
            st.apps
                .filter { app ->
                    val matchesOld = if (oldMethod == FreezeMethod.SUSPEND) app.isSuspended else app.isDisabled
                    app.isFrozen && (app.userPkg in managed || (!app.isSystem && matchesOld))
                }
                .map { it.userPkg }
                .distinct()
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    busy = true,
                    message = when {
                        action == FreezeModeSwitchAction.MIGRATE_TO_NEW_MODE && cleanupProxyApps ->
                            "正在迁移冻结状态并清理旧代理应用..."
                        action == FreezeModeSwitchAction.MIGRATE_TO_NEW_MODE ->
                            "正在将 ${frozenTargets.size} 个已冻结应用迁移到$modeLabel..."
                        cleanupProxyApps && frozenTargets.isNotEmpty() ->
                            "正在恢复已冻结应用并静默清理代理应用..."
                        cleanupProxyApps ->
                            "正在静默清理代理应用并切换模式..."
                        else ->
                            "正在恢复 ${frozenTargets.size} 个已冻结应用并切换模式..."
                    }
                )
            }
            var firstFallback: Intent? = null
            var removedProxies = 0
            var totalProxies = 0
            val (unfrozenCount, migratedCount) = withContext(Dispatchers.IO) {
                val unfrozen = if (frozenTargets.isNotEmpty() && st.hasBackend) {
                    if (st.lspEngineActive) {
                        SystemRpcClient.unfreezeAll(ctx, frozenTargets) ?: 0
                    } else {
                        RootAppController.unfreezeAll(frozenTargets)
                    }
                } else 0

                val nextCfg = _uiState.value.config.copy(
                    freezeMethod = newMethod,
                    updatedAtMs = System.currentTimeMillis()
                )
                repo.save(nextCfg, mirrorToSystemViaRoot = st.rootAvailable)
                _uiState.update { it.copy(config = nextCfg) }

                var migrated = 0
                if (action == FreezeModeSwitchAction.MIGRATE_TO_NEW_MODE && frozenTargets.isNotEmpty() && st.hasBackend) {
                    for (t in frozenTargets) {
                        val ok = if (st.lspEngineActive) {
                            SystemRpcClient.freezePackage(ctx, t, newMethod) == true
                        } else {
                            RootAppController.freezePackage(t, newMethod).isSuccess
                        }
                        if (ok) migrated++
                    }
                }

                if (cleanupProxyApps) {
                    val liveProxies = ProxyAppManager.listInstalledProxyApps(ctx)
                    totalProxies = liveProxies.size
                    for (proxy in liveProxies) {
                        val (ok, fallback) = ProxyAppManager.uninstallProxyApp(
                            ctx,
                            proxy.proxyPackageName,
                            rootFallback = st.rootAvailable
                        )
                        if (ok) {
                            removedProxies++
                        } else if (fallback != null && firstFallback == null) {
                            firstFallback = fallback
                        }
                    }
                }

                unfrozen to migrated
            }
            val updatedProxies = withContext(Dispatchers.IO) { ProxyAppManager.listInstalledProxyApps(ctx) }
            refreshAppsQuietly()
            val proxyPart = when {
                !cleanupProxyApps || totalProxies == 0 -> ""
                removedProxies == totalProxies -> "，已清理全部 $removedProxies 个代理应用"
                else -> "，已静默清理 $removedProxies/$totalProxies 个代理应用"
            }
            val msg = when (action) {
                FreezeModeSwitchAction.UNFREEZE_AND_SWITCH ->
                    if (unfrozenCount > 0) "已恢复 $unfrozenCount 个应用$proxyPart，冻结方式已切换为$modeLabel"
                    else "冻结方式已切换为$modeLabel$proxyPart"
                FreezeModeSwitchAction.MIGRATE_TO_NEW_MODE ->
                    "已切换为$modeLabel，迁移 $migratedCount/${frozenTargets.size} 个冻结应用$proxyPart"
                FreezeModeSwitchAction.SWITCH_ONLY ->
                    "已切换冻结方式为：$modeLabel$proxyPart"
            }
            _uiState.update {
                it.copy(
                    busy = false,
                    installedProxyApps = updatedProxies,
                    message = msg
                )
            }
            firstFallback?.let(onFallbackIntent)
        }
    }

    /**
     * One-tap pre-uninstall safety restore:
     * Unfreezes frozen apps, resets sensor/protection/virtual-gallery/applock hooks,
     * optionally removes proxy launcher APKs and NoctisShare temporary mirrors, and
     * optionally opens Android's system uninstall dialog for Noctis.
     */
    fun restoreAllBeforeUninstall(
        includeAllFrozenUserApps: Boolean,
        uninstallProxies: Boolean,
        clearVirtualGalleryShares: Boolean,
        launchSystemUninstallAfter: Boolean
    ) {
        val ctx = getApplication<Application>()
        val st = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = "正在执行卸载前安全恢复...") }
            val summary = withContext(Dispatchers.IO) {
                // 1. Stop LAN server if running
                LanConfigForegroundService.stopService(ctx)

                // 2. Collect all apps to restore (managed + optional all frozen third-party apps)
                val cfg = _uiState.value.config
                val targets = linkedSetOf<UserPkg>().apply {
                    addAll(cfg.effectiveEnableOnLaunchPkgs())
                    if (includeAllFrozenUserApps) {
                        st.apps.filter { !it.isSystem && it.isFrozen }.forEach { add(it.userPkg) }
                    }
                }
                val unfrozenCount = if (targets.isNotEmpty() && st.hasBackend) {
                    if (st.lspEngineActive) {
                        SystemRpcClient.unfreezeAll(ctx, targets) ?: 0
                    } else {
                        RootAppController.unfreezeAll(targets)
                    }
                } else 0

                // 3. Reset sensor UID restrictions on Root fallback too
                if (!st.lspEngineActive && st.rootAvailable) {
                    cfg.sensorOffPkgSet().forEach { t ->
                        runCatching { RootAdvancedController.setSensorUidState(t, idle = false) }
                    }
                }

                // 4. Clean temporary virtual gallery mirrors (never touches original photos)
                if (clearVirtualGalleryShares) {
                    runCatching { VirtualGalleryMediaHelper.purgeAllOwnedMirrorsInVirtualAlbum(ctx) }
                }

                // 5. Disable active intercept/lock/protection hooks & sync immediately to system_server
                val safeCfg = cfg.copy(
                    smartFreezeScreenOffEnabled = false,
                    smartFreezeOnTaskRemovedEnabled = false,
                    bgRestrictScreenOffEnabled = false,
                    cleanOnTaskRemovedEnabled = false,
                    startBlockerEnabled = false,
                    smartStandbyEnabled = false,
                    appLockEnabled = false,
                    taskBlurEnabled = false,
                    opsReminderEnabled = false,
                    sensorOffEnabled = false,
                    globalSensorOff = false,
                    sensorOffModes = emptyMap(),
                    preventUninstallPkgs = emptySet(),
                    preventClearDataPkgs = emptySet(),
                    preventUpdatePkgs = emptySet(),
                    privacyCheatEnabled = false,
                    trampolineEnabled = false,
                    profileEnabled = false,
                    wakelockBlockerEnabled = false,
                    alarmBlockerEnabled = false,
                    launchOtherAppEnabled = false,
                    shortcutCleanerEnabled = false,
                    virtualGalleryEnabled = false,
                    virtualGalleryTempItems = if (clearVirtualGalleryShares) emptyList() else cfg.virtualGalleryTempItems,
                    imRelayEnabled = false,
                    memAutoTrimOnScreenOff = false,
                    memAutoCleanChildOnScreenOff = false,
                    trafficOverlay = cfg.trafficOverlay.copy(enabled = false),
                    updatedAtMs = System.currentTimeMillis()
                )
                repo.save(safeCfg, mirrorToSystemViaRoot = st.rootAvailable)
                _uiState.update { it.copy(config = safeCfg) }

                // 6. Optional uninstall of Noctis-created proxy launcher apps
                var removedProxies = 0
                if (uninstallProxies && st.installedProxyApps.isNotEmpty() && st.hasBackend) {
                    for (proxy in st.installedProxyApps) {
                        val ok = if (st.lspEngineActive) {
                            SystemRpcClient.uninstallProxyApk(ctx, proxy.proxyPackageName) == true
                        } else {
                            RootShell.exec("pm uninstall ${RootShell.quoteArg(proxy.proxyPackageName)}", timeoutSeconds = 12).isSuccess
                        }
                        if (ok) removedProxies++
                    }
                }

                buildString {
                    append("安全恢复完成：已恢复 $unfrozenCount 个应用、重置保护与传感器")
                    if (removedProxies > 0) append("、卸载 $removedProxies 个代理图标")
                    if (clearVirtualGalleryShares) append("、已清临时相册映射")
                }
            }
            refreshAppsQuietly()
            _uiState.update { it.copy(busy = false, message = summary) }

            if (launchSystemUninstallAfter) {
                runCatching {
                    val uninstallIntent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${ctx.packageName}")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    ctx.startActivity(uninstallIntent)
                }
            }
        }
    }

    fun forceStopAllRestricted() {
        val ctx = getApplication<Application>()
        runBackendAction(
            loadingHint = "清理受限后台中...",
            lspAction = {
                val cfg = _uiState.value.config
                val targets = PolicyEngine.packagesToForceStopOnScreenOff(cfg.copy(bgRestrictScreenOffEnabled = true), null, null, emptySet())
                val count = SystemRpcClient.forceStopAll(ctx, targets) ?: 0
                "已强停 $count 个后台受限应用"
            },
            rootAction = {
                val cfg = _uiState.value.config
                val targets = PolicyEngine.packagesToForceStopOnScreenOff(cfg.copy(bgRestrictScreenOffEnabled = true), null, null, emptySet())
                val count = RootAppController.forceStopAll(targets)
                "已强停 $count 个后台受限应用"
            }
        )
    }

    fun pinAppShortcut(app: ManagedAppInfo) {
        val ok = ShortcutHelper.pinFrozenAppShortcut(getApplication(), app.userPkg, app.label)
        _uiState.update { it.copy(message = if (ok) "已请求创建 ${app.label} 桌面快捷方式" else "当前桌面不支持固定快捷方式") }
    }

    fun pinDrawerShortcut() {
        val ok = ShortcutHelper.pinFreezeDrawerShortcut(getApplication())
        _uiState.update { it.copy(message = if (ok) "已请求固定「冻结抽屉」到桌面" else "当前桌面不支持固定快捷方式") }
    }

    fun pinFreezeAllShortcut() {
        val ok = ShortcutHelper.pinFreezeAllShortcut(getApplication())
        _uiState.update { it.copy(message = if (ok) "已请求固定「一键冻结」到桌面" else "当前桌面不支持固定快捷方式") }
    }

    fun pinOneKeyBoostShortcut() {
        val ok = ShortcutHelper.pinOneKeyBoostShortcut(getApplication())
        _uiState.update { it.copy(message = if (ok) "已请求固定「一键加速」到桌面" else "当前桌面不支持固定快捷方式") }
    }

    fun pinVirtualGalleryShortcut() {
        val ok = ShortcutHelper.pinVirtualGalleryShortcut(getApplication())
        _uiState.update { it.copy(message = if (ok) "已请求固定「虚拟相册」快捷方式到桌面" else "当前桌面不支持固定快捷方式") }
    }

    // --- Standalone Proxy Apps (独立代理应用) ---
    fun createProxyApp(
        target: UserPkg,
        displayLabel: String,
        badgePosition: ProxyBadgePosition = ProxyBadgePosition.BOTTOM_RIGHT,
        onFallbackIntent: (Intent) -> Unit = {}
    ) {
        val ctx = getApplication<Application>()
        val rootFallback = _uiState.value.rootAvailable
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = "正在生成并安装「$displayLabel」代理应用...") }
            val res = withContext(Dispatchers.IO) {
                ProxyAppManager.createAndInstallProxyApp(
                    context = ctx,
                    target = target,
                    displayLabel = displayLabel,
                    badgePosition = badgePosition,
                    rootFallback = rootFallback
                )
            }
            val updatedProxies = withContext(Dispatchers.IO) { ProxyAppManager.listInstalledProxyApps(ctx) }
            if (res.installedSilently) {
                _uiState.update {
                    it.copy(
                        busy = false,
                        installedProxyApps = updatedProxies,
                        message = "已创建独立代理应用「$displayLabel」（桌面与应用抽屉均已可见）"
                    )
                }
            } else if (res.fallbackInstallIntent != null) {
                _uiState.update {
                    it.copy(
                        busy = false,
                        installedProxyApps = updatedProxies,
                        message = "请在系统弹窗中确认安装代理应用「$displayLabel」"
                    )
                }
                onFallbackIntent(res.fallbackInstallIntent)
            } else {
                _uiState.update {
                    it.copy(busy = false, message = "创建代理应用失败：${res.error.ifBlank { "未知错误" }}")
                }
            }
        }
    }

    fun createProxyAppsBatch(
        items: List<Pair<UserPkg, String>>,
        badgePosition: ProxyBadgePosition = ProxyBadgePosition.BOTTOM_RIGHT,
        onFallbackIntent: (Intent) -> Unit = {}
    ) {
        if (items.isEmpty()) return
        val ctx = getApplication<Application>()
        val rootFallback = _uiState.value.rootAvailable
        viewModelScope.launch {
            var okCount = 0
            var failCount = 0
            var firstFallback: Intent? = null
            var lastError = ""
            items.forEachIndexed { idx, (target, displayLabel) ->
                _uiState.update {
                    it.copy(busy = true, message = "正在批量静默安装 (${idx + 1}/${items.size})：$displayLabel")
                }
                val res = withContext(Dispatchers.IO) {
                    ProxyAppManager.createAndInstallProxyApp(
                        context = ctx,
                        target = target,
                        displayLabel = displayLabel,
                        badgePosition = badgePosition,
                        rootFallback = rootFallback
                    )
                }
                if (res.installedSilently) {
                    okCount++
                } else if (res.fallbackInstallIntent != null) {
                    if (firstFallback == null) firstFallback = res.fallbackInstallIntent
                    if (res.error.isNotBlank()) lastError = res.error
                } else {
                    failCount++
                    if (res.error.isNotBlank()) lastError = res.error
                }
            }
            val updatedProxies = withContext(Dispatchers.IO) { ProxyAppManager.listInstalledProxyApps(ctx) }
            val summary = buildString {
                append("批量安装完成：静默成功 $okCount 个")
                if (failCount > 0) append("，失败 $failCount 个")
                if (firstFallback != null) {
                    append("（部分需手动确认")
                    if (lastError.isNotBlank()) append("：$lastError")
                    append("）")
                }
            }
            _uiState.update {
                it.copy(
                    busy = false,
                    installedProxyApps = updatedProxies,
                    message = summary
                )
            }
            firstFallback?.let(onFallbackIntent)
        }
    }

    fun uninstallProxyApp(
        proxyPackageName: String,
        label: String,
        onFallbackIntent: (Intent) -> Unit = {}
    ) {
        val ctx = getApplication<Application>()
        val rootFallback = _uiState.value.rootAvailable
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = "正在卸载代理应用「$label」...") }
            val (silentOk, fallbackIntent) = withContext(Dispatchers.IO) {
                ProxyAppManager.uninstallProxyApp(ctx, proxyPackageName, rootFallback)
            }
            val updatedProxies = withContext(Dispatchers.IO) { ProxyAppManager.listInstalledProxyApps(ctx) }
            if (silentOk) {
                _uiState.update {
                    it.copy(
                        busy = false,
                        installedProxyApps = updatedProxies,
                        message = "已卸载代理应用「$label」"
                    )
                }
            } else if (fallbackIntent != null) {
                _uiState.update { it.copy(busy = false, installedProxyApps = updatedProxies) }
                onFallbackIntent(fallbackIntent)
            } else {
                _uiState.update { it.copy(busy = false, message = "卸载代理应用失败") }
            }
        }
    }

    /** Silently uninstalls ALL installed Noctis Proxy Apps (io.github.noctis.proxy.*) in one batch. */
    fun uninstallAllProxyApps(onFallbackIntent: (Intent) -> Unit = {}) {
        val ctx = getApplication<Application>()
        val rootFallback = _uiState.value.rootAvailable
        viewModelScope.launch {
            val liveProxies = withContext(Dispatchers.IO) { ProxyAppManager.listInstalledProxyApps(ctx) }
            if (liveProxies.isEmpty()) {
                _uiState.update { it.copy(installedProxyApps = emptyList(), message = "当前没有已安装的代理应用") }
                return@launch
            }
            _uiState.update { it.copy(busy = true, message = "正在一键静默清理 ${liveProxies.size} 个代理应用...") }
            var removed = 0
            var firstFallback: Intent? = null
            withContext(Dispatchers.IO) {
                for (proxy in liveProxies) {
                    val (ok, fallback) = ProxyAppManager.uninstallProxyApp(ctx, proxy.proxyPackageName, rootFallback)
                    if (ok) {
                        removed++
                    } else if (fallback != null && firstFallback == null) {
                        firstFallback = fallback
                    }
                }
            }
            val remaining = withContext(Dispatchers.IO) { ProxyAppManager.listInstalledProxyApps(ctx) }
            val msg = when {
                remaining.isEmpty() -> "已全部清理 $removed 个独立代理应用"
                firstFallback != null -> "已静默清理 $removed/${liveProxies.size} 个代理应用，其余需系统确认卸载"
                else -> "已清理 $removed/${liveProxies.size} 个代理应用（剩余 ${remaining.size} 个）"
            }
            _uiState.update {
                it.copy(
                    busy = false,
                    installedProxyApps = remaining,
                    message = msg
                )
            }
            firstFallback?.let(onFallbackIntent)
        }
    }

    fun scanLegacyConfig() {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val result = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    SystemRpcClient.scanLegacyConfig(ctx)
                } else {
                    LegacyConfigImporter.scanFromDevice()
                }
            }
            _uiState.update {
                if (result != null) it.copy(busy = false, legacyImportPreview = result)
                else it.copy(busy = false, message = "未检测到可迁移的旧配置目录")
            }
        }
    }

    fun confirmImportLegacyConfig() {
        val preview = _uiState.value.legacyImportPreview ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, legacyImportPreview = null) }
            val merged = preview.mergeInto(_uiState.value.config)
            val saved = withContext(Dispatchers.IO) { repo.save(merged, mirrorToSystemViaRoot = _uiState.value.rootAvailable) }
            _uiState.update {
                it.copy(
                    busy = false,
                    config = saved.config,
                    message = "已无损导入旧配置：冻结 ${preview.smartFreezePkgs.size} / 后台 ${preview.bgRestrictPkgs.size} / 常驻 ${preview.residentPkgs.size} / 隐私提醒 ${preview.remindingOpCodes.size}"
                )
            }
        }
    }

    fun openUpdateDialog() {
        if (_uiState.value.updateInfo != null) {
            _uiState.update { it.copy(showUpdateDialog = true) }
        }
    }

    fun dismissUpdateDialog() {
        val stage = _uiState.value.updateProgress.stage
        if (stage == UpdateStage.VERIFYING || stage == UpdateStage.INSTALLING) return
        if (stage == UpdateStage.DOWNLOADING) {
            updateInstallJob?.cancel()
            updateInstallJob = null
        }
        _uiState.update { it.copy(showUpdateDialog = false, updateProgress = UpdateInstallProgress()) }
    }

    fun cancelInAppUpdate() {
        updateInstallJob?.cancel()
        updateInstallJob = null
        _uiState.update {
            it.copy(
                updateProgress = UpdateInstallProgress(),
                message = "已取消更新下载"
            )
        }
    }

    fun startInAppUpdate(onFallbackIntent: (Intent) -> Unit) {
        val st = _uiState.value
        if (st.updateProgress.isRunning) return
        val upd = st.updateInfo ?: return
        if (upd.apkDownloadUrl.isBlank()) {
            _uiState.update {
                it.copy(
                    updateProgress = UpdateInstallProgress(
                        stage = UpdateStage.ERROR,
                        errorMessage = "未解析到有效 APK 下载地址，请使用浏览器打开 Releases 页下载。"
                    )
                )
            }
            return
        }

        val ctx = getApplication<Application>()
        updateInstallJob?.cancel()
        updateInstallJob = viewModelScope.launch {
            try {
                val apkFile = UpdateChecker.updateApkFile(ctx, upd.latestVersion)
                _uiState.update {
                    it.copy(
                        updateProgress = UpdateInstallProgress(
                            stage = UpdateStage.DOWNLOADING,
                            downloadedBytes = 0L,
                            totalBytes = upd.apkSizeBytes,
                            statusText = "正在连接 GitHub 下载 ${upd.tagName}..."
                        )
                    )
                }

                val dlResult = UpdateChecker.downloadApkWithVerification(
                    apkUrl = upd.apkDownloadUrl,
                    sha256Url = upd.sha256DownloadUrl,
                    targetFile = apkFile,
                    expectedSizeBytes = upd.apkSizeBytes,
                    userAgentVersion = BuildConfig.VERSION_NAME
                ) { downloaded, total ->
                    _uiState.update { cur ->
                        cur.copy(
                            updateProgress = cur.updateProgress.copy(
                                stage = UpdateStage.DOWNLOADING,
                                downloadedBytes = downloaded,
                                totalBytes = total,
                                statusText = if (total > 0L) {
                                    "正在下载 ${upd.tagName}..."
                                } else {
                                    "正在下载 ${upd.tagName}（已接收 %.1f MB）...".format(downloaded / (1024.0 * 1024.0))
                                }
                            )
                        )
                    }
                }

                val downloaded = dlResult.getOrElse { err ->
                    _uiState.update {
                        it.copy(
                            updateProgress = UpdateInstallProgress(
                                stage = UpdateStage.ERROR,
                                errorMessage = err.message ?: "下载安装包失败，请检查网络或代理"
                            )
                        )
                    }
                    return@launch
                }

                _uiState.update {
                    it.copy(
                        updateProgress = UpdateInstallProgress(
                            stage = UpdateStage.VERIFYING,
                            downloadedBytes = downloaded.file.length(),
                            totalBytes = downloaded.file.length(),
                            statusText = if (downloaded.sha256Verified) {
                                "SHA-256 校验通过，正在校验应用签名..."
                            } else {
                                "正在校验安装包完整性与应用签名..."
                            }
                        )
                    )
                }

                val (preflightOk, preflightDetail) = withContext(Dispatchers.IO) {
                    UpdateChecker.preflightVerifySelfUpdateApk(ctx, downloaded.file)
                }
                if (!preflightOk) {
                    _uiState.update {
                        it.copy(
                            updateProgress = UpdateInstallProgress(
                                stage = UpdateStage.ERROR,
                                errorMessage = preflightDetail
                            )
                        )
                    }
                    return@launch
                }

                // Tier 1: system_server Binder FD silent self-update
                var lspAttemptedButUnsupported = false
                if (_uiState.value.lspEngineActive || SystemRpcClient.isAvailable) {
                    _uiState.update {
                        it.copy(
                            updateProgress = UpdateInstallProgress(
                                stage = UpdateStage.INSTALLING,
                                downloadedBytes = downloaded.file.length(),
                                totalBytes = downloaded.file.length(),
                                statusText = "正在静默安装更新，完成后自动重启 Noctis..."
                            )
                        )
                    }
                    val lspRes = withContext(Dispatchers.IO) {
                        SystemRpcClient.installSelfUpdate(ctx, downloaded.file, relaunch = true)
                    }
                    if (lspRes != null && lspRes.first) {
                        _uiState.update {
                            it.copy(
                                updateProgress = UpdateInstallProgress(
                                    stage = UpdateStage.INSTALLING,
                                    downloadedBytes = downloaded.file.length(),
                                    totalBytes = downloaded.file.length(),
                                    statusText = "静默安装完成，正在重启 Noctis..."
                                )
                            )
                        }
                        return@launch
                    } else if (lspRes == null || lspRes.second.contains("unknown cmd", ignoreCase = true)) {
                        // Older system_server module loaded before upgrading to self-update IPC -> fall through cleanly
                        lspAttemptedButUnsupported = true
                    } else {
                        _uiState.update {
                            it.copy(
                                updateProgress = UpdateInstallProgress(
                                    stage = UpdateStage.ERROR,
                                    errorMessage = formatSelfUpdateInstallError(lspRes.second)
                                )
                            )
                        }
                        return@launch
                    }
                }

                // Tier 2: Root silent self-update fallback (e.g. first upgrade before system_server loads new IPC)
                val canRoot = _uiState.value.rootAvailable || withContext(Dispatchers.IO) { RootShell.isRootAvailable() }
                if (canRoot) {
                    _uiState.update {
                        it.copy(
                            updateProgress = UpdateInstallProgress(
                                stage = UpdateStage.INSTALLING,
                                downloadedBytes = downloaded.file.length(),
                                totalBytes = downloaded.file.length(),
                                statusText = if (lspAttemptedButUnsupported) {
                                    "当前 system_server 为旧版模块，已切换备用通道静默安装..."
                                } else {
                                    "正在静默安装更新，完成后自动重启 Noctis..."
                                }
                            )
                        )
                    }
                    val quotedPath = RootShell.quoteArg(downloaded.file.absolutePath)
                    val apkSize = downloaded.file.length()
                    val rootRes = withContext(Dispatchers.IO) {
                        RootShell.exec(
                            "pm install -r -S $apkSize < $quotedPath && (sleep 1; am start -n io.github.noctis/.ui.MainActivity >/dev/null 2>&1 &)",
                            timeoutSeconds = 45
                        )
                    }
                    if (rootRes.isSuccess && rootRes.stdout.contains("Success", ignoreCase = true)) {
                        _uiState.update {
                            it.copy(
                                updateProgress = UpdateInstallProgress(
                                    stage = UpdateStage.INSTALLING,
                                    downloadedBytes = apkSize,
                                    totalBytes = apkSize,
                                    statusText = "静默安装完成，正在重启 Noctis..."
                                )
                            )
                        }
                        return@launch
                    }
                    val combinedErr = "${rootRes.stdout} ${rootRes.stderr}".trim()
                    if (combinedErr.contains("INSTALL_FAILED_", ignoreCase = true)) {
                        _uiState.update {
                            it.copy(
                                updateProgress = UpdateInstallProgress(
                                    stage = UpdateStage.ERROR,
                                    errorMessage = formatSelfUpdateInstallError(combinedErr)
                                )
                            )
                        }
                        return@launch
                    }
                }

                // Tier 3: Universal in-app installer fallback via FileProvider (stays on phone, no browser jump)
                val installIntent = UpdateChecker.buildFileProviderInstallIntent(ctx, downloaded.file)
                _uiState.update {
                    it.copy(
                        showUpdateDialog = false,
                        updateProgress = UpdateInstallProgress(),
                        message = if (lspAttemptedButUnsupported) {
                            "安装包已下载校验完成，请在系统弹窗确认更新（升级到本版后后续将自动支持静默更新）"
                        } else {
                            "安装包已下载并校验完成，请在系统安装界面确认更新"
                        }
                    )
                }
                onFallbackIntent(installIntent)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        updateProgress = UpdateInstallProgress(
                            stage = UpdateStage.ERROR,
                            errorMessage = t.message ?: "更新过程出现异常"
                        )
                    )
                }
            } finally {
                updateInstallJob = null
            }
        }
    }

    private fun formatSelfUpdateInstallError(raw: String): String = when {
        raw.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE", ignoreCase = true) ||
            raw.contains("SIGNATURES", ignoreCase = true) ->
            "签名不一致，无法覆盖安装。请先导出配置，卸载当前版本后重新安装一次正式版。"
        raw.contains("INSTALL_FAILED_VERSION_DOWNGRADE", ignoreCase = true) ->
            "目标安装包版本号低于当前版本，无法降级安装。"
        raw.contains("INSTALL_FAILED_INSUFFICIENT_STORAGE", ignoreCase = true) ->
            "手机剩余存储空间不足，清理空间后请重试。"
        raw.isBlank() -> "静默安装失败（未知原因）"
        else -> "静默安装失败：$raw"
    }

    fun checkForUpdates(silent: Boolean = false) {
        if (_uiState.value.checkingUpdate || _uiState.value.updateProgress.isRunning) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    checkingUpdate = true,
                    updateProgress = UpdateInstallProgress(),
                    message = if (silent) it.message else "正在检测 GitHub 最新版本..."
                )
            }
            val result = UpdateChecker.checkLatestRelease(BuildConfig.VERSION_NAME)
            result.onSuccess { info ->
                _uiState.update {
                    it.copy(
                        checkingUpdate = false,
                        updateInfo = info,
                        showUpdateDialog = if (silent) info.hasUpdate else true,
                        message = when {
                            info.hasUpdate -> "发现新版本 ${info.tagName}（当前 v${info.currentVersion}）"
                            !silent -> "当前已是最新版本（v${info.currentVersion}）"
                            else -> it.message
                        }
                    )
                }
            }.onFailure { err ->
                val curVer = UpdateChecker.normalizeVersion(BuildConfig.VERSION_NAME)
                val fallbackInfo = AppUpdateInfo(
                    currentVersion = curVer,
                    latestVersion = curVer,
                    tagName = "v$curVer",
                    releaseNotes = "自动检测失败（${err.message ?: "网络受限或触发限流"}），可直接前往 GitHub Releases 下载页面查看并下载最新版本。",
                    releaseUrl = UpdateChecker.RELEASES_PAGE_URL,
                    apkDownloadUrl = "",
                    apkSizeBytes = 0L,
                    hasUpdate = false,
                    errorMessage = err.message ?: "网络请求失败"
                )
                _uiState.update {
                    it.copy(
                        checkingUpdate = false,
                        updateInfo = fallbackInfo,
                        showUpdateDialog = !silent,
                        message = if (silent) it.message else "检测受限，已提供直达下载页入口"
                    )
                }
            }
        }
    }

    fun exportConfigJson(): String = ConfigCodec.encodeConfig(_uiState.value.config)

    @Volatile
    private var lastLocalTrafficEditMs: Long = 0L

    fun updateTrafficOverlay(transform: (TrafficOverlayConfig) -> TrafficOverlayConfig) {
        lastLocalTrafficEditMs = System.currentTimeMillis()
        updateConfig { cur -> cur.copy(trafficOverlay = transform(cur.trafficOverlay)) }
    }

    /**
     * Locks or unlocks the traffic overlay strictly at its CURRENT live position (including
     * any drag adjustments done directly on screen).
     */
    fun setTrafficOverlayLocked(locked: Boolean) {
        lastLocalTrafficEditMs = System.currentTimeMillis()
        val snap = _uiState.value.trafficSnapshot
        updateConfig { cur ->
            val curTo = cur.trafficOverlay
            val lockX = if (locked && snap != null && snap.livePosXDp >= 0) snap.livePosXDp else curTo.posXDp
            val lockY = if (locked && snap != null && snap.livePosYDp >= 0) snap.livePosYDp else curTo.posYDp
            cur.copy(
                trafficOverlay = curTo.copy(
                    touchThrough = locked,
                    posXDp = lockX,
                    posYDp = lockY
                )
            )
        }
    }

    fun refreshTrafficSnapshot() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val snap = withContext(Dispatchers.IO) {
                SystemRpcClient.readTrafficSnapshot(ctx)
            }
            if (snap != null) {
                val recentlyEdited = (System.currentTimeMillis() - lastLocalTrafficEditMs) < 3000L
                _uiState.update { st ->
                    val syncedCfg = if (!recentlyEdited &&
                        snap.livePosXDp >= 0 &&
                        snap.livePosYDp >= 0 &&
                        (st.config.trafficOverlay.posXDp != snap.livePosXDp || st.config.trafficOverlay.posYDp != snap.livePosYDp)
                    ) {
                        st.config.copy(
                            trafficOverlay = st.config.trafficOverlay.copy(
                                posXDp = snap.livePosXDp,
                                posYDp = snap.livePosYDp
                            )
                        )
                    } else {
                        st.config
                    }
                    st.copy(
                        config = syncedCfg,
                        trafficSnapshot = snap,
                        lspEngineActive = true
                    )
                }
            }
        }
    }

    fun loadTrafficHistory(
        range: TrafficHistoryRange,
        networkFilter: TrafficNetworkFilter,
        selectedBucketIndex: Int = -1,
        overrideStartMs: Long = 0L,
        overrideEndMs: Long = 0L
    ) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(loadingTrafficHistory = true) }
            val report = withContext(Dispatchers.IO) {
                SystemRpcClient.readTrafficHistory(
                    context = ctx,
                    range = range,
                    networkFilter = networkFilter,
                    selectedBucketIndex = selectedBucketIndex,
                    overrideStartMs = overrideStartMs,
                    overrideEndMs = overrideEndMs
                )
            }
            _uiState.update { st ->
                st.copy(
                    loadingTrafficHistory = false,
                    trafficHistory = report ?: TrafficHistoryReport(
                        range = range,
                        networkFilter = networkFilter,
                        selectedBucketIndex = selectedBucketIndex,
                        error = if (st.lspEngineActive) "系统服务暂未返回历史统计（更新后需重载一次模块）" else "系统服务未连接"
                    )
                )
            }
        }
    }

    private fun toggleIn(set: Set<UserPkg>, target: UserPkg): Set<UserPkg> =
        if (target in set) set - target else set + target

    private fun runBackendAction(
        loadingHint: String,
        lspAction: () -> String,
        rootAction: () -> String
    ) {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = loadingHint) }
            val msg = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) lspAction() else rootAction()
            }
            refreshAppsQuietly()
            _uiState.update { it.copy(busy = false, message = msg) }
        }
    }

    fun postMessage(text: String) {
        _uiState.update { it.copy(message = text) }
    }

    fun ensureLanServerInitialized() {
        LanConfigServer.init(getApplication()) { updatedCfg, notice ->
            _uiState.update { it.copy(config = updatedCfg, message = notice) }
            viewModelScope.launch { refreshAppsQuietly() }
        }
    }

    fun startLanServer() {
        ensureLanServerInitialized()
        val ctx = getApplication<Application>()
        runCatching {
            LanConfigForegroundService.startService(ctx)
        }.onFailure {
            // Fallback to direct in-process start if FGS is restricted
            LanConfigServer.start(ctx)
        }
    }

    fun stopLanServer() {
        LanConfigForegroundService.stopService(getApplication())
        _uiState.update { it.copy(message = "局域网配置服务已停止") }
    }

    fun rollbackLastLanConfig() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                LanConfigServer.rollbackLastRemoteConfig(ctx)
            }
            res.onSuccess { restored ->
                _uiState.update { it.copy(config = restored, message = "已撤销上次远程修改并恢复备份") }
                refreshAppsQuietly()
            }.onFailure { e ->
                _uiState.update { it.copy(message = e.message ?: "没有可撤销的备份") }
            }
        }
    }

    fun refreshBehaviorInsights() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(loadingInsights = true) }
            val (report, bytes) = withContext(Dispatchers.IO) {
                val cfg = _uiState.value.config
                val telemetryRepo = BehaviorTelemetryRepository(ctx)
                val delta = if (cfg.telemetryEnabled && (_uiState.value.lspEngineActive || SystemRpcClient.isAvailable)) {
                    SystemRpcClient.drainTelemetryDelta(ctx)
                } else null
                val store = if (delta != null) {
                    telemetryRepo.mergeDeltaAndPrune(delta, cfg.telemetryRetentionDays)
                } else {
                    telemetryRepo.pruneOnly(cfg.telemetryRetentionDays)
                }
                val apps = _uiState.value.apps.ifEmpty {
                    SystemRpcClient.loadManagedApps(ctx)
                        ?: RootAppController.loadManagedApps(ctx, _uiState.value.rootAvailable)
                }
                val usage = if (_uiState.value.lspEngineActive || SystemRpcClient.isAvailable) {
                    SystemRpcClient.loadRecentUsageStats(ctx) ?: emptyList()
                } else {
                    emptyList()
                }
                val built = BehaviorInsightsEngine.buildReport(
                    store = store,
                    config = cfg,
                    apps = apps,
                    recentUsage = usage,
                    retentionDays = cfg.telemetryRetentionDays
                )
                built to telemetryRepo.storageBytes()
            }
            _uiState.update {
                it.copy(
                    loadingInsights = false,
                    behaviorInsights = report,
                    behaviorStorageBytes = bytes
                )
            }
        }
    }

    fun setTelemetryRetentionDays(days: Int) {
        val safe = days.coerceIn(7, 180)
        updateConfig { it.copy(telemetryRetentionDays = safe) }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                BehaviorTelemetryRepository(ctx).pruneOnly(safe)
            }
            refreshBehaviorInsights()
            _uiState.update { it.copy(message = "习惯统计滚动留存已设为 $safe 天") }
        }
    }

    fun clearAllBehaviorInsights() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                BehaviorTelemetryRepository(ctx).clearAll()
                if (_uiState.value.lspEngineActive || SystemRpcClient.isAvailable) {
                    SystemRpcClient.drainTelemetryDelta(ctx, clearOnly = true)
                }
            }
            refreshBehaviorInsights()
            _uiState.update { it.copy(message = "已彻底清空全部本地行为统计记录") }
        }
    }

    fun adoptInsightHint(hint: BehaviorInsightHint) {
        val target = UserPkg(0, hint.packageName)
        val notice = when (hint.kind) {
            "UNFREEZE_FRICTION" -> {
                updateConfig { cfg ->
                    cfg.copy(
                        smartFreezePkgs = cfg.smartFreezePkgs - target,
                        smartStandbyEnabled = true,
                        smartStandbyPkgs = cfg.smartStandbyPkgs + target
                    )
                }
                "已将「${hint.label}」移出冻结并转入乖巧休眠"
            }
            "FREEZE_CANDIDATE" -> {
                updateConfig { cfg ->
                    cfg.copy(
                        smartFreezePkgs = cfg.smartFreezePkgs + target,
                        enableOnLaunchPkgs = cfg.enableOnLaunchPkgs + target
                    )
                }
                "已将「${hint.label}」加入智能冻结（挂起）"
            }
            "BG_ACTIVE" -> {
                updateConfig { cfg ->
                    cfg.copy(
                        bgRestrictPkgs = cfg.bgRestrictPkgs + target,
                        startBlockerEnabled = true,
                        startBlockPkgs = cfg.startBlockPkgs + target
                    )
                }
                "已将「${hint.label}」加入息屏强停与后台启动拦截"
            }
            "DEPENDENCY_HINT" -> {
                if (hint.secondaryPackage.isNotBlank()) {
                    val dep = UserPkg(0, hint.secondaryPackage)
                    updateConfig { cfg ->
                        val existing = cfg.freezeDependencies[target].orEmpty()
                        cfg.copy(freezeDependencies = cfg.freezeDependencies + (target to (existing + dep)))
                    }
                    "已添加冻结自动解冻依赖：${hint.label}"
                } else "依赖目标为空"
            }
            else -> "已采纳建议"
        }
        refreshBehaviorInsights()
        _uiState.update { it.copy(message = notice) }
    }

    fun dismissInsightHint(hint: BehaviorInsightHint) {
        updateConfig { cfg ->
            cfg.copy(insightDismissedKeys = cfg.insightDismissedKeys + hint.hintKey)
        }
        refreshBehaviorInsights()
        _uiState.update { it.copy(message = "已忽略该条建议") }
    }

    fun toggleInsightLockPackage(pkg: String) {
        val wasLocked = pkg in _uiState.value.config.insightLockedPkgs
        updateConfig { cfg ->
            val next = if (wasLocked) cfg.insightLockedPkgs - pkg else cfg.insightLockedPkgs + pkg
            cfg.copy(insightLockedPkgs = next)
        }
        refreshBehaviorInsights()
        _uiState.update {
            it.copy(message = if (wasLocked) "已解除该应用的策略锁定" else "已锁定策略：端侧与 AI 不再建议修改该应用")
        }
    }

    fun resetDismissedInsights() {
        updateConfig { cfg -> cfg.copy(insightDismissedKeys = emptySet()) }
        refreshBehaviorInsights()
        _uiState.update { it.copy(message = "已恢复所有被忽略的建议") }
    }

    /**
     * Lazily checks/requests Root permission on-demand without popping up a Superuser dialog
     * during normal app startup when LSPosed system_server IPC is already active.
     */
    private fun ensureRootAvailableOnDemand(): Boolean {
        if (_uiState.value.rootAvailable) return true
        val ok = RootShell.isRootAvailable()
        if (ok) {
            _uiState.update { it.copy(rootAvailable = true) }
        }
        return ok
    }

    fun refreshMemoryOptSnapshot() {
        val st = _uiState.value
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(loadingMemOpt = true) }
            val (snap, tuning) = withContext(Dispatchers.IO) {
                val s = if (st.lspEngineActive) {
                    SystemRpcClient.fetchMemoryOptSnapshot(ctx)
                } else if (st.rootAvailable) {
                    RootAdvancedController.fetchMemoryOptSnapshotRoot(st.config)
                } else {
                    null
                }
                val t = (if (st.lspEngineActive) SystemRpcClient.fetchSystemTuningSnapshot(ctx) else null)
                    ?: RootAdvancedController.readSystemTuningSnapshot(st.rootAvailable)
                s to t
            }
            _uiState.update {
                it.copy(
                    loadingMemOpt = false,
                    memOptSnapshot = snap ?: it.memOptSnapshot,
                    systemTuning = tuning
                )
            }
        }
        refreshArtStatuses()
    }

    fun refreshArtStatuses(extraPackages: Collection<String> = emptyList()) {
        val st = _uiState.value
        if (!st.hasBackend) return
        val pkgs = (st.apps.filter { it.userPkg.userId == 0 }.map { it.userPkg.packageName } +
            st.artSelectedPackages + extraPackages)
            .distinct()
            .filter { it.isNotBlank() }
        if (pkgs.isEmpty()) return
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(loadingArtStatuses = true) }
            val statuses = withContext(Dispatchers.IO) {
                var map = if (st.lspEngineActive) {
                    SystemRpcClient.fetchArtStatuses(ctx, pkgs)
                } else null
                if ((map == null || map.isEmpty()) && ensureRootAvailableOnDemand()) {
                    map = RootAdvancedController.probeArtStatusesRoot(pkgs)
                }
                map.orEmpty()
            }
            _uiState.update { cur ->
                cur.copy(
                    loadingArtStatuses = false,
                    artAppStatuses = if (statuses.isNotEmpty()) cur.artAppStatuses + statuses else cur.artAppStatuses
                )
            }
        }
    }

    fun applyZramTuningPreset(preset: ZramTuningPreset) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val (res, tuning) = withContext(Dispatchers.IO) {
                if (!ensureRootAvailableOnDemand()) {
                    return@withContext (false to "写入 /proc/sys/vm 内核参数需要 Root，请在 Magisk / KernelSU 中为 Noctis 授权后重试") to
                        (SystemRpcClient.fetchSystemTuningSnapshot(ctx) ?: _uiState.value.systemTuning)
                }
                val r = RootAdvancedController.applyZramTuningPresetRoot(preset)
                val t = RootAdvancedController.readSystemTuningSnapshot(true)
                r to t
            }
            _uiState.update {
                it.copy(
                    busy = false,
                    systemTuning = tuning,
                    message = res.second
                )
            }
        }
    }

    fun setCachedAppsFreezer(enabled: Boolean) {
        val st = _uiState.value
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val (res, tuning) = withContext(Dispatchers.IO) {
                var r = if (st.lspEngineActive) {
                    SystemRpcClient.setCachedAppsFreezer(ctx, enabled)
                } else null
                if (r?.first != true && ensureRootAvailableOnDemand()) {
                    r = RootAdvancedController.setCachedAppsFreezerRoot(enabled)
                }
                val finalRes = r ?: (false to "设置失败：请重启加载新版系统框架或为 Noctis 授权 Root")
                val t = (if (st.lspEngineActive) SystemRpcClient.fetchSystemTuningSnapshot(ctx) else null)
                    ?: RootAdvancedController.readSystemTuningSnapshot(_uiState.value.rootAvailable)
                finalRes to t
            }
            _uiState.update {
                it.copy(
                    busy = false,
                    systemTuning = tuning,
                    message = res.second
                )
            }
        }
    }

    fun runTrimCaches() {
        val st = _uiState.value
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = "正在安全回收全部应用缓存（不删数据）...") }
            val (res, tuning) = withContext(Dispatchers.IO) {
                var r = if (st.lspEngineActive) {
                    SystemRpcClient.runTrimCaches(ctx)
                } else null
                if (r?.ok != true && ensureRootAvailableOnDemand()) {
                    r = RootAdvancedController.runTrimCachesRoot()
                }
                val finalRes = r ?: StorageMaintenanceResult(
                    action = "trim-caches",
                    ok = false,
                    detail = "缓存回收失败：请重启加载新版系统框架或为 Noctis 授权 Root"
                )
                val t = (if (st.lspEngineActive) SystemRpcClient.fetchSystemTuningSnapshot(ctx) else null)
                    ?: RootAdvancedController.readSystemTuningSnapshot(_uiState.value.rootAvailable)
                finalRes to t
            }
            _uiState.update {
                it.copy(
                    busy = false,
                    systemTuning = tuning,
                    lastStorageMaintenance = res,
                    message = res.detail
                )
            }
        }
    }

    fun runFsTrim() {
        val st = _uiState.value
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = "正在执行闪存 TRIM 整理...") }
            val (res, tuning) = withContext(Dispatchers.IO) {
                var r = if (st.lspEngineActive) {
                    SystemRpcClient.runFsTrim(ctx)
                } else null
                if (r?.ok != true && ensureRootAvailableOnDemand()) {
                    r = RootAdvancedController.runFsTrimRoot()
                }
                val finalRes = r ?: StorageMaintenanceResult(
                    action = "fstrim",
                    ok = false,
                    detail = "闪存 TRIM 失败：请重启加载新版系统框架或为 Noctis 授权 Root"
                )
                val t = (if (st.lspEngineActive) SystemRpcClient.fetchSystemTuningSnapshot(ctx) else null)
                    ?: RootAdvancedController.readSystemTuningSnapshot(_uiState.value.rootAvailable)
                finalRes to t
            }
            _uiState.update {
                it.copy(
                    busy = false,
                    systemTuning = tuning,
                    lastStorageMaintenance = res,
                    message = res.detail
                )
            }
        }
    }

    fun runGentleMemoryTrim() {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = "正在执行温和内存瘦身（不杀后台）...") }
            val res = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    SystemRpcClient.runGentleMemoryTrim(ctx)
                } else if (st.rootAvailable) {
                    RootAdvancedController.runGentleMemoryTrimRoot(st.config)
                } else {
                    null
                }
            }
            val snap = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) SystemRpcClient.fetchMemoryOptSnapshot(ctx)
                else if (st.rootAvailable) RootAdvancedController.fetchMemoryOptSnapshotRoot(_uiState.value.config)
                else null
            }
            val msg = if (res != null) {
                buildString {
                    append("温和瘦身完成：整理 ${res.trimmedCount} 进程")
                    if (res.compactedCount > 0) append("，ZRAM 压缩 ${res.compactedCount} 进程")
                    append("，可用内存 +${res.freedMb} MB")
                }
            } else {
                "温和瘦身暂不可用（请重启设备以加载新版系统模块）"
            }
            _uiState.update {
                it.copy(
                    busy = false,
                    lastGentleTrimResult = res ?: it.lastGentleTrimResult,
                    memOptSnapshot = snap ?: it.memOptSnapshot,
                    message = msg
                )
            }
        }
    }

    fun cleanParasiticChildren(singleProcessName: String?) {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = "正在清理闲置子进程...") }
            val res = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) {
                    SystemRpcClient.runCleanParasiticChildren(ctx, singleProcessName)
                } else if (st.rootAvailable) {
                    RootAdvancedController.runCleanParasiticChildrenRoot(st.config, singleProcessName)
                } else {
                    null
                }
            }
            val snap = withContext(Dispatchers.IO) {
                if (st.lspEngineActive) SystemRpcClient.fetchMemoryOptSnapshot(ctx)
                else if (st.rootAvailable) RootAdvancedController.fetchMemoryOptSnapshotRoot(_uiState.value.config)
                else null
            }
            val msg = when {
                res == null -> "子进程清理不可用（请重启加载新版模块）"
                res.killedCount == 0 -> "当前没有可安全清理的闲置子进程"
                else -> "已清理 ${res.killedCount} 个寄生子进程，可用内存 +${res.freedMb} MB"
            }
            _uiState.update {
                it.copy(
                    busy = false,
                    lastChildCleanResult = res ?: it.lastChildCleanResult,
                    memOptSnapshot = snap ?: it.memOptSnapshot,
                    message = msg
                )
            }
        }
    }

    fun setArtSelectedMode(mode: ArtCompileMode) {
        artPrefs.edit().putString("art_mode", mode.filter).commit()
        _uiState.update { it.copy(artSelectedMode = mode) }
    }

    fun setArtForceCompile(force: Boolean) {
        artPrefs.edit().putBoolean("art_force", force).commit()
        _uiState.update { it.copy(artForceCompile = force) }
    }

    fun setArtSelectedPackages(packages: Set<String>) {
        val clean = packages.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val json = org.json.JSONArray(clean.sorted()).toString()
        artPrefs.edit()
            .putString("art_selected_pkgs_json", json)
            .putStringSet("art_selected_pkgs", HashSet(clean))
            .commit()
        _uiState.update { it.copy(artSelectedPackages = clean) }
    }

    fun runArtCompileBatch(packages: List<String>, mode: ArtCompileMode, force: Boolean) {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val cleanPkgs = packages.distinct().filter { it.isNotBlank() }
        if (cleanPkgs.isEmpty()) return
        artCompileJob?.cancel()
        val ctx = getApplication<Application>()
        artCompileJob = viewModelScope.launch {
            val batchStartMs = System.currentTimeMillis()
            var okCount = 0
            var performedCount = 0
            var skippedCount = 0
            var failedCount = 0
            var totalDeltaBytes = 0L
            val collected = mutableListOf<ArtCompileResult>()
            _uiState.update {
                it.copy(
                    artCompileProgress = ArtCompileProgress(
                        running = true,
                        done = 0,
                        total = cleanPkgs.size,
                        okCount = 0,
                        currentPkg = cleanPkgs.first(),
                        results = emptyList()
                    )
                )
            }
            try {
                cleanPkgs.forEachIndexed { idx, pkg ->
                    _uiState.update {
                        it.copy(
                            artCompileProgress = it.artCompileProgress.copy(
                                done = idx,
                                currentPkg = pkg
                            )
                        )
                    }
                    val res = withContext(Dispatchers.IO) {
                        var r = if (st.lspEngineActive) {
                            SystemRpcClient.runArtCompile(ctx, pkg, mode.filter, force)
                        } else null
                        if (r?.ok != true && ensureRootAvailableOnDemand()) {
                            r = RootAdvancedController.runArtCompileRoot(pkg, mode.filter, force)
                        }
                        r ?: ArtCompileResult(
                            packageName = pkg,
                            mode = mode.filter,
                            ok = false,
                            detail = "无可用后端"
                        )
                    }
                    collected += res
                    if (res.ok) {
                        okCount++
                        if (res.skipped) skippedCount++ else performedCount++
                    } else {
                        failedCount++
                    }
                    totalDeltaBytes += res.oatDeltaBytes
                    val updatedStatus = if (res.afterFilter.isNotBlank() || res.afterOatBytes >= 0L) {
                        ArtAppStatus(
                            packageName = pkg,
                            compilerFilter = res.afterFilter.ifBlank { res.beforeFilter },
                            oatBytes = if (res.afterOatBytes >= 0L) res.afterOatBytes else res.beforeOatBytes
                        )
                    } else null
                    _uiState.update { cur ->
                        cur.copy(
                            artAppStatuses = if (updatedStatus != null) {
                                cur.artAppStatuses + (pkg to updatedStatus)
                            } else cur.artAppStatuses,
                            artCompileProgress = cur.artCompileProgress.copy(
                                done = idx + 1,
                                okCount = okCount,
                                performedCount = performedCount,
                                skippedCount = skippedCount,
                                failedCount = failedCount,
                                totalOatDeltaBytes = totalDeltaBytes,
                                results = collected.toList()
                            )
                        )
                    }
                }
                val totalElapsedMs = (System.currentTimeMillis() - batchStartMs).coerceAtLeast(0L)
                val deltaText = MemoryOptPolicy.formatOatDelta(totalDeltaBytes)
                val elapsedText = MemoryOptPolicy.formatElapsedSec(totalElapsedMs)
                val summary = buildString {
                    append("完成（${mode.filter}${if (force) " · 强制" else ""}）：")
                    append("已编译 $performedCount")
                    if (skippedCount > 0) append(" · 跳过 $skippedCount")
                    if (failedCount > 0) append(" · 失败 $failedCount")
                    append(" · 耗时 $elapsedText")
                    if (collected.any { it.beforeOatBytes >= 0L && it.afterOatBytes >= 0L }) {
                        append(" · $deltaText")
                    }
                }
                _uiState.update {
                    it.copy(
                        artCompileProgress = ArtCompileProgress(
                            running = false,
                            done = cleanPkgs.size,
                            total = cleanPkgs.size,
                            okCount = okCount,
                            performedCount = performedCount,
                            skippedCount = skippedCount,
                            failedCount = failedCount,
                            totalElapsedMs = totalElapsedMs,
                            totalOatDeltaBytes = totalDeltaBytes,
                            summary = summary,
                            results = collected.toList()
                        ),
                        message = summary
                    )
                }
            } catch (_: CancellationException) {
                val totalElapsedMs = (System.currentTimeMillis() - batchStartMs).coerceAtLeast(0L)
                _uiState.update {
                    it.copy(
                        artCompileProgress = it.artCompileProgress.copy(
                            running = false,
                            totalElapsedMs = totalElapsedMs,
                            summary = "已停止 ART 批量优化（已完成 ${collected.size}/${cleanPkgs.size}，已编译 $performedCount）",
                            results = collected.toList()
                        )
                    )
                }
            }
        }
    }

    fun cancelArtCompileBatch() {
        artCompileJob?.cancel()
    }

    fun runBackgroundDexOpt() {
        val st = _uiState.value
        if (!st.hasBackend) {
            _uiState.update { it.copy(message = NO_BACKEND_HINT) }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = "正在调度系统 ART 后台整理任务...") }
            val res = withContext(Dispatchers.IO) {
                var r = if (st.lspEngineActive) {
                    SystemRpcClient.runArtCompile(ctx, "", "bg-dexopt", false)
                } else null
                if (r?.ok != true && ensureRootAvailableOnDemand()) {
                    r = RootAdvancedController.runArtCompileRoot("", "bg-dexopt", false)
                }
                r
            }
            val msg = res?.detail?.takeIf { it.isNotBlank() }
                ?: if (res?.ok == true) "已触发系统 ART 后台整理" else "触发系统 bg-dexopt 失败"
            _uiState.update {
                it.copy(
                    busy = false,
                    artCompileProgress = it.artCompileProgress.copy(summary = msg),
                    message = msg
                )
            }
        }
    }

    private var lastQuietRefreshMs: Long = 0L

    fun refreshOnResume() {
        val st = _uiState.value
        if (st.loading) return
        val now = System.currentTimeMillis()
        if (now - lastQuietRefreshMs < 1500L) return
        lastQuietRefreshMs = now
        if (!st.lspEngineActive) {
            // Re-probe IPC in case LSPosed hot-reload just finished right after app launch
            viewModelScope.launch {
                val ping = withContext(Dispatchers.IO) { SystemRpcClient.ping(getApplication()) }
                if (ping.active) {
                    refreshAll()
                }
            }
            return
        }
        viewModelScope.launch {
            refreshAppsQuietly()
            val cur = _uiState.value
            if (cur.config.telemetryEnabled && (cur.lspEngineActive || SystemRpcClient.isAvailable)) {
                withContext(Dispatchers.IO) {
                    val ctx = getApplication<Application>()
                    val delta = SystemRpcClient.drainTelemetryDelta(ctx)
                    if (!delta.isNullOrBlank()) {
                        BehaviorTelemetryRepository(ctx).mergeDeltaAndPrune(delta, cur.config.telemetryRetentionDays)
                    }
                }
            }
        }
    }

    private suspend fun refreshAppsQuietly() {
        val st = _uiState.value
        val ctx = getApplication<Application>()
        val (apps, status, users, proxies) = withContext(Dispatchers.IO) {
            val proxyList = ProxyAppManager.listInstalledProxyApps(ctx)
            if (st.lspEngineActive) {
                Quadruple(
                    SystemRpcClient.loadManagedApps(ctx) ?: _uiState.value.apps,
                    SystemRpcClient.getRuntimeStatus(ctx),
                    SystemRpcClient.listUsers(ctx) ?: _uiState.value.users,
                    proxyList
                )
            } else {
                Quadruple(
                    RootAppController.loadManagedApps(ctx, st.rootAvailable),
                    if (st.rootAvailable) RootAppController.readSystemRuntimeStatus() else null,
                    if (st.rootAvailable) RootAdvancedController.listAndroidUsersDetailed() else _uiState.value.users,
                    proxyList
                )
            }
        }
        _uiState.update { it.copy(apps = apps, runtimeStatus = status, users = users, installedProxyApps = proxies) }
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    companion object {
        private const val NO_BACKEND_HINT = "请在 LSPosed 中启用 Noctis（系统框架 system）并重启一次手机"
    }
}
