package io.github.noctis.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.ConfigRepository
import io.github.noctis.config.LegacyConfigImporter
import io.github.noctis.config.LegacyImportResult
import io.github.noctis.model.AppLockMethod
import io.github.noctis.model.BuiltinProfileTemplates
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.LaunchOtherAppMode
import io.github.noctis.model.LaunchOtherAppRule
import io.github.noctis.model.PinHasher
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.PrivacyCheatEntry
import io.github.noctis.model.ProfileRule
import io.github.noctis.model.RuntimeStatus
import io.github.noctis.model.SensorOffMode
import io.github.noctis.model.TrampolineRule
import io.github.noctis.model.UserPkg
import io.github.noctis.root.AndroidUserRecord
import io.github.noctis.root.AppComponentItem
import io.github.noctis.root.AppOpEntry
import io.github.noctis.root.BoostResult
import io.github.noctis.root.ExactProcessMem
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.root.RecentUsageItem
import io.github.noctis.root.RootAdvancedController
import io.github.noctis.root.RootAppController
import io.github.noctis.root.RootProcessController
import io.github.noctis.root.RootShell
import io.github.noctis.root.RunningAppGroup
import io.github.noctis.root.RunningServiceEntry
import io.github.noctis.root.SystemOverviewStats
import io.github.noctis.service.ShortcutHelper
import io.github.noctis.service.XposedBridgeClient
import io.github.noctis.service.XposedConnectionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.SecureRandom

