package io.github.noctis.root

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Base64
import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.RuntimeStatus
import io.github.noctis.model.UserPkg
import io.github.noctis.proxy.ProxyApkBuilder

data class ManagedAppInfo(
    val userPkg: UserPkg,
    val label: String,
    val isSystem: Boolean,
    val isDisabled: Boolean,
    val isSuspended: Boolean,
    val isRunning: Boolean
) {
    val isFrozen: Boolean get() = isDisabled || isSuspended
}

data class FreezeBatchResult(
    val frozenCount: Int,
    val skippedAlreadyFrozen: Int,
    val totalCandidates: Int,
    val frozenPackages: List<UserPkg> = emptyList()
)

object RootAppController {

    fun listUsers(): List<Int> {
        val res = RootShell.exec("pm list users", timeoutSeconds = 8)
        if (!res.isSuccess) return listOf(0)
        val regex = Regex("""UserInfo\{(\d+):""")
        val users = regex.findAll(res.stdout).mapNotNull { it.groupValues[1].toIntOrNull() }.distinct().sorted().toList()
        return if (users.isEmpty()) listOf(0) else users
    }

    /**
     * Ultra-fast (~10-20ms, ZERO su spawn) Smart Freeze drawer loader.
     * Directly resolves only the configured smartFreezePkgs from in-process PackageManager so the
     * desktop widget / freeze drawer renders instantly with zero loading delay.
     */
    fun loadSmartFreezeInstant(context: Context, smartFreezePkgs: Set<UserPkg>): List<ManagedAppInfo> {
        if (smartFreezePkgs.isEmpty()) return emptyList()
        val pm = context.packageManager
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        return smartFreezePkgs
            .asSequence()
            .filter { it.packageName != PolicyEngine.SELF_PACKAGE }
            .map { up ->
                val info = runCatching { pm.getApplicationInfo(up.packageName, flags) }.getOrNull()
                val label = if (info != null) {
                    runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(up.packageName)
                } else {
                    up.packageName.substringAfterLast('.')
                }
                val isSystem = info != null && (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isDisabled = if (up.userId == 0) info != null && !info.enabled else true
                val isSuspended = if (up.userId == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching { pm.isPackageSuspended(up.packageName) }.getOrDefault(false)
                } else false
                ManagedAppInfo(
                    userPkg = up,
                    label = label,
                    isSystem = isSystem,
                    isDisabled = isDisabled,
                    isSuspended = isSuspended,
                    isRunning = false
                )
            }
            .sortedWith(
                compareBy<ManagedAppInfo> { it.isFrozen } // Active (unfrozen) apps first!
                    .thenBy { it.userPkg.userId }
                    .thenBy { it.label.lowercase() }
            )
            .toList()
    }

    /**
     * Lightweight (~120ms) disabled package query across only the specified users (NO slow dumpsys package).
     */
    fun queryDisabledPackages(userIds: Collection<Int>): Set<UserPkg> {
        val users = userIds.distinct().sorted()
        if (users.isEmpty()) return emptySet()
        val script = buildString {
            for (u in users) {
                appendLine("echo '===U:$u==='")
                appendLine("pm list packages -d --user $u 2>/dev/null")
            }
        }
        val res = RootShell.exec(script, timeoutSeconds = 8)
        if (!res.isSuccess || res.stdout.isBlank()) return emptySet()
        val out = hashSetOf<UserPkg>()
        var curUser = 0
        for (raw in res.stdout.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("===U:") && line.endsWith("===")) {
                curUser = line.removePrefix("===U:").removeSuffix("===").toIntOrNull() ?: 0
            } else if (line.startsWith("package:")) {
                out += UserPkg(curUser, line.removePrefix("package:"))
            }
        }
        return out
    }

    /**
     * Full app inventory loader for MainActivity (fast path: drops slow 50MB dumpsys package dump
     * and checks suspended status directly via PackageManager.isPackageSuspended on User 0).
     */
    fun loadManagedApps(context: Context, rootAvailable: Boolean): List<ManagedAppInfo> {
        val pm = context.packageManager
        val installedFlags = PackageManager.MATCH_DISABLED_COMPONENTS or
            PackageManager.MATCH_UNINSTALLED_PACKAGES
        val pmInfoMap = runCatching {
            pm.getInstalledApplications(installedFlags).associateBy { it.packageName }
        }.getOrDefault(emptyMap())

        if (!rootAvailable) {
            return pmInfoMap.values
                .filter { it.packageName != PolicyEngine.SELF_PACKAGE && !ProxyApkBuilder.isProxyPackage(it.packageName) }
                .map { info ->
                    val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                    val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    val isDisabled = !info.enabled
                    val isSuspended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        runCatching { pm.isPackageSuspended(info.packageName) }.getOrDefault(false)
                    } else false
                    ManagedAppInfo(
                        userPkg = UserPkg(0, info.packageName),
                        label = label,
                        isSystem = isSystem,
                        isDisabled = isDisabled,
                        isSuspended = isSuspended,
                        isRunning = false
                    )
                }
                .sortedWith(compareBy({ it.isSystem }, { it.label.lowercase() }))
        }

