package io.github.noctis.xposed

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.VersionedPackage
import android.os.Binder
import android.os.Bundle
import android.util.Log
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.SensitiveOps
import io.github.noctis.model.UserPkg
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Executable

/**
 * Privacy Hooks inside system_server + SettingsProvider:
 * - AppOpsService (隐私提醒+实时Toast / 关闭传感器 3模式 / 自定义权限拦截)
 * - ProtectedPackages (系统设置原生防卸载/防清数据保护)
 * - DeletePackageHelper & PackageInstallerService (阻止卸载)
 * - AMS.clearApplicationUserData (阻止清除数据)
 * - PackageInstallerService.createSessionInternal + InstallPackageHelper.preparePackage (阻止更新)
 * - TaskSnapshotController (卡片模糊 BLUR/MASK)
 * - RecentTasks.getRecentTasksImpl (最近任务强制隐藏)
 * - ComputerEngine.getInstalledPackagesBody (隐匿: 隐藏应用列表)
 * - SettingsProvider (隐匿: 伪装 Android ID + 读取审计记录)
 */
class PrivacyHooks(
    private val xposed: XposedInterface,
    private val classLoader: ClassLoader,
    private val bridge: SystemBridge,
    private val statusWriter: RuntimeStatusWriter,
    private val configProvider: () -> NoctisConfig,
    private val contextProvider: () -> Context?,
    private val foregroundProvider: () -> UserPkg?,
    private val registerHook: (Executable, XposedInterface.Hooker) -> Unit
) {
    fun installAll() {
        hookAppOpsService()
        hookProtectedPackages()
        hookPreventUninstall()
        hookPreventClearData()
        hookPreventUpdate()
        hookTaskBlur()
        hookRecentTasksExclude()
        hookHideInstalledApps()
    }

    fun installSettingsProviderHooks(settingsClassLoader: ClassLoader) {
        val hookName = "SettingsProvider.androidId"
        runCatching {
            val clazz = Class.forName("com.android.providers.settings.SettingsProvider", false, settingsClassLoader)
            val methods = clazz.declaredMethods.filter { it.name == "getSecureSetting" || it.name == "call" }
            var count = 0
            for (m in methods) {
                if (m.name == "getSecureSetting") {
                    registerHook(m) { chain ->
                        val cfg = configProvider()
                        if (!cfg.privacyCheatEnabled || cfg.privacyCheats.isEmpty()) return@registerHook chain.proceed()
                        val name = chain.args.firstOrNull() as? String
                        if (name == "android_id") {
                            val match = resolveSpoofedAndroidId(cfg)
                            if (match != null) {
                                val res = chain.proceed()
                                if (res != null) {
                                    bridge.writeField(res, "value", match.second)
                                    statusWriter.recordPrivacyCheat(match.first, "android_id", match.second)
                                }
                                return@registerHook res
                            }
                        }
                        chain.proceed()
                    }
                    count++
                } else if (m.name == "call" && m.parameterTypes.size >= 3) {
                    registerHook(m) { chain ->
                        val cfg = configProvider()
                        if (!cfg.privacyCheatEnabled || cfg.privacyCheats.isEmpty()) return@registerHook chain.proceed()
                        val methodArg = chain.args[0] as? String
                        val argName = chain.args[1] as? String
                        if (methodArg == "GET_secure" && argName == "android_id") {
                            val match = resolveSpoofedAndroidId(cfg)
                            if (match != null) {
                                val res = chain.proceed()
                                if (res is Bundle) {
                                    res.putString("value", match.second)
                                    statusWriter.recordPrivacyCheat(match.first, "android_id", match.second)
                                }
                                return@registerHook res
                            }
                        }
                        chain.proceed()
                    }
                    count++
                }
            }
            statusWriter.recordHook(hookName, if (count > 0) "OK($count)" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun resolveSpoofedAndroidId(cfg: NoctisConfig): Pair<String, String>? {
        val callingUid = Binder.getCallingUid()
        if (callingUid < 10000) return null
        val userId = callingUid / 100000
        val pkgs = bridge.getPackagesForUid(callingUid)
        for (pkg in pkgs) {
            val entry = cfg.privacyCheats[UserPkg(userId, pkg)] ?: continue
            if (entry.spoofAndroidId.isNotBlank()) return pkg to entry.spoofAndroidId
        }
        return null
    }

    private fun hookAppOpsService() {
        val hookName = "AppOpsService"
        runCatching {
            val clazz = Class.forName("com.android.server.appop.AppOpsService", false, classLoader)
            var hooked = 0

            clazz.declaredMethods.firstOrNull { it.name == "checkOperationImpl" }?.let { m ->
                registerHook(m) { chain ->
                    val cfg = configProvider()
                    if (!cfg.globalSensorOff && cfg.sensorOffModes.isEmpty() && cfg.customAppOps.isEmpty()) {
                        return@registerHook chain.proceed()
                    }
                    val args = chain.args
                    val code = (args.getOrNull(0) as? Int) ?: return@registerHook chain.proceed()
                    val uid = (args.getOrNull(1) as? Int) ?: return@registerHook chain.proceed()
                    val pkg = (args.getOrNull(2) as? String) ?: return@registerHook chain.proceed()
                    if (uid >= 10000) {
                        val target = UserPkg(uid / 100000, pkg)
                        if (PolicyEngine.shouldBlockSensorOp(cfg, target, code, foregroundProvider())) {
                            return@registerHook SystemBridge.MODE_IGNORED
                        }
                        cfg.customAppOps["${target.toKey()}|$code"]?.let { return@registerHook it }
                    }
                    chain.proceed()
                }
                hooked++
            }

            clazz.declaredMethods.firstOrNull { it.name == "noteOperationImpl" }?.let { m ->
                registerHook(m) { chain ->
                    handleNotedOrStartedOp(chain, codeIdx = 0, uidIdx = 1, pkgIdx = 2, attrIdx = 3)
                }
                hooked++
            }

            clazz.declaredMethods.firstOrNull { it.name == "startOperationImpl" }?.let { m ->
                registerHook(m) { chain ->
                    handleNotedOrStartedOp(chain, codeIdx = 1, uidIdx = 2, pkgIdx = 3, attrIdx = 4)
                }
                hooked++
            }

            statusWriter.recordHook(hookName, if (hooked > 0) "OK($hooked)" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun handleNotedOrStartedOp(
        chain: XposedInterface.Chain,
        codeIdx: Int,
        uidIdx: Int,
        pkgIdx: Int,
        attrIdx: Int
    ): Any? {
        val cfg = configProvider()
        val needAny = cfg.opsReminderEnabled || cfg.globalSensorOff || cfg.sensorOffModes.isNotEmpty() || cfg.customAppOps.isNotEmpty()
        if (!needAny) return chain.proceed()

        val args = chain.args
        val code = (args.getOrNull(codeIdx) as? Int) ?: return chain.proceed()
        val uid = (args.getOrNull(uidIdx) as? Int) ?: return chain.proceed()
        val pkg = (args.getOrNull(pkgIdx) as? String) ?: return chain.proceed()
        if (uid < 10000 || PolicyEngine.isProtectedCorePackage(pkg)) return chain.proceed()

        val attr = args.getOrNull(attrIdx) as? String
        val userId = uid / 100000
        val target = UserPkg(userId, pkg)

        val sensorBlocked = PolicyEngine.shouldBlockSensorOp(cfg, target, code, foregroundProvider())
        val customMode = cfg.customAppOps["${target.toKey()}|$code"]
        val blocked = sensorBlocked || (customMode != null && customMode != 0)

        if (cfg.opsReminderEnabled && code in cfg.opsReminderCodes) {
            val pkgMatches = cfg.opsReminderPkgs.isEmpty() || target in cfg.opsReminderPkgs
            if (pkgMatches) {
                val opLabel = SensitiveOps.opLabel(code)
                val freshlyLogged = statusWriter.recordPrivacyOp(pkg, userId, code, opLabel, blocked)
                if (freshlyLogged && cfg.opsReminderToastEnabled) {
                    val stateHint = if (blocked) "（已拦截）" else ""
                    bridge.showSystemToast(contextProvider(), "隐私提醒：$pkg 正在使用$opLabel$stateHint")
                }
            }
        }

        if (blocked) {
            val mode = if (sensorBlocked) SystemBridge.MODE_IGNORED else (customMode ?: SystemBridge.MODE_IGNORED)
            val fake = bridge.createSyncNotedAppOp(mode, code, attr, pkg)
            if (fake != null) return fake
        }
        return chain.proceed()
    }

    private fun hookProtectedPackages() {
        val hookName = "ProtectedPackages"
        runCatching {
            val clazz = Class.forName("com.android.server.pm.ProtectedPackages", false, classLoader)
            var hooked = 0
            clazz.declaredMethods.firstOrNull { it.name == "isPackageStateProtected" }?.let { m ->
                registerHook(m) { chain ->
                    val cfg = configProvider()
                    if (cfg.preventUninstallPkgs.isNotEmpty()) {
                        val userId = (chain.args.getOrNull(0) as? Int)?.let { if (it < 0) 0 else it } ?: 0
                        val pkg = chain.args.getOrNull(1) as? String
                        if (!pkg.isNullOrEmpty() && isInSet(cfg.preventUninstallPkgs, userId, pkg)) {
                            return@registerHook true
                        }
                    }
                    chain.proceed()
                }
                hooked++
            }
            clazz.declaredMethods.firstOrNull { it.name == "isPackageDataProtected" }?.let { m ->
                registerHook(m) { chain ->
                    val cfg = configProvider()
                    if (cfg.preventClearDataPkgs.isNotEmpty()) {
                        val userId = (chain.args.getOrNull(0) as? Int)?.let { if (it < 0) 0 else it } ?: 0
                        val pkg = chain.args.getOrNull(1) as? String
                        if (!pkg.isNullOrEmpty() && isInSet(cfg.preventClearDataPkgs, userId, pkg)) {
                            return@registerHook true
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

    private fun hookPreventUninstall() {
        val hookName = "PreventUninstall"
        runCatching {
            var hooked = 0
            val deleteHelper = Class.forName("com.android.server.pm.DeletePackageHelper", false, classLoader)
            deleteHelper.declaredMethods.firstOrNull { it.name == "deletePackageX" }?.let { m ->
                registerHook(m) { chain ->
                    val cfg = configProvider()
                    if (cfg.preventUninstallPkgs.isEmpty()) return@registerHook chain.proceed()
                    val pkg = chain.args.getOrNull(0) as? String
                    val userId = (chain.args.getOrNull(2) as? Int)?.let { if (it < 0) 0 else it } ?: 0
                    if (!pkg.isNullOrEmpty() && isInSet(cfg.preventUninstallPkgs, userId, pkg)) {
                        statusWriter.recordEvent(RuntimeStatusWriter.EVENT_PREVENT, "$userId:$pkg", "blocked_uninstall")
                        return@registerHook -1
                    }
                    chain.proceed()
                }
                hooked++
            }

            val installerSvc = Class.forName("com.android.server.pm.PackageInstallerService", false, classLoader)
            installerSvc.declaredMethods.filter { it.name == "uninstall" }.forEach { m ->
                registerHook(m) { chain ->
                    val cfg = configProvider()
                    if (cfg.preventUninstallPkgs.isEmpty()) return@registerHook chain.proceed()
                    val vp = chain.args.getOrNull(0) as? VersionedPackage
                    val pkg = vp?.packageName
                    val userId = (chain.args.getOrNull(4) as? Int)?.let { if (it < 0) 0 else it } ?: 0
                    if (!pkg.isNullOrEmpty() && isInSet(cfg.preventUninstallPkgs, userId, pkg)) {
                        statusWriter.recordEvent(RuntimeStatusWriter.EVENT_PREVENT, "$userId:$pkg", "blocked_installer_uninstall")
                        throw SecurityException("Uninstall blocked by Noctis: $pkg")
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

    private fun hookPreventClearData() {
        val hookName = "PreventClearData"
        runCatching {
            val amsClass = Class.forName("com.android.server.am.ActivityManagerService", false, classLoader)
            val methods = amsClass.declaredMethods.filter {
                it.name == "clearApplicationUserData" || it.name == "clearApplicationUserDataWithoutPermissionReset"
            }
            methods.forEach { m ->
                registerHook(m) { chain ->
                    val cfg = configProvider()
                    if (cfg.preventClearDataPkgs.isEmpty()) return@registerHook chain.proceed()
                    val pkg = chain.args.getOrNull(0) as? String
                    val userId = (chain.args.filterIsInstance<Int>().lastOrNull() ?: 0).let { if (it < 0) 0 else it }
                    if (!pkg.isNullOrEmpty() && isInSet(cfg.preventClearDataPkgs, userId, pkg)) {
                        statusWriter.recordEvent(RuntimeStatusWriter.EVENT_PREVENT, "$userId:$pkg", "blocked_clear_data")
                        return@registerHook false
                    }
                    chain.proceed()
                }
            }
            statusWriter.recordHook(hookName, if (methods.isNotEmpty()) "OK(${methods.size})" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun hookPreventUpdate() {
        val hookName = "PreventUpdate"
        runCatching {
            var hooked = 0
            val installerSvc = Class.forName("com.android.server.pm.PackageInstallerService", false, classLoader)
            installerSvc.declaredMethods.filter { it.name == "createSessionInternal" }.forEach { m ->
                registerHook(m) { chain ->
                    val cfg = configProvider()
                    if (cfg.preventUpdatePkgs.isEmpty()) return@registerHook chain.proceed()
                    val params = chain.args.getOrNull(0) as? PackageInstaller.SessionParams
                    val targetPkg = params?.let { bridge.readField(it, "appPackageName") as? String }
                    val userId = (chain.args.filterIsInstance<Int>().firstOrNull() ?: 0).let { if (it < 0) 0 else it }
                    if (!targetPkg.isNullOrEmpty() && isInSet(cfg.preventUpdatePkgs, userId, targetPkg)) {
                        statusWriter.recordEvent(RuntimeStatusWriter.EVENT_PREVENT, "$userId:$targetPkg", "blocked_update_session")
                        throw SecurityException("Update blocked by Noctis: $targetPkg")
                    }
                    chain.proceed()
                }
                hooked++
            }

            runCatching {
                val installHelper = Class.forName("com.android.server.pm.InstallPackageHelper", false, classLoader)
                installHelper.declaredMethods.firstOrNull { it.name == "preparePackage" }?.let { m ->
                    registerHook(m) { chain ->
                        val cfg = configProvider()
                        if (cfg.preventUpdatePkgs.isNotEmpty()) {
                            val req = chain.args.getOrNull(0)
                            val parsedPkg = req?.let { bridge.readField(it, "mParsedPackage") }
                            val pkgName = parsedPkg?.let {
                                runCatching { it.javaClass.getMethod("getPackageName").invoke(it) as? String }.getOrNull()
                            }
                            if (!pkgName.isNullOrEmpty() && isInSet(cfg.preventUpdatePkgs, 0, pkgName)) {
                                statusWriter.recordEvent(RuntimeStatusWriter.EVENT_PREVENT, "0:$pkgName", "blocked_install_prepare")
                                throw SecurityException("Update blocked by Noctis: $pkgName")
                            }
                        }
                        chain.proceed()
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

    private fun hookTaskBlur() {
        val hookName = "TaskSnapshotBlur"
        runCatching {
            val clazz = Class.forName("com.android.server.wm.TaskSnapshotController", false, classLoader)
            val methods = clazz.declaredMethods.filter { it.name == "recordSnapshot" }
            methods.forEach { m ->
                registerHook(m) { chain ->
                    val cfg = configProvider()
                    if (!cfg.taskBlurEnabled || cfg.taskBlurPkgs.isEmpty()) return@registerHook chain.proceed()
                    val task = chain.args.getOrNull(0) ?: return@registerHook chain.proceed()
                    val up = bridge.extractTaskUserPkg(task)
                    if (up != null && up in cfg.taskBlurPkgs) {
                        // In both MASK and BLUR modes, preventing unredacted snapshot storage guarantees zero leak in Recents
                        return@registerHook null
                    }
                    chain.proceed()
                }
            }
            statusWriter.recordHook(hookName, if (methods.isNotEmpty()) "OK(${methods.size})" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun hookRecentTasksExclude() {
        val hookName = "RecentTasks.filter"
        runCatching {
            val clazz = Class.forName("com.android.server.wm.RecentTasks", false, classLoader)
            val methods = clazz.declaredMethods.filter { it.name == "getRecentTasksImpl" }
            methods.forEach { m ->
                registerHook(m) { chain ->
                    val res = chain.proceed()
                    val cfg = configProvider()
                    if (cfg.recentForceExcludePkgs.isEmpty() || res !is MutableList<*>) return@registerHook res
                    val it = res.iterator()
                    while (it.hasNext()) {
                        val item = it.next() as? ActivityManager.RecentTaskInfo ?: continue
                        val pkg = item.baseIntent.component?.packageName ?: item.topActivity?.packageName ?: continue
                        val uid = (bridge.readField(item, "userId") as? Int) ?: 0
                        if (UserPkg(uid, pkg) in cfg.recentForceExcludePkgs) it.remove()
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

    private fun hookHideInstalledApps() {
        val hookName = "ComputerEngine.hideApps"
        runCatching {
            val clazz = Class.forName("com.android.server.pm.ComputerEngine", false, classLoader)
            val methods = clazz.declaredMethods.filter { it.name == "getInstalledPackagesBody" }
            methods.forEach { m ->
                registerHook(m) { chain ->
                    val res = chain.proceed() ?: return@registerHook null
                    val cfg = configProvider()
                    if (!cfg.privacyCheatEnabled || cfg.privacyCheats.isEmpty()) return@registerHook res
                    val callingUid = (chain.args.getOrNull(2) as? Int) ?: Binder.getCallingUid()
                    if (callingUid < 10000) return@registerHook res
                    val userId = callingUid / 100000
                    val callerPkgs = bridge.getPackagesForUid(callingUid)
                    val shouldHide = callerPkgs.any { p -> cfg.privacyCheats[UserPkg(userId, p)]?.hideInstalledApps == true }
                    if (!shouldHide) return@registerHook res

                    val list = runCatching { res.javaClass.getMethod("getList").invoke(res) as? MutableList<*> }.getOrNull()
                        ?: return@registerHook res
                    val callerSet = callerPkgs.toSet()
                    val iter = list.iterator()
                    while (iter.hasNext()) {
                        val pi = iter.next() as? PackageInfo ?: continue
                        val appFlags = pi.applicationInfo?.flags ?: 0
                        val isSys = (appFlags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                        if (!isSys && pi.packageName !in callerSet) iter.remove()
                    }
                    statusWriter.recordPrivacyCheat(callerPkgs.firstOrNull().orEmpty(), "installed_packages", "hidden")
                    res
                }
            }
            statusWriter.recordHook(hookName, if (methods.isNotEmpty()) "OK(${methods.size})" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    private fun isInSet(set: Set<UserPkg>, userId: Int, pkg: String): Boolean =
        UserPkg(userId, pkg) in set || UserPkg(0, pkg) in set

    companion object {
        private const val TAG = "Noctis-Privacy"
    }
}