data class MainUiState(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val rootAvailable: Boolean = false,
    val xposedState: XposedConnectionState = XposedConnectionState(),
    val runtimeStatus: RuntimeStatus? = null,
    val config: NoctisConfig = NoctisConfig(),
    val apps: List<ManagedAppInfo> = emptyList(),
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
    val message: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = ConfigRepository(application)
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        XposedBridgeClient.init()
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
                    val root = RootShell.isRootAvailable()
                    val cfg = repo.load(rootFallback = root)
                    val apps = RootAppController.loadManagedApps(ctx, root)
                    val status = if (root) RootAppController.readSystemRuntimeStatus() else null
                    val users = if (root) RootAdvancedController.listAndroidUsersDetailed() else listOf(AndroidUserRecord(0, "主空间", true))
                    val procSnap = if (root) RootProcessController.loadProcessSnapshot(apps) else null
                    val overview = procSnap?.overview ?: SystemOverviewStats()
                    LoadedBundle(
                        root = root,
                        cfg = cfg,
                        apps = apps,
                        status = status,
                        users = users,
                        overview = overview,
                        runningApps = procSnap?.runningApps.orEmpty(),
                        cachedApps = procSnap?.cachedApps.orEmpty()
                    )
                }
            }
            result.onSuccess { loaded ->
                _uiState.update {
                    it.copy(
                        loading = false,
                        rootAvailable = loaded.root,
                        config = loaded.cfg,
                        apps = loaded.apps,
                        runtimeStatus = loaded.status,
                        users = loaded.users,
                        memAvailMb = loaded.overview.memAvailMb,
                        memTotalMb = loaded.overview.memTotalMb,
                        systemOverview = loaded.overview,
                        runningApps = loaded.runningApps,
                        cachedApps = loaded.cachedApps
                    )
                }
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
        val root: Boolean,
        val cfg: NoctisConfig,
        val apps: List<ManagedAppInfo>,
        val status: RuntimeStatus?,
        val users: List<AndroidUserRecord>,
        val overview: SystemOverviewStats,
        val runningApps: List<RunningAppGroup>,
        val cachedApps: List<RunningAppGroup>
    )

    // --- Process Management ---
    fun refreshHomeOverviewOnly() {
        if (!_uiState.value.rootAvailable) return
        viewModelScope.launch {
            val overview = withContext(Dispatchers.IO) {
                runCatching { RootProcessController.readSystemOverview() }.getOrNull()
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

    fun refreshProcessSnapshot(showLoading: Boolean = true) {
        if (!_uiState.value.rootAvailable) return
        viewModelScope.launch {
            if (showLoading) _uiState.update { it.copy(loadingProcesses = true) }
            val snap = withContext(Dispatchers.IO) {
                runCatching { RootProcessController.loadProcessSnapshot(_uiState.value.apps) }.getOrNull()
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
        if (!_uiState.value.rootAvailable) return
        val st = _uiState.value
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
        if (_uiState.value.rootAvailable && pids.isNotEmpty()) {
            viewModelScope.launch {
                val exact = withContext(Dispatchers.IO) {
                    runCatching { RootProcessController.readExactProcessMemory(pids) }.getOrDefault(emptyMap())
                }
                _uiState.update { it.copy(exactDetailMem = exact) }
            }
        }
    }

    fun killSingleProcess(pid: Int, procName: String) {
        if (!_uiState.value.rootAvailable) {
            _uiState.update { it.copy(message = "需要 Root 权限") }
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { RootProcessController.killSingleProcess(pid) }
            if (res.isSuccess) {
                _uiState.update { it.copy(message = "已终止进程 $procName (PID $pid)") }
                refreshProcessSnapshot(showLoading = false)
            } else {
                _uiState.update { it.copy(message = "终止失败: ${res.stderr.ifBlank { res.stdout }}") }
            }
        }
    }

    fun stopSingleService(svc: RunningServiceEntry) {
        if (!_uiState.value.rootAvailable) {
            _uiState.update { it.copy(message = "需要 Root 权限") }
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                RootProcessController.stopSingleService(svc.userId, svc.packageName, svc.className)
            }
            if (res.isSuccess) {
                _uiState.update { it.copy(message = "已请求停止服务 ${svc.className.substringAfterLast('.')}") }
                refreshProcessSnapshot(showLoading = false)
            } else {
                _uiState.update { it.copy(message = "停止服务失败: ${res.stderr.ifBlank { res.stdout }}") }
            }
        }
    }

    fun forceStopRunningApp(userPkg: UserPkg, label: String, onDone: (() -> Unit)? = null) {
        if (!_uiState.value.rootAvailable) {
            _uiState.update { it.copy(message = "需要 Root 权限") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val res = withContext(Dispatchers.IO) { RootAppController.forceStop(userPkg) }
            val snap = withContext(Dispatchers.IO) {
                runCatching { RootProcessController.loadProcessSnapshot(_uiState.value.apps) }.getOrNull()
            }
            _uiState.update { st ->
                st.copy(
                    busy = false,
                    systemOverview = snap?.overview ?: st.systemOverview,
                    memAvailMb = snap?.overview?.memAvailMb ?: st.memAvailMb,
                    memTotalMb = snap?.overview?.memTotalMb ?: st.memTotalMb,
                    runningApps = snap?.runningApps ?: st.runningApps,
                    cachedApps = snap?.cachedApps ?: st.cachedApps,
                    message = if (res.isSuccess) "已强行停止 $label" else "强停失败: ${res.stderr}"
                )
            }
            onDone?.invoke()
        }
    }

    fun refreshRuntimeStatusOnly() {
        viewModelScope.launch {
            XposedBridgeClient.refresh()
            val status = withContext(Dispatchers.IO) {
                if (_uiState.value.rootAvailable) RootAppController.readSystemRuntimeStatus() else null
            }
            _uiState.update { it.copy(runtimeStatus = status, message = "内核状态已刷新") }
        }
    }

    fun updateConfig(transform: (NoctisConfig) -> NoctisConfig) {
        val updated = transform(_uiState.value.config)
        _uiState.update { it.copy(config = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            val saved = repo.save(updated, mirrorToSystemViaRoot = _uiState.value.rootAvailable)
            _uiState.update { it.copy(config = saved.config) }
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
                PkgSetRuleKind.RECENT_EXCLUDE -> cfg.copy(recentForceExcludePkgs = toggleIn(cfg.recentForceExcludePkgs, target))
                PkgSetRuleKind.RECENT_INCLUDE -> cfg.copy(recentForceIncludePkgs = toggleIn(cfg.recentForceIncludePkgs, target))
                PkgSetRuleKind.LIGHT_ON_NOTIFICATION -> cfg.copy(lightOnNotificationPkgs = toggleIn(cfg.lightOnNotificationPkgs, target))
            }
        }
    }

    fun toggleSmartFreeze(target: UserPkg) = togglePkgRule(PkgSetRuleKind.SMART_FREEZE, target)

    // --- Sensor Off (3-mode + Android 16 sensorservice) ---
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
        if (!_uiState.value.rootAvailable) {
            _uiState.update { it.copy(message = "需要 Root 权限才能执行一键加速") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val res = withContext(Dispatchers.IO) {
                RootAdvancedController.performOneKeyBoost(_uiState.value.apps, _uiState.value.config)
            }
            refreshAppsQuietly()
            refreshProcessSnapshot(showLoading = false)
            _uiState.update {
                it.copy(
                    busy = false,
                    boostResult = res,
                    memAvailMb = res.availAfterMb,
                    memTotalMb = res.totalMb
                )
            }
        }
    }

    // --- Recent Usage ---
    fun loadRecentUsage() {
        viewModelScope.launch {
            _uiState.update { it.copy(loadingRecentUsage = true) }
            val list = withContext(Dispatchers.IO) {
                if (_uiState.value.rootAvailable) {
                    RootAdvancedController.loadRecentUsageStats(getApplication())
                } else emptyList()
            }
            _uiState.update { it.copy(loadingRecentUsage = false, recentUsage = list) }
        }
    }

    // --- App Detail (Components & AppOps) ---
    fun selectAppForDetail(app: ManagedAppInfo) {
        _uiState.update {
            it.copy(selectedApp = app, loadingDetail = true, selectedAppComponents = emptyList(), selectedAppOps = emptyList())
        }
        viewModelScope.launch {
            val (comps, ops) = withContext(Dispatchers.IO) {
                val c = RootAdvancedController.loadAppComponents(getApplication(), app.userPkg.packageName, app.userPkg.userId)
                val o = if (_uiState.value.rootAvailable) RootAdvancedController.loadAppOps(app.userPkg) else emptyList()
                c to o
            }
            _uiState.update { it.copy(loadingDetail = false, selectedAppComponents = comps, selectedAppOps = ops) }
        }
    }

    fun toggleAppComponent(item: AppComponentItem, userId: Int) {
        if (!_uiState.value.rootAvailable) {
            _uiState.update { it.copy(message = "需要 Root 权限才能修改组件状态") }
            return
        }
        viewModelScope.launch {
            val next = !item.enabled
            val res = withContext(Dispatchers.IO) {
                RootAdvancedController.setComponentEnabled(userId, item.packageName, item.className, next)
            }
            if (res.isSuccess) {
                _uiState.update { st ->
                    st.copy(
                        selectedAppComponents = st.selectedAppComponents.map {
                            if (it.className == item.className) it.copy(enabled = next) else it
                        },
                        message = "${if (next) "已启用" else "已禁用"} ${item.className.substringAfterLast('.')}"
                    )
                }
            } else {
                _uiState.update { it.copy(message = "修改失败: ${res.stderr.ifBlank { res.stdout }}") }
            }
        }
    }

    fun restoreDisabledComponents(app: ManagedAppInfo) {
        if (!_uiState.value.rootAvailable) {
            _uiState.update { it.copy(message = "需要 Root 权限") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val count = withContext(Dispatchers.IO) {
                RootAdvancedController.restoreAllDisabledComponents(getApplication(), app.userPkg)
            }
            val comps = withContext(Dispatchers.IO) {
                RootAdvancedController.loadAppComponents(getApplication(), app.userPkg.packageName, app.userPkg.userId)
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
        if (!_uiState.value.rootAvailable) {
            _uiState.update { it.copy(message = "需要 Root 权限才能修改 AppOps") }
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { RootAdvancedController.setAppOpMode(target, opName, mode) }
            if (res.isSuccess) {
                _uiState.update { st ->
                    st.copy(
                        selectedAppOps = st.selectedAppOps.map {
                            if (it.opName == opName) it.copy(mode = mode) else it
                        },
                        opMatrixModes = if (st.selectedMatrixOp == opName && target.userId == 0) {
                            st.opMatrixModes + (target.packageName to mode)
                        } else st.opMatrixModes,
                        message = "$opName -> $mode"
                    )
                }
            } else {
                _uiState.update { it.copy(message = "设置失败: ${res.stderr}") }
            }
        }
    }

    fun loadAppOpMatrix(opName: String) {
        _uiState.update { it.copy(selectedMatrixOp = opName, loadingOpMatrix = true) }
        viewModelScope.launch {
            val map = withContext(Dispatchers.IO) {
                if (_uiState.value.rootAvailable) RootAdvancedController.loadAppOpAcrossApps(opName, 0) else emptyMap()
            }
            _uiState.update { it.copy(loadingOpMatrix = false, opMatrixModes = map) }
        }
    }

    fun batchSetAppOp(targets: List<UserPkg>, opName: String, mode: String) {
        if (!_uiState.value.rootAvailable) {
            _uiState.update { it.copy(message = "需要 Root 权限") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val count = withContext(Dispatchers.IO) {
                RootAdvancedController.batchSetAppOpMode(targets, opName, mode)
            }
            val refreshed = withContext(Dispatchers.IO) {
                RootAdvancedController.loadAppOpAcrossApps(opName, 0)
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
        runRootAction("正在清理 ${app.label} 缓存...") {
            val res = RootAdvancedController.clearAppCache(app.userPkg)
            if (res.isSuccess) "已清理 ${app.label} 缓存" else "清理失败: ${res.stderr}"
        }
    }

    // --- Privacy Cheat ---
    fun setPrivacyCheat(target: UserPkg, entry: PrivacyCheatEntry) {
        updateConfig { cfg ->
            val next = cfg.privacyCheats.toMutableMap()
            if (entry.isActive) next[target] = entry else next.remove(target)
            cfg.copy(privacyCheats = next)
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
        viewModelScope.launch {
            val acts = withContext(Dispatchers.IO) {
                RootAdvancedController.loadAppComponents(getApplication(), packageName, userId)
                    .filter { it.type == io.github.noctis.root.ComponentType.ACTIVITY }
                    .map { it.className }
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

    // --- Smart Standby ---
    fun applySmartStandbyNow() {
        runRootAction("正在应用乖巧模式...") {
            val cfg = _uiState.value.config
            val count = RootAdvancedController.applySmartStandbyNow(cfg.smartStandbyPkgs, cfg)
            "已将 $count 个应用置为乖巧闲置"
        }
    }

    // --- WakeLock Blocker ---
    fun toggleBlockedWakeLock(key: String) {
        updateConfig { cfg ->
            val next = if (key in cfg.blockedWakelocks) cfg.blockedWakelocks - key else cfg.blockedWakelocks + key
            cfg.copy(blockedWakelocks = next)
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
        runRootAction("正在创建双开空间...") {
            val res = RootAdvancedController.createCloneUser("NoctisDual")
            if (res.isSuccess) "双开空间已创建：${res.stdout}" else "创建失败：${res.stderr.ifBlank { res.stdout }}"
        }
    }

    fun cloneAppToUser(packageName: String, cloneUserId: Int) {
        runRootAction("正在双开 $packageName 到用户 $cloneUserId...") {
            val res = RootAdvancedController.cloneAppToUser(packageName, cloneUserId)
            if (res.isSuccess) "已双开 $packageName 到用户 $cloneUserId" else "双开失败：${res.stderr.ifBlank { res.stdout }}"
        }
    }

    fun removeClonedApp(packageName: String, cloneUserId: Int) {
        runRootAction("正在移除双开应用 $packageName...") {
            val res = RootAdvancedController.removeClonedApp(packageName, cloneUserId)
            if (res.isSuccess) "已从用户 $cloneUserId 移除 $packageName" else "移除失败：${res.stderr.ifBlank { res.stdout }}"
        }
    }

    // --- Standard Freeze / ForceStop / Shortcuts / Legacy Migration ---
    fun freezeSingle(app: ManagedAppInfo) = runRootAction("正在冻结 ${app.label}...") {
        val res = RootAppController.freezePackage(app.userPkg, _uiState.value.config.freezeMethod)
        if (res.isSuccess) "已冻结 ${app.label}" else "冻结失败: ${res.stderr.ifBlank { res.stdout }}"
    }

    fun unfreezeSingle(app: ManagedAppInfo) = runRootAction("正在解冻 ${app.label}...") {
        val res = RootAppController.unfreezePackage(app.userPkg)
        if (res.isSuccess) "已解冻 ${app.label}" else "解冻失败: ${res.stderr.ifBlank { res.stdout }}"
    }

    fun launchApp(app: ManagedAppInfo) {
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val ok = withContext(Dispatchers.IO) { RootAppController.unfreezeAndLaunch(getApplication(), app.userPkg) }
            refreshAppsQuietly()
            _uiState.update { it.copy(busy = false, message = if (ok) "已启动 ${app.label}" else "启动 ${app.label} 失败") }
        }
    }

    fun forceStopSingle(app: ManagedAppInfo) = runRootAction("正在强停 ${app.label}...") {
        val res = RootAppController.forceStop(app.userPkg)
        if (res.isSuccess) "已强停 ${app.label}" else "强停失败: ${res.stderr}"
    }

    fun whitelistBattery(app: ManagedAppInfo) = runRootAction("设置电池优化白名单...") {
        val res = RootAppController.whitelistBatteryOptimization(app.userPkg.packageName)
        if (res.isSuccess) "已将 ${app.label} 加入系统电池白名单" else "操作失败: ${res.stderr}"
    }

    fun freezeAllSmartFreeze() = runRootAction("正在冻结已激活应用...") {
        val cfg = _uiState.value.config
        val audioPkgs = if (cfg.smartFreezeSkipAudio) {
            RootAdvancedController.collectAudioFocusPackages().map { UserPkg(0, it) }.toSet()
        } else emptySet()
        val targets = PolicyEngine.packagesToFreezeOnScreenOff(
            cfg.copy(smartFreezeScreenOffEnabled = true),
            foreground = null,
            audioFocusPkgs = audioPkgs
        )
        val res = RootAppController.freezeActiveOnly(targets, cfg.freezeMethod, getApplication())
        if (res.frozenCount > 0) {
            "已冻结 ${res.frozenCount} 个已激活应用（跳过 ${res.skippedAlreadyFrozen} 个已冻结）"
        } else {
            "当前无已激活应用（${res.totalCandidates} 个均已处于冻结状态）"
        }
    }

    fun unfreezeAllSmartFreeze() = runRootAction("批量解冻中...") {
        val targets = _uiState.value.config.smartFreezePkgs
        val count = RootAppController.unfreezeAll(targets)
        if (count > 0) "已解冻 $count 个冻结应用" else "当前无处于冻结状态的应用"
    }

    fun forceStopAllRestricted() = runRootAction("清理受限后台中...") {
        val cfg = _uiState.value.config
        val targets = PolicyEngine.packagesToForceStopOnScreenOff(cfg.copy(bgRestrictScreenOffEnabled = true), null, null, emptySet())
        val count = RootAppController.forceStopAll(targets)
        "已强停 $count 个后台受限应用"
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

    fun scanLegacyConfig() {
        if (!_uiState.value.rootAvailable) {
            _uiState.update { it.copy(message = "需要 Root 权限才能扫描旧配置目录") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val result = withContext(Dispatchers.IO) { LegacyConfigImporter.scanFromDevice() }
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

    fun exportConfigJson(): String = ConfigCodec.encodeConfig(_uiState.value.config)

    private fun toggleIn(set: Set<UserPkg>, target: UserPkg): Set<UserPkg> =
        if (target in set) set - target else set + target

    private fun runRootAction(loadingHint: String, action: () -> String) {
        if (!_uiState.value.rootAvailable) {
            _uiState.update { it.copy(message = "未检测到 Root 权限（请在 KernelSU 授权 Noctis）") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = loadingHint) }
            val msg = withContext(Dispatchers.IO) { action() }
            refreshAppsQuietly()
            _uiState.update { it.copy(busy = false, message = msg) }
        }
    }

    private suspend fun refreshAppsQuietly() {
        val root = _uiState.value.rootAvailable
        val ctx = getApplication<Application>()
        val (apps, status, users) = withContext(Dispatchers.IO) {
            Triple(
                RootAppController.loadManagedApps(ctx, root),
                if (root) RootAppController.readSystemRuntimeStatus() else null,
                if (root) RootAdvancedController.listAndroidUsersDetailed() else _uiState.value.users
            )
        }
        _uiState.update { it.copy(apps = apps, runtimeStatus = status, users = users) }
    }
}
