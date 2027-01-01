package io.github.noctis.xposed

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.wifi.WifiManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserHandle
import android.util.Log
import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.ProfileTrigger
import io.github.noctis.model.SensorOffMode
import io.github.noctis.model.UserPkg
import io.github.libxposed.api.XposedInterface
import java.io.File
import java.lang.reflect.Executable
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Noctis core system_server engine (v3):
 * - Safe ActiveServices.startServiceLocked (null) + bindServiceLocked (0) instead of crashing IFW.checkService
 * - Real-time ActivityRecord.setState foreground/app-switch tracking (AppLock on switch, SmartStandby on background, Profile APP_STOPPED)
 * - Active Notification tracking + Light-on-Notification + BG/TaskRemoval/Standby skipNotification
 * - Launch-Other-App 4 modes (ALLOW / ASK interactive dialog / ALLOW_WHITELIST / BLOCK)
 * - AppLock 3 re-verify triggers (ScreenOff / AppSwitch / TaskRemoved) + whitelist components
 * - SmartStandby 6 sub-switches (stopService, setInactive, blockBgServiceStart, bypassNotification, etc.)
 * - PrivacyHooks + ExtensionHooks (DualApps profile unlock, WakeLock held tracking, both Shortcut paths)
 */
class SystemServerEngine(
    private val xposed: XposedInterface,
    private val classLoader: ClassLoader
) {
    private val bridge = SystemBridge(classLoader) { msg, err ->
        if (err != null) xposed.log(Log.WARN, TAG, msg, err) else xposed.log(Log.WARN, TAG, msg)
    }

    private val statusWriter = RuntimeStatusWriter(
        frameworkName = runCatching { xposed.frameworkName }.getOrDefault("LSPosed"),
        frameworkVersion = runCatching { xposed.frameworkVersion }.getOrDefault("unknown"),
        apiVersion = runCatching { xposed.apiVersion }.getOrDefault(XposedInterface.API_102),
        sdkInt = Build.VERSION.SDK_INT,
        logWarn = { msg, err ->
            if (err != null) xposed.log(Log.WARN, TAG, msg, err) else xposed.log(Log.WARN, TAG, msg)
        }
    )

    private val systemReadyInitialized = AtomicBoolean(false)
    private val settingsProviderHooked = AtomicBoolean(false)

    @Volatile
    private var settingsClassLoader: ClassLoader? = null

    private val hookHandles = mutableListOf<XposedInterface.HookHandle>()
    private val reentrantResolveGuard = ThreadLocal.withInitial { false }
    private val pushDelegateGuard = ThreadLocal.withInitial { false }
    private val homeUidQueryGuard = ThreadLocal.withInitial { false }

    @Volatile
    private var launcherAppsImplRef: Any? = null

    @Volatile
    private var cachedHomeLauncherAppIds: Set<Int> = emptySet()

    @Volatile
    private var cachedHomeLauncherRefreshMs: Long = 0L

    /** Maps "userId:pkg" -> unlock expiry ms for AppLock */
    private val appLockUnlockedUntil = ConcurrentHashMap<String, Long>()

    /** Maps "callerPkg|targetPkg" -> temporary allow expiry ms for Launch-Other-App ASK dialog */
    private val launchOtherAllowedUntil = ConcurrentHashMap<String, Long>()

    /** Fallback active notification set (live NMS.mNotificationList is queried primarily) */
    private val activeNotificationPkgs: MutableSet<UserPkg> = Collections.newSetFromMap(ConcurrentHashMap())

    /** Per-package cancellable delayed Smart Standby tasks to debounce rapid app switching */
    private val pendingStandbyRunnables = ConcurrentHashMap<UserPkg, Runnable>()

    /** Deduplicates dual RecentTasks$Callbacks + ATMS.removeTask triggers for the same task removal */
    private val recentTaskRemovalDedup = ConcurrentHashMap<String, Long>()

    /** Tracks last real notification posted by an IM app to prevent duplicate delegated notifications */
    private val lastRealImNotificationMs = ConcurrentHashMap<UserPkg, Long>()

    /** Deduplicates identical push delegate broadcasts arriving back-to-back */
    private val recentPushDelegateDedup = ConcurrentHashMap<String, Long>()

    @Volatile
    private var nmsInstance: Any? = null

    @Volatile
    private var lastResumedPkg: UserPkg? = null

    @Volatile
    private var screenOffForegroundPkg: UserPkg? = null

    @Volatile
    private var config: NoctisConfig = NoctisConfig()

    @Volatile
    private var remotePrefs: SharedPreferences? = null

    @Volatile
    private var amsInstance: Any? = null

    @Volatile
    private var atmsInstance: Any? = null

    @Volatile
    private var systemContext: Context? = null

    @Volatile
    private var mediaFocusControl: Any? = null

    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var systemReceiver: BroadcastReceiver? = null

    private val privacyHooks = PrivacyHooks(
        xposed = xposed,
        classLoader = classLoader,
        bridge = bridge,
        statusWriter = statusWriter,
        configProvider = { config },
        contextProvider = { systemContext },
        foregroundProvider = { lastResumedPkg ?: bridge.getForegroundPackage(amsInstance, atmsInstance) },
        registerHook = ::registerHook
    )

    private val clipboardHooks = ClipboardHooks(
        xposed = xposed,
        classLoader = classLoader,
        bridge = bridge,
        statusWriter = statusWriter,
        configProvider = { config },
        contextProvider = { systemContext },
        handlerProvider = { workerHandler },
        registerHook = ::registerHook
    )

    private val extensionHooks = ExtensionHooks(
        xposed = xposed,
        classLoader = classLoader,
        bridge = bridge,
        statusWriter = statusWriter,
        configProvider = { config },
        contextProvider = { systemContext },
        activeNotificationPkgs = activeNotificationPkgs,
        onNmsCaptured = { nms -> if (nmsInstance == null) nmsInstance = nms },
        onWakeLockObserved = { pkg -> telemetry.recordWakeLockActivity(pkg) },
        onAlarmObserved = { pkg -> telemetry.recordAlarmWakeup(pkg) },
        onImRealNotification = { target ->
            lastRealImNotificationMs[target] = SystemClock.elapsedRealtime()
            dispatchClearDelegatedPush(target)
        },
        registerHook = ::registerHook
    )

    private val telemetry = BehaviorTelemetryCollector { config.telemetryEnabled }

    private val trafficOverlay = TrafficOverlayController(
        classLoader = classLoader,
        bridge = bridge,
        configProvider = { config.trafficOverlay },
        contextProvider = { systemContext },
        amsProvider = { amsInstance },
        workerHandlerProvider = { workerHandler },
        onPositionPersisted = { xDp, yDp -> persistDraggedTrafficOverlayPosition(xDp, yDp) },
        logWarn = { msg, err ->
            if (err != null) xposed.log(Log.WARN, TAG, msg, err) else xposed.log(Log.WARN, TAG, msg)
        }
    )

    private val systemIpc = SystemServerIpc(
        xposed = xposed,
        classLoader = classLoader,
        bridge = bridge,
        statusWriter = statusWriter,
        configProvider = { config },
        configUpdater = { newCfg, source ->
            val prevCfg = config
            config = newCfg
            statusWriter.setConfigSource(source)
            statusWriter.recordEvent(
                RuntimeStatusWriter.EVENT_SYSTEM,
                "config",
                "Updated ($source): freeze=${newCfg.smartFreezePkgs.size}, bg=${newCfg.bgRestrictPkgs.size}, im=${newCfg.imRelayPkgs.size}"
            )
            syncSensorUidStates(prevCfg, newCfg)
            syncLauncherSuspendedIconColor(prevCfg, newCfg)
            rescheduleImRelayPulse()
            clipboardHooks.syncScreenshotObserver()
            trafficOverlay.applyConfig(newCfg.trafficOverlay)
        },
        amsProvider = { amsInstance },
        atmsProvider = { atmsInstance },
        contextProvider = { systemContext },
        mediaFocusProvider = { mediaFocusControl },
        handlerProvider = { workerHandler },
        onUnlockToken = ::applyUnlockToken,
        onLaunchAllowToken = ::applyLaunchAllowToken,
        onTriggerImRelayPulse = ::triggerImRelayPulseNow,
        telemetry = telemetry,
        onTrafficSnapshot = { trafficOverlay.buildSnapshotJson() },
        onTrafficHistory = { range, netFilter, startMs, endMs ->
            trafficOverlay.buildHistoryJson(range, netFilter, startMs, endMs)
        },
        onSystemUiTrafficSync = { active, slot ->
            trafficOverlay.onSystemUiHeartbeat(active, slot)
            trafficOverlay.buildTrafficStateForSystemUiJson()
        },
        onNonRpcTransportCall = { privacyHooks.handleTransportCall(it) },
        onNonRpcSettingsCall = { privacyHooks.handleSettingsProviderCall(it) },
        registerHook = ::registerHook
    )

    private val profileExecutor = ProfileExecutor(
        configProvider = { config },
        handlerProvider = { workerHandler },
        statusWriter = statusWriter,
        onFreezeApp = { target, reason -> freezeSingleInternal(target, config.freezeMethod, reason) },
        onUnfreezeApp = { target, reason -> unfreezeIfNeeded(target, reason) },
        onFreezeAll = { performScreenOffFreeze() },
        onForceStopApp = { target, reason ->
            amsInstance?.let { ams ->
                if (bridge.forceStopPackage(ams, target.packageName, target.userId)) {
                    statusWriter.recordEvent(RuntimeStatusWriter.EVENT_FORCE_STOP, target.toKey(), reason)
                }
            }
        },
        onForceStopAllBg = { performScreenOffBgClean() },
        onStandbyIdle = { target, reason -> applyStandbyToPackage(target, reason) },
        onShowToast = { msg -> bridge.showSystemToast(systemContext, msg) }
    )

    private val screenOffFreezeRunnable = Runnable { performScreenOffFreeze() }
    private val screenOffCleanRunnable = Runnable { performScreenOffBgClean() }
    private val screenOffStandbyRunnable = Runnable { performScreenOffStandby() }
    private val screenOffMemOptRunnable = Runnable { performScreenOffMemoryOpt() }
    private val imRelayPulseRunnable = Runnable { performScheduledImRelayPulse() }
    private val imRelayRefreezeTasks = ConcurrentHashMap<String, Runnable>()

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        when (key) {
            ConfigCodec.KEY_CONFIG_JSON, null -> reloadFromRemotePrefs(prefs, "remote_prefs_change")
            ConfigCodec.KEY_APPLOCK_UNLOCK -> applyUnlockToken(prefs.getString(ConfigCodec.KEY_APPLOCK_UNLOCK, null))
            ConfigCodec.KEY_LAUNCH_OTHER_ALLOW -> applyLaunchAllowToken(prefs.getString(ConfigCodec.KEY_LAUNCH_OTHER_ALLOW, null))
        }
    }

    fun start(restoredState: Map<String, Any?>? = null) {
        xposed.log(Log.INFO, TAG, "Noctis SystemServerEngine v3 starting (SDK ${Build.VERSION.SDK_INT})")
        loadInitialConfig()
        telemetry.loadCheckpointOnBoot()
        statusWriter.onTelemetryEvent = { type, pkg ->
            when (type) {
                RuntimeStatusWriter.EVENT_FREEZE -> telemetry.recordFreeze(pkg)
                RuntimeStatusWriter.EVENT_UNFREEZE -> telemetry.recordUnfreeze(pkg)
                RuntimeStatusWriter.EVENT_FORCE_STOP -> telemetry.recordForceStop(pkg)
                RuntimeStatusWriter.EVENT_START_BLOCK -> telemetry.recordStartBlocked(pkg)
            }
        }
        if (restoredState != null) {
            mediaFocusControl = restoredState["mediaFocusControl"]
            nmsInstance = restoredState["nms"]
            settingsClassLoader = restoredState["settingsClassLoader"] as? ClassLoader
            launcherAppsImplRef = restoredState["launcherAppsImpl"]
            val sysUiAttached = (restoredState["trafficSysUiAttached"] as? Boolean) ?: false
            val sysUiHb = (restoredState["trafficSysUiHeartbeatMs"] as? Long) ?: 0L
            trafficOverlay.restoreHotReloadState(sysUiAttached, sysUiHb)
        }
        installCoreHooks()
        systemIpc.installTransportHook()
        privacyHooks.installAll()
        clipboardHooks.installAll()
        extensionHooks.installAll()
        // Bind live SettingsProvider hooks BEFORE onSystemReady so NOCTIS_RPC and SettingsProvider
        // privacy spoofing are immediately active on hot-reload (even when onPackageReady doesn't re-fire).
        val restoredAms = restoredState?.get("ams")
        attachSettingsProviderHooks(
            settingsClassLoader ?: bridge.resolveLiveSettingsProviderClassLoader(restoredAms)
        )
        if (restoredAms != null) {
            onSystemReady(restoredAms)
        }
        // If loaded via hot-reload after boot (AMS.systemReady already finished), bootstrap immediately
        if (amsInstance == null) {
            bridge.resolveLocalActivityManagerService()?.let { existingAms ->
                xposed.log(Log.INFO, TAG, "Bootstrapping already-running ActivityManagerService")
                onSystemReady(existingAms)
            }
        }
    }

    fun onSettingsProviderReady(settingsClassLoader: ClassLoader) {
        attachSettingsProviderHooks(settingsClassLoader)
    }

    private fun attachSettingsProviderHooks(cl: ClassLoader?) {
        if (cl == null) return
        settingsClassLoader = cl
        if (!settingsProviderHooked.compareAndSet(false, true)) return
        systemIpc.installSettingsProviderFallback(cl)
        privacyHooks.installSettingsProviderHooks(cl)
    }

    fun captureState(): Map<String, Any?> {
        val (sysUiAttached, sysUiHb) = trafficOverlay.captureHotReloadState()
        return mapOf(
            "ams" to amsInstance,
            "mediaFocusControl" to mediaFocusControl,
            "nms" to nmsInstance,
            "launcherAppsImpl" to launcherAppsImplRef,
            "classLoader" to classLoader,
            "settingsClassLoader" to settingsClassLoader,
            "trafficSysUiAttached" to sysUiAttached,
            "trafficSysUiHeartbeatMs" to sysUiHb
        )
    }

    fun stop() {
        runCatching { remotePrefs?.unregisterOnSharedPreferenceChangeListener(prefListener) }
        runCatching {
            val ctx = systemContext
            val rcv = systemReceiver
            if (ctx != null && rcv != null) ctx.unregisterReceiver(rcv)
        }
        pendingStandbyRunnables.clear()
        clipboardHooks.destroy()
        trafficOverlay.destroy()
        workerHandler?.removeCallbacksAndMessages(null)
        workerThread?.quitSafely()
        systemReadyInitialized.set(false)
        settingsProviderHooked.set(false)
        hookHandles.forEach { runCatching { it.unhook() } }
        hookHandles.clear()
        xposed.log(Log.INFO, TAG, "Noctis SystemServerEngine stopped")
    }

    private fun loadInitialConfig() {
        var remoteCfg: NoctisConfig? = null
        runCatching {
            val prefs = xposed.getRemotePreferences(ConfigCodec.PREF_GROUP)
            remotePrefs = prefs
            prefs.registerOnSharedPreferenceChangeListener(prefListener)
            val raw = prefs.getString(ConfigCodec.KEY_CONFIG_JSON, null)
            if (!raw.isNullOrBlank()) {
                remoteCfg = ConfigCodec.decodeConfig(raw)
            }
            applyUnlockToken(prefs.getString(ConfigCodec.KEY_APPLOCK_UNLOCK, null))
            applyLaunchAllowToken(prefs.getString(ConfigCodec.KEY_LAUNCH_OTHER_ALLOW, null))
        }.onFailure {
            xposed.log(Log.WARN, TAG, "RemotePreferences unavailable at boot, checking fallback file", it)
        }

        var fileCfg: NoctisConfig? = null
        runCatching {
            val file = File(ConfigCodec.SYSTEM_CONFIG_PATH)
            if (file.isFile && file.canRead()) {
                fileCfg = ConfigCodec.decodeConfig(file.readText(Charsets.UTF_8))
            }
        }

        val fCfg = fileCfg
        val rCfg = remoteCfg
        val chosen = when {
            fCfg != null && rCfg != null ->
                if (fCfg.updatedAtMs >= rCfg.updatedAtMs) fCfg to "system_file" else rCfg to "remote_prefs"
            fCfg != null -> fCfg to "system_file"
            rCfg != null -> rCfg to "remote_prefs"
            else -> null
        }
        if (chosen != null) {
            config = chosen.first
            statusWriter.setConfigSource(chosen.second)
        } else {
            statusWriter.setConfigSource("defaults")
        }
    }

    private fun reloadFromRemotePrefs(prefs: SharedPreferences, reason: String) {
        runCatching {
            val raw = prefs.getString(ConfigCodec.KEY_CONFIG_JSON, null)
            if (!raw.isNullOrBlank()) {
                val prevCfg = config
                val decoded = ConfigCodec.decodeConfig(raw)
                // Never roll back a newer ipc_live config when a stale RemotePreferences callback arrives
                if (decoded.updatedAtMs > 0L && prevCfg.updatedAtMs > 0L && decoded.updatedAtMs < prevCfg.updatedAtMs) {
                    return
                }
                config = decoded
                statusWriter.setConfigSource(reason)
                statusWriter.recordEvent(
                    RuntimeStatusWriter.EVENT_SYSTEM,
                    "config",
                    "Reloaded ($reason): freeze=${config.smartFreezePkgs.size}, bg=${config.bgRestrictPkgs.size}, standby=${config.smartStandbyPkgs.size}"
                )
                syncSensorUidStates(prevCfg, config)
                syncLauncherSuspendedIconColor(prevCfg, config)
                rescheduleImRelayPulse()
                clipboardHooks.syncScreenshotObserver()
                trafficOverlay.applyConfig(config.trafficOverlay)
            }
        }.onFailure {
            xposed.log(Log.WARN, TAG, "Failed to reload RemotePreferences", it)
        }
    }

    private fun persistDraggedTrafficOverlayPosition(xDp: Int, yDp: Int) {
        val cur = config
        val nextOverlay = cur.trafficOverlay.copy(posXDp = xDp, posYDp = yDp)
        if (nextOverlay == cur.trafficOverlay) return
        val nextCfg = cur.copy(
            trafficOverlay = nextOverlay,
            updatedAtMs = maxOf(System.currentTimeMillis(), cur.updatedAtMs + 1L)
        )
        config = nextCfg
        systemIpc.invalidateSavedRawConfig()
        val json = ConfigCodec.encodeConfig(nextCfg)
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
    }

    private fun applyUnlockToken(token: String?) {
        if (token.isNullOrBlank()) return
        val parts = token.split('|')
        if (parts.size == 2) {
            val expiry = parts[1].trim().toLongOrNull() ?: return
            appLockUnlockedUntil[parts[0].trim()] = expiry
        }
    }

    private fun applyLaunchAllowToken(token: String?) {
        if (token.isNullOrBlank()) return
        // Format: "callerPkg|targetPkg|expiryMs"
        val parts = token.split('|')
        if (parts.size == 3) {
            val expiry = parts[2].trim().toLongOrNull() ?: return
            launchOtherAllowedUntil["${parts[0].trim()}|${parts[1].trim()}"] = expiry
        }
    }

    private fun checkDiskToken(path: String, apply: (String) -> Unit) {
        runCatching {
            val file = File(path)
            if (file.isFile && file.canRead()) apply(file.readText(Charsets.UTF_8).trim())
        }
    }

    private fun installCoreHooks() {
        hookAmsSystemReady()
        hookActivityRecordSetState()
        hookActivityStarterResolve()
        hookActivityStartInterceptorSuspended()
        hookActivityStarterExecuteRequest()
        hookQueryIntentActivitiesForSmartWake()
        hookLauncherAppsStartShortcut()
        hookSuspendedLauncherIconColor()
        hookRecentTasksNotifyRemoved()
        hookAtmsRemoveTask()
        hookMediaFocusControl()
        hookAmsBroadcastPushDelegate()
        hookIntentFirewallBroadcastOnly()
        hookActiveServicesStartAndBind()
        hookContentProviderStartBlocker()
        hookProcessListStartProcess()
        hookStatusBarAppearance()
    }

    private fun hookAmsSystemReady() {
        val hookName = "AMS.systemReady"
        runCatching {
            val amsClass = Class.forName("com.android.server.am.ActivityManagerService", false, classLoader)
            val methods = amsClass.declaredMethods.filter { it.name == "systemReady" }
            if (methods.isEmpty()) {
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            methods.forEach { method ->
                registerHook(method) { chain ->
                    val ams = chain.thisObject
                    val result = chain.proceed()
                    if (ams != null && amsInstance == null) onSystemReady(ams)
                    result
                }
            }
            statusWriter.recordHook(hookName, "OK(${methods.size})")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun onSystemReady(ams: Any) {
        if (!systemReadyInitialized.compareAndSet(false, true)) return
        amsInstance = ams
        atmsInstance = bridge.readField(ams, "mActivityTaskManager")
        val ctx = (bridge.readField(ams, "mContext") as? Context) ?: bridge.resolveSystemContext()
        systemContext = ctx

        val thread = HandlerThread("NoctisCore").apply { start() }
        val handler = Handler(thread.looper)
        workerThread = thread
        workerHandler = handler
        statusWriter.attachHandler(handler)

        if (ctx != null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    when (intent?.action) {
                        Intent.ACTION_SCREEN_OFF -> onScreenOff()
                        Intent.ACTION_SCREEN_ON -> onScreenOn()
                        Intent.ACTION_POWER_CONNECTED -> profileExecutor.dispatch(ProfileTrigger.CHARGING_ON)
                        Intent.ACTION_POWER_DISCONNECTED -> profileExecutor.dispatch(ProfileTrigger.CHARGING_OFF)
                        Intent.ACTION_BATTERY_LOW -> profileExecutor.dispatch(ProfileTrigger.BATTERY_LOW)
                        WifiManager.WIFI_STATE_CHANGED_ACTION -> {
                            val st = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)
                            if (st == WifiManager.WIFI_STATE_ENABLED) profileExecutor.dispatch(ProfileTrigger.WIFI_CONNECTED)
                            else if (st == WifiManager.WIFI_STATE_DISABLED) profileExecutor.dispatch(ProfileTrigger.WIFI_DISCONNECTED)
                        }
                    }
                }
            }
            systemReceiver = receiver
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_BATTERY_LOW)
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ctx.registerReceiver(receiver, filter, null, handler, Context.RECEIVER_EXPORTED)
                } else {
                    @Suppress("DEPRECATION")
                    ctx.registerReceiver(receiver, filter, null, handler)
                }
                xposed.log(Log.INFO, TAG, "Noctis receiver registered (screen_off/on, power, wifi); smartFreeze=${config.smartFreezePkgs.size}, bg=${config.bgRestrictPkgs.size}")
                statusWriter.recordEvent(RuntimeStatusWriter.EVENT_SYSTEM, "system_server", "AMS ready (freeze=${config.smartFreezePkgs.size}, bg=${config.bgRestrictPkgs.size})")
            }.onFailure { err ->
                xposed.log(Log.ERROR, TAG, "Failed to register system BroadcastReceiver!", err)
                statusWriter.recordEvent(RuntimeStatusWriter.EVENT_SYSTEM, "receiver_err", err.message ?: err.javaClass.simpleName)
            }
        } else {
            xposed.log(Log.WARN, TAG, "onSystemReady: systemContext is null; BroadcastReceiver not registered")
        }
        if (!settingsProviderHooked.get()) {
            attachSettingsProviderHooks(bridge.resolveLiveSettingsProviderClassLoader(ams))
        }
        handler.post { statusWriter.flushNow() }
        rescheduleImRelayPulse()
        clipboardHooks.onSystemReady()
        trafficOverlay.onSystemReady()
    }

    /**
     * Tracks real-time foreground app switches via ActivityRecord.setState to drive:
     * 1. AppLock verifyOnAppSwitch
     * 2. SmartStandby when app moves to background
     * 3. ProfileTrigger.APP_STOPPED
     */
    private fun hookActivityRecordSetState() {
        val hookName = "ActivityRecord.setState"
        runCatching {
            val clazz = Class.forName("com.android.server.wm.ActivityRecord", false, classLoader)
            val m = clazz.declaredMethods.firstOrNull { it.name == "setState" && it.parameterTypes.size == 2 }
            if (m == null) {
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            registerHook(m) { chain ->
                val result = chain.proceed()
                val stateName = chain.args.firstOrNull()?.toString()
                if (stateName == "RESUMED") {
                    val rec = chain.thisObject ?: return@registerHook result
                    val pkg = bridge.readField(rec, "packageName") as? String ?: return@registerHook result
                    val userId = (bridge.readField(rec, "mUserId") as? Int) ?: 0
                    val current = UserPkg(userId, pkg)
                    val prev = lastResumedPkg
                    if (prev != null && prev != current) {
                        lastResumedPkg = current
                        telemetry.recordForeground(pkg)
                        onForegroundAppSwitched(prev, current)
                    } else if (prev == null) {
                        lastResumedPkg = current
                        telemetry.recordForeground(pkg)
                    }
                }
                result
            }
            statusWriter.recordHook(hookName, "OK(1)")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun liveActiveNotifications(): Set<UserPkg> =
        bridge.getActiveNotificationPackages(nmsInstance, activeNotificationPkgs)

    private fun onForegroundAppSwitched(prev: UserPkg, current: UserPkg) {
        val cfg = config
        // Cancel any pending standby for the newly foregrounded app immediately
        pendingStandbyRunnables.remove(current)?.let { workerHandler?.removeCallbacks(it) }

        // 1. AppLock: verify on app switch (skip locking when switching to AppLockActivity itself)
        if (cfg.appLockEnabled && cfg.appLockOnAppSwitch && current.packageName != PolicyEngine.SELF_PACKAGE) {
            if (prev in cfg.appLockPkgs) {
                appLockUnlockedUntil.remove(prev.toKey())
            }
        }
        // 2. Smart Standby: debounced & cancellable background-switch standby with live notif/audio/window guards
        if (cfg.smartStandbyEnabled && prev in cfg.smartStandbyPkgs && prev !in cfg.residentPkgs) {
            pendingStandbyRunnables.remove(prev)?.let { workerHandler?.removeCallbacks(it) }
            val delayMs = if (cfg.standbyDelaySeconds <= 0) 350L else cfg.standbyDelaySeconds * 1000L
            val runnable = Runnable {
                pendingStandbyRunnables.remove(prev)
                val liveCfg = config
                val fg = lastResumedPkg ?: bridge.getForegroundPackage(amsInstance, atmsInstance)
                val audio = bridge.getActiveAudioFocusPackages(mediaFocusControl)
                val notifs = liveActiveNotifications()
                val visibleWindows = if (liveCfg.standbyBypassVisibleWindow) {
                    bridge.getVisibleWindowPackages(amsInstance)
                } else emptySet()
                if (PolicyEngine.shouldStandbyPackage(liveCfg, prev, fg, audio, notifs, visibleWindows)) {
                    applyStandbyToPackage(prev, "bg_switch")
                }
            }
            pendingStandbyRunnables[prev] = runnable
            workerHandler?.postDelayed(runnable, delayMs)
        }
        // 3. Profile: APP_STOPPED
        if (cfg.profileEnabled) {
            profileExecutor.dispatch(ProfileTrigger.APP_STOPPED, prev.packageName, prev.userId)
        }
        // 4. IM Push Delegate: auto-clear delegated notification when user opens the IM app
        if (cfg.imRelayEnabled && current in cfg.imRelayPkgs) {
            dispatchClearDelegatedPush(current)
        }
        // 5. Anti-Shake Sensor Off: mute accelerometer/gyroscope via native sensorservice
        if (!PolicyEngine.isProtectedCorePackage(current.packageName)) {
            val mode = cfg.sensorOffModes[current] ?: SensorOffMode.DEFAULT
            if (cfg.globalSensorOff || (cfg.sensorOffEnabled && mode == SensorOffMode.ALWAYS)) {
                workerHandler?.post { bridge.setSensorUidState(current.packageName, idle = true) }
            } else if (cfg.sensorOffEnabled && mode == SensorOffMode.ON_START) {
                workerHandler?.post { bridge.setSensorUidState(current.packageName, idle = true) }
                workerHandler?.postDelayed({
                    val latest = config
                    val stillAlways = latest.globalSensorOff ||
                        (latest.sensorOffEnabled && latest.sensorOffModes[current] == SensorOffMode.ALWAYS)
                    if (!stillAlways) {
                        bridge.setSensorUidState(current.packageName, idle = false)
                    }
                }, 5500L)
            }
        }
    }

    private fun syncSensorUidStates(prevCfg: NoctisConfig, newCfg: NoctisConfig) {
        val h = workerHandler ?: return
        val prevAlways = prevCfg.sensorOffModes.filterValues { it == SensorOffMode.ALWAYS }.keys.map { it.packageName }.toSet()
        val newAlways = if (newCfg.sensorOffEnabled) {
            newCfg.sensorOffModes.filterValues { it == SensorOffMode.ALWAYS }.keys.map { it.packageName }.toSet()
        } else emptySet()
        val toIdle = newAlways - prevAlways
        val toActive = prevAlways - newAlways
        if (toIdle.isEmpty() && toActive.isEmpty()) return
        h.post {
            toIdle.forEach { pkg ->
                if (!PolicyEngine.isProtectedCorePackage(pkg)) bridge.setSensorUidState(pkg, idle = true)
            }
            toActive.forEach { pkg ->
                if (!PolicyEngine.isProtectedCorePackage(pkg)) bridge.setSensorUidState(pkg, idle = false)
            }
        }
    }

    private fun hookActivityStarterResolve() {
        val hookName = "ActivityStarter.resolveActivity"
        runCatching {
            val reqClass = Class.forName("com.android.server.wm.ActivityStarter\$Request", false, classLoader)
            val methods = reqClass.declaredMethods.filter { it.name == "resolveActivity" }
            if (methods.isEmpty()) {
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            methods.forEach { method ->
                registerHook(method) { chain ->
                    if (reentrantResolveGuard.get() == true) return@registerHook chain.proceed()
                    val cfg = config
                    val req = chain.thisObject ?: return@registerHook chain.proceed()
                    val intent = bridge.readField(req, "intent") as? Intent ?: return@registerHook chain.proceed()
                    val rawUserId = (bridge.readField(req, "userId") as? Int) ?: 0
                    val userId = if (rawUserId < 0) 0 else rawUserId

                    // 0. 挂起模式 (SUSPEND) 无缝唤醒：拦截系统或桌面直接发出的 "应用已暂停/管理员锁定" 弹窗，直接解挂并还原原始意图或启动目标应用
                    val compNameStr = intent.component?.className.orEmpty()
                    if (cfg.enableOnLaunchEnabled &&
                        (compNameStr.contains("SuspendedAppActivity") || intent.action == "android.intent.action.SHOW_SUSPENDED_APP_DETAILS")
                    ) {
                        val suspendedPkg = intent.getStringExtra("com.android.internal.app.extra.SUSPENDED_PACKAGE")
                            ?: intent.getStringExtra("com.android.internal.app.extra.PACKAGE_NAME")
                            ?: intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME)
                            ?: intent.getStringExtra("android.intent.extra.PACKAGE_NAME")
                            ?: intent.getStringExtra("suspended_package")
                        val suspendedUserId = intent.getIntExtra(
                            "com.android.internal.app.extra.USER_ID",
                            intent.getIntExtra("android.intent.extra.USER_ID", userId)
                        ).let { if (it < 0) userId else it }
                        if (!suspendedPkg.isNullOrBlank()) {
                            val suspendedTarget = UserPkg(suspendedUserId, suspendedPkg)
                            if (PolicyEngine.shouldUnfreezeOnLaunch(cfg, suspendedTarget)) {
                                unfreezeIfNeeded(suspendedTarget, "suspend_tap_wake")
                                @Suppress("DEPRECATION")
                                val wrappedOrig = runCatching {
                                    intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                                }.getOrNull()
                                if (wrappedOrig != null) {
                                    intent.component = wrappedOrig.component
                                    intent.action = wrappedOrig.action
                                    intent.setDataAndType(wrappedOrig.data, wrappedOrig.type)
                                    intent.setPackage(wrappedOrig.`package`)
                                    wrappedOrig.extras?.let { intent.replaceExtras(it) }
                                } else {
                                    val launchIntent = systemContext?.packageManager?.getLaunchIntentForPackage(suspendedPkg)
                                    if (launchIntent?.component != null) {
                                        intent.component = launchIntent.component
                                        intent.action = Intent.ACTION_MAIN
                                        intent.addCategory(Intent.CATEGORY_LAUNCHER)
                                        intent.setPackage(suspendedPkg)
                                        intent.replaceExtras(android.os.Bundle())
                                    }
                                }
                            }
                        }
                    }

                    // 1. 移花接木
                    val comp = intent.component
                    if (comp != null && cfg.trampolineEnabled && cfg.trampolineRules.isNotEmpty()) {
                        val rule = PolicyEngine.findTrampolineTarget(cfg, comp.packageName, comp.className)
                        if (rule != null && rule.toPackage.isNotBlank() && rule.toActivity.isNotBlank()) {
                            intent.component = ComponentName(rule.toPackage, rule.toActivity)
                            statusWriter.recordEvent(
                                RuntimeStatusWriter.EVENT_TRAMPOLINE,
                                "${comp.packageName}/${comp.shortClassName}",
                                "-> ${rule.toPackage}/${rule.toActivity}"
                            )
                        }
                    }

                    // 2. 最近任务强制显示 / 隐藏（Intent 级预处理）
                    val explicitPkg = intent.component?.packageName ?: intent.`package`
                    if (!explicitPkg.isNullOrEmpty()) {
                        val up = UserPkg(userId, explicitPkg)
                        when (PolicyEngine.getRecentTaskMode(cfg, up)) {
                            PolicyEngine.RecentTaskExcludeMode.INCLUDE ->
                                intent.flags = intent.flags and Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS.inv()
                            PolicyEngine.RecentTaskExcludeMode.EXCLUDE ->
                                intent.addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                            PolicyEngine.RecentTaskExcludeMode.DEFAULT -> Unit
                        }
                    }

                    // 3. 按需自动解冻（显式）
                    if (!explicitPkg.isNullOrEmpty()) {
                        val target = UserPkg(userId, explicitPkg)
                        if (PolicyEngine.shouldUnfreezeOnLaunch(cfg, target)) {
                            unfreezeIfNeeded(target, "explicit_launch")
                        }
                        val res = chain.proceed()
                        applyRecentTaskActivityInfoOverride(cfg, req, intent, userId)
                        return@registerHook res
                    }

                    val result = chain.proceed()
                    applyRecentTaskActivityInfoOverride(cfg, req, intent, userId)

                    // 4a. 按需自动解冻（SUSPEND 隐式链接 / 深链 / 分享 / 快捷方式）：
                    // SUSPEND 模式下组件仍是 enabled，因此 resolveActivity 会返回非空 activityInfo（带 FLAG_SUSPENDED）。
                    // 必须在此立即解挂并清除内存里的 FLAG_SUSPENDED，否则后续会被系统拦截弹出 "管理员已暂停"！
                    val resolvedActInfo = bridge.readField(req, "activityInfo") as? ActivityInfo
                    if (cfg.enableOnLaunchEnabled && resolvedActInfo != null) {
                        val resolvedPkg = resolvedActInfo.packageName
                        val resolvedTarget = UserPkg(userId, resolvedPkg)
                        val appFlags = resolvedActInfo.applicationInfo?.flags ?: 0
                        val hasSuspendedFlag = (appFlags and ApplicationInfo.FLAG_SUSPENDED) != 0
                        if ((PolicyEngine.shouldUnfreezeOnLaunch(cfg, resolvedTarget) ||
                                (cfg.suspendKeepIconColorEnabled && PolicyEngine.isManagedFreezePackage(cfg, resolvedTarget))) &&
                            (hasSuspendedFlag || bridge.isPackageSuspended(resolvedPkg, userId))
                        ) {
                            unfreezeIfNeeded(resolvedTarget, "implicit_suspend_wake:${intent.scheme ?: intent.action}")
                            resolvedActInfo.applicationInfo?.let { ai ->
                                ai.flags = ai.flags and ApplicationInfo.FLAG_SUSPENDED.inv()
                            }
                        }
                    }

                    // 4b. 按需自动解冻（DISABLE 隐式深链/分享）
                    if (cfg.enableOnLaunchEnabled && resolvedActInfo == null) {
                        val candidates = cfg.effectiveEnableOnLaunchPkgs().filter { it.userId == userId }.toSet()
                        if (candidates.isNotEmpty()) {
                            val resolvedType = bridge.readField(req, "resolvedType") as? String
                            val matched = bridge.findMatchingDisabledCandidate(intent, resolvedType, userId, candidates)
                            if (matched != null && unfreezeIfNeeded(matched, "implicit_launch:${intent.scheme ?: intent.action}")) {
                                reentrantResolveGuard.set(true)
                                try {
                                    return@registerHook chain.proceed()
                                } finally {
                                    reentrantResolveGuard.set(false)
                                }
                            }
                        }
                    }
                    result
                }
            }
            statusWriter.recordHook(hookName, "OK(${methods.size})")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    /**
     * Universal catch-all for Android's "App paused / suspended by administrator" dialog:
     * Hooks ActivityStartInterceptor.interceptSuspendedPackageIfNeeded() so ANY launch path
     * (pinned shortcut, dynamic shortcut, deep link, URL from another app, widget, notification)
     * targeting a Noctis SUSPEND-frozen app seamlessly unsuspends the app + its dependencies
     * and proceeds with the EXACT original Intent instead of showing "管理员已锁定/暂停".
     */
    private fun hookActivityStartInterceptorSuspended() {
        val hookName = "ActivityStartInterceptor.suspended"
        runCatching {
            val clazz = Class.forName("com.android.server.wm.ActivityStartInterceptor", false, classLoader)
            val methods = clazz.declaredMethods.filter {
                it.name.contains("Suspend", ignoreCase = true) && it.returnType == Boolean::class.javaPrimitiveType
            }
            if (methods.isEmpty()) {
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            methods.forEach { method ->
                registerHook(method) { chain ->
                    val cfg = config
                    if (cfg.enableOnLaunchEnabled) {
                        val interceptor = chain.thisObject
                        if (interceptor != null) {
                            val aInfo = bridge.readField(interceptor, "mAInfo") as? ActivityInfo
                            val pkg = aInfo?.packageName
                            val userId = (bridge.readField(interceptor, "mUserId") as? Int)?.takeIf { it >= 0 } ?: 0
                            if (!pkg.isNullOrBlank()) {
                                val target = UserPkg(userId, pkg)
                                val appFlags = aInfo.applicationInfo?.flags ?: 0
                                val isSus = (appFlags and ApplicationInfo.FLAG_SUSPENDED) != 0 ||
                                    bridge.isPackageSuspended(pkg, userId)
                                if (isSus && (PolicyEngine.shouldUnfreezeOnLaunch(cfg, target) ||
                                        (cfg.suspendKeepIconColorEnabled && PolicyEngine.isManagedFreezePackage(cfg, target)))
                                ) {
                                    unfreezeIfNeeded(target, "interceptor_suspended_wake")
                                    aInfo.applicationInfo?.let { ai ->
                                        ai.flags = ai.flags and ApplicationInfo.FLAG_SUSPENDED.inv()
                                    }
                                    return@registerHook false
                                }
                            }
                        }
                    }
                    chain.proceed()
                }
            }
            statusWriter.recordHook(hookName, "OK(${methods.size})")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun hookActivityStarterExecuteRequest() {
        val hookName = "ActivityStarter.executeRequest"
        runCatching {
            val starterClass = Class.forName("com.android.server.wm.ActivityStarter", false, classLoader)
            val methods = starterClass.declaredMethods.filter { it.name == "executeRequest" }
            if (methods.isEmpty()) {
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            methods.forEach { method ->
                registerHook(method) { chain ->
                    val cfg = config
                    val req = chain.args.firstOrNull() ?: return@registerHook chain.proceed()
                    val intent = bridge.readField(req, "intent") as? Intent ?: return@registerHook chain.proceed()
                    val actInfo = bridge.readField(req, "activityInfo") as? android.content.pm.ActivityInfo
                    val targetPkg = actInfo?.packageName ?: intent.component?.packageName ?: intent.`package`
                    val targetClass = actInfo?.name ?: intent.component?.className
                    val rawUserId = (bridge.readField(req, "userId") as? Int) ?: 0
                    val userId = if (rawUserId < 0) 0 else rawUserId
                    val callingPkg = bridge.readField(req, "callingPackage") as? String
                    val callingUid = (bridge.readField(req, "callingUid") as? Int) ?: -1

                    if (!targetPkg.isNullOrEmpty() && targetPkg != PolicyEngine.SELF_PACKAGE) {
                        val target = UserPkg(userId, targetPkg)

                        // A. 打开其他应用 (4 modes: ALLOW / ASK / ALLOW_WHITELIST / BLOCK_ALL)
                        if (cfg.launchOtherAppEnabled && !callingPkg.isNullOrEmpty() && callingUid >= 10000) {
                            val callerUser = callingUid / 100000
                            val caller = UserPkg(callerUser, callingPkg)
                            when (PolicyEngine.evaluateLaunchOtherApp(cfg, caller, targetPkg)) {
                                PolicyEngine.LaunchOtherDecision.ALLOW -> Unit
                                PolicyEngine.LaunchOtherDecision.BLOCK -> {
                                    statusWriter.recordEvent(RuntimeStatusWriter.EVENT_LAUNCH_OTHER, caller.toKey(), "blocked -> $targetPkg")
                                    return@registerHook 102
                                }
                                PolicyEngine.LaunchOtherDecision.ASK -> {
                                    val pairKey = "$callingPkg|$targetPkg"
                                    val now = System.currentTimeMillis()
                                    var allowedUntil = launchOtherAllowedUntil[pairKey] ?: 0L
                                    if (now >= allowedUntil) {
                                        checkDiskToken(ConfigCodec.SYSTEM_LAUNCH_ALLOW_PATH, ::applyLaunchAllowToken)
                                        allowedUntil = launchOtherAllowedUntil[pairKey] ?: 0L
                                    }
                                    if (now >= allowedUntil) {
                                        statusWriter.recordEvent(RuntimeStatusWriter.EVENT_LAUNCH_OTHER, caller.toKey(), "ask -> $targetPkg")
                                        val askIntent = Intent().apply {
                                            component = ComponentName(PolicyEngine.SELF_PACKAGE, "io.github.noctis.ui.LaunchOtherAppAskActivity")
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                                            putExtra("caller_pkg", callingPkg)
                                            putExtra("caller_user_id", callerUser)
                                            putExtra("target_pkg", targetPkg)
                                            putExtra("target_user_id", userId)
                                            putExtra("intent_uri", intent.toUri(Intent.URI_INTENT_SCHEME))
                                            putExtra("original_intent", Intent(intent))
                                        }
                                        systemContext?.let { ctx -> runCatching { ctx.startActivity(askIntent) } }
                                        return@registerHook 102
                                    }
                                }
                            }
                        }

                        // B. 应用锁 (3 methods + 3 re-verify triggers + component whitelist)
                        if (cfg.appLockEnabled && target in cfg.appLockPkgs) {
                            val key = target.toKey()
                            val now = System.currentTimeMillis()
                            var unlockedUntil = appLockUnlockedUntil[key] ?: 0L
                            if (now >= unlockedUntil) {
                                checkDiskToken(ConfigCodec.SYSTEM_UNLOCK_PATH, ::applyUnlockToken)
                                unlockedUntil = appLockUnlockedUntil[key] ?: 0L
                            }
                            if (PolicyEngine.shouldRequireAppLock(cfg, target, targetClass, unlockedUntil, now)) {
                                statusWriter.recordEvent(RuntimeStatusWriter.EVENT_APPLOCK, key, "intercepted:${targetClass ?: "?"}")
                                val lockIntent = Intent().apply {
                                    component = ComponentName(PolicyEngine.SELF_PACKAGE, "io.github.noctis.ui.AppLockActivity")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                                    putExtra("target_pkg", targetPkg)
                                    putExtra("target_user_id", userId)
                                    putExtra("original_intent", Intent(intent))
                                }
                                systemContext?.let { ctx -> runCatching { ctx.startActivity(lockIntent) } }
                                return@registerHook 102
                            }
                        }

                        // C. 情景模式: APP_LAUNCHED
                        if (cfg.profileEnabled) {
                            profileExecutor.dispatch(ProfileTrigger.APP_LAUNCHED, targetPkg, userId)
                        }
                    }
                    chain.proceed()
                }
            }
            statusWriter.recordHook(hookName, "OK(${methods.size})")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private val querySmartWakeGuard = ThreadLocal.withInitial { false }

    /**
     * Smart Wake for pre-flight intent probes (e.g. Taobao/Meituan checking weixin:// / alipays://)
     * and Android Share sheets (ACTION_SEND): exposes frozen enableOnLaunch targets without showing them on Launcher.
     */
    private fun hookQueryIntentActivitiesForSmartWake() {
        val hookName = "ComputerEngine.smartWake"
        runCatching {
            val clazz = Class.forName("com.android.server.pm.ComputerEngine", false, classLoader)
            val methods = clazz.declaredMethods.filter {
                it.name == "queryIntentActivitiesInternal" &&
                    it.parameterTypes.size >= 5 &&
                    it.parameterTypes[0] == Intent::class.java
            }
            if (methods.isEmpty()) {
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            val matchDisabledFlag = PackageManager.MATCH_DISABLED_COMPONENTS.toLong()
            methods.forEach { method ->
                val flagIdx = method.parameterTypes.indexOfFirst {
                    it == Long::class.javaPrimitiveType || it == Int::class.javaPrimitiveType
                }.takeIf { it >= 2 } ?: 2
                val flagIsLong = method.parameterTypes[flagIdx] == Long::class.javaPrimitiveType
                // Last Int param in ComputerEngine.queryIntentActivitiesInternal is userId
                val userIdx = method.parameterTypes.indexOfLast { it == Int::class.javaPrimitiveType }

                registerHook(method) { chain ->
                    if (querySmartWakeGuard.get() == true) return@registerHook chain.proceed()
                    val cfg = config
                    val intent = chain.args.getOrNull(0) as? Intent ?: return@registerHook chain.proceed()
                    val rawFlags = when (val f = chain.args.getOrNull(flagIdx)) {
                        is Long -> f
                        is Int -> f.toLong()
                        else -> 0L
                    }
                    if ((rawFlags and matchDisabledFlag) != 0L) return@registerHook chain.proceed()

                    val explicitPkg = intent.component?.packageName ?: intent.`package`
                    val componentClass = intent.component?.className
                    if (!PolicyEngine.shouldExposeDisabledForIntentQuery(
                            config = cfg,
                            action = intent.action,
                            categories = intent.categories,
                            scheme = intent.scheme,
                            explicitPkg = explicitPkg,
                            componentClass = componentClass
                        )
                    ) {
                        return@registerHook chain.proceed()
                    }

                    val userId = (chain.args.getOrNull(userIdx) as? Int)?.let { if (it < 0) 0 else it } ?: 0
                    val wakeCandidates = cfg.effectiveEnableOnLaunchPkgs()
                        .asSequence()
                        .filter { it.userId == userId }
                        .map { it.packageName }
                        .toSet()
                    if (wakeCandidates.isEmpty()) return@registerHook chain.proceed()
                    if (!explicitPkg.isNullOrBlank() && explicitPkg !in wakeCandidates) {
                        return@registerHook chain.proceed()
                    }

                    val normalResult = chain.proceed()
                    val existingList = normalResult as? List<*> ?: return@registerHook normalResult
                    val alreadyHasTarget = existingList.any { item ->
                        val ri = item as? android.content.pm.ResolveInfo
                        val p = ri?.activityInfo?.packageName
                        p != null && p in wakeCandidates
                    }
                    if (alreadyHasTarget && !explicitPkg.isNullOrBlank()) return@registerHook normalResult

                    // Re-query with MATCH_DISABLED_COMPONENTS and merge ONLY disabled enableOnLaunch candidates
                    val newFlags = rawFlags or matchDisabledFlag
                    val patchedArgs = chain.args.toTypedArray()
                    patchedArgs[flagIdx] = if (flagIsLong) newFlags else newFlags.toInt()
                    querySmartWakeGuard.set(true)
                    val extraList = try {
                        runCatching { method.invoke(chain.thisObject, *patchedArgs) as? List<*> }.getOrNull()
                    } finally {
                        querySmartWakeGuard.set(false)
                    } ?: return@registerHook normalResult

                    val seenComps = hashSetOf<String>()
                    val merged = ArrayList<Any?>(existingList.size + 4)
                    for (item in existingList) {
                        val ri = item as? android.content.pm.ResolveInfo
                        if (ri?.activityInfo != null) {
                            seenComps += "${ri.activityInfo.packageName}/${ri.activityInfo.name}"
                        }
                        merged += item
                    }
                    var addedAny = false
                    for (item in extraList) {
                        val ri = item as? android.content.pm.ResolveInfo ?: continue
                        val ai = ri.activityInfo ?: continue
                        if (ai.name == "android.app.AppDetailsActivity") continue
                        if (ai.packageName !in wakeCandidates) continue
                        val compKey = "${ai.packageName}/${ai.name}"
                        if (compKey in seenComps) continue
                        if (bridge.isPackageDisabled(ai.packageName, userId) || bridge.isPackageSuspended(ai.packageName, userId)) {
                            seenComps += compKey
                            merged += ri
                            addedAny = true
                        }
                    }
                    if (addedAny) merged else normalResult
                }
            }
            statusWriter.recordHook(hookName, "OK(${methods.size})")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun hookLauncherAppsStartShortcut() {
        val hookName = "LauncherApps.startShortcut"
        runCatching {
            val clazz = Class.forName("com.android.server.pm.LauncherAppsService\$LauncherAppsImpl", false, classLoader)
            var hooked = 0
            fun extractUserIdFromArgs(args: List<Any?>): Int {
                val uh = args.firstOrNull { it is android.os.UserHandle } as? android.os.UserHandle
                if (uh != null) {
                    val id = runCatching { uh.javaClass.getMethod("getIdentifier").invoke(uh) as? Int }.getOrNull()
                    if (id != null && id >= 0) return id
                }
                return (args.lastOrNull { it is Int } as? Int)?.takeIf { it >= 0 }
                    ?: (args.firstOrNull { it is Int } as? Int)?.takeIf { it >= 0 }
                    ?: 0
            }

            // Cover ALL shortcut launch & lookup paths on Android 12-17:
            // startShortcut / startShortcutInner / startShortcutAsUser / getShortcutIntent
            clazz.declaredMethods.filter {
                it.name == "startShortcut" ||
                    it.name == "startShortcutInner" ||
                    it.name == "startShortcutAsUser" ||
                    it.name == "getShortcutIntent"
            }.forEach { method ->
                registerHook(method) { chain ->
                    val cfg = config
                    if (cfg.enableOnLaunchEnabled) {
                        val userId = extractUserIdFromArgs(chain.args)
                        // Check every String arg that looks like a managed target package
                        // (e.g. args[1] in startShortcut/getShortcutIntent, args[3] in startShortcutInner)
                        val candidatePkgs = chain.args
                            .mapIndexedNotNull { idx, v ->
                                val s = v as? String
                                if (idx > 0 && !s.isNullOrBlank() && s.contains('.')) s else null
                            }
                            .distinct()
                        for (pkg in candidatePkgs) {
                            val target = UserPkg(userId, pkg)
                            if (PolicyEngine.shouldUnfreezeOnLaunch(cfg, target)) {
                                unfreezeIfNeeded(target, "launcher_shortcut:${method.name}")
                                break
                            }
                        }
                    }
                    chain.proceed()
                }
                hooked++
            }
            // Seamless SUSPEND desktop icon tap: unsuspend + wake dependencies BEFORE LauncherApps checks suspended state
            clazz.declaredMethods.filter { it.name == "startActivityAsUser" || it.name == "startMainActivity" }.forEach { method ->
                registerHook(method) { chain ->
                    if (launcherAppsImplRef == null && chain.thisObject != null) {
                        launcherAppsImplRef = chain.thisObject
                    }
                    val cfg = config
                    if (cfg.enableOnLaunchEnabled || cfg.suspendKeepIconColorEnabled) {
                        val comp = chain.args.firstOrNull { it is ComponentName } as? ComponentName
                        val pkg = comp?.packageName
                        val userId = extractUserIdFromArgs(chain.args)
                        if (!pkg.isNullOrBlank()) {
                            val target = UserPkg(userId, pkg)
                            if (PolicyEngine.shouldUnfreezeOnLaunch(cfg, target) ||
                                (cfg.suspendKeepIconColorEnabled && PolicyEngine.isManagedFreezePackage(cfg, target))
                            ) {
                                unfreezeIfNeeded(target, "launcher_icon_tap")
                            }
                        }
                    }
                    chain.proceed()
                }
                hooked++
            }
            statusWriter.recordHook(hookName, if (hooked > 0) "OK($hooked)" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    /**
     * Keeps SUSPEND-frozen app icons full-color (no graying/desaturation) on both System Launchers
     * and third-party launchers (Nova / Lawnchair / Pixel Launcher / HyperOS / Niagara) while keeping
     * real system suspension + zero-RAM enforcement 100% intact.
     *
     * Covers ALL Android 12-17 launcher discovery & live-notification channels:
     * 1. LauncherAppsImpl.getLauncherActivities / resolveLauncherActivityInternal / getApplicationInfo
     * 2. LauncherAppsImpl$MyPackageMonitor.onPackagesSuspended (blocks live gray-out callbacks)
     * 3. IPackageManagerBase / PackageManagerService (Home Launcher callers only: isPackageSuspendedForUser,
     *    getApplicationInfo, getActivityInfo, queryIntentActivities)
     * 4. IntentFirewall.checkBroadcast (drops ACTION_PACKAGES_SUSPENDED only for Home Launcher receivers)
     */
    private fun hookSuspendedLauncherIconColor() {
        val hookName = "Launcher.suspendColor"
        var hooked = 0
        runCatching {
            val laClass = Class.forName("com.android.server.pm.LauncherAppsService\$LauncherAppsImpl", false, classLoader)

            fun extractUserId(args: List<Any?>): Int {
                val uh = args.firstOrNull { it is UserHandle } as? UserHandle
                if (uh != null) {
                    val id = runCatching { uh.javaClass.getMethod("getIdentifier").invoke(uh) as? Int }.getOrNull()
                    if (id != null && id >= 0) return id
                }
                return (args.lastOrNull { it is Int } as? Int)?.takeIf { it >= 0 } ?: 0
            }

            // Capture LauncherAppsImpl when listeners register too
            laClass.declaredMethods.filter { it.name == "addOnAppsChangedListener" }.forEach { m ->
                registerHook(m) { chain ->
                    if (chain.thisObject != null) launcherAppsImplRef = chain.thisObject
                    chain.proceed()
                }
            }

            // 1a. LauncherAppsImpl.getLauncherActivities -> clear FLAG_SUSPENDED on cloned ActivityInfo
            laClass.declaredMethods.filter { it.name == "getLauncherActivities" }.forEach { m ->
                registerHook(m) { chain ->
                    if (chain.thisObject != null) launcherAppsImplRef = chain.thisObject
                    val result = chain.proceed() ?: return@registerHook null
                    val cfg = config
                    if (!cfg.suspendKeepIconColorEnabled) return@registerHook result
                    val callingPkg = chain.args.firstOrNull() as? String
                    val userId = extractUserId(chain.args)
                    runCatching {
                        val list = result.javaClass.getMethod("getList").invoke(result) as? List<*>
                        if (list != null) {
                            for (item in list) {
                                if (item == null) continue
                                stripSuspendedOnLauncherActivityInfo(item, cfg, userId, callingPkg)
                            }
                        }
                    }
                    result
                }
                hooked++
            }

            // 1b. LauncherAppsImpl.resolveLauncherActivityInternal -> clear FLAG_SUSPENDED on cloned ActivityInfo
            laClass.declaredMethods.filter { it.name == "resolveLauncherActivityInternal" }.forEach { m ->
                registerHook(m) { chain ->
                    if (chain.thisObject != null) launcherAppsImplRef = chain.thisObject
                    val result = chain.proceed() ?: return@registerHook null
                    val cfg = config
                    if (!cfg.suspendKeepIconColorEnabled) return@registerHook result
                    val callingPkg = chain.args.firstOrNull() as? String
                    val userId = extractUserId(chain.args)
                    runCatching { stripSuspendedOnLauncherActivityInfo(result, cfg, userId, callingPkg) }
                    result
                }
                hooked++
            }

            // 1c. LauncherAppsImpl.getApplicationInfo -> return cloned ApplicationInfo without FLAG_SUSPENDED
            laClass.declaredMethods.filter { it.name == "getApplicationInfo" }.forEach { m ->
                registerHook(m) { chain ->
                    if (chain.thisObject != null) launcherAppsImplRef = chain.thisObject
                    val result = chain.proceed() as? ApplicationInfo ?: return@registerHook null
                    val cfg = config
                    if (!cfg.suspendKeepIconColorEnabled) return@registerHook result
                    val callingPkg = chain.args.getOrNull(0) as? String
                    val pkg = (chain.args.getOrNull(1) as? String) ?: result.packageName ?: return@registerHook result
                    val userId = extractUserId(chain.args)
                    if (PolicyEngine.shouldMaskSuspendedForLauncher(cfg, UserPkg(userId, pkg), callingPkg)) {
                        return@registerHook cloneApplicationInfoWithoutSuspended(result) ?: result
                    }
                    result
                }
                hooked++
            }

            // 2. LauncherAppsImpl$MyPackageMonitor.onPackagesSuspended -> suppress live gray-out notifications
            runCatching {
                val monClass = Class.forName(
                    "com.android.server.pm.LauncherAppsService\$LauncherAppsImpl\$MyPackageMonitor",
                    false,
                    classLoader
                )
                monClass.declaredMethods.filter { it.name == "onPackagesSuspended" }.forEach { m ->
                    registerHook(m) { chain ->
                        if (launcherAppsImplRef == null && chain.thisObject != null) {
                            launcherAppsImplRef = bridge.readField(chain.thisObject!!, "this\$0")
                        }
                        val cfg = config
                        if (!cfg.suspendKeepIconColorEnabled) return@registerHook chain.proceed()
                        val rawPkgs = chain.args.firstOrNull() as? Array<*> ?: return@registerHook chain.proceed()
                        val userId = runCatching {
                            (chain.thisObject?.javaClass?.getMethod("getChangingUserId")?.invoke(chain.thisObject) as? Int)
                                ?.takeIf { it >= 0 }
                        }.getOrNull() ?: 0
                        val remaining = ArrayList<String>(rawPkgs.size)
                        var filteredAny = false
                        for (item in rawPkgs) {
                            val p = item as? String ?: continue
                            if (PolicyEngine.isManagedFreezePackage(cfg, UserPkg(userId, p))) {
                                filteredAny = true
                            } else {
                                remaining += p
                            }
                        }
                        if (!filteredAny) return@registerHook chain.proceed()
                        if (remaining.isEmpty()) return@registerHook null
                        val patchedArgs = chain.args.toTypedArray()
                        patchedArgs[0] = remaining.toTypedArray()
                        chain.proceed(patchedArgs)
                    }
                    hooked++
                }
            }

            // 3. IPackageManagerBase (Android 13-17) / PackageManagerService (Android 12) for Home Launchers only
            //    (strictly skips callingUid < 10000 so system_server / Settings / Noctis always see true suspension!)
            val pmBinderClass = runCatching {
                Class.forName("com.android.server.pm.IPackageManagerBase", false, classLoader)
            }.getOrElse {
                Class.forName("com.android.server.pm.PackageManagerService", false, classLoader)
            }
            val parceledListSliceClass = runCatching {
                Class.forName("android.content.pm.ParceledListSlice", false, classLoader)
            }.getOrNull()
            val sliceCtor = runCatching {
                parceledListSliceClass?.getConstructor(List::class.java)
            }.getOrNull()

            pmBinderClass.declaredMethods.filter {
                it.name == "isPackageSuspendedForUser" && it.parameterTypes.size >= 2 && it.parameterTypes[0] == String::class.java
            }.forEach { m ->
                registerHook(m) { chain ->
                    val callingUid = Binder.getCallingUid()
                    if (callingUid >= 10000) {
                        val cfg = config
                        if (cfg.suspendKeepIconColorEnabled) {
                            val pkg = chain.args.getOrNull(0) as? String
                            val userId = (chain.args.getOrNull(1) as? Int)?.takeIf { it >= 0 } ?: 0
                            if (!pkg.isNullOrBlank() &&
                                PolicyEngine.isManagedFreezePackage(cfg, UserPkg(userId, pkg)) &&
                                isHomeLauncherUid(callingUid)
                            ) {
                                return@registerHook false
                            }
                        }
                    }
                    chain.proceed()
                }
                hooked++
            }

            pmBinderClass.declaredMethods.filter {
                it.name == "getApplicationInfo" && it.parameterTypes.size == 3 && it.parameterTypes[0] == String::class.java
            }.forEach { m ->
                registerHook(m) { chain ->
                    val result = chain.proceed() as? ApplicationInfo ?: return@registerHook null
                    val callingUid = Binder.getCallingUid()
                    if (callingUid >= 10000 && (result.flags and ApplicationInfo.FLAG_SUSPENDED) != 0) {
                        val cfg = config
                        if (cfg.suspendKeepIconColorEnabled) {
                            val pkg = (chain.args.getOrNull(0) as? String) ?: result.packageName ?: return@registerHook result
                            val userId = (chain.args.getOrNull(2) as? Int)?.takeIf { it >= 0 } ?: 0
                            if (PolicyEngine.isManagedFreezePackage(cfg, UserPkg(userId, pkg)) &&
                                isHomeLauncherUid(callingUid)
                            ) {
                                return@registerHook cloneApplicationInfoWithoutSuspended(result) ?: result
                            }
                        }
                    }
                    result
                }
                hooked++
            }

            pmBinderClass.declaredMethods.filter {
                it.name == "getActivityInfo" && it.parameterTypes.size == 3 && it.parameterTypes[0] == ComponentName::class.java
            }.forEach { m ->
                registerHook(m) { chain ->
                    val result = chain.proceed() as? ActivityInfo ?: return@registerHook null
                    val callingUid = Binder.getCallingUid()
                    val appFlags = result.applicationInfo?.flags ?: 0
                    if (callingUid >= 10000 && (appFlags and ApplicationInfo.FLAG_SUSPENDED) != 0) {
                        val cfg = config
                        if (cfg.suspendKeepIconColorEnabled) {
                            val pkg = result.packageName ?: return@registerHook result
                            val userId = (chain.args.getOrNull(2) as? Int)?.takeIf { it >= 0 } ?: 0
                            if (PolicyEngine.isManagedFreezePackage(cfg, UserPkg(userId, pkg)) &&
                                isHomeLauncherUid(callingUid)
                            ) {
                                return@registerHook cloneActivityInfoWithoutSuspended(result) ?: result
                            }
                        }
                    }
                    result
                }
                hooked++
            }

            pmBinderClass.declaredMethods.filter {
                it.name == "queryIntentActivities" && it.parameterTypes.size == 4 && it.parameterTypes[0] == Intent::class.java
            }.forEach { m ->
                registerHook(m) { chain ->
                    val result = chain.proceed() ?: return@registerHook null
                    val callingUid = Binder.getCallingUid()
                    if (callingUid < 10000) return@registerHook result
                    val cfg = config
                    if (!cfg.suspendKeepIconColorEnabled || !isHomeLauncherUid(callingUid)) return@registerHook result
                    val userId = (chain.args.getOrNull(3) as? Int)?.takeIf { it >= 0 } ?: 0
                    runCatching {
                        val list = result.javaClass.getMethod("getList").invoke(result) as? List<*> ?: return@runCatching result
                        var mutated = false
                        val out = ArrayList<Any?>(list.size)
                        for (item in list) {
                            val ri = item as? ResolveInfo
                            val ai = ri?.activityInfo
                            val pkg = ai?.packageName
                            val appFlags = ai?.applicationInfo?.flags ?: 0
                            if (ri != null && ai != null && !pkg.isNullOrBlank() &&
                                (appFlags and ApplicationInfo.FLAG_SUSPENDED) != 0 &&
                                PolicyEngine.isManagedFreezePackage(cfg, UserPkg(userId, pkg))
                            ) {
                                val clonedAi = cloneActivityInfoWithoutSuspended(ai)
                                if (clonedAi != null) {
                                    val clonedRi = ResolveInfo(ri).apply { activityInfo = clonedAi }
                                    out += clonedRi
                                    mutated = true
                                    continue
                                }
                            }
                            out += item
                        }
                        if (mutated && sliceCtor != null) sliceCtor.newInstance(out) else result
                    }.getOrDefault(result)
                }
                hooked++
            }

            statusWriter.recordHook(hookName, if (hooked > 0) "OK($hooked)" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun cloneApplicationInfoWithoutSuspended(orig: ApplicationInfo): ApplicationInfo? {
        if ((orig.flags and ApplicationInfo.FLAG_SUSPENDED) == 0) return null
        return ApplicationInfo(orig).apply {
            flags = flags and ApplicationInfo.FLAG_SUSPENDED.inv()
        }
    }

    private fun cloneActivityInfoWithoutSuspended(orig: ActivityInfo): ActivityInfo? {
        val origApp = orig.applicationInfo ?: return null
        if ((origApp.flags and ApplicationInfo.FLAG_SUSPENDED) == 0) return null
        val clonedAi = ActivityInfo(orig)
        val clonedApp = ApplicationInfo(origApp)
        clonedApp.flags = clonedApp.flags and ApplicationInfo.FLAG_SUSPENDED.inv()
        clonedAi.applicationInfo = clonedApp
        return clonedAi
    }

    private fun stripSuspendedOnLauncherActivityInfo(
        launcherActivityInfoInternal: Any,
        cfg: NoctisConfig,
        userId: Int,
        callingPkg: String?
    ) {
        val ai = (bridge.readField(launcherActivityInfoInternal, "mActivityInfo") as? ActivityInfo)
            ?: runCatching {
                launcherActivityInfoInternal.javaClass.getMethod("getActivityInfo")
                    .invoke(launcherActivityInfoInternal) as? ActivityInfo
            }.getOrNull()
            ?: return
        val pkg = ai.packageName ?: return
        if (!PolicyEngine.shouldMaskSuspendedForLauncher(cfg, UserPkg(userId, pkg), callingPkg)) return
        val clonedAi = cloneActivityInfoWithoutSuspended(ai) ?: return
        bridge.writeField(launcherActivityInfoInternal, "mActivityInfo", clonedAi)
    }

    /**
     * O(1) cached check whether [uid] belongs to an installed Home Launcher (ACTION_MAIN + CATEGORY_HOME),
     * excluding system UIDs, Noctis itself, and Android Settings.
     */
    private fun isHomeLauncherUid(uid: Int): Boolean {
        if (uid < 10000) return false
        val appId = uid % 100000
        val now = SystemClock.uptimeMillis()
        if (cachedHomeLauncherAppIds.isEmpty() || now - cachedHomeLauncherRefreshMs > 30_000L) {
            if (homeUidQueryGuard.get() != true) {
                homeUidQueryGuard.set(true)
                try {
                    val ctx = systemContext
                    if (ctx != null) {
                        val homeAppIds = HashSet<Int>()
                        val token = Binder.clearCallingIdentity()
                        try {
                            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                            val resolved = runCatching {
                                ctx.packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_ALL)
                            }.getOrDefault(emptyList())
                            for (ri in resolved) {
                                val pkg = ri.activityInfo?.packageName ?: continue
                                if (pkg == PolicyEngine.SELF_PACKAGE || pkg == "com.android.settings" || pkg == "android") continue
                                val appUid = ri.activityInfo?.applicationInfo?.uid ?: continue
                                if (appUid >= 10000) homeAppIds += (appUid % 100000)
                            }
                        } finally {
                            Binder.restoreCallingIdentity(token)
                        }
                        if (homeAppIds.isNotEmpty()) {
                            cachedHomeLauncherAppIds = homeAppIds
                            cachedHomeLauncherRefreshMs = now
                        }
                    }
                } finally {
                    homeUidQueryGuard.set(false)
                }
            }
        }
        return appId in cachedHomeLauncherAppIds
    }

    private fun resolveLauncherAppsImpl(): Any? {
        launcherAppsImplRef?.let { return it }
        val binder = runCatching {
            val sm = Class.forName("android.os.ServiceManager", false, classLoader)
            sm.getMethod("getService", String::class.java).invoke(null, "launcherapps")
        }.getOrNull()
        if (binder != null && binder.javaClass.name.contains("LauncherAppsImpl")) {
            launcherAppsImplRef = binder
            return binder
        }
        return null
    }

    /**
     * Immediately notifies registered launchers when the user toggles "挂起保持彩色图标" ON/OFF
     * so already-suspended icons switch between gray and full color without restarting the launcher!
     */
    private fun syncLauncherSuspendedIconColor(prevCfg: NoctisConfig, newCfg: NoctisConfig) {
        if (prevCfg.suspendKeepIconColorEnabled == newCfg.suspendKeepIconColorEnabled) return
        val h = workerHandler ?: return
        val keepColor = newCfg.suspendKeepIconColorEnabled
        h.post {
            val laImpl = resolveLauncherAppsImpl() ?: return@post
            val managed = linkedSetOf<UserPkg>().apply {
                addAll(newCfg.smartFreezePkgs)
                addAll(newCfg.freezeDependencies.keys)
                newCfg.freezeDependencies.values.forEach { addAll(it) }
                newCfg.freezeGroups.forEach { addAll(it.packages) }
                if (newCfg.imRelayEnabled) addAll(newCfg.imRelayPkgs)
            }
            val suspendedByUser = linkedMapOf<Int, MutableList<String>>()
            for (target in managed) {
                if (!PolicyEngine.isManagedFreezePackage(newCfg, target)) continue
                if (bridge.isPackageSuspended(target.packageName, target.userId)) {
                    suspendedByUser.getOrPut(target.userId) { mutableListOf() }.add(target.packageName)
                }
            }
            if (suspendedByUser.isEmpty()) return@post
            val cbHandler = bridge.readField(laImpl, "mCallbackHandler") as? Handler ?: return@post
            val listeners = bridge.readField(laImpl, "mListeners") ?: return@post
            cbHandler.post {
                runCatching {
                    val userHandleOf = UserHandle::class.java.getMethod("of", Int::class.javaPrimitiveType)
                    val beginM = listeners.javaClass.getMethod("beginBroadcast")
                    val finishM = listeners.javaClass.getMethod("finishBroadcast")
                    val getItemM = listeners.javaClass.getMethod("getBroadcastItem", Int::class.javaPrimitiveType)
                    val getCookieM = listeners.javaClass.getMethod("getBroadcastCookie", Int::class.javaPrimitiveType)

                    val n = (beginM.invoke(listeners) as? Int) ?: 0
                    try {
                        for (i in 0 until n) {
                            val listener = getItemM.invoke(listeners, i) ?: continue
                            val cookie = getCookieM.invoke(listeners, i)
                            val cookiePkg = cookie?.let { bridge.readField(it, "packageName") as? String }
                            if (cookiePkg == PolicyEngine.SELF_PACKAGE || cookiePkg == "com.android.settings") continue
                            for ((userId, pkgList) in suspendedByUser) {
                                val uh = userHandleOf.invoke(null, userId) as? UserHandle ?: continue
                                val pkgArray = pkgList.toTypedArray()
                                runCatching {
                                    if (keepColor) {
                                        val m = listener.javaClass.methods.firstOrNull {
                                            it.name == "onPackagesUnsuspended" && it.parameterTypes.size == 2
                                        }
                                        m?.invoke(listener, uh, pkgArray)
                                    } else {
                                        val m = listener.javaClass.methods.firstOrNull {
                                            it.name == "onPackagesSuspended" && it.parameterTypes.size >= 2
                                        }
                                        if (m != null) {
                                            when (m.parameterTypes.size) {
                                                2 -> m.invoke(listener, uh, pkgArray)
                                                else -> m.invoke(listener, uh, pkgArray, null)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } finally {
                        finishM.invoke(listeners)
                    }
                    statusWriter.recordEvent(
                        RuntimeStatusWriter.EVENT_SYSTEM,
                        "suspend_icon_color",
                        "Refreshed ${suspendedByUser.values.sumOf { it.size }} icons (keepColor=$keepColor)"
                    )
                }.onFailure {
                    xposed.log(Log.WARN, TAG, "syncLauncherSuspendedIconColor failed", it)
                }
            }
        }
    }

    /**
     * Also overrides ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS (declared statically in AndroidManifest.xml)
     * so "强制显示最近任务" works on apps declaring android:excludeFromRecents="true".
     */
    private fun applyRecentTaskActivityInfoOverride(cfg: NoctisConfig, req: Any, intent: Intent, userId: Int) {
        if (cfg.recentForceIncludePkgs.isEmpty() && cfg.recentForceExcludePkgs.isEmpty()) return
        val actInfo = bridge.readField(req, "activityInfo") as? ActivityInfo ?: return
        val pkg = actInfo.packageName ?: return
        when (PolicyEngine.getRecentTaskMode(cfg, UserPkg(userId, pkg))) {
            PolicyEngine.RecentTaskExcludeMode.INCLUDE -> {
                intent.flags = intent.flags and Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS.inv()
                actInfo.flags = actInfo.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS.inv()
            }
            PolicyEngine.RecentTaskExcludeMode.EXCLUDE -> {
                intent.addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            }
            PolicyEngine.RecentTaskExcludeMode.DEFAULT -> Unit
        }
    }

    /**
     * Hooks RecentTasks.notifyTaskRemoved(Task, boolean wasTrimmed, boolean killProcess) directly
     * via declaredMethods (handles package-private/private visibility cleanly across Android 12-17
     * and auto-unhooks on LSPosed hot reload). Skips passive system trims (wasTrimmed=true).
     */
    private fun hookRecentTasksNotifyRemoved() {
        val hookName = "RecentTasks.callback"
        runCatching {
            val rtClass = Class.forName("com.android.server.wm.RecentTasks", false, classLoader)
            val methods = rtClass.declaredMethods.filter { it.name == "notifyTaskRemoved" }
            if (methods.isEmpty()) {
                // Fallback: package-private registerCallback via declaredMethods if notifyTaskRemoved is renamed
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            methods.forEach { m ->
                registerHook(m) { chain ->
                    val task = chain.args.getOrNull(0)
                    val wasTrimmed = (chain.args.getOrNull(1) as? Boolean) == true
                    val res = chain.proceed()
                    if (task != null && !wasTrimmed) {
                        handleTaskRemoved(task, source = "recent_cb")
                    }
                    res
                }
            }
            statusWriter.recordHook(hookName, "OK(${methods.size})")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun hookAtmsRemoveTask() {
        val hookName = "ATMS.removeTask"
        runCatching {
            val atmsClass = Class.forName("com.android.server.wm.ActivityTaskManagerService", false, classLoader)
            val taskClass = Class.forName("com.android.server.wm.Task", false, classLoader)
            val method = atmsClass.declaredMethods.firstOrNull {
                it.name == "removeTask" && it.parameterTypes.size == 1 && it.parameterTypes[0] == taskClass
            }
            if (method == null) {
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            registerHook(method) { chain ->
                val task = chain.args.firstOrNull()
                val target = if (task != null) bridge.extractTaskUserPkg(task) else null
                val taskId = if (task != null) (bridge.readField(task, "mTaskId") as? Int) ?: -1 else -1
                val result = chain.proceed()
                if (target != null) {
                    handleTaskRemovedResolved(target, taskId, source = "atms")
                }
                result
            }
            statusWriter.recordHook(hookName, "OK(1)")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun handleTaskRemoved(task: Any, source: String) {
        val target = bridge.extractTaskUserPkg(task) ?: return
        val taskId = (bridge.readField(task, "mTaskId") as? Int) ?: -1
        handleTaskRemovedResolved(target, taskId, source)
    }

    private fun handleTaskRemovedResolved(target: UserPkg, taskId: Int, source: String) {
        val now = SystemClock.uptimeMillis()
        val dedupKey = "${target.toKey()}#$taskId"
        val prev = recentTaskRemovalDedup.put(dedupKey, now)
        if (prev != null && now - prev < 600L) return
        if (recentTaskRemovalDedup.size > 64) {
            recentTaskRemovalDedup.entries.removeIf { now - it.value > 5000L }
        }

        val cfg = config
        // AppLock: verify on task removed
        if (cfg.appLockEnabled && cfg.appLockOnTaskRemoved && target in cfg.appLockPkgs) {
            appLockUnlockedUntil.remove(target.toKey())
        }
        if (cfg.profileEnabled) {
            profileExecutor.dispatch(ProfileTrigger.TASK_REMOVED, target.packageName, target.userId)
        }

        val needClean = cfg.cleanOnTaskRemovedEnabled && target in cfg.taskRemovalCleanPkgs
        val needFreeze = cfg.smartFreezeOnTaskRemovedEnabled && target in cfg.smartFreezePkgs
        if (!needClean && !needFreeze) return

        // Delay 350ms so RecentTasks finishes removing the swiped task before we inspect remaining tasks,
        // foreground state, live notifications, audio focus, and live VPN owner packages.
        workerHandler?.postDelayed({
            val liveCfg = config
            val fg = lastResumedPkg ?: bridge.getForegroundPackage(amsInstance, atmsInstance)
            val remainingTasks = bridge.getRecentTaskPackages(atmsInstance, listOf(0, target.userId))
            val audioPkgs = bridge.getActiveAudioFocusPackages(mediaFocusControl)
            val notifs = liveActiveNotifications()
            val vpnPkgs = if (liveCfg.taskRemovalSkipVpn) {
                bridge.getActiveVpnPackages(systemContext, listOf(0, target.userId))
            } else emptySet()

            if (liveCfg.cleanOnTaskRemovedEnabled &&
                PolicyEngine.shouldForceStopOnTaskRemoved(
                    config = liveCfg,
                    target = target,
                    audioFocusPkgs = audioPkgs,
                    activeNotificationPkgs = notifs,
                    activeVpnPkgs = vpnPkgs,
                    foreground = fg,
                    remainingTaskPkgs = remainingTasks
                )
            ) {
                val ams = amsInstance
                if (ams != null && bridge.forceStopPackage(ams, target.packageName, target.userId)) {
                    statusWriter.recordEvent(RuntimeStatusWriter.EVENT_FORCE_STOP, target.toKey(), "task_removed:$source")
                }
            }

            if (liveCfg.smartFreezeOnTaskRemovedEnabled &&
                PolicyEngine.shouldFreezeOnTaskRemoved(
                    config = liveCfg,
                    target = target,
                    audioFocusPkgs = audioPkgs,
                    activeNotificationPkgs = notifs,
                    foreground = fg,
                    remainingTaskPkgs = remainingTasks
                )
            ) {
                freezeSingleInternal(target, liveCfg.freezeMethod, "task_removed:${liveCfg.freezeMethod.name}")
            }
        }, 350L)
    }

    private fun hookMediaFocusControl() {
        val hookName = "MediaFocusControl"
        runCatching {
            val clazz = Class.forName("com.android.server.audio.MediaFocusControl", false, classLoader)
            val ctors = clazz.declaredConstructors
            ctors.forEach { ctor ->
                registerHook(ctor) { chain ->
                    val res = chain.proceed()
                    chain.thisObject?.let { mediaFocusControl = it }
                    res
                }
            }
            val reqMethods = clazz.declaredMethods.filter { it.name == "requestAudioFocus" }
            reqMethods.forEach { method ->
                registerHook(method) { chain ->
                    if (mediaFocusControl == null) chain.thisObject?.let { mediaFocusControl = it }
                    val cfg = config
                    if (cfg.audioFocusHistoryEnabled) {
                        // requestAudioFocus(AudioAttributes, int focusChangeHint, IBinder, IAudioFocusDispatcher, String clientId, String callingPackageName, ...)
                        val focusHint = (chain.args.getOrNull(1) as? Int) ?: 0
                        val pkg = chain.args.getOrNull(5) as? String ?: ""
                        if (pkg.isNotEmpty() && pkg != "android" && pkg != "com.android.systemui") {
                            statusWriter.recordAudioFocus(pkg, 0, focusHint)
                        }
                    }
                    chain.proceed()
                }
            }
            statusWriter.recordHook(hookName, "OK(${ctors.size}+${reqMethods.size})")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    /**
     * Experimental Push Delegate (实验性 FCM / 厂商推送免唤醒代收，可能漏推或丢消息):
     * Hooks BroadcastController / AMS.broadcastIntentLocked BEFORE Android filters out stopped/frozen apps.
     */
    private fun hookAmsBroadcastPushDelegate() {
        val hookName = "AMS.pushDelegate"
        runCatching {
            val candidateClasses = listOf(
                // Android 14 / 15 / 16 / 17 moved broadcastIntentLocked into BroadcastController
                "com.android.server.am.BroadcastController",
                // Android 12 / 13 kept broadcastIntentLocked directly on ActivityManagerService
                "com.android.server.am.ActivityManagerService"
            )
            var hooked = 0
            var matchedClassLabel = ""

            for (clsName in candidateClasses) {
                val clazz = runCatching { Class.forName(clsName, false, classLoader) }.getOrNull() ?: continue
                // Hook ONLY broadcastIntentLockedTraced if present (avoids double-hooking outer + inner wrapper!)
                val tracedMethods = clazz.declaredMethods.filter { m ->
                    m.name == "broadcastIntentLockedTraced" && m.parameterTypes.any { it == Intent::class.java }
                }
                val methods = tracedMethods.ifEmpty {
                    clazz.declaredMethods.filter { m ->
                        m.name == "broadcastIntentLocked" && m.parameterTypes.any { it == Intent::class.java }
                    }
                }
                if (methods.isEmpty()) continue
                if (matchedClassLabel.isEmpty()) matchedClassLabel = clsName.substringAfterLast('.')
                methods.forEach { method ->
                    val intentIdx = method.parameterTypes.indexOfFirst { it == Intent::class.java }
                    val userIdx = method.parameterTypes.indexOfLast { it == Int::class.javaPrimitiveType }
                    registerHook(method) { chain ->
                        if (pushDelegateGuard.get() == true) return@registerHook chain.proceed()
                        val cfg = config
                        if (!cfg.imRelayEnabled || cfg.imRelayPkgs.isEmpty()) return@registerHook chain.proceed()
                        val intent = chain.args.getOrNull(intentIdx) as? Intent ?: return@registerHook chain.proceed()
                        val action = intent.action ?: return@registerHook chain.proceed()
                        if (!PolicyEngine.isPushDelegateBroadcastAction(action)) return@registerHook chain.proceed()

                        val targetPkg = intent.`package` ?: intent.component?.packageName ?: return@registerHook chain.proceed()
                        if (targetPkg == PolicyEngine.SELF_PACKAGE) return@registerHook chain.proceed()
                        val rawUserId = (chain.args.getOrNull(userIdx) as? Int) ?: -1
                        val target = if (rawUserId in 0..1000) {
                            UserPkg(rawUserId, targetPkg).takeIf { it in cfg.imRelayPkgs }
                                ?: cfg.imRelayPkgs.firstOrNull { it.packageName == targetPkg }
                        } else {
                            cfg.imRelayPkgs.firstOrNull { it.packageName == targetPkg }
                        } ?: return@registerHook chain.proceed()

                        // Skip delegation if target IM app is running, already has an active notification,
                        // or just posted a real notification within 15s (zero duplicate notifications!)
                        val nowElapsed = SystemClock.elapsedRealtime()
                        val recentRealNotif = (nowElapsed - (lastRealImNotificationMs[target] ?: 0L)) in 0L..15_000L
                        val hasActiveRealNotif = target in liveActiveNotifications()
                        if (cfg.imRelaySkipIfRunning && (isTargetAppRunning(target) || recentRealNotif || hasActiveRealNotif)) {
                            dispatchClearDelegatedPush(target)
                            statusWriter.recordEvent(
                                RuntimeStatusWriter.EVENT_IM_RELAY,
                                target.toKey(),
                                "skip_running:${action.substringAfterLast('.')}"
                            )
                            return@registerHook chain.proceed()
                        }

                        val extrasMap = extractIntentExtrasSafely(intent)
                        val parsed = PolicyEngine.parsePushPayload(targetPkg, extrasMap)
                        val shouldWakeApp = cfg.imRelayWakeAppOnPush || (cfg.imRelayWakeOnCall && parsed.isCallSignal)

                        if (!shouldWakeApp) {
                            // Deduplicate identical push broadcasts arriving within 1.5s
                            val dedupKey = "${target.toKey()}|${parsed.title}|${parsed.content}"
                            val prevTs = recentPushDelegateDedup[dedupKey] ?: 0L
                            if (nowElapsed - prevTs in 0L..1500L) {
                                return@registerHook 0
                            }
                            recentPushDelegateDedup[dedupKey] = nowElapsed
                            if (recentPushDelegateDedup.size > 64) recentPushDelegateDedup.clear()

                            // Zero-wake experimental delegation: post native notification via Noctis, do NOT wake frozen IM app!
                            if (cfg.imRelayKeepNotification || cfg.notificationRecorderEnabled) {
                                statusWriter.recordNotification(targetPkg, target.userId, parsed.title, parsed.content)
                            }
                            statusWriter.recordEvent(
                                RuntimeStatusWriter.EVENT_IM_RELAY,
                                target.toKey(),
                                "delegate:${parsed.title.take(24)} (${action.substringAfterLast('.')})"
                            )
                            dispatchDelegatedPush(target, parsed, cfg.imRelayShowContent)
                            return@registerHook 0 // ActivityManager.BROADCAST_SUCCESS
                        } else {
                            // FCMFix wake mode (or voice/video call): unfreeze target + force include stopped packages
                            unfreezeIfNeeded(target, if (parsed.isCallSignal) "im_call_wake" else "im_fcm_wake")
                            intent.flags = (intent.flags or Intent.FLAG_INCLUDE_STOPPED_PACKAGES) and
                                Intent.FLAG_EXCLUDE_STOPPED_PACKAGES.inv()
                            statusWriter.recordEvent(
                                RuntimeStatusWriter.EVENT_IM_RELAY,
                                target.toKey(),
                                if (parsed.isCallSignal) "call_wake:${parsed.content.take(24)}" else "fcm_wake:${action.substringAfterLast('.')}"
                            )
                            pushDelegateGuard.set(true)
                            return@registerHook try {
                                chain.proceed()
                            } finally {
                                pushDelegateGuard.set(false)
                            }
                        }
                    }
                    hooked++
                }
                // Prefer BroadcastController on Android 14-17 without double-hooking AMS wrapper
                if (hooked > 0) break
            }
            statusWriter.recordHook(
                hookName,
                if (hooked > 0) "OK($matchedClassLabel:$hooked)" else "NOT_FOUND"
            )
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun isTargetAppRunning(target: UserPkg): Boolean {
        if (lastResumedPkg == target) return true
        val ams = amsInstance ?: return false
        for (proc in bridge.getRunningAppProcesses(ams)) {
            val uid = proc.uid / 100000
            if (uid != target.userId) continue
            if (proc.processName?.substringBefore(':') == target.packageName) return true
            if (proc.pkgList?.any { it == target.packageName } == true) return true
        }
        return false
    }

    private fun extractIntentExtrasSafely(intent: Intent): Map<String, String> {
        val out = linkedMapOf<String, String>()
        fun flattenBundle(bundle: android.os.Bundle, depth: Int) {
            if (depth > 3) return
            for (key in bundle.keySet()) {
                val raw = runCatching {
                    @Suppress("DEPRECATION")
                    bundle.get(key)
                }.getOrNull() ?: continue
                when (raw) {
                    is android.os.Bundle -> flattenBundle(raw, depth + 1)
                    is ByteArray -> {
                        if (raw.isNotEmpty() && raw.size <= 4096) {
                            val text = runCatching { String(raw, Charsets.UTF_8) }.getOrNull()?.trim()
                            if (!text.isNullOrBlank() && text.count { it.code in 0..8 || it.code in 14..31 } == 0) {
                                out[key] = text.take(2048)
                            }
                        }
                    }
                    is CharSequence -> {
                        val s = raw.toString().trim()
                        if (s.isNotEmpty()) out[key] = s.take(2048)
                    }
                    is Number, is Boolean -> out[key] = raw.toString()
                }
            }
        }
        runCatching {
            val bundle = intent.extras ?: return out
            flattenBundle(bundle, 0)
        }
        return out
    }

    private fun sendBroadcastToUser0(ctx: Context, intent: Intent) {
        val token = android.os.Binder.clearCallingIdentity()
        try {
            val userHandle = runCatching {
                android.os.UserHandle::class.java.getMethod("of", Int::class.javaPrimitiveType).invoke(null, 0)
            }.getOrNull()
            val sendAsUser = if (userHandle != null) {
                ctx.javaClass.methods.firstOrNull {
                    it.name == "sendBroadcastAsUser" && it.parameterTypes.size == 2 &&
                        it.parameterTypes[0] == Intent::class.java
                }
            } else null
            if (sendAsUser != null && userHandle != null) {
                sendAsUser.invoke(ctx, intent, userHandle)
            } else {
                ctx.sendBroadcast(intent)
            }
        } finally {
            android.os.Binder.restoreCallingIdentity(token)
        }
    }

    private fun dispatchDelegatedPush(target: UserPkg, parsed: PolicyEngine.ParsedPushMessage, showContent: Boolean) {
        val handler = workerHandler ?: return
        handler.post {
            val ctx = systemContext ?: return@post
            val relayIntent = Intent("io.github.noctis.ACTION_DELEGATE_PUSH").apply {
                component = ComponentName(PolicyEngine.SELF_PACKAGE, "io.github.noctis.service.ImPushDelegateReceiver")
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND)
                putExtra("target_pkg", target.packageName)
                putExtra("user_id", target.userId)
                putExtra("title", parsed.title)
                putExtra("content", parsed.content)
                putExtra("show_content", showContent)
                putExtra("badge_count", parsed.badgeCount)
            }
            pushDelegateGuard.set(true)
            try {
                runCatching { sendBroadcastToUser0(ctx, relayIntent) }
                    .onFailure { err ->
                        statusWriter.recordEvent(
                            RuntimeStatusWriter.EVENT_IM_RELAY,
                            target.toKey(),
                            "relay_err:${err.cause?.javaClass?.simpleName ?: err.javaClass.simpleName}"
                        )
                    }
            } finally {
                pushDelegateGuard.set(false)
            }
        }
    }

    private fun dispatchClearDelegatedPush(target: UserPkg) {
        val handler = workerHandler ?: return
        handler.post {
            val ctx = systemContext ?: return@post
            val clearIntent = Intent("io.github.noctis.ACTION_CLEAR_DELEGATE_PUSH").apply {
                component = ComponentName(PolicyEngine.SELF_PACKAGE, "io.github.noctis.service.ImPushDelegateReceiver")
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                putExtra("target_pkg", target.packageName)
                putExtra("user_id", target.userId)
            }
            pushDelegateGuard.set(true)
            try {
                runCatching { sendBroadcastToUser0(ctx, clearIntent) }
            } finally {
                pushDelegateGuard.set(false)
            }
        }
    }

    /**
     * Only intercept checkBroadcast in IntentFirewall (NOT checkService,
     * which throws SecurityException on bindService). Services are safely handled by ActiveServices hooks.
     */
    private fun hookIntentFirewallBroadcastOnly() {
        val hookName = "IntentFirewall.broadcast"
        runCatching {
            val clazz = Class.forName("com.android.server.firewall.IntentFirewall", false, classLoader)
            val m = clazz.declaredMethods.firstOrNull { it.name == "checkBroadcast" }
            if (m == null) {
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            registerHook(m) { chain ->
                val cfg = config
                val needStartBlock = cfg.startBlockerEnabled && cfg.startBlockPkgs.isNotEmpty()
                val needImWake = cfg.imRelayEnabled && cfg.imRelayPushWakeEnabled && cfg.imRelayPkgs.isNotEmpty()
                val needFrozenGuard = cfg.smartFreezePkgs.isNotEmpty() || cfg.freezeGroups.isNotEmpty() || cfg.imRelayPkgs.isNotEmpty()
                if (!needStartBlock && !needImWake && !needFrozenGuard) return@registerHook chain.proceed()
                val args = chain.args
                if (args.size >= 5) {
                    val intent = args[0] as? Intent
                    val callerUid = (args[1] as? Int) ?: -1
                    val receivingUid = (args[4] as? Int) ?: -1
                    if (receivingUid >= 10000) {
                        val userId = receivingUid / 100000
                        val action = intent?.action
                        // When "挂起保持彩色图标" is enabled, drop ACTION_PACKAGES_SUSPENDED only for Home Launchers
                        // (leaves system_server, UsageStats, NotificationManager, and non-Noctis packages untouched)
                        if (cfg.suspendKeepIconColorEnabled &&
                            action == Intent.ACTION_PACKAGES_SUSPENDED &&
                            isHomeLauncherUid(receivingUid)
                        ) {
                            val changedPkgs = intent.getStringArrayExtra(Intent.EXTRA_CHANGED_PACKAGE_LIST)
                            val changedUids = intent.getIntArrayExtra(Intent.EXTRA_CHANGED_UID_LIST)
                            if (!changedPkgs.isNullOrEmpty()) {
                                val allManaged = changedPkgs.indices.all { idx ->
                                    val p = changedPkgs[idx]
                                    val pUser = changedUids?.getOrNull(idx)?.let { u -> if (u >= 0) u / 100000 else userId } ?: userId
                                    PolicyEngine.isManagedFreezePackage(cfg, UserPkg(pUser, p))
                                }
                                if (allManaged) return@registerHook false
                            }
                        }
                        val pkgs = bridge.getPackagesForUid(receivingUid)
                        val fg = lastResumedPkg ?: bridge.getForegroundPackage(amsInstance, atmsInstance)
                        val compName = intent?.component?.className
                        for (pkg in pkgs) {
                            val target = UserPkg(userId, pkg)
                            if (needImWake && callerUid != receivingUid && PolicyEngine.shouldWakeForImRelayPush(cfg, target, action, compName)) {
                                wakeImRelayTarget(target, "im_broadcast:${action?.substringAfterLast('.') ?: "push"}")
                                continue
                            }
                            // Guard SUSPEND-frozen apps from being woken by background broadcasts (including ACTION_MY_PACKAGE_SUSPENDED)
                            if (needFrozenGuard && PolicyEngine.isManagedFreezePackage(cfg, target) && bridge.isPackageSuspended(pkg, userId)) {
                                statusWriter.recordStartBlocked(pkg, userId, "uid=$callerUid", "frozen_broadcast", action ?: "null")
                                return@registerHook false
                            }
                            if (needStartBlock && callerUid != receivingUid && PolicyEngine.shouldBlockBackgroundStart(cfg, target, callerUid, receivingUid, fg, action, compName, isService = false)) {
                                statusWriter.recordStartBlocked(pkg, userId, "uid=$callerUid", "broadcast", action ?: "null")
                                return@registerHook false
                            }
                        }
                    }
                }
                chain.proceed()
            }
            statusWriter.recordHook(hookName, "OK(1)")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    /**
     * ActiveServices hooks (Android 16 verified signatures):
     * - startServiceLocked: returns null cleanly when blocked (no caller crash!)
     * - bindServiceLocked: returns 0 cleanly when blocked (no SecurityException!)
     * Drives BOTH Start Blocker AND Smart Standby blockBgServiceStart.
     */
    private fun hookActiveServicesStartAndBind() {
        val hookName = "ActiveServices.startBind"
        runCatching {
            val clazz = Class.forName("com.android.server.am.ActiveServices", false, classLoader)
            var hooked = 0

            val startMethods = clazz.declaredMethods.filter { it.name == "startServiceLocked" }
            startMethods.forEach { m ->
                registerHook(m) { chain ->
                    val cfg = config
                    val intent = chain.args.getOrNull(1) as? Intent ?: return@registerHook chain.proceed()
                    val callingUid = (chain.args.getOrNull(4) as? Int) ?: -1
                    val callingPkg = (chain.args.getOrNull(6) as? String) ?: "uid=$callingUid"
                    val targetPkg = intent.component?.packageName ?: intent.`package` ?: return@registerHook chain.proceed()
                    val userId = (chain.args.getOrNull(8) as? Int)?.let { if (it < 0) 0 else it } ?: 0
                    val fg = lastResumedPkg ?: bridge.getForegroundPackage(amsInstance, atmsInstance)

                    // IM Relay Push Wake: if a push service/channel targets a frozen IM app, temporarily wake it
                    val target = UserPkg(userId, targetPkg)
                    if (cfg.imRelayEnabled && cfg.imRelayPushWakeEnabled &&
                        PolicyEngine.shouldWakeForImRelayPush(cfg, target, intent.action, intent.component?.className)
                    ) {
                        wakeImRelayTarget(target, "im_service:${intent.component?.shortClassName ?: (intent.action ?: "push")}")
                    }

                    // Smart Wake: ONLY if the currently visible foreground app explicitly calls a frozen enableOnLaunch service
                    if (cfg.enableOnLaunchEnabled && targetPkg != callingPkg && fg != null && fg.packageName == callingPkg) {
                        if (PolicyEngine.shouldUnfreezeOnLaunch(cfg, target)) {
                            unfreezeIfNeeded(target, "fg_service_start:$callingPkg")
                        }
                    }

                    // Guard SUSPEND-frozen apps from restarting services (e.g. QQ :MSF daemon / push / cross-wake)
                    if (PolicyEngine.isManagedFreezePackage(cfg, target) && bridge.isPackageSuspended(targetPkg, userId)) {
                        statusWriter.recordStartBlocked(
                            targetPkg, userId, callingPkg.ifBlank { "self" }, "frozen_svc",
                            intent.component?.shortClassName ?: (intent.action ?: "service")
                        )
                        return@registerHook null
                    }

                    val needCheck = (cfg.startBlockerEnabled && cfg.startBlockPkgs.isNotEmpty()) ||
                        (cfg.smartStandbyEnabled && cfg.standbyBlockBgServiceStart && cfg.smartStandbyPkgs.isNotEmpty())
                    if (!needCheck) return@registerHook chain.proceed()

                    // 1. Smart Standby: blocks BOTH self-restarted and third-party background services when target is not foreground
                    if (PolicyEngine.shouldBlockStandbyBgServiceStart(
                            config = cfg,
                            target = target,
                            foreground = fg,
                            action = intent.action,
                            componentName = intent.component?.className
                        )
                    ) {
                        statusWriter.recordStartBlocked(
                            targetPkg, userId, callingPkg, "standby_svc",
                            intent.component?.shortClassName ?: (intent.action ?: "service")
                        )
                        return@registerHook null
                    }
                    // 2. Start Blocker: blocks cross-package background starts
                    if (targetPkg != callingPkg) {
                        if (PolicyEngine.shouldBlockBackgroundStart(
                                config = cfg,
                                target = target,
                                callerUid = callingUid,
                                receivingUid = -2,
                                foreground = fg,
                                action = intent.action,
                                componentName = intent.component?.className,
                                isService = true
                            )
                        ) {
                            statusWriter.recordStartBlocked(
                                targetPkg, userId, callingPkg, "service",
                                intent.component?.shortClassName ?: (intent.action ?: "service")
                            )
                            return@registerHook null
                        }
                    }
                    chain.proceed()
                }
                hooked++
            }

            val bindMethods = clazz.declaredMethods.filter { it.name == "bindServiceLocked" }
            bindMethods.forEach { m ->
                registerHook(m) { chain ->
                    val cfg = config
                    val intent = chain.args.getOrNull(2) as? Intent ?: return@registerHook chain.proceed()
                    val callingPkg = (chain.args.getOrNull(6) as? String) ?: ""
                    val targetPkg = intent.component?.packageName ?: intent.`package` ?: return@registerHook chain.proceed()
                    val userId = (chain.args.lastOrNull() as? Int)?.let { if (it < 0) 0 else it } ?: 0
                    val fg = lastResumedPkg ?: bridge.getForegroundPackage(amsInstance, atmsInstance)

                    // Smart Wake: ONLY if the foreground app binds a frozen payment/login SDK service (e.g. Alipay IAlixPay)
                    val target = UserPkg(userId, targetPkg)
                    if (cfg.enableOnLaunchEnabled && callingPkg.isNotEmpty() && targetPkg != callingPkg &&
                        fg != null && fg.packageName == callingPkg
                    ) {
                        if (PolicyEngine.shouldUnfreezeOnLaunch(cfg, target)) {
                            unfreezeIfNeeded(target, "fg_service_bind:$callingPkg")
                        }
                    }

                    // Guard SUSPEND-frozen apps from background service binds
                    if (PolicyEngine.isManagedFreezePackage(cfg, target) && bridge.isPackageSuspended(targetPkg, userId)) {
                        statusWriter.recordStartBlocked(
                            targetPkg, userId, callingPkg.ifBlank { "self" }, "frozen_bind",
                            intent.component?.shortClassName ?: (intent.action ?: "bind")
                        )
                        return@registerHook 0
                    }

                    val needCheck = (cfg.startBlockerEnabled && cfg.startBlockPkgs.isNotEmpty()) ||
                        (cfg.smartStandbyEnabled && cfg.standbyBlockBgServiceStart && cfg.smartStandbyPkgs.isNotEmpty())
                    if (!needCheck) return@registerHook chain.proceed()

                    // 1. Smart Standby: blocks background service binds (including self-binds) when not foreground
                    if (PolicyEngine.shouldBlockStandbyBgServiceStart(
                            config = cfg,
                            target = target,
                            foreground = fg,
                            action = intent.action,
                            componentName = intent.component?.className
                        )
                    ) {
                        statusWriter.recordStartBlocked(
                            targetPkg, userId, callingPkg.ifBlank { "self" }, "standby_bind",
                            intent.component?.shortClassName ?: (intent.action ?: "bind")
                        )
                        return@registerHook 0
                    }
                    // 2. Start Blocker: blocks cross-package binds
                    if (targetPkg != callingPkg && callingPkg.isNotEmpty()) {
                        if (PolicyEngine.shouldBlockBackgroundStart(
                                config = cfg,
                                target = target,
                                callerUid = -1,
                                receivingUid = -2,
                                foreground = fg,
                                action = intent.action,
                                componentName = intent.component?.className,
                                isService = true
                            )
                        ) {
                            statusWriter.recordStartBlocked(
                                targetPkg, userId, callingPkg, "bind",
                                intent.component?.shortClassName ?: (intent.action ?: "bind")
                            )
                            return@registerHook 0
                        }
                    }
                    chain.proceed()
                }
                hooked++
            }

            statusWriter.recordHook(hookName, if (hooked > 0) "OK($hooked)" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun hookContentProviderStartBlocker() {
        val hookName = "ContentProvider.startBlock"
        runCatching {
            val clazz = Class.forName("com.android.server.am.ContentProviderHelper", false, classLoader)
            val methods = clazz.declaredMethods.filter { it.name == "getContentProviderImpl" }
            val systemAuthorities = setOf("settings", "media", "contacts", "com.android.contacts", "downloads", "telephony", "sms", "mms", "call_log")
            methods.forEach { m ->
                registerHook(m) { chain ->
                    val cfg = config
                    val needStartBlock = cfg.startBlockerEnabled && cfg.startBlockPkgs.isNotEmpty()
                    val needFrozenGuard = cfg.smartFreezePkgs.isNotEmpty() || cfg.freezeGroups.isNotEmpty() || cfg.imRelayPkgs.isNotEmpty()
                    if (!needStartBlock && !needFrozenGuard) return@registerHook chain.proceed()
                    val args = chain.args
                    val callingPkg = args.getOrNull(1) as? String ?: ""
                    val callingUid = (args.getOrNull(3) as? Int) ?: -1
                    val authority = args.getOrNull(4) as? String ?: ""
                    val userId = (args.getOrNull(7) as? Int)?.let { if (it < 0) 0 else it } ?: 0

                    // Pre-check BEFORE chain.proceed() so a SUSPEND-frozen app's process is never even spawned!
                    if (needFrozenGuard && authority.isNotEmpty() && authority !in systemAuthorities) {
                        val preTargetPkg = bridge.resolveContentProviderPackage(authority, userId)
                        if (preTargetPkg != null && preTargetPkg != callingPkg) {
                            val preTarget = UserPkg(userId, preTargetPkg)
                            if (PolicyEngine.isManagedFreezePackage(cfg, preTarget) && bridge.isPackageSuspended(preTargetPkg, userId)) {
                                statusWriter.recordStartBlocked(preTargetPkg, userId, callingPkg.ifBlank { "uid=$callingUid" }, "frozen_provider", authority)
                                return@registerHook null
                            }
                        }
                    }

                    val res = chain.proceed() ?: return@registerHook null
                    if (!needStartBlock) return@registerHook res
                    val info = bridge.readField(res, "info") as? android.content.pm.ProviderInfo
                    val targetPkg = info?.packageName ?: return@registerHook res
                    val targetUid = info.applicationInfo?.uid ?: -1
                    if (targetPkg != callingPkg && callingUid != targetUid && targetUid >= 10000) {
                        val target = UserPkg(userId, targetPkg)
                        val fg = lastResumedPkg ?: bridge.getForegroundPackage(amsInstance, atmsInstance)
                        if (PolicyEngine.shouldBlockBackgroundStart(cfg, target, callingUid, targetUid, fg, "provider:$authority", isService = false)) {
                            statusWriter.recordStartBlocked(targetPkg, userId, callingPkg, "provider", authority)
                            return@registerHook null
                        }
                    }
                    res
                }
            }
            statusWriter.recordHook(hookName, if (methods.isNotEmpty()) "OK(${methods.size})" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    /**
     * Ultimate zero-RAM guard for SUSPEND-frozen apps:
     * Hooks ProcessList.startProcessLocked and rejects ONLY non-activity background process spawns
     * (JobScheduler, AlarmManager, Sync, Push, Broadcast, Service, ContentProvider, Restart)
     * when the target package is managed by Noctis AND currently suspended.
     * UI/Activity launches ALWAYS pass through untouched.
     */
    private fun hookProcessListStartProcess() {
        val hookName = "ProcessList.frozenGuard"
        runCatching {
            val clazz = Class.forName("com.android.server.am.ProcessList", false, classLoader)
            val hostingClass = Class.forName("com.android.server.am.HostingRecord", false, classLoader)
            val getTypeMethod = runCatching { hostingClass.getMethod("getType") }.getOrNull()
            val methods = clazz.declaredMethods.filter { m ->
                m.name == "startProcessLocked" &&
                    m.returnType.simpleName == "ProcessRecord" &&
                    m.parameterTypes.any { it == ApplicationInfo::class.java } &&
                    m.parameterTypes.any { it == hostingClass }
            }
            if (methods.isEmpty()) {
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            methods.forEach { m ->
                val procNameIdx = m.parameterTypes.indexOfFirst { it == String::class.java }
                val appInfoIdx = m.parameterTypes.indexOfFirst { it == ApplicationInfo::class.java }
                val hostingIdx = m.parameterTypes.indexOfFirst { it == hostingClass }
                registerHook(m) { chain ->
                    val cfg = config
                    if (cfg.smartFreezePkgs.isEmpty() && cfg.freezeGroups.isEmpty() && cfg.imRelayPkgs.isEmpty()) {
                        return@registerHook chain.proceed()
                    }
                    val appInfo = chain.args.getOrNull(appInfoIdx) as? ApplicationInfo
                        ?: return@registerHook chain.proceed()
                    if (appInfo.uid < 10000) return@registerHook chain.proceed()
                    val hosting = chain.args.getOrNull(hostingIdx)
                        ?: return@registerHook chain.proceed()
                    val hostingType = runCatching {
                        (getTypeMethod?.invoke(hosting) as? String)
                            ?: (bridge.readField(hosting, "mHostingType") as? String)
                    }.getOrNull()
                    if (!PolicyEngine.isBackgroundProcessHostingType(hostingType)) {
                        return@registerHook chain.proceed()
                    }
                    val userId = appInfo.uid / 100000
                    val pkg = appInfo.packageName ?: return@registerHook chain.proceed()
                    val target = UserPkg(userId, pkg)
                    if (PolicyEngine.isManagedFreezePackage(cfg, target) && bridge.isPackageSuspended(pkg, userId)) {
                        val procName = (if (procNameIdx >= 0) chain.args.getOrNull(procNameIdx) as? String else null) ?: pkg
                        statusWriter.recordStartBlocked(pkg, userId, "proc:${hostingType ?: "bg"}", "frozen_proc", procName)
                        return@registerHook null
                    }
                    chain.proceed()
                }
            }
            statusWriter.recordHook(hookName, "OK(${methods.size})")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun hookStatusBarAppearance() {
        val hookName = "DisplayPolicy.statusBarAppearance"
        runCatching {
            var hooked = 0
            // Path 1: DisplayPolicy.updateSystemBarAttributes -> reads mLastAppearance + status bar visibility
            runCatching {
                val dpClass = Class.forName("com.android.server.wm.DisplayPolicy", false, classLoader)
                dpClass.declaredMethods.filter { it.name == "updateSystemBarAttributes" }.forEach { m ->
                    registerHook(m) { chain ->
                        val res = chain.proceed()
                        val dp = chain.thisObject
                        if (dp != null) {
                            val dc = bridge.readField(dp, "mDisplayContent")
                            val displayId = if (dc != null) {
                                runCatching { dc.javaClass.getMethod("getDisplayId").invoke(dc) as? Int }.getOrDefault(0)
                            } else 0
                            if (displayId == 0) {
                                val appearance = (bridge.readField(dp, "mLastAppearance") as? Int) ?: 0
                                val isLight = (appearance and 8) != 0
                                trafficOverlay.onStatusBarAppearanceChanged(isLight)

                                val sbWin = bridge.readField(dp, "mStatusBar")
                                val winVisible = if (sbWin != null) {
                                    runCatching {
                                        (sbWin.javaClass.getMethod("isVisibleRequested").invoke(sbWin) as? Boolean)
                                    }.getOrNull() ?: runCatching {
                                        (sbWin.javaClass.getMethod("isVisible").invoke(sbWin) as? Boolean)
                                    }.getOrNull()
                                } else null
                                val reqTypes = bridge.readField(dp, "mLastRequestedVisibleTypes") as? Int
                                val typesVisible = reqTypes?.let { (it and android.view.WindowInsets.Type.statusBars()) != 0 }
                                val sbVisible = when {
                                    winVisible != null && typesVisible != null -> winVisible && typesVisible
                                    winVisible != null -> winVisible
                                    typesVisible != null -> typesVisible
                                    else -> true
                                }
                                trafficOverlay.onStatusBarVisibilityChanged(sbVisible)
                            }
                        }
                        res
                    }
                    hooked++
                }
            }
            // Path 2: StatusBarManagerService / inner LocalService onSystemBarAttributesChanged & setWindowState
            runCatching {
                val sbmsClass = Class.forName("com.android.server.statusbar.StatusBarManagerService", false, classLoader)
                val candidates = listOf(sbmsClass) + sbmsClass.declaredClasses.toList()
                candidates.forEach { c ->
                    c.declaredMethods.filter {
                        it.name == "onSystemBarAttributesChanged" &&
                            it.parameterTypes.size >= 2 &&
                            it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                            it.parameterTypes[1] == Int::class.javaPrimitiveType
                    }.forEach { m ->
                        registerHook(m) { chain ->
                            val displayId = (chain.args.getOrNull(0) as? Int) ?: -1
                            val appearance = (chain.args.getOrNull(1) as? Int) ?: 0
                            if (displayId == 0) {
                                trafficOverlay.onStatusBarAppearanceChanged((appearance and 8) != 0)
                            }
                            chain.proceed()
                        }
                        hooked++
                    }
                    c.declaredMethods.filter {
                        it.name == "setWindowState" &&
                            it.parameterTypes.size >= 3 &&
                            it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                            it.parameterTypes[1] == Int::class.javaPrimitiveType &&
                            it.parameterTypes[2] == Int::class.javaPrimitiveType
                    }.forEach { m ->
                        registerHook(m) { chain ->
                            val displayId = (chain.args.getOrNull(0) as? Int) ?: -1
                            val window = (chain.args.getOrNull(1) as? Int) ?: -1
                            val state = (chain.args.getOrNull(2) as? Int) ?: -1
                            if (displayId == 0 && window == 1) { // StatusBarManager.WINDOW_STATUS_BAR
                                trafficOverlay.onStatusBarVisibilityChanged(state == 0) // WINDOW_STATE_SHOWING
                            }
                            chain.proceed()
                        }
                        hooked++
                    }
                }
            }
            statusWriter.recordHook(hookName, if (hooked > 0) "OK($hooked)" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun onScreenOff() {
        trafficOverlay.onScreenOff()
        val handler = workerHandler ?: return
        refreshConfigIfSystemFileNewer()
        val cfg = config

        // Snapshot foreground app at the exact moment screen turns off (before Keyguard settles)
        screenOffForegroundPkg = resolveScreenOffForeground()
        readBatterySnapshot()?.let { (pct, plugged) ->
            telemetry.onScreenOffBatterySnapshot(pct, plugged)
        }

        if (cfg.appLockOnScreenOff) {
            appLockUnlockedUntil.clear()
        }

        handler.removeCallbacks(screenOffFreezeRunnable)
        handler.removeCallbacks(screenOffCleanRunnable)
        handler.removeCallbacks(screenOffStandbyRunnable)
        handler.removeCallbacks(screenOffMemOptRunnable)

        if (cfg.smartFreezeScreenOffEnabled && cfg.smartFreezePkgs.isNotEmpty()) {
            val delayMs = cfg.smartFreezeDelaySeconds.coerceAtLeast(0) * 1000L
            if (delayMs == 0L) handler.post(screenOffFreezeRunnable) else handler.postDelayed(screenOffFreezeRunnable, delayMs)
        }
        if (cfg.bgRestrictScreenOffEnabled && cfg.bgRestrictPkgs.isNotEmpty()) {
            val delayMs = cfg.bgRestrictDelaySeconds.coerceAtLeast(0) * 1000L
            if (delayMs == 0L) handler.post(screenOffCleanRunnable) else handler.postDelayed(screenOffCleanRunnable, delayMs)
        }
        if (cfg.smartStandbyEnabled && cfg.standbyOnScreenOff && cfg.smartStandbyPkgs.isNotEmpty()) {
            handler.postDelayed(screenOffStandbyRunnable, 1500L)
        }
        if (cfg.memAutoTrimOnScreenOff || cfg.memAutoCleanChildOnScreenOff) {
            val delayMs = cfg.memAutoTrimDelaySeconds.coerceIn(0, 120) * 1000L
            handler.postDelayed(screenOffMemOptRunnable, delayMs.coerceAtLeast(2500L))
        }
        if (cfg.profileEnabled) {
            profileExecutor.dispatch(ProfileTrigger.SCREEN_OFF)
        }
        clipboardHooks.onScreenOff()
        handler.postDelayed({ telemetry.flushCheckpointIfDirty() }, 1200L)
    }

    private fun onScreenOn() {
        screenOffForegroundPkg = null
        clipboardHooks.onScreenOn()
        readBatterySnapshot()?.let { (pct, plugged) ->
            telemetry.onScreenOnBatterySnapshot(pct, plugged)
        }
        trafficOverlay.onScreenOn()
        val handler = workerHandler ?: return
        handler.removeCallbacks(screenOffFreezeRunnable)
        handler.removeCallbacks(screenOffCleanRunnable)
        handler.removeCallbacks(screenOffStandbyRunnable)
        handler.removeCallbacks(screenOffMemOptRunnable)
        if (config.profileEnabled) {
            profileExecutor.dispatch(ProfileTrigger.SCREEN_ON)
        }
    }

    private fun resolveScreenOffForeground(): UserPkg? {
        val live = bridge.getForegroundPackage(amsInstance, atmsInstance)
            ?.takeUnless { it.packageName == "com.android.systemui" }
        return live ?: screenOffForegroundPkg ?: lastResumedPkg?.takeUnless { it.packageName == "com.android.systemui" }
    }

    private fun readBatterySnapshot(): Pair<Int, Boolean>? {
        val ctx = systemContext ?: return null
        return runCatching {
            val sticky = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
            val level = sticky.getIntExtra("level", -1)
            val scale = sticky.getIntExtra("scale", 100).coerceAtLeast(1)
            val plugged = sticky.getIntExtra("plugged", 0) != 0
            if (level < 0) return null
            val pct = ((level * 100f) / scale).toInt().coerceIn(0, 100)
            pct to plugged
        }.getOrNull()
    }

    private fun performScreenOffFreeze() {
        val cfg = config
        val fg = resolveScreenOffForeground()
        val audio = bridge.getActiveAudioFocusPackages(mediaFocusControl)
        val notifs = liveActiveNotifications()
        val targets = PolicyEngine.packagesToFreezeOnScreenOff(cfg, fg, audio, notifs)
        xposed.log(
            Log.INFO,
            TAG,
            "screen_off freeze: fg=${fg?.toKey() ?: "none"}, candidates=${targets.size}/${cfg.smartFreezePkgs.size}, skipFg=${cfg.smartFreezeSkipForeground}"
        )
        if (cfg.smartFreezeSkipForeground && fg != null && fg in cfg.smartFreezePkgs && fg !in targets) {
            statusWriter.recordEvent(RuntimeStatusWriter.EVENT_SYSTEM, fg.toKey(), "screen_off:skipped_foreground")
        }
        for (target in targets) {
            freezeSingleInternal(target, cfg.freezeMethod, "screen_off:${cfg.freezeMethod.name}")
        }
    }

    private fun freezeSingleInternal(target: UserPkg, method: FreezeMethod, reason: String) {
        val changed = when (method) {
            FreezeMethod.DISABLE -> !bridge.isPackageDisabled(target.packageName, target.userId) &&
                bridge.setApplicationEnabledSetting(target.packageName, PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER, target.userId)
            FreezeMethod.SUSPEND -> {
                val alreadySuspended = bridge.isPackageSuspended(target.packageName, target.userId)
                val newlySuspended = !alreadySuspended &&
                    bridge.setPackageSuspended(target.packageName, true, target.userId)
                // Even if already suspended, if it was woken into RAM, force-stop it to reclaim memory
                newlySuspended || (alreadySuspended && bridge.isPackageRunning(amsInstance, target))
            }
        }
        if (changed) {
            amsInstance?.let { ams -> bridge.forceStopPackage(ams, target.packageName, target.userId) }
            if (method == FreezeMethod.SUSPEND) {
                bridge.setAppInactive(target.packageName, true, target.userId)
                workerHandler?.postDelayed({
                    val ams = amsInstance ?: return@postDelayed
                    if (bridge.isPackageSuspended(target.packageName, target.userId) && bridge.isPackageRunning(ams, target)) {
                        bridge.forceStopPackage(ams, target.packageName, target.userId)
                    }
                }, 700L)
            }
            statusWriter.recordEvent(RuntimeStatusWriter.EVENT_FREEZE, target.toKey(), reason)
            if (config.smartFreezeShowTips) {
                bridge.showSystemToast(systemContext, "已冻结 ${target.packageName}")
            }
        }
    }

    private fun performScreenOffBgClean() {
        val ams = amsInstance ?: return
        val cfg = config
        val fg = resolveScreenOffForeground()
        val audio = bridge.getActiveAudioFocusPackages(mediaFocusControl)
        val recents = if (cfg.bgSkipRecentTask) bridge.getRecentTaskPackages(atmsInstance) else emptySet()
        val notifs = liveActiveNotifications()
        // Only force-stop packages that are ACTUALLY running right now (avoids spamming forceStop on idle apps)
        val runningSet = hashSetOf<UserPkg>()
        for (proc in bridge.getRunningAppProcesses(ams)) {
            val uid = proc.uid / 100000
            proc.pkgList?.forEach { p -> runningSet += UserPkg(uid, p) }
            proc.processName?.substringBefore(':')?.takeIf { it.isNotBlank() }?.let { runningSet += UserPkg(uid, it) }
        }
        val targets = PolicyEngine.packagesToForceStopOnScreenOff(
            config = cfg,
            runningPkgs = runningSet,
            foreground = fg,
            audioFocusPkgs = audio,
            activeNotificationPkgs = notifs,
            recentTaskPkgs = recents
        )
        for (target in targets) {
            if (target in cfg.smartFreezePkgs && bridge.isPackageDisabled(target.packageName, target.userId)) continue
            if (bridge.forceStopPackage(ams, target.packageName, target.userId)) {
                statusWriter.recordEvent(RuntimeStatusWriter.EVENT_FORCE_STOP, target.toKey(), "screen_off")
            }
        }
    }

    private fun performScreenOffStandby() {
        val cfg = config
        val fg = resolveScreenOffForeground()
        val audio = bridge.getActiveAudioFocusPackages(mediaFocusControl)
        val notifs = liveActiveNotifications()
        val visibleWindows = if (cfg.standbyBypassVisibleWindow) {
            bridge.getVisibleWindowPackages(amsInstance)
        } else emptySet()
        val targets = PolicyEngine.packagesToStandby(cfg, fg, audio, notifs, visibleWindows)
        for (target in targets) {
            applyStandbyToPackage(target, "screen_off")
        }
    }

    private fun performScreenOffMemoryOpt() {
        val ams = amsInstance ?: return
        val cfg = config
        if (!cfg.memAutoTrimOnScreenOff && !cfg.memAutoCleanChildOnScreenOff) return
        val protectedPkgs = hashSetOf<String>()
        resolveScreenOffForeground()?.let { protectedPkgs += it.packageName }
        bridge.getActiveAudioFocusPackages(mediaFocusControl).forEach { protectedPkgs += it.packageName }
        bridge.getRunningServices(ams, 250).forEach { svc ->
            if (svc.foreground) svc.service?.packageName?.let { protectedPkgs += it }
        }

        val procs = bridge.getRunningAppProcesses(ams)
        var killedChildren = 0
        if (cfg.memAutoCleanChildOnScreenOff) {
            for (p in procs) {
                val pname = p.processName ?: continue
                val userId = p.uid / 100000
                if (io.github.noctis.model.MemoryOptPolicy.isSafeToCleanChild(pname, p.uid, userId, cfg, protectedPkgs)) {
                    if (bridge.killApplicationProcess(ams, pname, p.uid)) killedChildren++
                }
            }
        }

        var trimmed = 0
        var compacted = 0
        if (cfg.memAutoTrimOnScreenOff) {
            trimmed = bridge.trimBackgroundProcesses(ams, protectedPkgs, cfg.residentPkgs, 80)
            compacted = bridge.compactBackgroundProcesses(ams, protectedPkgs, cfg.residentPkgs).first
        }
        if (trimmed > 0 || compacted > 0 || killedChildren > 0) {
            statusWriter.recordEvent(
                RuntimeStatusWriter.EVENT_SYSTEM,
                "screen_off_mem",
                "trim=$trimmed, compact=$compacted, childClean=$killedChildren"
            )
        }
    }

    private fun applyStandbyToPackage(target: UserPkg, reason: String) {
        val cfg = config
        val skipFgSvc = cfg.standbyBypassNotification
        var unbound = 0
        var stopped = 0
        var idled = false
        if (cfg.standbyUnbindService) {
            unbound = bridge.unbindServicesForPackage(amsInstance, target, cfg, skipForeground = skipFgSvc)
        }
        if (cfg.standbyStopService) {
            stopped = bridge.stopServicesForPackage(amsInstance, systemContext, target, cfg, skipForeground = skipFgSvc)
        }
        if (cfg.standbySetInactive) {
            idled = bridge.setAppInactive(target.packageName, true, target.userId)
        }
        if (unbound > 0 || stopped > 0 || idled) {
            statusWriter.recordEvent(
                RuntimeStatusWriter.EVENT_STANDBY,
                target.toKey(),
                "$reason:unbind=$unbound,stop=$stopped,idle=$idled"
            )
        }
    }

    private fun unfreezeIfNeeded(target: UserPkg, reason: String): Boolean {
        val deps = PolicyEngine.dependenciesToUnfreezeWith(config, target)
        for (dep in deps) {
            unfreezeSingleDirect(dep, "dep_of:${target.packageName}")
        }
        return unfreezeSingleDirect(target, reason)
    }

    private fun unfreezeSingleDirect(target: UserPkg, reason: String): Boolean {
        var unfrozen = false
        if (bridge.isPackageDisabled(target.packageName, target.userId)) {
            if (bridge.setApplicationEnabledSetting(target.packageName, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, target.userId)) {
                unfrozen = true
            }
        }
        if (bridge.isPackageSuspended(target.packageName, target.userId)) {
            if (bridge.setPackageSuspended(target.packageName, false, target.userId)) {
                unfrozen = true
            }
        }
        if (unfrozen) {
            statusWriter.recordEvent(RuntimeStatusWriter.EVENT_UNFREEZE, target.toKey(), reason)
            if (config.smartFreezeShowTips) {
                bridge.showSystemToast(systemContext, "已自动解冻 ${target.packageName}")
            }
        }
        return unfrozen
    }

    // --- Domestic IM Local Smart Push Relay ---
    private fun rescheduleImRelayPulse() {
        val handler = workerHandler ?: return
        handler.removeCallbacks(imRelayPulseRunnable)
        val cfg = config
        if (cfg.imRelayEnabled && cfg.imRelayPulseEnabled && cfg.imRelayPkgs.isNotEmpty()) {
            val intervalMs = cfg.imRelayPulseIntervalMinutes.coerceIn(5, 180) * 60_000L
            handler.postDelayed(imRelayPulseRunnable, intervalMs)
        }
    }

    private fun performScheduledImRelayPulse() {
        val cfg = config
        if (!cfg.imRelayEnabled || !cfg.imRelayPulseEnabled || cfg.imRelayPkgs.isEmpty()) return
        val interactive = runCatching {
            systemContext?.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        }.getOrDefault(true)
        if (interactive || cfg.imRelayPulseOnScreenOff) {
            triggerImRelayPulseNow()
        }
        rescheduleImRelayPulse()
    }

    private fun triggerImRelayPulseNow(): Int {
        val cfg = config
        if (cfg.imRelayPkgs.isEmpty()) return 0
        val fg = lastResumedPkg ?: bridge.getForegroundPackage(amsInstance, atmsInstance)
        var woken = 0
        for (target in cfg.imRelayPkgs) {
            if (PolicyEngine.isProtectedCorePackage(target.packageName)) continue
            if (fg == target) continue
            val isFrozen = bridge.isPackageDisabled(target.packageName, target.userId) ||
                bridge.isPackageSuspended(target.packageName, target.userId)
            if (isFrozen) {
                if (wakeImRelayTarget(target, "im_pulse")) woken++
            }
        }
        if (woken > 0) {
            statusWriter.recordEvent(RuntimeStatusWriter.EVENT_IM_RELAY, "pulse", "woken $woken IM apps for ${cfg.imRelayWakeWindowSeconds}s")
        }
        return woken
    }

    private fun wakeImRelayTarget(target: UserPkg, reason: String): Boolean {
        val cfg = config
        val wasFrozen = bridge.isPackageDisabled(target.packageName, target.userId) ||
            bridge.isPackageSuspended(target.packageName, target.userId)
        if (!wasFrozen) return false
        val unfrozen = unfreezeIfNeeded(target, reason)
        if (!unfrozen) return false

        val handler = workerHandler ?: return true
        val key = target.toKey()
        imRelayRefreezeTasks.remove(key)?.let { handler.removeCallbacks(it) }
        val refreezeDelayMs = cfg.imRelayWakeWindowSeconds.coerceIn(10, 120) * 1000L
        val task = Runnable {
            imRelayRefreezeTasks.remove(key)
            val curCfg = config
            val fgNow = lastResumedPkg ?: bridge.getForegroundPackage(amsInstance, atmsInstance)
            if (fgNow == target) return@Runnable
            if (target in curCfg.residentPkgs) return@Runnable
            val audio = bridge.getActiveAudioFocusPackages(mediaFocusControl)
            if (curCfg.smartFreezeSkipAudio && target in audio) return@Runnable
            if (target in curCfg.smartFreezePkgs || target in curCfg.imRelayPkgs) {
                freezeSingleInternal(target, curCfg.freezeMethod, "im_relay_sleep")
            }
        }
        imRelayRefreezeTasks[key] = task
        handler.postDelayed(task, refreezeDelayMs)
        return true
    }

    private fun refreshConfigIfSystemFileNewer() {
        runCatching {
            val file = File(ConfigCodec.SYSTEM_CONFIG_PATH)
            if (file.isFile && file.canRead()) {
                val diskCfg = ConfigCodec.decodeConfig(file.readText(Charsets.UTF_8))
                if (diskCfg.updatedAtMs > config.updatedAtMs) {
                    config = diskCfg
                    statusWriter.setConfigSource("system_file_sync")
                }
            }
        }
    }

    private fun registerHook(executable: Executable, hooker: XposedInterface.Hooker) {
        val handle = xposed.hook(executable)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(hooker)
        hookHandles += handle
    }

    companion object {
        private const val TAG = "Noctis"
    }
}
