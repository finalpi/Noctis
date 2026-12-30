package io.github.noctis.xposed

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.pm.ShortcutInfo
import android.util.ArrayMap
import android.util.Log
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.UserPkg
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Executable
import java.util.concurrent.ConcurrentHashMap

/**
 * Extension & Notification Hooks:
 * - PowerManagerService: acquireWakeLockInternal + notifyWakeLockAcquiredLocked + notifyWakeLockReleasedLocked (real-time held tracking)
 * - LauncherAppsImpl.getShortcuts + ShortcutService$LocalService.getShortcuts (both shortcut paths)
 * - UserTypeFactory.getUserTypes (unlocks multi-profile/DualApps limit)
 * - NotificationManagerService: enqueueNotificationInternal (Notification Recorder + Light-on-Notification + Active Notification tracking)
 */
class ExtensionHooks(
    private val xposed: XposedInterface,
    private val classLoader: ClassLoader,
    private val bridge: SystemBridge,
    private val statusWriter: RuntimeStatusWriter,
    private val configProvider: () -> NoctisConfig,
    private val contextProvider: () -> Context?,
    private val activeNotificationPkgs: MutableSet<UserPkg>,
    private val onNmsCaptured: (Any) -> Unit,
    private val onWakeLockObserved: (String) -> Unit = {},
    private val onAlarmObserved: (String) -> Unit = {},
    private val onImRealNotification: (UserPkg) -> Unit = {},
    private val registerHook: (Executable, XposedInterface.Hooker) -> Unit
) {
    fun installAll() {
        hookWakeLocks()
        hookAlarms()
        hookShortcutCleaner()
        hookUserTypeFactoryForDualApps()
        hookNotificationService()
    }

    private fun hookWakeLocks() {
        val hookName = "PowerManager.wakeLock"
        runCatching {
            val clazz = Class.forName("com.android.server.power.PowerManagerService", false, classLoader)
            var hooked = 0

            clazz.declaredMethods.filter { it.name == "acquireWakeLockInternal" }.forEach { m ->
                registerHook(m) { chain ->
                    val args = chain.args
                    val tag = args.getOrNull(3) as? String ?: ""
                    val pkg = args.getOrNull(4) as? String ?: ""
                    if (pkg.isNotEmpty() && tag.isNotEmpty() && pkg != "android") {
                        statusWriter.recordSeenWakeLock(pkg, tag)
                        onWakeLockObserved(pkg)
                        val cfg = configProvider()
                        if (PolicyEngine.shouldBlockWakeLock(cfg, pkg, tag)) {
                            statusWriter.recordEvent(RuntimeStatusWriter.EVENT_WAKELOCK, pkg, "blocked:$tag")
                            return@registerHook null
                        }
                    }
                    chain.proceed()
                }
                hooked++
            }

            clazz.declaredMethods.firstOrNull { it.name == "notifyWakeLockAcquiredLocked" }?.let { m ->
                registerHook(m) { chain ->
                    val wl = chain.args.firstOrNull()
                    if (wl != null) {
                        val pkg = bridge.readField(wl, "mPackageName") as? String ?: ""
                        val tag = bridge.readField(wl, "mTag") as? String ?: ""
                        if (pkg.isNotEmpty() && tag.isNotEmpty() && pkg != "android") {
                            statusWriter.markWakeLockHeld(pkg, tag, held = true)
                        }
                    }
                    chain.proceed()
                }
                hooked++
            }

            clazz.declaredMethods.filter { it.name == "notifyWakeLockReleasedLocked" }.forEach { m ->
                registerHook(m) { chain ->
                    val wl = chain.args.firstOrNull()
                    if (wl != null) {
                        val pkg = bridge.readField(wl, "mPackageName") as? String ?: ""
                        val tag = bridge.readField(wl, "mTag") as? String ?: ""
                        if (pkg.isNotEmpty() && tag.isNotEmpty()) {
                            statusWriter.markWakeLockHeld(pkg, tag, held = false)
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
     * Hooks AlarmManagerService.setImpl to observe & selectively block abusive wakeup alarms
     * (RTC_WAKEUP=0 / ELAPSED_REALTIME_WAKEUP=2) that repeatedly wake the CPU during standby.
     */
    private fun hookAlarms() {
        val hookName = "AlarmManager.alarm"
        runCatching {
            val clazz = runCatching {
                Class.forName("com.android.server.alarm.AlarmManagerService", false, classLoader)
            }.getOrElse {
                Class.forName("com.android.server.AlarmManagerService", false, classLoader)
            }
            val methods = clazz.declaredMethods.filter { it.name == "setImpl" && it.parameterTypes.size >= 10 }
            if (methods.isEmpty()) {
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            methods.forEach { m ->
                registerHook(m) { chain ->
                    val args = chain.args
                    val type = (args.firstOrNull() as? Int) ?: -1
                    // Only observe/block WAKEUP alarms: RTC_WAKEUP (0) and ELAPSED_REALTIME_WAKEUP (2)
                    if (type == 0 || type == 2) {
                        val pi = args.firstOrNull { it is PendingIntent } as? PendingIntent
                        val callingPkg = (args.drop(8).firstOrNull { it is String && (it as String).contains('.') } as? String)
                            ?: pi?.creatorPackage
                            ?: ""
                        if (callingPkg.isNotEmpty() && callingPkg != "android" && !PolicyEngine.isProtectedCorePackage(callingPkg)) {
                            val rawTag = (args.getOrNull(6) as? String)?.takeIf { it.isNotBlank() }
                                ?: if (type == 0) "wakeup_rtc" else "wakeup_elapsed"
                            statusWriter.recordSeenAlarm(callingPkg, rawTag)
                            onAlarmObserved(callingPkg)
                            val cfg = configProvider()
                            if (PolicyEngine.shouldBlockAlarm(cfg, callingPkg, rawTag)) {
                                statusWriter.recordEvent(RuntimeStatusWriter.EVENT_ALARM, callingPkg, "blocked:$rawTag")
                                return@registerHook null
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

    private fun hookShortcutCleaner() {
        val hookName = "ShortcutCleaner"
        runCatching {
            var hooked = 0
            // Path 1: LauncherAppsService$LauncherAppsImpl.getShortcuts
            runCatching {
                val clazz = Class.forName("com.android.server.pm.LauncherAppsService\$LauncherAppsImpl", false, classLoader)
                clazz.declaredMethods.filter { it.name == "getShortcuts" }.forEach { m ->
                    registerHook(m) { chain ->
                        val res = chain.proceed() ?: return@registerHook null
                        val list = runCatching { res.javaClass.getMethod("getList").invoke(res) as? MutableList<*> }.getOrNull()
                        if (list != null) filterShortcutList(list)
                        res
                    }
                    hooked++
                }
            }
            // Path 2: ShortcutService$LocalService.getShortcuts
            runCatching {
                val clazz = Class.forName("com.android.server.pm.ShortcutService\$LocalService", false, classLoader)
                clazz.declaredMethods.filter { it.name == "getShortcuts" }.forEach { m ->
                    registerHook(m) { chain ->
                        val res = chain.proceed()
                        if (res is MutableList<*>) filterShortcutList(res)
                        res
                    }
                    hooked++
                }
            }
            statusWriter.recordHook(hookName, if (hooked > 0) "OK($hooked)" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun filterShortcutList(list: MutableList<*>) {
        val cfg = configProvider()
        val iter = list.iterator()
        while (iter.hasNext()) {
            val si = iter.next() as? ShortcutInfo ?: continue
            val pkg = si.`package`
            val id = si.id
            val label = (si.shortLabel ?: si.longLabel ?: id).toString()
            statusWriter.recordSeenShortcut(pkg, id, label)
            if (PolicyEngine.shouldHideShortcut(cfg, pkg, id)) {
                iter.remove()
                statusWriter.recordEvent(RuntimeStatusWriter.EVENT_SHORTCUT, pkg, "hidden:$id")
            }
        }
    }

    /**
     * Lifts Android's single-profile limit on CLONE and MANAGED profiles
     * so users can create DualApps profiles even when OEM already uses User 999.
     */
    private fun hookUserTypeFactoryForDualApps() {
        val hookName = "UserTypeFactory.dualApps"
        runCatching {
            val clazz = Class.forName("com.android.server.pm.UserTypeFactory", false, classLoader)
            val m = clazz.declaredMethods.firstOrNull { it.name == "getUserTypes" }
            if (m == null) {
                statusWriter.recordHook(hookName, "NOT_FOUND")
                return
            }
            registerHook(m) { chain ->
                val res = chain.proceed()
                if (res is ArrayMap<*, *>) {
                    for ((key, details) in res) {
                        val k = key as? String ?: continue
                        if (details != null && (k.contains("PROFILE_CLONE", true) || k.contains("PROFILE_MANAGED", true) || k.endsWith(".CLONE") || k.endsWith(".MANAGED"))) {
                            bridge.writeField(details, "mMaxAllowed", 16)
                            bridge.writeField(details, "mMaxAllowedPerParent", 8)
                        }
                    }
                }
                res
            }
            statusWriter.recordHook(hookName, "OK(1)")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun hookNotificationService() {
        val hookName = "NotificationService"
        runCatching {
            val clazz = Class.forName("com.android.server.notification.NotificationManagerService", false, classLoader)
            var hooked = 0
            val enqueue = clazz.declaredMethods
                .filter { it.name == "enqueueNotificationInternal" }
                .maxByOrNull { it.parameterTypes.size }
            if (enqueue != null) {
                registerHook(enqueue) { chain ->
                    chain.thisObject?.let(onNmsCaptured)
                    val args = chain.args
                    val pkg = args.getOrNull(0) as? String ?: ""
                    val notif = args.firstOrNull { it is Notification } as? Notification
                    val rawUser = (args.getOrNull(7) as? Int) ?: 0
                    val userId = if (rawUser < 0) 0 else rawUser
                    if (pkg.isNotEmpty() && pkg != "android" && pkg != "com.android.systemui") {
                        val up = UserPkg(userId, pkg)
                        activeNotificationPkgs += up
                        val cfg = configProvider()
                        if (cfg.lightOnNotificationEnabled && (cfg.lightOnNotificationPkgs.isEmpty() || up in cfg.lightOnNotificationPkgs)) {
                            bridge.wakeUpScreen(contextProvider(), "Noctis:notification:$pkg")
                        }
                        if (cfg.imRelayEnabled && up in cfg.imRelayPkgs && pkg != io.github.noctis.model.PolicyEngine.SELF_PACKAGE) {
                            onImRealNotification(up)
                        }
                        val recordForImRelay = cfg.imRelayEnabled && cfg.imRelayKeepNotification && up in cfg.imRelayPkgs
                        if ((cfg.notificationRecorderEnabled || recordForImRelay) && notif != null) {
                            val extras = notif.extras
                            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                            val text = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                                ?: extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
                            if (title.isNotBlank() || text.isNotBlank()) {
                                statusWriter.recordNotification(pkg, userId, title, text)
                                if (recordForImRelay) {
                                    statusWriter.recordEvent(
                                        RuntimeStatusWriter.EVENT_IM_RELAY,
                                        up.toKey(),
                                        "${title.take(24)}: ${text.take(48)}"
                                    )
                                }
                            }
                        }
                    }
                    chain.proceed()
                }
                hooked++
            }
            // Capture NMS & sync fallback set on both single-notification and cancel-all removals
            clazz.declaredMethods.firstOrNull { it.name == "cancelAllNotificationsInt" }?.let { m ->
                registerHook(m) { chain ->
                    chain.thisObject?.let(onNmsCaptured)
                    val pkg = chain.args.firstOrNull { it is String && it.contains('.') } as? String
                    val rawUser = (chain.args.filterIsInstance<Int>().lastOrNull() ?: 0)
                    if (!pkg.isNullOrEmpty()) {
                        activeNotificationPkgs.remove(UserPkg(if (rawUser < 0) 0 else rawUser, pkg))
                    }
                    chain.proceed()
                }
                hooked++
            }
            clazz.declaredMethods.firstOrNull { it.name == "cancelNotificationInternal" }?.let { m ->
                registerHook(m) { chain ->
                    chain.thisObject?.let(onNmsCaptured)
                    chain.proceed()
                }
                hooked++
            }
            clazz.declaredMethods.firstOrNull { it.name == "removeNotification" }?.let { m ->
                registerHook(m) { chain ->
                    chain.thisObject?.let(onNmsCaptured)
                    chain.proceed()
                }
                hooked++
            }
            // Also eagerly capture live NotificationManagerService instance if already published in ServiceManager
            runCatching {
                val sm = Class.forName("android.os.ServiceManager", false, classLoader)
                val svc = sm.getMethod("getService", String::class.java).invoke(null, "notification")
                if (svc != null) {
                    val outer = if (clazz.isInstance(svc)) svc else bridge.readField(svc, "this\$0")
                    if (outer != null && clazz.isInstance(outer)) onNmsCaptured(outer)
                }
            }
            statusWriter.recordHook(hookName, if (hooked > 0) "OK($hooked)" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    companion object {
        private const val TAG = "Noctis-Ext"
    }
}
