package io.github.noctis.xposed

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.PendingIntent
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Binder
import android.os.Build
import android.os.CancellationSignal
import android.os.Debug
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.ResultReceiver
import android.os.SystemClock
import android.os.UserHandle
import android.service.notification.StatusBarNotification
import android.util.SparseArray
import android.view.WindowManager
import android.widget.Toast
import io.github.noctis.model.ArtAppStatus
import io.github.noctis.model.ArtCompileResult
import io.github.noctis.model.MemoryOptPolicy
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.StorageMaintenanceResult
import io.github.noctis.model.SystemTuningSnapshot
import io.github.noctis.model.UserPkg
import java.io.File
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Consumer

class SystemBridge(
    private val classLoader: ClassLoader,
    private val logWarn: (String, Throwable?) -> Unit
) {
    @Volatile
    private var cachedIPackageManager: Any? = null

    @Volatile
    private var cachedIUsageStats: Any? = null

    @Volatile
    private var cachedIUserManager: Any? = null

    @Volatile
    private var cachedIAppOpsService: Any? = null

    @Volatile
    private var cachedIDeviceIdle: Any? = null

    @Volatile
    private var getEnabledMethod: Method? = null

    @Volatile
    private var setEnabledMethod: Method? = null

    @Volatile
    private var isSuspendedMethod: Method? = null

    @Volatile
    private var setSuspendedMethod: Method? = null

    @Volatile
    private var queryIntentActivitiesMethod: Method? = null

    @Volatile
    private var getPackagesForUidMethod: Method? = null

    @Volatile
    private var setAppInactiveMethod: Method? = null

    @Volatile
    private var resolveProviderMethod: Method? = null

    private val fieldCache = ConcurrentHashMap<String, Field>()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun showSystemToast(context: Context?, message: String) {
        val ctx = context ?: return
        mainHandler.post {
            runCatching { Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show() }
        }
    }

    fun wakeUpScreen(context: Context?, reason: String) {
        val ctx = context ?: return
        withClearedIdentity {
            runCatching {
                val pm = ctx.getSystemService(PowerManager::class.java) ?: return@runCatching
                if (!pm.isInteractive) {
                    val m = pm.javaClass.methods.firstOrNull {
                        it.name == "wakeUp" && it.parameterTypes.size >= 1 && it.parameterTypes[0] == Long::class.javaPrimitiveType
                    } ?: return@runCatching
                    val now = SystemClock.uptimeMillis()
                    when (m.parameterTypes.size) {
                        1 -> m.invoke(pm, now)
                        2 -> m.invoke(pm, now, reason)
                        else -> m.invoke(pm, now, 0, reason)
                    }
                }
            }
        }
    }

    fun resolveLocalActivityManagerService(): Any? {
        return runCatching {
            val smClass = Class.forName("android.os.ServiceManager", false, classLoader)
            val getService = smClass.getDeclaredMethod("getService", String::class.java)
            val svc = getService.invoke(null, "activity") ?: return null
            if (svc.javaClass.name == "com.android.server.am.ActivityManagerService") svc else null
        }.getOrNull()
    }

    fun resolveSystemContext(): Context? {
        return runCatching {
            val atClass = Class.forName("android.app.ActivityThread", false, classLoader)
            val current = atClass.getMethod("currentActivityThread").invoke(null) ?: return null
            atClass.getMethod("getSystemContext").invoke(current) as? Context
        }.getOrNull()
    }

    /**
     * Discovers the live `com.android.providers.settings.SettingsProvider` ClassLoader inside
     * `system_server` even after an LSPosed hot-reload (when `onPackageReady` does not re-fire).
     */
    fun resolveLiveSettingsProviderClassLoader(ams: Any? = null): ClassLoader? {
        runCatching {
            val atClass = Class.forName("android.app.ActivityThread", false, classLoader)
            val current = atClass.getMethod("currentActivityThread").invoke(null)
            if (current != null) {
                for (mapField in arrayOf("mProviderMap", "mLocalProviders", "mLocalProvidersByName")) {
                    val map = readField(current, mapField) as? Map<*, *> ?: continue
                    val snapshot = runCatching { synchronized(map) { ArrayList(map.values) } }.getOrNull() ?: continue
                    for (rec in snapshot) {
                        if (rec == null) continue
                        val local = readField(rec, "mLocalProvider")
                        if (local != null && local.javaClass.name == "com.android.providers.settings.SettingsProvider") {
                            return local.javaClass.classLoader
                        }
                        val prov = readField(rec, "mProvider")
                        val outer = if (prov != null) readField(prov, "this\$0") else null
                        if (outer != null && outer.javaClass.name == "com.android.providers.settings.SettingsProvider") {
                            return outer.javaClass.classLoader
                        }
                    }
                }
            }
        }
        if (ams != null) {
            runCatching {
                val providerMap = readField(ams, "mProviderMap") ?: return@runCatching
                val getByName = providerMap.javaClass.declaredMethods.firstOrNull {
                    it.name == "getProviderByName" && it.parameterTypes.size == 2
                } ?: providerMap.javaClass.methods.firstOrNull {
                    it.name == "getProviderByName" && it.parameterTypes.size == 2
                }
                val cpr = getByName?.apply { isAccessible = true }?.invoke(providerMap, "settings", 0)
                val transport = if (cpr != null) readField(cpr, "provider") else null
                val outer = if (transport != null) readField(transport, "this\$0") else null
                if (outer != null && outer.javaClass.name == "com.android.providers.settings.SettingsProvider") {
                    return outer.javaClass.classLoader
                }
            }
        }
        return null
    }

    fun getIPackageManager(): Any? {
        cachedIPackageManager?.let { return it }
        return resolveBinderService("package", "android.content.pm.IPackageManager\$Stub")?.also {
            cachedIPackageManager = it
        }
    }

    fun getIUsageStatsManager(): Any? {
        cachedIUsageStats?.let { return it }
        return resolveBinderService("usagestats", "android.app.usage.IUsageStatsManager\$Stub")?.also {
            cachedIUsageStats = it
        }
    }

    fun getIUserManager(): Any? {
        cachedIUserManager?.let { return it }
        return resolveBinderService("user", "android.os.IUserManager\$Stub")?.also {
            cachedIUserManager = it
        }
    }

    fun getIAppOpsService(): Any? {
        cachedIAppOpsService?.let { return it }
        return resolveBinderService("appops", "com.android.internal.app.IAppOpsService\$Stub")?.also {
            cachedIAppOpsService = it
        }
    }

    fun getIDeviceIdleController(): Any? {
        cachedIDeviceIdle?.let { return it }
        return resolveBinderService("deviceidle", "android.os.IDeviceIdleController\$Stub")?.also {
            cachedIDeviceIdle = it
        }
    }

    private fun resolveBinderService(serviceName: String, stubClassName: String): Any? {
        return runCatching {
            val smClass = Class.forName("android.os.ServiceManager", false, classLoader)
            val getService = smClass.getDeclaredMethod("getService", String::class.java)
            val binder = getService.invoke(null, serviceName) as? IBinder ?: return null
            val stubClass = Class.forName(stubClassName, false, classLoader)
            val asInterface = stubClass.getDeclaredMethod("asInterface", IBinder::class.java)
            asInterface.invoke(null, binder)
        }.onFailure {
            logWarn("Failed to resolve binder service $serviceName", it)
        }.getOrNull()
    }

    fun getApplicationEnabledSetting(pkg: String, userId: Int): Int {
        val pm = getIPackageManager() ?: return PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        return withClearedIdentity {
            runCatching {
                val m = getEnabledMethod ?: pm.javaClass
                    .getMethod("getApplicationEnabledSetting", String::class.java, Int::class.javaPrimitiveType)
                    .also { getEnabledMethod = it }
                (m.invoke(pm, pkg, userId) as? Int) ?: PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        }
    }

    fun isPackageDisabled(pkg: String, userId: Int): Boolean {
        val state = getApplicationEnabledSetting(pkg, userId)
        return state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
            state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
            state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
    }

    fun isPackageSuspended(pkg: String, userId: Int): Boolean {
        val pm = getIPackageManager() ?: return false
        return withClearedIdentity {
            runCatching {
                val m = isSuspendedMethod ?: pm.javaClass
                    .getMethod("isPackageSuspendedForUser", String::class.java, Int::class.javaPrimitiveType)
                    .also { isSuspendedMethod = it }
                (m.invoke(pm, pkg, userId) as? Boolean) ?: false
            }.getOrDefault(false)
        }
    }

    fun setApplicationEnabledSetting(pkg: String, newState: Int, userId: Int): Boolean {
        val pm = getIPackageManager() ?: return false
        return withClearedIdentity {
            runCatching {
                val m = setEnabledMethod ?: pm.javaClass.getMethod(
                    "setApplicationEnabledSetting",
                    String::class.java,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    String::class.java
                ).also { setEnabledMethod = it }
                m.invoke(pm, pkg, newState, 0, userId, "android")
                true
            }.onFailure {
                logWarn("setApplicationEnabledSetting failed for $pkg (u$userId)", it)
            }.getOrDefault(false)
        }
    }

    fun setPackageSuspended(pkg: String, suspended: Boolean, userId: Int): Boolean {
        val pm = getIPackageManager() ?: return false
        return withClearedIdentity {
            runCatching {
                val m = setSuspendedMethod ?: pm.javaClass.methods
                    .firstOrNull { it.name == "setPackagesSuspendedAsUser" }
                    ?.also { setSuspendedMethod = it }
                    ?: return@runCatching false

                val params = m.parameterTypes
                val args = arrayOfNulls<Any>(params.size)
                args[0] = arrayOf(pkg)
                args[1] = suspended
                val intIndices = mutableListOf<Int>()
                for (i in 2 until params.size) {
                    when {
                        params[i] == String::class.java -> args[i] = "android"
                        params[i] == Int::class.javaPrimitiveType -> intIndices += i
                        params[i] == Boolean::class.javaPrimitiveType -> args[i] = false
                        else -> args[i] = null
                    }
                }
                when (intIndices.size) {
                    1 -> args[intIndices[0]] = userId
                    2 -> {
                        args[intIndices[0]] = 0
                        args[intIndices[1]] = userId
                    }
                    3 -> {
                        args[intIndices[0]] = 0
                        args[intIndices[1]] = 0
                        args[intIndices[2]] = userId
                    }
                    else -> intIndices.forEachIndexed { idx, pIdx ->
                        args[pIdx] = if (idx == intIndices.lastIndex) userId else 0
                    }
                }
                m.invoke(pm, *args)
                true
            }.onFailure {
                logWarn("setPackagesSuspendedAsUser failed for $pkg (u$userId)", it)
            }.getOrDefault(false)
        }
    }

    fun setAppInactive(pkg: String, inactive: Boolean, userId: Int): Boolean {
        val usm = getIUsageStatsManager() ?: return false
        return withClearedIdentity {
            runCatching {
                val m = setAppInactiveMethod ?: usm.javaClass.getMethod(
                    "setAppInactive",
                    String::class.java,
                    Boolean::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                ).also { setAppInactiveMethod = it }
                m.invoke(usm, pkg, inactive, userId)
                true
            }.onFailure {
                logWarn("setAppInactive failed for $pkg (u$userId)", it)
            }.getOrDefault(false)
        }
    }

    /**
     * Stops running services of [target] across any userId (including DualApps User 999),
     * strictly honoring Smart Standby KEEP rules and optional foreground-service exemption.
     */
    fun stopServicesForPackage(
        ams: Any?,
        context: Context?,
        target: UserPkg,
        config: NoctisConfig? = null,
        skipForeground: Boolean = true
    ): Int {
        if (ams == null || context == null) return 0
        return withClearedIdentity {
            runCatching {
                val components = linkedSetOf<ComponentName>()
                // Primary path: read exact userId ServiceMap directly from AMS.mServices (ActiveServices)
                val records = snapshotActiveServiceRecords(ams, target)
                if (records.isNotEmpty()) {
                    for (rec in records) {
                        val comp = extractServiceComponent(rec) ?: continue
                        val isFg = (readField(rec, "isForeground") as? Boolean) == true
                        if (skipForeground && isFg) continue
                        if (config != null && PolicyEngine.isServiceKeptByStandbyRule(config, target.packageName, comp.className)) continue
                        components += comp
                    }
                } else {
                    // Fallback path: AMS.getServices
                    val services = getRunningServices(ams, 250)
                    for (svc in services) {
                        val comp = svc.service ?: continue
                        val svcUserId = svc.uid / 100000
                        if (comp.packageName != target.packageName || svcUserId != target.userId) continue
                        if (skipForeground && svc.foreground) continue
                        if (config != null && PolicyEngine.isServiceKeptByStandbyRule(config, target.packageName, comp.className)) continue
                        components += comp
                    }
                }
                var count = 0
                for (comp in components) {
                    if (stopServiceComponent(context, comp, target.userId)) count++
                }
                count
            }.getOrDefault(0)
        }
    }

    /**
     * Cleanly unbinds all active IServiceConnection bindings for [target]'s services via AMS.unbindService(),
     * strictly honoring Smart Standby KEEP rules and optional foreground-service exemption.
     */
    fun unbindServicesForPackage(
        ams: Any?,
        target: UserPkg,
        config: NoctisConfig? = null,
        skipForeground: Boolean = true
    ): Int {
        if (ams == null) return 0
        return withClearedIdentity {
            runCatching {
                val records = snapshotActiveServiceRecords(ams, target)
                if (records.isEmpty()) return@runCatching 0
                val connsToUnbind = ArrayList<Any>()
                for (rec in records) {
                    val comp = extractServiceComponent(rec)
                    val isFg = (readField(rec, "isForeground") as? Boolean) == true
                    if (skipForeground && isFg) continue
                    if (config != null && PolicyEngine.isServiceKeptByStandbyRule(config, target.packageName, comp?.className)) continue
                    val connMap = readField(rec, "connections") as? Map<*, *> ?: continue
                    val snapshotLists = runCatching { ArrayList(connMap.values) }.getOrNull() ?: continue
                    for (entry in snapshotLists) {
                        val list = entry as? Collection<*> ?: continue
                        val listCopy = runCatching { ArrayList(list) }.getOrNull() ?: continue
                        for (cr in listCopy) {
                            if (cr == null) continue
                            val iServiceConn = readField(cr, "conn") ?: continue
                            connsToUnbind += iServiceConn
                        }
                    }
                }
                if (connsToUnbind.isEmpty()) return@runCatching 0
                val unbindMethod = ams.javaClass.methods.firstOrNull {
                    it.name == "unbindService" && it.parameterTypes.size == 1
                } ?: return@runCatching 0
                var count = 0
                for (conn in connsToUnbind) {
                    runCatching {
                        unbindMethod.invoke(ams, conn)
                        count++
                    }
                }
                count
            }.onFailure {
                logWarn("unbindServicesForPackage failed for ${target.toKey()}", it)
            }.getOrDefault(0)
        }
    }

    private fun snapshotActiveServiceRecords(ams: Any, target: UserPkg): List<Any> {
        return runCatching {
            val activeServices = readField(ams, "mServices") ?: return emptyList()
            val serviceMapSparse = readField(activeServices, "mServiceMap") as? SparseArray<*> ?: return emptyList()
            val userMap = serviceMapSparse.get(target.userId) ?: return emptyList()
            val byInstance = readField(userMap, "mServicesByInstanceName") as? Map<*, *> ?: return emptyList()
            val valuesCopy = runCatching { ArrayList(byInstance.values) }.getOrNull() ?: return emptyList()
            val matched = ArrayList<Any>()
            for (rec in valuesCopy) {
                if (rec == null) continue
                val pkg = (readField(rec, "packageName") as? String)
                    ?: extractServiceComponent(rec)?.packageName
                    ?: continue
                if (pkg == target.packageName) matched += rec
            }
            matched
        }.getOrDefault(emptyList())
    }

    private fun extractServiceComponent(serviceRecord: Any): ComponentName? {
        return (readField(serviceRecord, "instanceName") as? ComponentName)
            ?: (readField(serviceRecord, "name") as? ComponentName)
    }

    /**
     * Reads LIVE active notification owner packages directly from NotificationManagerService.mNotificationList
     * (eliminating ghost notifications left behind after single-notification dismissal).
     */
    fun getActiveNotificationPackages(nmsInstance: Any?, fallbackSet: Set<UserPkg>): Set<UserPkg> {
        if (nmsInstance == null) return fallbackSet
        val live = runCatching {
            val listObj = readField(nmsInstance, "mNotificationList") as? Collection<*>
                ?: return@runCatching null
            val lock = readField(nmsInstance, "mNotificationLock")
            val snapshot = if (lock != null) {
                synchronized(lock) { ArrayList(listObj) }
            } else {
                ArrayList(listObj)
            }
            val out = linkedSetOf<UserPkg>()
            for (rec in snapshot) {
                if (rec == null) continue
                val sbn = (runCatching { rec.javaClass.getMethod("getSbn").invoke(rec) }.getOrNull()
                    ?: readField(rec, "sbn")) as? StatusBarNotification ?: continue
                val pkg = sbn.packageName
                if (pkg.isNullOrEmpty() || pkg == "android" || pkg == "com.android.systemui") continue
                val uid = runCatching {
                    val uh = sbn.user
                    (uh?.javaClass?.getMethod("getIdentifier")?.invoke(uh) as? Int)
                        ?: (readField(uh ?: Any(), "mHandle") as? Int)
                }.getOrNull() ?: (sbn.uid / 100000)
                out += UserPkg(if (uid < 0) 0 else uid, pkg)
            }
            out
        }.getOrNull()
        return live ?: fallbackSet
    }

    /**
     * Queries LIVE active VPN owner package names via ConnectivityManager (TRANSPORT_VPN)
     * and IVpnManager / IConnectivityManager.getVpnConfig(userId).
     */
    fun getActiveVpnPackages(context: Context?, userIds: Collection<Int> = listOf(0)): Set<String> {
        return withClearedIdentity {
            val out = linkedSetOf<String>()
            // Path 1: ConnectivityManager active VPN networks -> ownerUid -> packageName
            if (context != null) {
                runCatching {
                    val cm = context.getSystemService(ConnectivityManager::class.java)
                    @Suppress("DEPRECATION")
                    val nets = cm?.allNetworks.orEmpty()
                    for (net in nets) {
                        val nc = cm?.getNetworkCapabilities(net) ?: continue
                        if (!nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                        val ownerUid = runCatching {
                            nc.javaClass.getMethod("getOwnerUid").invoke(nc) as? Int
                        }.getOrNull() ?: (readField(nc, "mOwnerUid") as? Int) ?: -1
                        if (ownerUid >= 10000) {
                            getPackagesForUid(ownerUid).forEach { if (it.isNotBlank()) out += it }
                        }
                    }
                }
            }
            // Path 2: IVpnManager / IConnectivityManager getVpnConfig(userId).user
            val svcNames = listOf("vpn_management" to "android.net.IVpnManager\$Stub", "connectivity" to "android.net.IConnectivityManager\$Stub")
            for ((svcName, stubClass) in svcNames) {
                runCatching {
                    val sm = Class.forName("android.os.ServiceManager", false, classLoader)
                    val binder = sm.getMethod("getService", String::class.java).invoke(null, svcName) as? IBinder
                        ?: return@runCatching
                    val stub = Class.forName(stubClass, false, classLoader)
                    val iface = stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder) ?: return@runCatching
                    val m = iface.javaClass.methods.firstOrNull {
                        it.name == "getVpnConfig" && it.parameterTypes.size == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType
                    } ?: return@runCatching
                    for (uid in userIds.distinct()) {
                        val vpnCfg = runCatching { m.invoke(iface, uid) }.getOrNull() ?: continue
                        val pkg = readField(vpnCfg, "user") as? String
                        if (!pkg.isNullOrBlank() && pkg != "[Legacy VPN]") {
                            out += pkg
                        }
                    }
                }
            }
            out
        }
    }

    /**
     * Queries LIVE user-app packages currently showing a visible floating overlay, PiP, freeform,
     * or multi-window surface via WindowManagerService.mRoot.forAllWindows (matching original Thanox).
     */
    fun getVisibleWindowPackages(ams: Any?): Set<UserPkg> {
        return withClearedIdentity {
            runCatching {
                val wms = ams?.let { readField(it, "mWindowManager") }
                    ?: run {
                        val sm = Class.forName("android.os.ServiceManager", false, classLoader)
                        sm.getMethod("getService", String::class.java).invoke(null, "window")
                    }
                    ?: return@runCatching emptySet()
                val root = readField(wms, "mRoot") ?: return@runCatching emptySet()
                val forAllMethod = root.javaClass.methods.firstOrNull {
                    it.name == "forAllWindows" &&
                        it.parameterTypes.size == 2 &&
                        it.parameterTypes[0] == Consumer::class.java &&
                        it.parameterTypes[1] == Boolean::class.javaPrimitiveType
                } ?: return@runCatching emptySet()

                val out = linkedSetOf<UserPkg>()
                val consumer = Consumer<Any> { ws ->
                    runCatching {
                        val ownerUid = (readField(ws, "mOwnerUid") as? Int) ?: return@runCatching
                        if (ownerUid < 10000) return@runCatching
                        val viewVis = (readField(ws, "mViewVisibility") as? Int) ?: -1
                        if (viewVis != 0) return@runCatching
                        val visible = (runCatching { ws.javaClass.getMethod("isVisibleNow").invoke(ws) as? Boolean }.getOrNull()
                            ?: runCatching { ws.javaClass.getMethod("isVisible").invoke(ws) as? Boolean }.getOrNull()
                            ?: false)
                        if (!visible) return@runCatching

                        val attrs = readField(ws, "mAttrs") as? WindowManager.LayoutParams
                        val winType = attrs?.type ?: 0
                        val isOverlayType = winType >= 2000 &&
                            winType != WindowManager.LayoutParams.TYPE_WALLPAPER &&
                            winType != WindowManager.LayoutParams.TYPE_INPUT_METHOD &&
                            winType != WindowManager.LayoutParams.TYPE_INPUT_METHOD_DIALOG &&
                            winType != 2000 && // TYPE_STATUS_BAR
                            winType != 2019    // TYPE_NAVIGATION_BAR
                        val isPipOrMultiWindow =
                            (runCatching { ws.javaClass.getMethod("inPinnedWindowingMode").invoke(ws) as? Boolean }.getOrNull() == true) ||
                                (runCatching { ws.javaClass.getMethod("inFreeformWindowingMode").invoke(ws) as? Boolean }.getOrNull() == true) ||
                                (runCatching { ws.javaClass.getMethod("inMultiWindowMode").invoke(ws) as? Boolean }.getOrNull() == true)

                        if (isOverlayType || isPipOrMultiWindow) {
                            val pkg = (runCatching { ws.javaClass.getMethod("getOwningPackage").invoke(ws) as? String }.getOrNull()
                                ?: attrs?.packageName)
                            if (!pkg.isNullOrBlank()) {
                                out += UserPkg(ownerUid / 100000, pkg)
                            }
                        }
                    }
                }
                forAllMethod.invoke(root, consumer, false)
                out
            }.onFailure {
                logWarn("getVisibleWindowPackages failed", it)
            }.getOrDefault(emptySet())
        }
    }

    fun stopServiceComponent(context: Context?, comp: ComponentName, userId: Int): Boolean {
        val ctx = context ?: return false
        return withClearedIdentity {
            runCatching {
                val stopIntent = Intent().setComponent(comp)
                if (userId != 0) {
                    val uh = userHandleOf(userId)
                    val m = ctx.javaClass.methods.firstOrNull {
                        it.name == "stopServiceAsUser" && it.parameterTypes.size == 2
                    }
                    if (m != null && uh != null) {
                        return@runCatching (m.invoke(ctx, stopIntent, uh) as? Boolean) ?: true
                    }
                }
                ctx.stopService(stopIntent)
            }.getOrDefault(false)
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun getRunningAppProcesses(ams: Any?): List<ActivityManager.RunningAppProcessInfo> {
        if (ams == null) return emptyList()
        return withClearedIdentity {
            runCatching {
                val m = ams.javaClass.getMethod("getRunningAppProcesses")
                (m.invoke(ams) as? List<ActivityManager.RunningAppProcessInfo>) ?: emptyList()
            }.getOrDefault(emptyList())
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun getRunningServices(ams: Any?, maxNum: Int = 250): List<ActivityManager.RunningServiceInfo> {
        if (ams == null) return emptyList()
        return withClearedIdentity {
            runCatching {
                val m = ams.javaClass.getMethod("getServices", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                (m.invoke(ams, maxNum, 0) as? List<ActivityManager.RunningServiceInfo>) ?: emptyList()
            }.getOrDefault(emptyList())
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun getProcessMemoryInfo(ams: Any?, pids: IntArray): Array<Debug.MemoryInfo> {
        if (ams == null || pids.isEmpty()) return emptyArray()
        return withClearedIdentity {
            runCatching {
                val m = ams.javaClass.getMethod("getProcessMemoryInfo", IntArray::class.java)
                (m.invoke(ams, pids) as? Array<Debug.MemoryInfo>) ?: emptyArray()
            }.getOrDefault(emptyArray())
        }
    }

    fun killApplicationProcess(ams: Any?, processName: String, uid: Int): Boolean {
        if (ams == null) return false
        return withClearedIdentity {
            runCatching {
                val m = ams.javaClass.getMethod("killApplicationProcess", String::class.java, Int::class.javaPrimitiveType)
                m.invoke(ams, processName, uid)
                true
            }.onFailure {
                logWarn("killApplicationProcess failed for $processName/$uid", it)
            }.getOrDefault(false)
        }
    }

    fun killAllBackgroundProcesses(ams: Any?): Boolean {
        if (ams == null) return false
        return withClearedIdentity {
            runCatching {
                val m = ams.javaClass.getMethod("killAllBackgroundProcesses")
                m.invoke(ams)
                true
            }.getOrDefault(false)
        }
    }

    private fun snapshotLruProcesses(ams: Any?): List<Any> {
        if (ams == null) return emptyList()
        val procListObj = readField(ams, "mProcessList") ?: return emptyList()
        val rawLru = readField(procListObj, "mLruProcesses") as? List<*> ?: return emptyList()
        val procLock = readField(ams, "mProcLock")
        return runCatching {
            if (procLock != null) {
                synchronized(procLock) { rawLru.filterNotNull() }
            } else {
                ArrayList(rawLru).filterNotNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun readProcessAdj(pr: Any): Int {
        val stateObj = readField(pr, "mState")
        return when {
            stateObj != null -> (readField(stateObj, "mCurAdj") as? Int)
                ?: (readField(stateObj, "mSetAdj") as? Int)
                ?: 900
            else -> (readField(pr, "curAdj") as? Int) ?: (readField(pr, "setAdj") as? Int) ?: 900
        }
    }

    private fun scheduleTrimOnProcessRecord(pr: Any, level: Int): Boolean {
        val thread = runCatching {
            pr.javaClass.declaredMethods.firstOrNull {
                it.name == "getThread" && it.parameterTypes.isEmpty()
            }?.apply { isAccessible = true }?.invoke(pr)
        }.getOrNull() ?: readField(pr, "mThread") ?: return false
        return runCatching {
            val m = thread.javaClass.methods.firstOrNull {
                it.name == "scheduleTrimMemory" && it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            } ?: return@runCatching false
            m.invoke(thread, level)
            true
        }.getOrDefault(false)
    }

    /**
     * Gently asks a background process to release caches (images, WebView, object pools)
     * WITHOUT killing the process or losing UI state.
     *
     * Calls IApplicationThread.scheduleTrimMemory(level) directly inside system_server
     * because AMS.setProcessMemoryTrimLevel enforces isCallerShell() (uid 2000/0 only)
     * and throws SecurityException when invoked as system_server (uid 1000).
     */
    fun trimProcessMemory(ams: Any?, processName: String, userId: Int, level: Int = 80): Boolean {
        if (ams == null || processName.isBlank()) return false
        return withClearedIdentity {
            for (pr in snapshotLruProcesses(ams)) {
                val pName = readField(pr, "processName") as? String ?: continue
                if (pName != processName) continue
                val uid = (readField(pr, "uid") as? Int) ?: -1
                if (uid < 10000 || uid / 100000 != userId) continue
                if (readProcessAdj(pr) < 200) return@withClearedIdentity false
                return@withClearedIdentity scheduleTrimOnProcessRecord(pr, level)
            }
            false
        }
    }

    /**
     * Batch-delivers TRIM_MEMORY to all eligible non-foreground/non-protected background user
     * processes in a single O(N) pass over AMS mLruProcesses (without killing any process).
     */
    fun trimBackgroundProcesses(
        ams: Any?,
        protectedPkgs: Set<String>,
        residentPkgs: Set<UserPkg>,
        level: Int = 80
    ): Int {
        if (ams == null) return 0
        return withClearedIdentity {
            var trimmed = 0
            val seen = hashSetOf<String>()
            for (pr in snapshotLruProcesses(ams)) {
                val uid = (readField(pr, "uid") as? Int) ?: -1
                if (uid < 10000) continue
                if (readProcessAdj(pr) < 200) continue
                val pname = readField(pr, "processName") as? String ?: continue
                val basePkg = pname.substringBefore(':')
                val userId = uid / 100000
                if (basePkg in protectedPkgs) continue
                if (PolicyEngine.isProtectedCorePackage(basePkg)) continue
                if (UserPkg(userId, basePkg) in residentPkgs) continue
                if (!seen.add("$userId:$pname")) continue
                if (scheduleTrimOnProcessRecord(pr, level)) {
                    trimmed++
                }
            }
            trimmed
        }
    }

    private fun resolveCachedAppOptimizer(ams: Any?): Any? {
        if (ams == null) return null
        val oomAdj = readField(ams, "mOomAdjuster")
        return (if (oomAdj != null) readField(oomAdj, "mCachedAppOptimizer") else null)
            ?: readField(ams, "mCachedAppOptimizer")
    }

    fun isCachedCompactorAvailable(ams: Any?): Boolean {
        val opt = resolveCachedAppOptimizer(ams) ?: return false
        val hasMethod = opt.javaClass.declaredMethods.any {
            it.name == "compactApp" || it.name == "compactAppFull" || it.name == "compactAppSome"
        }
        if (!hasMethod) return false
        // In AOSP CachedAppOptimizer, mCompactionHandler is only created when mUseCompaction is true
        val handlerReady = readField(opt, "mCompactionHandler") != null
        val useCompaction = runCatching {
            opt.javaClass.methods.firstOrNull {
                it.name == "useCompaction" && it.parameterTypes.isEmpty()
            }?.invoke(opt) as? Boolean
        }.getOrNull()
        return handlerReady && (useCompaction != false)
    }

    /**
     * Triggers Android's native CachedAppOptimizer (process_madvise MADV_PAGEOUT -> ZRAM)
     * on background/cached user processes (adj >= 200) without killing them.
     * Returns (compactedCount, compactorSupported).
     */
    fun compactBackgroundProcesses(
        ams: Any?,
        protectedPkgs: Set<String>,
        residentPkgs: Set<UserPkg>
    ): Pair<Int, Boolean> {
        if (ams == null) return 0 to false
        val opt = resolveCachedAppOptimizer(ams) ?: return 0 to false
        if (!isCachedCompactorAvailable(ams)) return 0 to false
        return withClearedIdentity {
            runCatching {
                val compact4 = opt.javaClass.declaredMethods.firstOrNull { m ->
                    m.name == "compactApp" && m.parameterTypes.size == 4 &&
                        m.parameterTypes[3] == Boolean::class.javaPrimitiveType
                }?.apply { isAccessible = true }
                val compactFull = opt.javaClass.declaredMethods.firstOrNull { m ->
                    (m.name == "compactAppFull" || m.name == "compactAppSome") && m.parameterTypes.size == 1
                }?.apply { isAccessible = true }

                if (compact4 == null && compactFull == null) {
                    return@runCatching 0 to false
                }

                // Resolve Android 14-17 CompactProfile & CompactSource enum constants if using 4-arg compactApp
                var profileFull: Any? = null
                var sourceShell: Any? = null
                if (compact4 != null) {
                    val profileConstants = compact4.parameterTypes[1].enumConstants
                    profileFull = profileConstants?.firstOrNull { it.toString() == "FULL" }
                        ?: profileConstants?.firstOrNull { it.toString() == "SOME" }
                        ?: profileConstants?.lastOrNull()
                    val sourceConstants = compact4.parameterTypes[2].enumConstants
                    sourceShell = sourceConstants?.firstOrNull { it.toString() == "SHELL" }
                        ?: sourceConstants?.firstOrNull { it.toString() == "APP" }
                        ?: sourceConstants?.firstOrNull()
                }

                val snapshot = snapshotLruProcesses(ams)
                if (snapshot.isEmpty()) return@runCatching 0 to true
                val procLock = readField(ams, "mProcLock")

                var compacted = 0
                for (pr in snapshot) {
                    val uid = (readField(pr, "uid") as? Int) ?: -1
                    if (uid < 10000) continue
                    val appInfo = readField(pr, "info") as? android.content.pm.ApplicationInfo ?: continue
                    val pkg = appInfo.packageName ?: continue
                    val userId = uid / 100000
                    if (pkg in protectedPkgs) continue
                    if (PolicyEngine.isProtectedCorePackage(pkg)) continue
                    if (UserPkg(userId, pkg) in residentPkgs) continue
                    if (readProcessAdj(pr) < 200) continue

                    val invoked = runCatching {
                        val doInvoke: () -> Boolean = {
                            when {
                                compact4 != null && profileFull != null && sourceShell != null -> {
                                    (compact4.invoke(opt, pr, profileFull, sourceShell, true) as? Boolean) ?: true
                                }
                                compactFull != null -> {
                                    compactFull.invoke(opt, pr)
                                    true
                                }
                                else -> false
                            }
                        }
                        if (procLock != null) synchronized(procLock) { doInvoke() } else doInvoke()
                    }.getOrDefault(false)
                    if (invoked) compacted++
                }
                compacted to true
            }.onFailure {
                logWarn("compactBackgroundProcesses failed", it)
            }.getOrDefault(0 to false)
        }
    }

    /**
     * Resolves ArtManagerLocal via official AOSP DexOptHelper.getArtManagerLocal() first,
     * falling back to synchronized LocalManagerRegistry.sManagers inspection (handles APEX ClassLoaders).
     */
    private fun resolveArtManagerLocal(): Pair<Class<*>, Any>? {
        runCatching {
            val helper = Class.forName("com.android.server.pm.DexOptHelper", false, classLoader)
            val inst = helper.getMethod("getArtManagerLocal").invoke(null)
            if (inst != null) return inst.javaClass to inst
        }
        return resolveLocalManager("com.android.server.art.ArtManagerLocal")
    }

    /**
     * Resolves PackageManagerLocal via official AOSP PackageManagerServiceUtils.getPackageManagerLocal() first,
     * falling back to synchronized LocalManagerRegistry.sManagers inspection.
     */
    private fun resolvePackageManagerLocal(): Pair<Class<*>, Any>? {
        runCatching {
            val utils = Class.forName("com.android.server.pm.PackageManagerServiceUtils", false, classLoader)
            val inst = utils.getMethod("getPackageManagerLocal").invoke(null)
            if (inst != null) return inst.javaClass to inst
        }
        return resolveLocalManager("com.android.server.pm.PackageManagerLocal")
    }

    /**
     * Resolves a system_server LocalManager (including APEX-isolated ones like ArtManagerLocal
     * from service-art.jar whose ClassLoader is NOT services.jar's ClassLoader) directly from
     * LocalManagerRegistry.sManagers (synchronized on sManagers per AOSP contract).
     */
    private fun resolveLocalManager(targetClassName: String): Pair<Class<*>, Any>? {
        val registryClass = runCatching {
            Class.forName("com.android.server.LocalManagerRegistry", false, classLoader)
        }.getOrNull() ?: return null

        runCatching {
            val field = registryClass.getDeclaredField("sManagers").apply { isAccessible = true }
            val map = field.get(null) as? Map<*, *>
            if (map != null) {
                synchronized(map) {
                    for ((k, v) in map) {
                        val cls = k as? Class<*> ?: continue
                        if (cls.name == targetClassName && v != null) {
                            return cls to v
                        }
                    }
                }
            }
        }

        return runCatching {
            val targetCls = Class.forName(targetClassName, false, classLoader)
            val getManager = registryClass.getMethod("getManager", Class::class.java)
            val inst = getManager.invoke(null, targetCls) ?: return@runCatching null
            targetCls to inst
        }.getOrNull()
    }

    private fun openFilteredPackageSnapshot(pmLocalClass: Class<*>, pmLocal: Any): AutoCloseable? {
        val snapMethod = pmLocalClass.methods.firstOrNull {
            it.name == "withFilteredSnapshot" && it.parameterTypes.isEmpty()
        } ?: return null
        return snapMethod.invoke(pmLocal) as? AutoCloseable
    }

    private fun measurePackageOatBytes(pkg: String): Long {
        if (pkg.isBlank()) return -1L
        return runCatching {
            val ctx = resolveSystemContext() ?: return@runCatching -1L
            val appInfo = ctx.packageManager.getApplicationInfo(pkg, 0)
            val appDir = File(appInfo.sourceDir).parentFile ?: return@runCatching -1L
            val oatDir = File(appDir, "oat")
            if (!oatDir.isDirectory) return@runCatching 0L
            sumDirBytes(oatDir)
        }.getOrDefault(-1L)
    }

    private fun sumDirBytes(dir: File): Long {
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(dir)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            val children = cur.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) stack.add(child) else total += child.length()
            }
        }
        return total
    }

    /**
     * Reads the live primary-APK compiler filter using the real AOSP Android 14-17 API:
     * ArtManagerLocal.getDexoptStatus(FilteredSnapshot, String[, FLAG_FOR_PRIMARY_DEX])
     *   -> DexoptStatus.getDexContainerFileDexoptStatuses()
     *   -> primary DexContainerFileDexoptStatus.getCompilerFilter()
     */
    private fun readArtOptimizationFilter(artLocalClass: Class<*>, artLocal: Any, snap: Any, pkg: String): String {
        return runCatching {
            val getStatus3 = artLocalClass.methods.firstOrNull {
                it.name == "getDexoptStatus" && it.parameterTypes.size == 3 &&
                    it.parameterTypes[2] == Int::class.javaPrimitiveType
            }
            val getStatus2 = artLocalClass.methods.firstOrNull {
                it.name == "getDexoptStatus" && it.parameterTypes.size == 2
            }
            val dexoptStatus = when {
                getStatus3 != null -> {
                    val artCl = artLocalClass.classLoader ?: classLoader
                    val primaryFlag = runCatching {
                        Class.forName("com.android.server.art.model.ArtFlags", false, artCl)
                            .getField("FLAG_FOR_PRIMARY_DEX").getInt(null)
                    }.getOrDefault(1)
                    getStatus3.invoke(artLocal, snap, pkg, primaryFlag)
                }
                getStatus2 != null -> getStatus2.invoke(artLocal, snap, pkg)
                else -> return@runCatching ""
            } ?: return@runCatching ""

            val listMethod = dexoptStatus.javaClass.methods.firstOrNull {
                it.name == "getDexContainerFileDexoptStatuses" && it.parameterTypes.isEmpty()
            } ?: return@runCatching ""
            val entries = (listMethod.invoke(dexoptStatus) as? List<*>)?.filterNotNull().orEmpty()
            if (entries.isEmpty()) return@runCatching ""

            fun callBool(obj: Any, name: String): Boolean = runCatching {
                (obj.javaClass.methods.firstOrNull { it.name == name && it.parameterTypes.isEmpty() }
                    ?.invoke(obj) as? Boolean) ?: false
            }.getOrDefault(false)

            fun callStr(obj: Any, name: String): String = runCatching {
                (obj.javaClass.methods.firstOrNull { it.name == name && it.parameterTypes.isEmpty() }
                    ?.invoke(obj) as? String).orEmpty()
            }.getOrDefault("")

            val chosen = entries.firstOrNull {
                callBool(it, "isPrimaryDex") && callBool(it, "isPrimaryAbi") &&
                    callStr(it, "getDexContainerFile").endsWith("base.apk")
            } ?: entries.firstOrNull {
                callBool(it, "isPrimaryDex") && callBool(it, "isPrimaryAbi")
            } ?: entries.firstOrNull {
                callBool(it, "isPrimaryDex")
            } ?: entries.first()

            callStr(chosen, "getCompilerFilter").lowercase()
        }.getOrDefault("")
    }

    /**
     * Reads accurate dexopt artifact bytes straight from artd via
     * ArtManagerLocal.getArtManagedFileStats(snap, pkg).getTotalSizeBytesByType(TYPE_DEXOPT_ARTIFACT=0),
     * falling back to filesystem oat directory scan when unavailable.
     */
    private fun readArtManagedOatBytes(artLocalClass: Class<*>, artLocal: Any, snap: Any, pkg: String): Long {
        val fromArtd = runCatching {
            val statsMethod = artLocalClass.methods.firstOrNull {
                it.name == "getArtManagedFileStats" && it.parameterTypes.size == 2
            } ?: return@runCatching -1L
            val stats = statsMethod.invoke(artLocal, snap, pkg) ?: return@runCatching -1L
            val typeArtifact = runCatching {
                stats.javaClass.getField("TYPE_DEXOPT_ARTIFACT").getInt(null)
            }.getOrDefault(0)
            val getSize = stats.javaClass.methods.firstOrNull {
                it.name == "getTotalSizeBytesByType" && it.parameterTypes.size == 1
            } ?: return@runCatching -1L
            (getSize.invoke(stats, typeArtifact) as? Long) ?: -1L
        }.getOrDefault(-1L)
        return if (fromArtd >= 0L) fromArtd else measurePackageOatBytes(pkg)
    }

    /**
     * Batch-probes live ART compiler filter + oat artifact size for the requested packages
     * inside ONE PackageManagerLocal FilteredSnapshot using real AOSP ArtManagerLocal APIs.
     */
    fun probeArtStatuses(packages: List<String>): Map<String, ArtAppStatus> {
        if (packages.isEmpty()) return emptyMap()
        return withClearedIdentity {
            val out = LinkedHashMap<String, ArtAppStatus>(packages.size)
            val artEntry = resolveArtManagerLocal()
            val pmEntry = resolvePackageManagerLocal()
            if (artEntry != null && pmEntry != null) {
                val (artLocalClass, artLocal) = artEntry
                val (pmLocalClass, pmLocal) = pmEntry
                runCatching {
                    openFilteredPackageSnapshot(pmLocalClass, pmLocal)?.use { snap ->
                        for (pkg in packages) {
                            runCatching {
                                val filter = readArtOptimizationFilter(artLocalClass, artLocal, snap, pkg)
                                val bytes = readArtManagedOatBytes(artLocalClass, artLocal, snap, pkg)
                                out[pkg] = ArtAppStatus(pkg, filter, bytes)
                            }
                        }
                    }
                }.onFailure { err ->
                    logWarn("probeArtStatuses failed", err.cause ?: err)
                }
            }
            out
        }
    }

    fun readSystemTuningSnapshot(ams: Any? = null): SystemTuningSnapshot {
        return withClearedIdentity {
            val (freeMb, totalMb) = runCatching {
                val sf = android.os.StatFs(android.os.Environment.getDataDirectory().path)
                (sf.availableBytes / (1024L * 1024L)) to (sf.totalBytes / (1024L * 1024L))
            }.getOrDefault(0L to 0L)

            val swappiness = runCatching { File("/proc/sys/vm/swappiness").readText().trim().toInt() }.getOrDefault(-1)
            val pageCluster = runCatching { File("/proc/sys/vm/page-cluster").readText().trim().toInt() }.getOrDefault(-1)
            val watermark = runCatching { File("/proc/sys/vm/watermark_scale_factor").readText().trim().toInt() }.getOrDefault(-1)
            val zramAlgo = runCatching {
                MemoryOptPolicy.parseActiveZramAlgorithm(File("/sys/block/zram0/comp_algorithm").readText())
            }.getOrDefault("")
            val rawFrz = runCatching {
                val cr = resolveSystemContext()?.contentResolver ?: return@runCatching "default"
                android.provider.Settings.Global.getString(cr, "cached_apps_freezer").orEmpty().lowercase()
            }.getOrDefault("default")
            val normFrz = when (rawFrz) {
                "enabled" -> "enabled"
                "disabled" -> "disabled"
                else -> "default"
            }
            val opt = resolveCachedAppOptimizer(ams)
            val freezerActive = runCatching {
                (opt?.javaClass?.methods?.firstOrNull {
                    it.name == "useFreezer" && it.parameterTypes.isEmpty()
                }?.invoke(opt) as? Boolean) ?: false
            }.getOrDefault(false)
            val freezerKernelSupported = runCatching {
                val freezerObj = opt?.let { readField(it, "mFreezer") }
                (freezerObj?.javaClass?.methods?.firstOrNull {
                    it.name == "isFreezerSupported" && it.parameterTypes.isEmpty()
                }?.invoke(freezerObj) as? Boolean) ?: false
            }.getOrDefault(false)
            val cgroupSupported = freezerActive || freezerKernelSupported ||
                File("/sys/fs/cgroup/uid_0/cgroup.freeze").exists() ||
                File("/sys/fs/cgroup/cgroup.procs").exists()

            SystemTuningSnapshot(
                zramAlgorithm = zramAlgo,
                swappiness = swappiness,
                pageCluster = pageCluster,
                watermarkScaleFactor = watermark,
                freezerSetting = normFrz,
                cgroupFreezerSupported = cgroupSupported,
                freezerActive = freezerActive,
                dataFreeMb = freeMb,
                dataTotalMb = totalMb,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun setCachedAppsFreezer(enabled: Boolean): Pair<Boolean, String> {
        return withClearedIdentity {
            runCatching {
                val cr = resolveSystemContext()?.contentResolver ?: return@runCatching false to "系统 Context 不可用"
                val value = if (enabled) "enabled" else "default"
                val ok = android.provider.Settings.Global.putString(cr, "cached_apps_freezer", value)
                if (ok) {
                    true to if (enabled) "已开启系统原生 Freezer（系统即时接管后台冻结）" else "已恢复系统默认 Freezer 策略"
                } else {
                    false to "写入 cached_apps_freezer 失败"
                }
            }.getOrElse { e ->
                false to (e.cause?.message ?: e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun trimCachesViaSystem(): StorageMaintenanceResult {
        return withClearedIdentity {
            val start = SystemClock.elapsedRealtime()
            val sfBefore = runCatching {
                android.os.StatFs(android.os.Environment.getDataDirectory().path)
            }.getOrNull()
            val beforeFree = (sfBefore?.availableBytes ?: 0L) / (1024L * 1024L)
            val targetBytes = maxOf(sfBefore?.totalBytes ?: 0L, 1024L * 1024L * 1024L * 999L)
            // StorageManager.FLAG_ALLOCATE_DEFY_ALL_RESERVED = 1 << 1 = 2 (exact flag used by `pm trim-caches`)
            val flagDefyReserved = runCatching {
                android.os.storage.StorageManager::class.java
                    .getField("FLAG_ALLOCATE_DEFY_ALL_RESERVED").getInt(null)
            }.getOrDefault(2)

            var errorMsg: String? = null
            val ok = runCatching {
                val pm = getIPackageManager() ?: error("IPackageManager 不可用")

                // Primary: PackageManagerService.freeStorage(String, long, int) is SYNCHRONOUS & blocking!
                val pmsOuter = readField(pm, "mService") ?: readField(pm, "this$0")
                val blockingMethod = pmsOuter?.javaClass?.methods?.firstOrNull {
                    it.name == "freeStorage" && it.parameterTypes.size == 3 &&
                        it.parameterTypes[1] == Long::class.javaPrimitiveType &&
                        it.parameterTypes[2] == Int::class.javaPrimitiveType
                }
                if (pmsOuter != null && blockingMethod != null) {
                    blockingMethod.invoke(pmsOuter, null, targetBytes, flagDefyReserved)
                    return@runCatching true
                }

                // Fallback: IPackageManager.freeStorageAndNotify with synchronous CountDownLatch observer
                val m4 = pm.javaClass.methods.firstOrNull {
                    it.name == "freeStorageAndNotify" && it.parameterTypes.size == 4
                }
                val m3 = pm.javaClass.methods.firstOrNull {
                    it.name == "freeStorageAndNotify" && it.parameterTypes.size == 3
                }
                val m = m4 ?: m3 ?: error("系统未暴露 freeStorageAndNotify 接口")
                val observerType = m.parameterTypes.last()
                val latch = CountDownLatch(1)
                val observerProxy = runCatching {
                    Proxy.newProxyInstance(
                        observerType.classLoader ?: classLoader,
                        arrayOf(observerType)
                    ) { _, method, _ ->
                        when (method.name) {
                            "onRemoveCompleted" -> {
                                latch.countDown()
                                null
                            }
                            "asBinder" -> Binder()
                            else -> null
                        }
                    }
                }.getOrNull()

                if (m.parameterTypes.size == 4) {
                    m.invoke(pm, null, targetBytes, flagDefyReserved, observerProxy)
                } else {
                    m.invoke(pm, null, targetBytes, observerProxy)
                }
                if (observerProxy != null) {
                    latch.await(25, TimeUnit.SECONDS)
                } else {
                    Thread.sleep(1200)
                }
                true
            }.onFailure { err ->
                val root = err.cause ?: err
                errorMsg = "${root.javaClass.simpleName}: ${root.message ?: "unknown"}"
                logWarn("trimCachesViaSystem failed", root)
            }.getOrDefault(false)

            val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(0L)
            val afterFree = runCatching {
                android.os.StatFs(android.os.Environment.getDataDirectory().path).availableBytes / (1024L * 1024L)
            }.getOrDefault(beforeFree)
            val freedMb = (afterFree - beforeFree).coerceAtLeast(0L)
            StorageMaintenanceResult(
                action = "trim-caches",
                ok = ok,
                freedMb = freedMb,
                elapsedMs = elapsed,
                detail = if (ok) {
                    if (freedMb > 0L) "安全回收系统缓存 ${freedMb} MB（耗时 ${MemoryOptPolicy.formatElapsedSec(elapsed)}，不删账号与聊天记录）"
                    else "已完成系统缓存回收（耗时 ${MemoryOptPolicy.formatElapsedSec(elapsed)}，当前缓存已较干净）"
                } else {
                    "缓存回收失败：${errorMsg ?: "系统接口不可用"}"
                }
            )
        }
    }

    fun runFsTrimViaSystem(): StorageMaintenanceResult {
        return withClearedIdentity {
            val start = SystemClock.elapsedRealtime()
            var errorMsg: String? = null
            val ok = runCatching {
                val sm = Class.forName("android.os.ServiceManager", false, classLoader)
                val binder = sm.getMethod("getService", String::class.java).invoke(null, "mount") as? IBinder
                    ?: error("mount 服务不可用")
                val stub = Class.forName("android.os.storage.IStorageManager\$Stub", false, classLoader)
                val iface = stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
                    ?: error("IStorageManager 不可用")
                val runMaint = iface.javaClass.methods.firstOrNull {
                    it.name == "runMaintenance" && it.parameterTypes.isEmpty()
                } ?: error("runMaintenance 接口不存在")
                runMaint.invoke(iface)
                true
            }.onFailure { err ->
                val root = err.cause ?: err
                errorMsg = "${root.javaClass.simpleName}: ${root.message ?: "unknown"}"
                logWarn("runFsTrimViaSystem failed", root)
            }.getOrDefault(false)
            val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(0L)
            StorageMaintenanceResult(
                action = "fstrim",
                ok = ok,
                elapsedMs = elapsed,
                detail = if (ok) {
                    "已触发系统闪存 TRIM（由 vold 在后台完成整理）"
                } else {
                    "触发闪存 TRIM 失败：${errorMsg ?: "未知错误"}"
                }
            )
        }
    }

    /**
     * Runs ART dex2oat optimization for a single package (or starts system bg-dexopt)
     * via Android 14-17 ArtManagerLocal matching AOSP ArtShellCommand.handleCompile,
     * reading real DexoptResult actualCompilerFilter / artd oat sizes / extended status flags.
     */
    fun performDexOptDetailed(pkg: String, compilerFilter: String, force: Boolean): ArtCompileResult {
        return withClearedIdentity {
            val startMs = SystemClock.elapsedRealtime()
            if (compilerFilter == "bg-dexopt") {
                val (ok, msg) = triggerBackgroundDexOpt()
                return@withClearedIdentity ArtCompileResult(
                    packageName = pkg,
                    mode = compilerFilter,
                    ok = ok,
                    detail = msg,
                    elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L),
                    channel = "ART服务"
                )
            }

            var beforeOat = measurePackageOatBytes(pkg)
            var beforeFilter = ""
            val artEntry = resolveArtManagerLocal()
            val pmEntry = resolvePackageManagerLocal()
            if (artEntry != null && pmEntry != null) {
                val (artLocalClass, artLocal) = artEntry
                val (pmLocalClass, pmLocal) = pmEntry
                val artCl = artLocalClass.classLoader ?: classLoader
                return@withClearedIdentity runCatching {
                    val flagsClass = Class.forName("com.android.server.art.model.ArtFlags", false, artCl)
                    fun flagInt(name: String, fallback: Int): Int = runCatching {
                        flagsClass.getField(name).getInt(null)
                    }.getOrDefault(fallback)

                    val flagPrimary = flagInt("FLAG_FOR_PRIMARY_DEX", 1 shl 0)
                    val flagSecondary = flagInt("FLAG_FOR_SECONDARY_DEX", 1 shl 1)
                    val flagDeps = flagInt("FLAG_SHOULD_INCLUDE_DEPENDENCIES", 1 shl 2)
                    val flagDowngrade = flagInt("FLAG_SHOULD_DOWNGRADE", 1 shl 3)
                    val flagForce = flagInt("FLAG_FORCE", 1 shl 4)
                    val flagForceFilter = runCatching {
                        flagsClass.getField("FLAG_FORCE_COMPILER_FILTER").getInt(null)
                    }.getOrNull()
                    val priorityInteractive = runCatching {
                        flagsClass.getField("PRIORITY_INTERACTIVE").getInt(null)
                    }.getOrNull()

                    val snapshot = openFilteredPackageSnapshot(pmLocalClass, pmLocal)
                        ?: error("PackageManagerLocal.withFilteredSnapshot 不可用")
                    snapshot.use { snap ->
                        beforeFilter = readArtOptimizationFilter(artLocalClass, artLocal, snap, pkg)
                        beforeOat = readArtManagedOatBytes(artLocalClass, artLocal, snap, pkg)

                        val builderClass = Class.forName("com.android.server.art.model.DexoptParams\$Builder", false, artCl)
                        val builder = builderClass.getConstructor(String::class.java).newInstance("cmdline")
                        builderClass.getMethod("setCompilerFilter", String::class.java).invoke(builder, compilerFilter)
                        if (priorityInteractive != null) {
                            runCatching {
                                builderClass.getMethod("setPriorityClass", Int::class.javaPrimitiveType)
                                    .invoke(builder, priorityInteractive)
                            }
                        }
                        val setFlags2 = builderClass.getMethod(
                            "setFlags",
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType
                        )
                        // Match AOSP ArtShellCommand default scope: primary dex + dependencies
                        val scopeMask = flagPrimary or flagSecondary or flagDeps
                        setFlags2.invoke(builder, flagPrimary or flagDeps, scopeMask)
                        // Prevent OEM/SystemUI callbacks from silently overriding user's chosen filter
                        if (flagForceFilter != null) {
                            setFlags2.invoke(builder, flagForceFilter, flagForceFilter)
                        }
                        if (force) {
                            setFlags2.invoke(builder, flagForce, flagForce)
                        } else if (MemoryOptPolicy.isCompilerFilterDowngrade(beforeFilter, compilerFilter)) {
                            // AOSP Dexopter skips downgrades unless FLAG_SHOULD_DOWNGRADE or FLAG_FORCE is set!
                            setFlags2.invoke(builder, flagDowngrade, flagDowngrade)
                        }
                        val params = builderClass.getMethod("build").invoke(builder)

                        val dexopt3 = artLocalClass.methods.firstOrNull {
                            it.name == "dexoptPackage" && it.parameterTypes.size == 3
                        }
                        val dexopt4 = artLocalClass.methods.firstOrNull {
                            it.name == "dexoptPackage" && it.parameterTypes.size == 4
                        }
                        val result = when {
                            dexopt3 != null -> dexopt3.invoke(artLocal, snap, pkg, params)
                            dexopt4 != null -> dexopt4.invoke(artLocal, snap, pkg, params, CancellationSignal())
                            else -> error("ArtManagerLocal.dexoptPackage 不可用")
                        }

                        // Parse DexoptResult status constants & per-container actual metrics from artd
                        val resClass = result?.javaClass
                        fun resConst(name: String, fallback: Int): Int = runCatching {
                            resClass?.getField(name)?.getInt(null) ?: fallback
                        }.getOrDefault(fallback)
                        val statusSkipped = resConst("DEXOPT_SKIPPED", 10)
                        val statusPerformed = resConst("DEXOPT_PERFORMED", 20)
                        val statusFailed = resConst("DEXOPT_FAILED", 30)
                        val statusCancelled = resConst("DEXOPT_CANCELLED", 40)
                        val extStorageLow = resConst("EXTENDED_SKIPPED_STORAGE_LOW", 1 shl 0)
                        val extNoDex = resConst("EXTENDED_SKIPPED_NO_DEX_CODE", 1 shl 1)

                        val finalStatus = resClass?.methods
                            ?.firstOrNull { it.name == "getFinalStatus" && it.parameterTypes.isEmpty() }
                            ?.invoke(result) as? Int

                        var actualFilter = ""
                        var artdBeforeBytes = 0L
                        var artdAfterBytes = 0L
                        var artdWallMs = 0L
                        var extFlags = 0
                        runCatching {
                            val pkgResults = (resClass?.methods?.firstOrNull {
                                it.name == "getPackageDexoptResults" && it.parameterTypes.isEmpty()
                            }?.invoke(result) as? List<*>)?.filterNotNull().orEmpty()
                            val targetPkgRes = pkgResults.firstOrNull { pr ->
                                val pn = pr.javaClass.methods.firstOrNull {
                                    it.name == "getPackageName" && it.parameterTypes.isEmpty()
                                }?.invoke(pr) as? String
                                pn == pkg
                            } ?: pkgResults.firstOrNull()

                            val fileResults = (targetPkgRes?.javaClass?.methods?.firstOrNull {
                                it.name == "getDexContainerFileDexoptResults" && it.parameterTypes.isEmpty()
                            }?.invoke(targetPkgRes) as? List<*>)?.filterNotNull().orEmpty()

                            for (fr in fileResults) {
                                val fCls = fr.javaClass
                                val isPrimaryAbi = (fCls.methods.firstOrNull { it.name == "isPrimaryAbi" }
                                    ?.invoke(fr) as? Boolean) ?: false
                                val af = (fCls.methods.firstOrNull { it.name == "getActualCompilerFilter" }
                                    ?.invoke(fr) as? String)?.lowercase().orEmpty()
                                if (actualFilter.isBlank() || (isPrimaryAbi && af.isNotBlank())) {
                                    if (af.isNotBlank()) actualFilter = af
                                }
                                val fStatus = (fCls.methods.firstOrNull { it.name == "getStatus" }
                                    ?.invoke(fr) as? Int) ?: -1
                                if (fStatus == statusPerformed) {
                                    val sb = (fCls.methods.firstOrNull { it.name == "getSizeBeforeBytes" }
                                        ?.invoke(fr) as? Long) ?: 0L
                                    val sa = (fCls.methods.firstOrNull { it.name == "getSizeBytes" }
                                        ?.invoke(fr) as? Long) ?: 0L
                                    if (sb > 0L) artdBeforeBytes += sb
                                    if (sa > 0L) artdAfterBytes += sa
                                }
                                val wall = (fCls.methods.firstOrNull { it.name == "getDex2oatWallTimeMillis" }
                                    ?.invoke(fr) as? Long) ?: 0L
                                if (wall > 0L) artdWallMs += wall
                                val ef = (fCls.methods.firstOrNull { it.name == "getExtendedStatusFlags" }
                                    ?.invoke(fr) as? Int) ?: 0
                                extFlags = extFlags or ef
                            }
                        }

                        val probedAfterFilter = readArtOptimizationFilter(artLocalClass, artLocal, snap, pkg)
                        val probedAfterOat = readArtManagedOatBytes(artLocalClass, artLocal, snap, pkg)
                        val resolvedAfterFilter = probedAfterFilter.ifBlank { actualFilter }.ifBlank { beforeFilter }
                        val resolvedBeforeOat = when {
                            beforeOat >= 0L -> beforeOat
                            artdBeforeBytes > 0L -> artdBeforeBytes
                            else -> -1L
                        }
                        val resolvedAfterOat = when {
                            probedAfterOat >= 0L -> probedAfterOat
                            artdAfterBytes > 0L -> artdAfterBytes
                            else -> resolvedBeforeOat
                        }
                        val elapsed = maxOf((SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L), artdWallMs)

                        when (finalStatus) {
                            statusPerformed -> {
                                val profileFallback = compilerFilter.contains("profile") &&
                                    resolvedAfterFilter == "verify"
                                val detailMsg = when {
                                    profileFallback ->
                                        "已执行，但该应用暂无运行热点档案（profile），ART 自动按 verify 处理（先打开使用一次后再编，或改用「全量提速」）"
                                    resolvedAfterFilter.isNotBlank() && resolvedAfterFilter != compilerFilter ->
                                        "已编译（实际应用 $resolvedAfterFilter，目标 $compilerFilter）"
                                    else -> "已编译 ($resolvedAfterFilter)"
                                }
                                ArtCompileResult(
                                    packageName = pkg,
                                    mode = compilerFilter,
                                    ok = true,
                                    detail = detailMsg,
                                    skipped = false,
                                    beforeFilter = beforeFilter,
                                    afterFilter = resolvedAfterFilter,
                                    beforeOatBytes = resolvedBeforeOat,
                                    afterOatBytes = resolvedAfterOat,
                                    elapsedMs = elapsed,
                                    channel = "ART服务"
                                )
                            }
                            statusSkipped -> {
                                val skipReason = when {
                                    (extFlags and extStorageLow) != 0 -> "存储空间不足，ART 自动跳过"
                                    (extFlags and extNoDex) != 0 -> "该应用无独立 DEX 字节码，无需编译"
                                    compilerFilter.contains("profile") && (actualFilter == "verify" || resolvedAfterFilter == "verify") ->
                                        "暂无运行热点档案（profile）被跳过（打开使用一次后再编，或选「全量提速」）"
                                    beforeFilter.equals(compilerFilter, ignoreCase = true) ->
                                        "当前已是 $beforeFilter，无需重复编译（开启「强制重编」可刷新）"
                                    else -> "系统判定已是最新（开启「强制重编」可强制重编）"
                                }
                                ArtCompileResult(
                                    packageName = pkg,
                                    mode = compilerFilter,
                                    ok = true,
                                    detail = skipReason,
                                    skipped = true,
                                    beforeFilter = beforeFilter,
                                    afterFilter = resolvedAfterFilter,
                                    beforeOatBytes = resolvedBeforeOat,
                                    afterOatBytes = resolvedAfterOat,
                                    elapsedMs = elapsed,
                                    channel = "ART服务"
                                )
                            }
                            statusFailed -> ArtCompileResult(
                                packageName = pkg,
                                mode = compilerFilter,
                                ok = false,
                                detail = "ART dex2oat 编译失败 ($compilerFilter)",
                                beforeFilter = beforeFilter,
                                afterFilter = resolvedAfterFilter,
                                beforeOatBytes = resolvedBeforeOat,
                                afterOatBytes = resolvedAfterOat,
                                elapsedMs = elapsed,
                                channel = "ART服务"
                            )
                            statusCancelled -> ArtCompileResult(
                                packageName = pkg,
                                mode = compilerFilter,
                                ok = false,
                                detail = "编译已取消",
                                beforeFilter = beforeFilter,
                                afterFilter = resolvedAfterFilter,
                                beforeOatBytes = resolvedBeforeOat,
                                afterOatBytes = resolvedAfterOat,
                                elapsedMs = elapsed,
                                channel = "ART服务"
                            )
                            else -> ArtCompileResult(
                                packageName = pkg,
                                mode = compilerFilter,
                                ok = true,
                                detail = "完成 ($resolvedAfterFilter)",
                                beforeFilter = beforeFilter,
                                afterFilter = resolvedAfterFilter,
                                beforeOatBytes = resolvedBeforeOat,
                                afterOatBytes = resolvedAfterOat,
                                elapsedMs = elapsed,
                                channel = "ART服务"
                            )
                        }
                    }
                }.getOrElse { err ->
                    val root = err.cause ?: err
                    val msg = "${root.javaClass.simpleName}: ${root.message ?: "unknown"}"
                    logWarn("ArtManagerLocal.dexoptPackage failed for $pkg ($compilerFilter)", root)
                    ArtCompileResult(
                        packageName = pkg,
                        mode = compilerFilter,
                        ok = false,
                        detail = "ART服务异常：$msg",
                        beforeFilter = beforeFilter,
                        beforeOatBytes = beforeOat,
                        elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L),
                        channel = "ART服务"
                    )
                }
            }

            // Path B: Android 12-13 only (when ArtManagerLocal is genuinely absent)
            runCatching {
                val pm = getIPackageManager() ?: return@runCatching ArtCompileResult(
                    pkg, compilerFilter, false, "PackageManager 不可用",
                    beforeOatBytes = beforeOat, elapsedMs = SystemClock.elapsedRealtime() - startMs
                )
                val m = pm.javaClass.methods.firstOrNull {
                    it.name == "performDexOptMode" && it.parameterTypes.size == 6
                } ?: return@runCatching ArtCompileResult(
                    pkg, compilerFilter, false, "系统未暴露 ArtManagerLocal / performDexOptMode 接口",
                    beforeOatBytes = beforeOat, elapsedMs = SystemClock.elapsedRealtime() - startMs
                )
                val checkProfiles = compilerFilter.contains("profile")
                val ok = (m.invoke(pm, pkg, checkProfiles, compilerFilter, force, true, null) as? Boolean) ?: false
                val afterOat = measurePackageOatBytes(pkg)
                ArtCompileResult(
                    packageName = pkg,
                    mode = compilerFilter,
                    ok = ok,
                    detail = if (ok) "已优化 ($compilerFilter)" else "跳过或未变更 ($compilerFilter)",
                    skipped = !ok,
                    beforeOatBytes = beforeOat,
                    afterOatBytes = afterOat,
                    elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L),
                    channel = "PMS"
                )
            }.getOrElse { e ->
                logWarn("performDexOpt failed for $pkg ($compilerFilter)", e)
                ArtCompileResult(
                    packageName = pkg,
                    mode = compilerFilter,
                    ok = false,
                    detail = e.cause?.message ?: e.message ?: e.javaClass.simpleName,
                    beforeOatBytes = beforeOat,
                    elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
                )
            }
        }
    }

    private fun triggerBackgroundDexOpt(): Pair<Boolean, String> {
        val artEntry = resolveArtManagerLocal()
        if (artEntry != null) {
            val (artLocalClass, artLocal) = artEntry
            val artOk = runCatching {
                // Check if a background dexopt job is already running
                val running = artLocalClass.methods.firstOrNull {
                    it.name == "getRunningBackgroundDexoptJob" && it.parameterTypes.isEmpty()
                }?.invoke(artLocal)
                if (running != null) {
                    return@runCatching true to "系统 ART 后台整理任务已在运行中"
                }
                // Primary: startBackgroundDexoptJob() starts immediately without waiting for overnight charging+idle!
                val startNow = artLocalClass.methods.firstOrNull {
                    it.name == "startBackgroundDexoptJob" && it.parameterTypes.isEmpty()
                }
                if (startNow != null) {
                    startNow.invoke(artLocal)
                    return@runCatching true to "已立即启动系统 ART 后台整理任务（后台执行中）"
                }
                // Fallback: scheduleBackgroundDexoptJob()
                val sched = artLocalClass.methods.firstOrNull {
                    it.name == "scheduleBackgroundDexoptJob" && it.parameterTypes.isEmpty()
                } ?: return@runCatching null
                sched.invoke(artLocal)
                true to "已调度系统 ART 空闲整理任务（充电息屏时执行）"
            }.onFailure { err ->
                logWarn("ArtManagerLocal background dexopt failed", err.cause ?: err)
            }.getOrNull()
            if (artOk != null) return artOk
        }

        return runCatching {
            val pm = getIPackageManager() ?: return@runCatching false to "PackageManager 不可用"
            val m = pm.javaClass.methods.firstOrNull {
                it.name == "runBackgroundDexoptJob" && it.parameterTypes.size == 1
            } ?: return@runCatching false to "当前系统不支持 bg-dexopt 触发"
            val ok = (m.invoke(pm, null) as? Boolean) ?: false
            if (ok) true to "已触发系统后台 DexOpt" else false to "系统后台 DexOpt 未启动"
        }.getOrElse { e ->
            false to (e.cause?.message ?: e.message ?: e.javaClass.simpleName)
        }
    }

    fun isUserRunning(ams: Any?, userId: Int): Boolean {
        if (userId == 0) return true
        if (ams == null) return false
        return withClearedIdentity {
            runCatching {
                val m = ams.javaClass.getMethod("isUserRunning", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                (m.invoke(ams, userId, 0) as? Boolean) ?: false
            }.getOrDefault(false)
        }
    }

    fun startUserInBackground(ams: Any?, userId: Int): Boolean {
        if (ams == null) return false
        return withClearedIdentity {
            runCatching {
                val m = ams.javaClass.getMethod("startUserInBackground", Int::class.javaPrimitiveType)
                (m.invoke(ams, userId) as? Boolean) ?: false
            }.getOrDefault(false)
        }
    }

    data class RawUserInfo(val id: Int, val name: String, val running: Boolean)

    fun listUsers(ams: Any?): List<RawUserInfo> {
        val um = getIUserManager() ?: return listOf(RawUserInfo(0, "主空间", true))
        return withClearedIdentity {
            runCatching {
                val m3 = um.javaClass.methods.firstOrNull {
                    it.name == "getUsers" && it.parameterTypes.size == 3 &&
                        it.parameterTypes.all { t -> t == Boolean::class.javaPrimitiveType }
                }
                val list = if (m3 != null) {
                    m3.invoke(um, true, true, true) as? List<*>
                } else {
                    val m1 = um.javaClass.methods.firstOrNull {
                        it.name == "getUsers" && it.parameterTypes.size == 1 &&
                            it.parameterTypes[0] == Boolean::class.javaPrimitiveType
                    }
                    m1?.invoke(um, true) as? List<*>
                } ?: return@runCatching listOf(RawUserInfo(0, "主空间", true))

                val out = mutableListOf<RawUserInfo>()
                for (u in list) {
                    if (u == null) continue
                    val id = (readField(u, "id") as? Int) ?: continue
                    val name = (readField(u, "name") as? String)?.ifBlank { if (id == 0) "主空间" else "User $id" }
                        ?: if (id == 0) "主空间" else "User $id"
                    out += RawUserInfo(id, name, isUserRunning(ams, id))
                }
                if (out.isEmpty()) listOf(RawUserInfo(0, "主空间", true)) else out.sortedBy { it.id }
            }.getOrDefault(listOf(RawUserInfo(0, "主空间", true)))
        }
    }

    fun createCloneUser(name: String): Pair<Boolean, String> {
        val um = getIUserManager() ?: return false to "IUserManager unavailable"
        return withClearedIdentity {
            runCatching {
                val m = um.javaClass.methods.firstOrNull {
                    it.name == "createProfileForUserWithThrow" && it.parameterTypes.size >= 4
                }
                val res = if (m != null) {
                    val params = m.parameterTypes
                    val args = arrayOfNulls<Any>(params.size)
                    args[0] = name
                    args[1] = "android.os.usertype.profile.CLONE"
                    for (i in 2 until params.size) {
                        args[i] = when (params[i]) {
                            Int::class.javaPrimitiveType -> 0
                            Boolean::class.javaPrimitiveType -> false
                            else -> null
                        }
                    }
                    m.invoke(um, *args)
                } else {
                    val m2 = um.javaClass.methods.firstOrNull { it.name == "createUserWithThrow" }
                        ?: return@runCatching false to "createProfileForUserWithThrow not found"
                    val params = m2.parameterTypes
                    val args = arrayOfNulls<Any>(params.size)
                    args[0] = name
                    if (params.size > 1 && params[1] == String::class.java) args[1] = "android.os.usertype.full.SECONDARY"
                    for (i in 1 until params.size) {
                        if (args[i] == null) {
                            args[i] = when (params[i]) {
                                Int::class.javaPrimitiveType -> 0
                                Boolean::class.javaPrimitiveType -> false
                                else -> null
                            }
                        }
                    }
                    m2.invoke(um, *args)
                }
                val newId = res?.let { readField(it, "id") as? Int }
                if (newId != null) true to "created user $newId" else false to "null user returned"
            }.onFailure {
                logWarn("createCloneUser failed", it)
            }.getOrElse { false to (it.cause?.message ?: it.message ?: it.javaClass.simpleName) }
        }
    }

    fun installExistingPackageAsUser(pkg: String, userId: Int): Boolean {
        val pm = getIPackageManager() ?: return false
        return withClearedIdentity {
            runCatching {
                val m = pm.javaClass.methods.firstOrNull { it.name == "installExistingPackageAsUser" }
                    ?: return@runCatching false
                val params = m.parameterTypes
                val args = arrayOfNulls<Any>(params.size)
                var intCount = 0
                for (i in params.indices) {
                    args[i] = when {
                        params[i] == String::class.java && i == 0 -> pkg
                        params[i] == Int::class.javaPrimitiveType -> {
                            intCount++
                            if (intCount == 1) userId else 0
                        }
                        params[i] == Boolean::class.javaPrimitiveType -> false
                        else -> null
                    }
                }
                val ret = m.invoke(pm, *args) as? Int
                ret == null || ret >= 0
            }.onFailure {
                logWarn("installExistingPackageAsUser failed for $pkg u$userId", it)
            }.getOrDefault(false)
        }
    }

    fun deletePackageAsUser(pkg: String, userId: Int): Boolean {
        val pm = getIPackageManager() ?: return false
        return withClearedIdentity {
            runCatching {
                val m = pm.javaClass.methods.firstOrNull { it.name == "deletePackageAsUser" }
                    ?: return@runCatching false
                val params = m.parameterTypes
                val args = arrayOfNulls<Any>(params.size)
                val intIndices = mutableListOf<Int>()
                for (i in params.indices) {
                    when {
                        params[i] == String::class.java && i == 0 -> args[i] = pkg
                        params[i] == Int::class.javaPrimitiveType -> intIndices += i
                        else -> args[i] = null
                    }
                }
                when (intIndices.size) {
                    1 -> args[intIndices[0]] = userId
                    2 -> {
                        args[intIndices[0]] = userId
                        args[intIndices[1]] = 0
                    }
                    else -> {
                        if (intIndices.isNotEmpty()) args[intIndices[0]] = -1
                        if (intIndices.size >= 2) args[intIndices[1]] = userId
                        for (k in 2 until intIndices.size) args[intIndices[k]] = 0
                    }
                }
                m.invoke(pm, *args)
                true
            }.onFailure {
                logWarn("deletePackageAsUser failed for $pkg u$userId", it)
            }.getOrDefault(false)
        }
    }

    /**
     * Resolves hidden AOSP PackageManager.INSTALL_* bitmask constants dynamically so Android 12–17
     * silent installs for Noctis itself & its generated proxy stubs skip Google Play Protect scan dialogs.
     */
    fun applySilentProxyInstallFlags(params: PackageInstaller.SessionParams, dontKillApp: Boolean = true) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        runCatching {
            val pmClass = PackageManager::class.java
            fun readPmFlag(name: String, fallback: Int): Int =
                runCatching { pmClass.getField(name).getInt(null) }.getOrDefault(fallback)

            var extraFlags = 0
            extraFlags = extraFlags or readPmFlag("INSTALL_REPLACE_EXISTING", 0x00000002)
            extraFlags = extraFlags or readPmFlag("INSTALL_ALLOW_DOWNGRADE", 0x00000080)
            extraFlags = extraFlags or readPmFlag("INSTALL_DISABLE_VERIFICATION", 0x00080000)
            extraFlags = extraFlags or readPmFlag("INSTALL_BYPASS_LOW_TARGET_SDK_BLOCK", 0)
            if (dontKillApp) {
                extraFlags = extraFlags or readPmFlag("INSTALL_DONT_KILL_APP", 0)
            }

            val field = PackageInstaller.SessionParams::class.java.getDeclaredField("installFlags")
            field.isAccessible = true
            val cur = field.getInt(params)
            field.setInt(params, cur or extraFlags)
        }.onFailure {
            logWarn("applySilentProxyInstallFlags failed", it)
        }
    }

    /**
     * Silently installs a tiny generated Proxy APK directly from system_server via PackageInstaller
     * without confirmation dialog or Google Play Protect scan popup.
     */
    fun installApkBytesSilently(
        context: Context?,
        apkBytes: ByteArray,
        expectedPkg: String = ""
    ): Pair<Boolean, String> {
        val ctx = context ?: return false to "systemContext unavailable"
        if (expectedPkg.isNotBlank() && !expectedPkg.startsWith("io.github.noctis.proxy.")) {
            return false to "refusing non-proxy package: $expectedPkg"
        }
        return withClearedIdentity {
            val action = "io.github.noctis.INTERNAL_PROXY_INSTALL_${System.nanoTime()}"
            val latch = CountDownLatch(1)
            val resultRef = AtomicReference<Pair<Boolean, String>>(false to "install timeout")
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    val status = intent?.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                        ?: PackageInstaller.STATUS_FAILURE
                    val msg = intent?.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                    if (status == PackageInstaller.STATUS_SUCCESS) {
                        resultRef.set(true to "OK")
                    } else {
                        resultRef.set(false to "status=$status $msg".trim())
                    }
                    latch.countDown()
                }
            }
            var session: PackageInstaller.Session? = null
            try {
                val filter = IntentFilter(action)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ctx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("DEPRECATION")
                    ctx.registerReceiver(receiver, filter)
                }
                val installer = ctx.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setSize(apkBytes.size.toLong())
                    if (expectedPkg.isNotBlank()) {
                        setAppPackageName(expectedPkg)
                    }
                    applySilentProxyInstallFlags(this)
                }
                val sessionId = installer.createSession(params)
                session = installer.openSession(sessionId)
                session.openWrite("base.apk", 0L, apkBytes.size.toLong()).use { out ->
                    out.write(apkBytes)
                    session.fsync(out)
                }
                val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                val pi = PendingIntent.getBroadcast(
                    ctx,
                    sessionId,
                    Intent(action).setPackage(ctx.packageName),
                    piFlags
                )
                session.commit(pi.intentSender)
                session.close()
                session = null
                latch.await(25, TimeUnit.SECONDS)
                resultRef.get()
            } catch (t: Throwable) {
                runCatching { session?.abandon() }
                logWarn("installApkBytesSilently failed", t)
                false to (t.message ?: t.javaClass.simpleName)
            } finally {
                runCatching { ctx.unregisterReceiver(receiver) }
            }
        }
    }

    /**
     * Silently installs a self-update APK for Noctis directly inside system_server via a Binder-passed
     * read-only ParcelFileDescriptor (no Binder size limit, no SELinux path access,
     * no user confirmation dialog). Locked to [PolicyEngine.SELF_PACKAGE] at PackageInstaller level.
     */
    fun installSelfUpdateFromFd(
        context: Context?,
        pfd: ParcelFileDescriptor,
        expectedSizeBytes: Long,
        expectedPkg: String,
        callingUserId: Int,
        relaunch: Boolean
    ): Pair<Boolean, String> {
        var fdOwnedByStream = false
        try {
            val ctx = context ?: return false to "systemContext unavailable"
            if (expectedPkg != PolicyEngine.SELF_PACKAGE) {
                return false to "refusing non-self package update: $expectedPkg"
            }
            val maxBytes = 64L * 1024L * 1024L
            val minBytes = 100_000L
            return withClearedIdentity {
                val action = "io.github.noctis.INTERNAL_SELF_UPDATE_${System.nanoTime()}"
                val latch = CountDownLatch(1)
                val resultRef = AtomicReference<Pair<Boolean, String>>(false to "install timeout")
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(c: Context?, intent: Intent?) {
                        val status = intent?.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                            ?: PackageInstaller.STATUS_FAILURE
                        val msg = intent?.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                        if (status == PackageInstaller.STATUS_SUCCESS) {
                            resultRef.set(true to "OK")
                            showSystemToast(ctx, "Noctis 已静默更新完成")
                            if (relaunch) {
                                mainHandler.postDelayed({
                                    launchAppAsUser(ctx, expectedPkg, callingUserId)
                                }, 1200L)
                            }
                        } else {
                            resultRef.set(false to "status=$status $msg".trim())
                        }
                        latch.countDown()
                    }
                }
                var session: PackageInstaller.Session? = null
                try {
                    val filter = IntentFilter(action)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        ctx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
                    } else {
                        @Suppress("DEPRECATION")
                        ctx.registerReceiver(receiver, filter)
                    }
                    val installer = ctx.packageManager.packageInstaller
                    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                        setAppPackageName(expectedPkg)
                        val hintSize = expectedSizeBytes.takeIf { it in minBytes..maxBytes }
                            ?: pfd.statSize.takeIf { it in minBytes..maxBytes }
                        if (hintSize != null) setSize(hintSize)
                        applySilentProxyInstallFlags(this, dontKillApp = false)
                    }
                    val sessionId = installer.createSession(params)
                    session = installer.openSession(sessionId)

                    var totalWritten = 0L
                    val buf = ByteArray(64 * 1024)
                    session.openWrite("base.apk", 0L, -1L).use { out ->
                        fdOwnedByStream = true
                        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                if (n == 0) continue
                                totalWritten += n
                                if (totalWritten > maxBytes) {
                                    error("self-update apk exceeds 64MB limit")
                                }
                                out.write(buf, 0, n)
                            }
                        }
                        session.fsync(out)
                    }

                    if (totalWritten < minBytes) {
                        session.abandon()
                        session = null
                        return@withClearedIdentity false to "invalid self-update apk size: $totalWritten"
                    }

                    val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    val pi = PendingIntent.getBroadcast(
                        ctx,
                        sessionId,
                        Intent(action).setPackage(ctx.packageName),
                        piFlags
                    )
                    session.commit(pi.intentSender)
                    session.close()
                    session = null

                    latch.await(45, TimeUnit.SECONDS)
                    resultRef.get()
                } catch (t: Throwable) {
                    runCatching { session?.abandon() }
                    logWarn("installSelfUpdateFromFd failed", t)
                    false to (t.message ?: t.javaClass.simpleName)
                } finally {
                    runCatching { ctx.unregisterReceiver(receiver) }
                }
            }
        } finally {
            if (!fdOwnedByStream) {
                runCatching { pfd.close() }
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun getInstalledPackages(flags: Int, userId: Int): List<PackageInfo> {
        val pm = getIPackageManager() ?: return emptyList()
        return withClearedIdentity {
            runCatching {
                val m = pm.javaClass.methods.firstOrNull {
                    it.name == "getInstalledPackages" && it.parameterTypes.size == 2
                } ?: return@runCatching emptyList()
                val fArg: Any = if (m.parameterTypes[0] == Long::class.javaPrimitiveType) flags.toLong() else flags
                val slice = m.invoke(pm, fArg, userId) ?: return@runCatching emptyList()
                val list = when (slice) {
                    is List<*> -> slice
                    else -> slice.javaClass.getMethod("getList").invoke(slice) as? List<*>
                } ?: return@runCatching emptyList()
                list.filterIsInstance<PackageInfo>()
            }.onFailure {
                logWarn("getInstalledPackages failed for u$userId", it)
            }.getOrDefault(emptyList())
        }
    }

    fun getPackageInfo(pkg: String, flags: Int, userId: Int): PackageInfo? {
        val pm = getIPackageManager() ?: return null
        return withClearedIdentity {
            runCatching {
                val m = pm.javaClass.methods.firstOrNull {
                    it.name == "getPackageInfo" && it.parameterTypes.size == 3 &&
                        it.parameterTypes[0] == String::class.java
                } ?: return@runCatching null
                val fArg: Any = if (m.parameterTypes[1] == Long::class.javaPrimitiveType) flags.toLong() else flags
                m.invoke(pm, pkg, fArg, userId) as? PackageInfo
            }.getOrNull()
        }
    }

    fun getComponentEnabledSetting(comp: ComponentName, userId: Int): Int {
        val pm = getIPackageManager() ?: return PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        return withClearedIdentity {
            runCatching {
                val m = pm.javaClass.getMethod(
                    "getComponentEnabledSetting",
                    ComponentName::class.java,
                    Int::class.javaPrimitiveType
                )
                (m.invoke(pm, comp, userId) as? Int) ?: PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        }
    }

    fun setComponentEnabledSetting(comp: ComponentName, newState: Int, userId: Int): Boolean {
        val pm = getIPackageManager() ?: return false
        return withClearedIdentity {
            runCatching {
                val m5 = pm.javaClass.methods.firstOrNull {
                    it.name == "setComponentEnabledSetting" && it.parameterTypes.size == 5
                }
                if (m5 != null) {
                    m5.invoke(pm, comp, newState, PackageManager.DONT_KILL_APP, userId, "android")
                    return@runCatching true
                }
                val m4 = pm.javaClass.methods.firstOrNull {
                    it.name == "setComponentEnabledSetting" && it.parameterTypes.size == 4
                } ?: return@runCatching false
                m4.invoke(pm, comp, newState, PackageManager.DONT_KILL_APP, userId)
                true
            }.onFailure {
                logWarn("setComponentEnabledSetting failed for $comp", it)
            }.getOrDefault(false)
        }
    }

    fun deleteApplicationCacheFiles(pkg: String, userId: Int): Boolean {
        val pm = getIPackageManager() ?: return false
        return withClearedIdentity {
            runCatching {
                val m3 = pm.javaClass.methods.firstOrNull {
                    it.name == "deleteApplicationCacheFilesAsUser" && it.parameterTypes.size == 3
                }
                if (m3 != null) {
                    m3.invoke(pm, pkg, userId, null)
                    return@runCatching true
                }
                val m2 = pm.javaClass.methods.firstOrNull {
                    it.name == "deleteApplicationCacheFiles" && it.parameterTypes.size == 2
                } ?: return@runCatching false
                m2.invoke(pm, pkg, null)
                true
            }.onFailure {
                logWarn("deleteApplicationCacheFiles failed for $pkg u$userId", it)
            }.getOrDefault(false)
        }
    }

    fun addPowerSaveWhitelistApp(pkg: String): Boolean {
        val idle = getIDeviceIdleController() ?: return false
        return withClearedIdentity {
            runCatching {
                val m = idle.javaClass.getMethod("addPowerSaveWhitelistApp", String::class.java)
                m.invoke(idle, pkg)
                true
            }.onFailure {
                logWarn("addPowerSaveWhitelistApp failed for $pkg", it)
            }.getOrDefault(false)
        }
    }

    fun launchAppAsUser(context: Context?, pkg: String, userId: Int): Boolean {
        val ctx = context ?: return false
        val pm = getIPackageManager() ?: return false
        return withClearedIdentity {
            runCatching {
                val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
                val m = queryIntentActivitiesMethod ?: pm.javaClass.methods
                    .firstOrNull {
                        it.name == "queryIntentActivities" &&
                            it.parameterTypes.size == 4 &&
                            it.parameterTypes[0] == Intent::class.java
                    }?.also { queryIntentActivitiesMethod = it }
                    ?: return@runCatching false
                val flagsVal: Any = if (m.parameterTypes[2] == Long::class.javaPrimitiveType) {
                    PackageManager.MATCH_DISABLED_COMPONENTS.toLong()
                } else {
                    PackageManager.MATCH_DISABLED_COMPONENTS
                }
                val slice = m.invoke(pm, query, null, flagsVal, userId) ?: return@runCatching false
                val list = when (slice) {
                    is List<*> -> slice
                    else -> slice.javaClass.getMethod("getList").invoke(slice) as? List<*>
                } ?: return@runCatching false
                val first = list.filterIsInstance<ResolveInfo>().firstOrNull()?.activityInfo ?: return@runCatching false
                val launch = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName(first.packageName, first.name)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                val uh = userHandleOf(userId)
                val startAsUser = ctx.javaClass.methods.firstOrNull {
                    it.name == "startActivityAsUser" && it.parameterTypes.size == 2 &&
                        it.parameterTypes[0] == Intent::class.java
                }
                if (startAsUser != null && uh != null) {
                    startAsUser.invoke(ctx, launch, uh)
                    true
                } else if (userId == 0) {
                    ctx.startActivity(launch)
                    true
                } else {
                    false
                }
            }.onFailure {
                logWarn("launchAppAsUser failed for $pkg u$userId", it)
            }.getOrDefault(false)
        }
    }

    fun strOpToOpCode(opName: String): Int {
        val upper = opName.trim().uppercase()
        if (upper.isEmpty()) return -1
        // 1. Try hidden AppOpsManager.strDebugOpToOp via declared method (works on Android 10-16)
        runCatching {
            val m = AppOpsManager::class.java.getDeclaredMethod("strDebugOpToOp", String::class.java)
            m.isAccessible = true
            val code = m.invoke(null, upper) as? Int
            if (code != null && code >= 0) return code
        }
        // 2. Scan AppOpsManager.sOpNames array directly (always exact for current ROM/SDK)
        runCatching {
            val f = AppOpsManager::class.java.getDeclaredField("sOpNames")
            f.isAccessible = true
            @Suppress("UNCHECKED_CAST")
            val arr = f.get(null) as? Array<String>
            if (arr != null) {
                val idx = arr.indexOfFirst { it.equals(upper, ignoreCase = true) }
                if (idx >= 0) return idx
            }
        }
        // 3. Try AppOpsManager.strOpToOp("android:<lower>") via declared method
        runCatching {
            val m = AppOpsManager::class.java.getDeclaredMethod("strOpToOp", String::class.java)
            m.isAccessible = true
            val code = (m.invoke(null, "android:${upper.lowercase()}") as? Int)
                ?: (m.invoke(null, opName) as? Int)
            if (code != null && code >= 0) return code
        }
        // 4. Static AOSP fallback table for all managed AppOps
        return FALLBACK_OP_CODES[upper] ?: -1
    }

    /**
     * Reads true configured AppOp modes (combining package-level & uid-level ops)
     * using IAppOpsService.getOpsForPackage + getUidOps, avoiding checkOperation's
     * foreground-downgrade distortion.
     */
    fun getAppOpModes(opCodes: IntArray, uid: Int, pkg: String): Map<Int, Int> {
        val svc = getIAppOpsService() ?: return emptyMap()
        val result = linkedMapOf<Int, Int>()
        withClearedIdentity {
            fun collectOps(rawList: Any?) {
                val pkgOpsList = rawList as? List<*> ?: return
                for (pkgOps in pkgOpsList) {
                    if (pkgOps == null) continue
                    val ops = runCatching { pkgOps.javaClass.getMethod("getOps").invoke(pkgOps) as? List<*> }
                        .getOrNull() ?: continue
                    for (entry in ops) {
                        if (entry == null) continue
                        val opInt = runCatching {
                            entry.javaClass.getDeclaredMethod("getOp").apply { isAccessible = true }.invoke(entry) as? Int
                        }.getOrNull() ?: runCatching {
                            val opStr = entry.javaClass.getMethod("getOpStr").invoke(entry) as? String
                            if (!opStr.isNullOrBlank()) strOpToOpCode(opStr.removePrefix("android:")) else -1
                        }.getOrDefault(-1)
                        val mode = runCatching {
                            entry.javaClass.getMethod("getMode").invoke(entry) as? Int
                        }.getOrNull() ?: continue
                        if (opInt >= 0) result[opInt] = mode
                    }
                }
            }

            // Package-level stored ops
            runCatching {
                val m = svc.javaClass.methods.firstOrNull {
                    it.name == "getOpsForPackage" && it.parameterTypes.size == 3
                }
                if (m != null) collectOps(m.invoke(svc, uid, pkg, opCodes))
            }
            // UID-level stored ops override default when present
            runCatching {
                val m = svc.javaClass.methods.firstOrNull {
                    it.name == "getUidOps" && it.parameterTypes.size == 2
                }
                if (m != null) collectOps(m.invoke(svc, uid, opCodes))
            }
        }
        return result
    }

    fun getAppOpMode(opCode: Int, uid: Int, pkg: String): Int {
        val stored = getAppOpModes(intArrayOf(opCode), uid, pkg)[opCode]
        if (stored != null) return stored
        val svc = getIAppOpsService() ?: return AppOpsManager.MODE_DEFAULT
        return withClearedIdentity {
            runCatching {
                val rawMethod = svc.javaClass.methods.firstOrNull {
                    it.name == "checkOperationRaw" && it.parameterTypes.size == 3
                }
                if (rawMethod != null) {
                    return@runCatching (rawMethod.invoke(svc, opCode, uid, pkg) as? Int) ?: AppOpsManager.MODE_DEFAULT
                }
                val m = svc.javaClass.methods.firstOrNull {
                    it.name == "checkOperation" && it.parameterTypes.size == 3
                } ?: return@runCatching AppOpsManager.MODE_DEFAULT
                (m.invoke(svc, opCode, uid, pkg) as? Int) ?: AppOpsManager.MODE_DEFAULT
            }.getOrDefault(AppOpsManager.MODE_DEFAULT)
        }
    }

    fun setAppOpMode(opCode: Int, uid: Int, pkg: String, mode: Int): Boolean {
        val svc = getIAppOpsService() ?: return false
        return withClearedIdentity {
            runCatching {
                var ok = false
                svc.javaClass.methods.firstOrNull {
                    it.name == "setUidMode" && it.parameterTypes.size == 3
                }?.let { m ->
                    runCatching {
                        m.invoke(svc, opCode, uid, mode)
                        ok = true
                    }
                }
                svc.javaClass.methods.firstOrNull {
                    it.name == "setMode" && it.parameterTypes.size == 4
                }?.let { m ->
                    runCatching {
                        m.invoke(svc, opCode, uid, pkg, mode)
                        ok = true
                    }
                }
                ok
            }.onFailure {
                logWarn("setAppOpMode failed op=$opCode uid=$uid pkg=$pkg mode=$mode", it)
            }.getOrDefault(false)
        }
    }

    /**
     * Native SensorService UID sensor mute (blocks accelerometer & gyroscope
     * for shake-to-open ads!) via Binder SHELL_COMMAND_TRANSACTION on "sensorservice".
     */
    fun setSensorUidState(pkg: String, idle: Boolean): Boolean {
        if (pkg.isBlank()) return false
        return withClearedIdentity {
            runCatching {
                val smClass = Class.forName("android.os.ServiceManager", false, classLoader)
                val getService = smClass.getDeclaredMethod("getService", String::class.java)
                val binder = getService.invoke(null, "sensorservice") as? IBinder ?: return@runCatching false
                val devNull = File("/dev/null")
                val inFd = ParcelFileDescriptor.open(devNull, ParcelFileDescriptor.MODE_READ_ONLY)
                val outFd = ParcelFileDescriptor.open(devNull, ParcelFileDescriptor.MODE_WRITE_ONLY)
                val errFd = ParcelFileDescriptor.open(devNull, ParcelFileDescriptor.MODE_WRITE_ONLY)
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                try {
                    data.writeFileDescriptor(inFd.fileDescriptor)
                    data.writeFileDescriptor(outFd.fileDescriptor)
                    data.writeFileDescriptor(errFd.fileDescriptor)
                    data.writeStringArray(arrayOf("set-uid-state", pkg, if (idle) "idle" else "active"))
                    data.writeStrongBinder(null) // ShellCallback
                    ResultReceiver(null).writeToParcel(data, 0)
                    val txCode = ('_'.code shl 24) or ('C'.code shl 16) or ('M'.code shl 8) or 'D'.code
                    binder.transact(txCode, data, reply, 0)
                    reply.readException()
                    true
                } finally {
                    data.recycle()
                    reply.recycle()
                    runCatching { inFd.close() }
                    runCatching { outFd.close() }
                    runCatching { errFd.close() }
                }
            }.onFailure {
                logWarn("setSensorUidState($pkg, idle=$idle) failed", it)
            }.getOrDefault(false)
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun queryRecentUsageStats(context: Context? = null, daysBack: Int = 7): List<UsageStats> {
        val now = System.currentTimeMillis()
        val begin = now - daysBack * 86_400_000L
        return withClearedIdentity {
            // Fast path: systemContext UsageStatsManager works across Android 12-17 without AIDL arg shifts
            if (context != null) {
                val direct = runCatching {
                    context.getSystemService(UsageStatsManager::class.java)
                        ?.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, begin, now)
                }.getOrNull()
                if (!direct.isNullOrEmpty()) return@withClearedIdentity direct
            }
            val usm = getIUsageStatsManager() ?: return@withClearedIdentity emptyList()
            runCatching {
                val m5 = usm.javaClass.methods.firstOrNull {
                    it.name == "queryUsageStats" && it.parameterTypes.size == 5
                }
                val slice = if (m5 != null) {
                    m5.invoke(usm, UsageStatsManager.INTERVAL_DAILY, begin, now, "android", 0)
                } else {
                    val m4 = usm.javaClass.methods.firstOrNull {
                        it.name == "queryUsageStats" && it.parameterTypes.size == 4
                    } ?: return@runCatching emptyList()
                    m4.invoke(usm, UsageStatsManager.INTERVAL_DAILY, begin, now, "android")
                } ?: return@runCatching emptyList()
                val list = when (slice) {
                    is List<*> -> slice
                    else -> slice.javaClass.getMethod("getList").invoke(slice) as? List<*>
                } ?: return@runCatching emptyList()
                list.filterIsInstance<UsageStats>()
            }.onFailure {
                logWarn("queryRecentUsageStats failed", it)
            }.getOrDefault(emptyList())
        }
    }

    fun getRecentTaskPackages(atms: Any?, userIds: Collection<Int> = listOf(0)): Set<UserPkg> {
        if (atms == null) return emptySet()
        return withClearedIdentity {
            runCatching {
                val m = atms.javaClass.methods.firstOrNull {
                    it.name == "getRecentTasks" && it.parameterTypes.size == 3
                } ?: return@runCatching emptySet()
                val out = linkedSetOf<UserPkg>()
                for (queryUser in userIds.distinct()) {
                    val slice = runCatching { m.invoke(atms, 30, 0, queryUser) }.getOrNull() ?: continue
                    val list = when (slice) {
                        is List<*> -> slice
                        else -> runCatching { slice.javaClass.getMethod("getList").invoke(slice) as? List<*> }.getOrNull()
                    } ?: continue
                    for (item in list) {
                        val rt = item as? ActivityManager.RecentTaskInfo ?: continue
                        val pkg = rt.baseIntent.component?.packageName
                            ?: (readField(rt, "realActivity") as? ComponentName)?.packageName
                            ?: rt.topActivity?.packageName
                            ?: continue
                        val uid = (readField(rt, "userId") as? Int) ?: queryUser
                        out += UserPkg(uid, pkg)
                    }
                }
                out
            }.getOrDefault(emptySet())
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun findMatchingDisabledCandidate(
        intent: Intent,
        resolvedType: String?,
        userId: Int,
        candidates: Set<UserPkg>
    ): UserPkg? {
        if (candidates.isEmpty()) return null
        val pm = getIPackageManager() ?: return null
        return withClearedIdentity {
            runCatching {
                val m = queryIntentActivitiesMethod ?: pm.javaClass.methods
                    .firstOrNull {
                        it.name == "queryIntentActivities" &&
                            it.parameterTypes.size == 4 &&
                            it.parameterTypes[0] == Intent::class.java
                    }?.also { queryIntentActivitiesMethod = it }
                    ?: return@runCatching null

                val flagsValue: Any = if (m.parameterTypes[2] == Long::class.javaPrimitiveType) {
                    (PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_DEFAULT_ONLY).toLong()
                } else {
                    PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_DEFAULT_ONLY
                }

                val slice = m.invoke(pm, intent, resolvedType, flagsValue, userId) ?: return@runCatching null
                val list = when (slice) {
                    is List<*> -> slice
                    else -> slice.javaClass.getMethod("getList").invoke(slice) as? List<*>
                } ?: return@runCatching null

                for (item in list) {
                    val ri = item as? ResolveInfo ?: continue
                    val pkg = ri.activityInfo?.packageName ?: continue
                    val candidate = UserPkg(userId, pkg)
                    if (candidate in candidates && (isPackageDisabled(pkg, userId) || isPackageSuspended(pkg, userId))) {
                        return@runCatching candidate
                    }
                }
                null
            }.getOrNull()
        }
    }

    fun forceStopPackage(ams: Any, pkg: String, userId: Int): Boolean {
        return withClearedIdentity {
            runCatching {
                val m = ams.javaClass.getMethod("forceStopPackage", String::class.java, Int::class.javaPrimitiveType)
                m.invoke(ams, pkg, userId)
                true
            }.onFailure {
                logWarn("forceStopPackage failed for $pkg (u$userId)", it)
            }.getOrDefault(false)
        }
    }

    fun getForegroundPackage(ams: Any?, atms: Any?): UserPkg? {
        val target = atms ?: ams ?: return null
        return withClearedIdentity {
            runCatching {
                val m = target.javaClass.getMethod("getFocusedRootTaskInfo")
                val info = m.invoke(target) ?: return@runCatching null
                val topActivity = readField(info, "topActivity") as? ComponentName
                    ?: readField(info, "baseActivity") as? ComponentName
                    ?: return@runCatching null
                val userId = (readField(info, "userId") as? Int) ?: 0
                UserPkg(userId, topActivity.packageName)
            }.getOrNull()
        }
    }

    fun getPackagesForUid(uid: Int): Array<String> {
        val pm = getIPackageManager() ?: return emptyArray()
        return withClearedIdentity {
            runCatching {
                val m = getPackagesForUidMethod ?: pm.javaClass
                    .getMethod("getPackagesForUid", Int::class.javaPrimitiveType)
                    .also { getPackagesForUidMethod = it }
                @Suppress("UNCHECKED_CAST")
                (m.invoke(pm, uid) as? Array<String>) ?: emptyArray()
            }.getOrDefault(emptyArray())
        }
    }

    fun resolveContentProviderPackage(authority: String, userId: Int): String? {
        if (authority.isEmpty()) return null
        val pm = getIPackageManager() ?: return null
        return withClearedIdentity {
            runCatching {
                val m = resolveProviderMethod ?: pm.javaClass.methods
                    .firstOrNull { it.name == "resolveContentProvider" && it.parameterTypes.size == 3 }
                    ?.also { resolveProviderMethod = it }
                    ?: return@runCatching null
                val flagsArg: Any = if (m.parameterTypes[1] == Long::class.javaPrimitiveType) 0L else 0
                val info = m.invoke(pm, authority, flagsArg, userId) as? android.content.pm.ProviderInfo
                info?.packageName
            }.getOrNull()
        }
    }

    fun isPackageRunning(ams: Any?, target: UserPkg): Boolean {
        if (ams == null) return false
        for (proc in getRunningAppProcesses(ams)) {
            val uid = proc.uid / 100000
            if (uid != target.userId) continue
            if (proc.pkgList?.any { it == target.packageName } == true) return true
            if (proc.processName?.substringBefore(':') == target.packageName) return true
        }
        return false
    }

    fun getActiveAudioFocusPackages(mediaFocusControl: Any?): Set<UserPkg> {
        if (mediaFocusControl == null) return emptySet()
        return runCatching {
            val stack = readField(mediaFocusControl, "mFocusStack") as? Collection<*> ?: return emptySet()
            val snapshot = synchronized(stack) { ArrayList(stack) }
            val result = linkedSetOf<UserPkg>()
            for (requester in snapshot) {
                if (requester == null) continue
                val pkg = readField(requester, "mPackageName") as? String ?: continue
                val uid = (readField(requester, "mCallingUid") as? Int) ?: 0
                val userId = if (uid >= 0) uid / 100000 else 0
                result += UserPkg(userId, pkg)
            }
            result
        }.getOrDefault(emptySet())
    }

    fun createSyncNotedAppOp(mode: Int, opCode: Int, attributionTag: String?, pkg: String): Any? {
        return runCatching {
            val clazz = Class.forName("android.app.SyncNotedAppOp", false, classLoader)
            val ctor4 = clazz.constructors.firstOrNull { it.parameterTypes.size == 4 }
            if (ctor4 != null) return@runCatching ctor4.newInstance(mode, opCode, attributionTag, pkg)
            val ctor3 = clazz.constructors.firstOrNull { it.parameterTypes.size == 3 }
            ctor3?.newInstance(mode, opCode, attributionTag)
        }.getOrNull()
    }

    fun extractTaskUserPkg(task: Any): UserPkg? {
        val comp = readField(task, "realActivity") as? ComponentName
            ?: readField(task, "origActivity") as? ComponentName
        val pkg = comp?.packageName ?: runCatching {
            task.javaClass.getMethod("getBasePackageName").invoke(task) as? String
        }.getOrNull() ?: return null
        val userId = (readField(task, "mUserId") as? Int) ?: 0
        return UserPkg(userId, pkg)
    }

    private fun userHandleOf(userId: Int): UserHandle? {
        return runCatching {
            val m = UserHandle::class.java.getMethod("of", Int::class.javaPrimitiveType)
            m.invoke(null, userId) as? UserHandle
        }.getOrNull()
    }

    fun readField(instance: Any, fieldName: String): Any? {
        val key = "${instance.javaClass.name}#$fieldName"
        val field = fieldCache[key] ?: findFieldHierarchy(instance.javaClass, fieldName)?.also {
            fieldCache[key] = it
        } ?: return null
        return runCatching { field.get(instance) }.getOrNull()
    }

    fun writeField(instance: Any, fieldName: String, value: Any?): Boolean {
        val key = "${instance.javaClass.name}#$fieldName"
        val field = fieldCache[key] ?: findFieldHierarchy(instance.javaClass, fieldName)?.also {
            fieldCache[key] = it
        } ?: return false
        return runCatching {
            field.set(instance, value)
            true
        }.getOrDefault(false)
    }

    private fun findFieldHierarchy(clazz: Class<*>, fieldName: String): Field? {
        var cur: Class<*>? = clazz
        while (cur != null && cur != Any::class.java) {
            try {
                return cur.getDeclaredField(fieldName).apply { isAccessible = true }
            } catch (_: NoSuchFieldException) {
                cur = cur.superclass
            }
        }
        return null
    }

    private inline fun <T> withClearedIdentity(block: () -> T): T {
        val token = Binder.clearCallingIdentity()
        return try {
            block()
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    companion object {
        const val MODE_IGNORED = AppOpsManager.MODE_IGNORED

        private val FALLBACK_OP_CODES: Map<String, Int> = mapOf(
            "COARSE_LOCATION" to 0,
            "FINE_LOCATION" to 1,
            "VIBRATE" to 3,
            "READ_CONTACTS" to 4,
            "WRITE_CONTACTS" to 5,
            "READ_CALL_LOG" to 6,
            "POST_NOTIFICATION" to 11,
            "READ_SMS" to 14,
            "WRITE_SETTINGS" to 23,
            "SYSTEM_ALERT_WINDOW" to 24,
            "CAMERA" to 26,
            "RECORD_AUDIO" to 27,
            "PLAY_AUDIO" to 28,
            "READ_CLIPBOARD" to 29,
            "WRITE_CLIPBOARD" to 30,
            "TAKE_MEDIA_BUTTONS" to 31,
            "TAKE_AUDIO_FOCUS" to 32,
            "WAKE_LOCK" to 40,
            "MONITOR_LOCATION" to 41,
            "MONITOR_HIGH_POWER_LOCATION" to 42,
            "GET_USAGE_STATS" to 43,
            "TOAST_WINDOW" to 45,
            "READ_PHONE_STATE" to 51,
            "BODY_SENSORS" to 56,
            "MOCK_LOCATION" to 58,
            "READ_EXTERNAL_STORAGE" to 59,
            "WRITE_EXTERNAL_STORAGE" to 60,
            "RUN_IN_BACKGROUND" to 63,
            "REQUEST_INSTALL_PACKAGES" to 66,
            "RUN_ANY_IN_BACKGROUND" to 70,
            "START_FOREGROUND" to 76,
            "ACTIVITY_RECOGNITION" to 79,
            "READ_DEVICE_IDENTIFIERS" to 89,
            "MANAGE_EXTERNAL_STORAGE" to 92,
            "SCHEDULE_EXACT_ALARM" to 107
        )
    }
}