        val users = listUsers()
        val script = buildString {
            for (u in users) {
                appendLine("echo '===USER:$u:ALL==='")
                appendLine("pm list packages --user $u 2>/dev/null")
                appendLine("echo '===USER:$u:3P==='")
                appendLine("pm list packages -3 --user $u 2>/dev/null")
                appendLine("echo '===USER:$u:DISABLED==='")
                appendLine("pm list packages -d --user $u 2>/dev/null")
            }
            appendLine("echo '===RUNNING==='")
            appendLine("ps -A -o UID,NAME 2>/dev/null || ps -A 2>/dev/null")
        }

        val res = RootShell.exec(script, timeoutSeconds = 15)
        val allPerUser = linkedMapOf<Int, LinkedHashSet<String>>()
        val thirdPartyPerUser = linkedMapOf<Int, HashSet<String>>()
        val disabledPerUser = linkedMapOf<Int, HashSet<String>>()
        val runningSet = hashSetOf<UserPkg>()

        var section = ""
        var currentUser = 0

        for (rawLine in res.stdout.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("===USER:") && line.endsWith("===")) {
                val parts = line.removePrefix("===USER:").removeSuffix("===").split(':')
                currentUser = parts.getOrNull(0)?.toIntOrNull() ?: 0
                section = parts.getOrNull(1) ?: ""
                continue
            }
            if (line == "===RUNNING===") {
                section = "RUNNING"
                continue
            }
            when (section) {
                "ALL" -> if (line.startsWith("package:")) {
                    allPerUser.getOrPut(currentUser) { linkedSetOf() } += line.removePrefix("package:")
                }
                "3P" -> if (line.startsWith("package:")) {
                    thirdPartyPerUser.getOrPut(currentUser) { hashSetOf() } += line.removePrefix("package:")
                }
                "DISABLED" -> if (line.startsWith("package:")) {
                    disabledPerUser.getOrPut(currentUser) { hashSetOf() } += line.removePrefix("package:")
                }
                "RUNNING" -> {
                    val tokens = line.split(Regex("\\s+"))
                    if (tokens.size >= 2) {
                        val uidToken = tokens[0]
                        val nameToken = tokens.last()
                        val pkg = nameToken.substringBefore(':')
                        if (pkg.contains('.')) {
                            val uid = parseAndroidUid(uidToken)
                            val userId = if (uid >= 0) uid / 100000 else 0
                            runningSet += UserPkg(userId, pkg)
                        }
                    }
                }
            }
        }

        val results = mutableListOf<ManagedAppInfo>()
        for ((userId, pkgs) in allPerUser) {
            val thirdParty = thirdPartyPerUser[userId].orEmpty()
            val disabled = disabledPerUser[userId].orEmpty()
            for (pkg in pkgs) {
                if (pkg == PolicyEngine.SELF_PACKAGE || ProxyApkBuilder.isProxyPackage(pkg)) continue
                val appInfo = pmInfoMap[pkg]
                val label = if (appInfo != null) {
                    runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)
                } else {
                    pkg.substringAfterLast('.')
                }
                val isSystem = if (thirdParty.isNotEmpty()) {
                    pkg !in thirdParty
                } else {
                    appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                }
                val isSuspended = if (userId == 0 && !isSystem && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching { pm.isPackageSuspended(pkg) }.getOrDefault(false)
                } else false
                val userPkg = UserPkg(userId, pkg)
                results += ManagedAppInfo(
                    userPkg = userPkg,
                    label = label,
                    isSystem = isSystem,
                    isDisabled = pkg in disabled,
                    isSuspended = isSuspended,
                    isRunning = userPkg in runningSet
                )
            }
        }

        return results.sortedWith(
            compareBy<ManagedAppInfo> { it.isSystem }
                .thenBy { it.userPkg.userId }
                .thenBy { it.label.lowercase() }
        )
    }

    fun loadAppIcon(context: Context, packageName: String): Drawable? {
        return runCatching {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(
                packageName,
                PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
            )
            pm.getApplicationIcon(info)
        }.getOrNull()
    }

    fun freezePackage(target: UserPkg, method: FreezeMethod): ShellResult {
        if (PolicyEngine.isProtectedCorePackage(target.packageName)) {
            return ShellResult(-1, "", "Protected system package")
        }
        val pkg = RootShell.quoteArg(target.packageName)
        val cmd = when (method) {
            FreezeMethod.DISABLE -> "pm disable-user --user ${target.userId} $pkg && am force-stop --user ${target.userId} $pkg"
            FreezeMethod.SUSPEND -> "pm suspend --user ${target.userId} $pkg && am force-stop --user ${target.userId} $pkg"
        }
        return RootShell.exec(cmd, timeoutSeconds = 10)
    }

    fun unfreezePackage(target: UserPkg): ShellResult {
        val pkg = RootShell.quoteArg(target.packageName)
        val cmd = "pm enable --user ${target.userId} $pkg; pm unsuspend --user ${target.userId} $pkg 2>/dev/null || true"
        return RootShell.exec(cmd, timeoutSeconds = 10)
    }

    /**
     * Freezes ONLY currently active (unfrozen) packages from [targets].
     * Skips already-disabled/suspended apps so both execution speed and reported counts are exact.
     */
    fun freezeActiveOnly(
        targets: Collection<UserPkg>,
        method: FreezeMethod,
        context: Context? = null
    ): FreezeBatchResult {
        val safe = targets.filterNot { PolicyEngine.isProtectedCorePackage(it.packageName) }.distinct()
        if (safe.isEmpty()) return FreezeBatchResult(0, 0, 0)

        val userIds = safe.map { it.userId }.distinct()
        val alreadyFrozen = HashSet<UserPkg>(queryDisabledPackages(userIds))
        if (method == FreezeMethod.SUSPEND && context != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.packageManager
            for (t in safe) {
                if (t.userId == 0 && t !in alreadyFrozen) {
                    if (runCatching { pm.isPackageSuspended(t.packageName) }.getOrDefault(false)) {
                        alreadyFrozen += t
                    }
                }
            }
        }

        val activeToFreeze = PolicyEngine.filterActiveToFreeze(safe, alreadyFrozen)
        val skipped = (safe.size - activeToFreeze.size).coerceAtLeast(0)
        if (activeToFreeze.isEmpty()) {
            return FreezeBatchResult(
                frozenCount = 0,
                skippedAlreadyFrozen = skipped,
                totalCandidates = safe.size,
                frozenPackages = emptyList()
            )
        }

        val script = buildString {
            for (t in activeToFreeze) {
                val pkg = RootShell.quoteArg(t.packageName)
                val cmd = when (method) {
                    FreezeMethod.DISABLE -> "(pm disable-user --user ${t.userId} $pkg >/dev/null 2>&1 && am force-stop --user ${t.userId} $pkg >/dev/null 2>&1)"
                    FreezeMethod.SUSPEND -> "(pm suspend --user ${t.userId} $pkg >/dev/null 2>&1 && am force-stop --user ${t.userId} $pkg >/dev/null 2>&1)"
                }
                appendLine("if $cmd; then echo 'OK:${t.toKey()}'; fi")
            }
        }
        val res = RootShell.exec(script, timeoutSeconds = 25)
        val frozen = res.stdout.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("OK:") }
            .mapNotNull { UserPkg.parse(it.removePrefix("OK:")) }
            .toList()

        return FreezeBatchResult(
            frozenCount = frozen.size,
            skippedAlreadyFrozen = skipped,
            totalCandidates = safe.size,
            frozenPackages = frozen
        )
    }

    fun freezeAll(targets: Collection<UserPkg>, method: FreezeMethod, context: Context? = null): Int =
        freezeActiveOnly(targets, method, context).frozenCount

    fun unfreezeAll(targets: Collection<UserPkg>): Int {
        val list = targets.distinct()
        if (list.isEmpty()) return 0
        val currentlyDisabled = queryDisabledPackages(list.map { it.userId }.distinct())
        val toUnfreeze = list.filter { it in currentlyDisabled }
        if (toUnfreeze.isEmpty()) return 0

        val script = buildString {
            appendLine("COUNT=0")
            for (t in toUnfreeze) {
                val pkg = RootShell.quoteArg(t.packageName)
                appendLine("if pm enable --user ${t.userId} $pkg >/dev/null 2>&1; then COUNT=\$((COUNT+1)); fi")
                appendLine("pm unsuspend --user ${t.userId} $pkg >/dev/null 2>&1 || true")
            }
            appendLine("echo \$COUNT")
        }
        val res = RootShell.exec(script, timeoutSeconds = 25)
        return res.stdout.lines().lastOrNull()?.trim()?.toIntOrNull() ?: 0
    }

    fun forceStop(target: UserPkg): ShellResult {
        if (PolicyEngine.isProtectedCorePackage(target.packageName)) {
            return ShellResult(-1, "", "Protected system package")
        }
        val pkg = RootShell.quoteArg(target.packageName)
        return RootShell.exec("am force-stop --user ${target.userId} $pkg", timeoutSeconds = 10)
    }

    fun forceStopAll(targets: Collection<UserPkg>): Int {
        val safe = targets.filterNot { PolicyEngine.isProtectedCorePackage(it.packageName) }
        if (safe.isEmpty()) return 0
        val script = buildString {
            appendLine("COUNT=0")
            for (t in safe) {
                val pkg = RootShell.quoteArg(t.packageName)
                appendLine("if am force-stop --user ${t.userId} $pkg >/dev/null 2>&1; then COUNT=\$((COUNT+1)); fi")
            }
            appendLine("echo \$COUNT")
        }
        val res = RootShell.exec(script, timeoutSeconds = 30)
        return res.stdout.lines().lastOrNull()?.trim()?.toIntOrNull() ?: 0
    }

    fun unfreezeAndLaunch(context: Context, target: UserPkg): Boolean {
        val unfreezeRes = unfreezePackage(target)
        if (!unfreezeRes.isSuccess) {
            return false
        }
        if (target.userId == 0) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(target.packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                runCatching {
                    context.startActivity(launchIntent)
                    return true
                }
            }
        }
        val pkg = RootShell.quoteArg(target.packageName)
        val launchScript = """
            CMP=${'$'}(cmd package resolve-activity --brief --user ${target.userId} -a android.intent.action.MAIN -c android.intent.category.LAUNCHER $pkg 2>/dev/null | tail -n 1)
            if [ -n "${'$'}CMP" ] && echo "${'$'}CMP" | grep -q '/'; then
              am start --user ${target.userId} -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n "${'$'}CMP" >/dev/null 2>&1
            else
              monkey -p $pkg -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
            fi
        """.trimIndent()
        return RootShell.exec(launchScript, timeoutSeconds = 10).isSuccess
    }

    fun whitelistBatteryOptimization(packageName: String): ShellResult {
        val pkg = RootShell.quoteArg(packageName)
        return RootShell.exec("dumpsys deviceidle whitelist +$pkg", timeoutSeconds = 8)
    }

    fun mirrorSystemConfig(configJson: String): Boolean {
        val b64 = Base64.encodeToString(configJson.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val script = """
            mkdir -p ${ConfigCodec.SYSTEM_DIR}
            chown 1000:1000 ${ConfigCodec.SYSTEM_DIR} 2>/dev/null || true
            chmod 775 ${ConfigCodec.SYSTEM_DIR}
            restorecon ${ConfigCodec.SYSTEM_DIR} 2>/dev/null || true
            printf '%s' '$b64' | base64 -d > ${ConfigCodec.SYSTEM_CONFIG_PATH}.tmp
            chown 1000:1000 ${ConfigCodec.SYSTEM_CONFIG_PATH}.tmp 2>/dev/null || true
            chmod 644 ${ConfigCodec.SYSTEM_CONFIG_PATH}.tmp
            mv ${ConfigCodec.SYSTEM_CONFIG_PATH}.tmp ${ConfigCodec.SYSTEM_CONFIG_PATH}
        """.trimIndent()
        return RootShell.exec(script, timeoutSeconds = 10).isSuccess
    }

    fun readSystemConfigJson(): String? {
        val res = RootShell.exec("cat ${ConfigCodec.SYSTEM_CONFIG_PATH} 2>/dev/null", timeoutSeconds = 6)
        if (!res.isSuccess || res.stdout.isBlank()) return null
        return res.stdout
    }

    fun readSystemRuntimeStatus(): RuntimeStatus? {
        val res = RootShell.exec("cat ${ConfigCodec.SYSTEM_STATUS_PATH} 2>/dev/null", timeoutSeconds = 6)
        if (!res.isSuccess || res.stdout.isBlank()) return null
        return ConfigCodec.decodeStatus(res.stdout)
    }

    private fun parseAndroidUid(token: String): Int {
        token.toIntOrNull()?.let { return it }
        val m = Regex("""u(\d+)_a(\d+)""").matchEntire(token)
        if (m != null) {
            val userId = m.groupValues[1].toIntOrNull() ?: 0
            val appId = m.groupValues[2].toIntOrNull() ?: 0
            return userId * 100000 + 10000 + appId
        }
        return -1
    }
}
