package io.github.noctis.root

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Environment
import android.os.StatFs
import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.ArtAppStatus
import io.github.noctis.model.ArtCompileResult
import io.github.noctis.model.ChildProcessCleanResult
import io.github.noctis.model.MemoryGentleTrimResult
import io.github.noctis.model.MemoryOptPolicy
import io.github.noctis.model.MemoryOptSnapshot
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.ParasiticChildEntry
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.StorageMaintenanceResult
import io.github.noctis.model.SystemTuningSnapshot
import io.github.noctis.model.UserPkg
import io.github.noctis.model.ZramTuningPreset
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

data class BoostResult(
    val stoppedCount: Int,
    val stoppedPackages: List<String>,
    val frozenCount: Int,
    val protectedCount: Int,
    val bgListEmpty: Boolean,
    val freedMb: Int,
    val availBeforeMb: Int,
    val availAfterMb: Int,
    val totalMb: Int
)

data class RecentUsageItem(
    val packageName: String,
    val label: String,
    val lastUsedText: String,
    val lastUsedMs: Long,
    val foregroundText: String
)

enum class ComponentType(val label: String) {
    ACTIVITY("Activity"),
    SERVICE("Service"),
    RECEIVER("Receiver"),
    PROVIDER("Provider")
}

data class AppComponentItem(
    val packageName: String,
    val className: String,
    val type: ComponentType,
    val enabled: Boolean
)

data class AppOpMeta(
    val opName: String,
    val displayName: String,
    val category: String
)

data class AppOpEntry(
    val opName: String,
    val displayName: String,
    val mode: String, // allow, ignore, deny, foreground, default
    val category: String = ""
)

data class AndroidUserRecord(
    val id: Int,
    val name: String,
    val running: Boolean
)

object RootAdvancedController {

    val MANAGED_APP_OPS: List<AppOpMeta> = listOf(
        // 后台与唤醒
        AppOpMeta("RUN_IN_BACKGROUND", "后台运行", "后台与唤醒"),
        AppOpMeta("RUN_ANY_IN_BACKGROUND", "任意后台运行", "后台与唤醒"),
        AppOpMeta("WAKE_LOCK", "保持唤醒 (WakeLock)", "后台与唤醒"),
        AppOpMeta("START_FOREGROUND", "启动前台服务", "后台与唤醒"),
        AppOpMeta("SCHEDULE_EXACT_ALARM", "精确闹钟唤醒", "后台与唤醒"),
        AppOpMeta("SYSTEM_ALERT_WINDOW", "显示悬浮窗", "后台与唤醒"),
        AppOpMeta("WRITE_SETTINGS", "修改系统设置", "后台与唤醒"),
        AppOpMeta("REQUEST_INSTALL_PACKAGES", "安装未知应用", "后台与唤醒"),
        // 定位与位置
        AppOpMeta("FINE_LOCATION", "精确定位", "定位与位置"),
        AppOpMeta("COARSE_LOCATION", "粗略定位", "定位与位置"),
        AppOpMeta("MONITOR_LOCATION", "后台位置监听", "定位与位置"),
        AppOpMeta("MONITOR_HIGH_POWER_LOCATION", "高耗电位置监听", "定位与位置"),
        AppOpMeta("MOCK_LOCATION", "模拟定位", "定位与位置"),
        // 相机与音频
        AppOpMeta("CAMERA", "相机拍照/录像", "相机与音频"),
        AppOpMeta("RECORD_AUDIO", "麦克风录音", "相机与音频"),
        AppOpMeta("TAKE_AUDIO_FOCUS", "获取音频焦点", "相机与音频"),
        AppOpMeta("TAKE_MEDIA_BUTTONS", "响应媒体按键", "相机与音频"),
        AppOpMeta("PLAY_AUDIO", "播放音频", "相机与音频"),
        AppOpMeta("VIBRATE", "控制震动", "相机与音频"),
        // 剪贴板与存储
        AppOpMeta("READ_CLIPBOARD", "读取剪贴板", "剪贴板与存储"),
        AppOpMeta("WRITE_CLIPBOARD", "写入剪贴板", "剪贴板与存储"),
        AppOpMeta("READ_EXTERNAL_STORAGE", "读取外部存储", "剪贴板与存储"),
        AppOpMeta("WRITE_EXTERNAL_STORAGE", "写入外部存储", "剪贴板与存储"),
        AppOpMeta("MANAGE_EXTERNAL_STORAGE", "管理所有文件", "剪贴板与存储"),
        // 隐私数据
        AppOpMeta("READ_CONTACTS", "读取通讯录", "隐私数据"),
        AppOpMeta("WRITE_CONTACTS", "修改通讯录", "隐私数据"),
        AppOpMeta("READ_CALL_LOG", "读取通话记录", "隐私数据"),
        AppOpMeta("READ_SMS", "读取短信", "隐私数据"),
        AppOpMeta("READ_PHONE_STATE", "读取设备/电话状态", "隐私数据"),
        AppOpMeta("READ_DEVICE_IDENTIFIERS", "读取硬件标识符", "隐私数据"),
        AppOpMeta("GET_USAGE_STATS", "读取应用使用情况", "隐私数据"),
        // 传感器与通知
        AppOpMeta("BODY_SENSORS", "身体传感器", "传感器与通知"),
        AppOpMeta("ACTIVITY_RECOGNITION", "健身运动识别", "传感器与通知"),
        AppOpMeta("POST_NOTIFICATION", "发送通知", "传感器与通知"),
        AppOpMeta("TOAST_WINDOW", "弹出悬浮 Toast", "传感器与通知")
    )

    fun readMemInfoMb(): Pair<Int, Int> {
        val res = RootShell.exec("grep -E '^(MemTotal|MemAvailable):' /proc/meminfo", timeoutSeconds = 5)
        var totalKb = 0L
        var availKb = 0L
        for (line in res.stdout.lineSequence()) {
            val parts = line.trim().split(Regex("\\s+"))
            val value = parts.getOrNull(1)?.toLongOrNull() ?: continue
            if (line.startsWith("MemTotal:")) totalKb = value
            if (line.startsWith("MemAvailable:")) availKb = value
        }
        return (availKb / 1024).toInt() to (totalKb / 1024).toInt()
    }

    /**
     * Fast (~40ms) query of packages currently holding Android audio focus (for SmartFreeze skipAudio).
     */
    fun collectAudioFocusPackages(): Set<String> {
        val res = RootShell.exec("dumpsys audio 2>/dev/null | grep -E 'source:|pkg:' | head -n 12", timeoutSeconds = 5)
        if (!res.isSuccess || res.stdout.isBlank()) return emptySet()
        val out = linkedSetOf<String>()
        val pkgFieldRegex = Regex("""pkg[:=]\s*([a-zA-Z][a-zA-Z0-9_]*\.[a-zA-Z0-9_.]+)""")
        for (line in res.stdout.lineSequence()) {
            pkgFieldRegex.findAll(line).forEach { out += it.groupValues[1] }
        }
        return out
    }

    /**
     * Collects currently active critical packages (IME, Accessibility, NotificationListener,
     * Live Wallpaper, Foreground, Audio Focus) so One-Key Boost never disrupts active services.
     */
    fun collectActiveProtectedPackages(): Set<String> {
        val script = """
            settings get secure default_input_method 2>/dev/null
            echo "---"
            settings get secure enabled_accessibility_services 2>/dev/null
            echo "---"
            settings get secure enabled_notification_listeners 2>/dev/null
            echo "---"
            dumpsys wallpaper 2>/dev/null | grep -E "mWallpaperComponent|ComponentInfo" | head -n 6
            echo "---"
            dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" | head -n 4
            echo "---"
            dumpsys audio 2>/dev/null | grep -E "source:|pkg:" | head -n 12
        """.trimIndent()
        val res = RootShell.exec(script, timeoutSeconds = 8)
        val out = linkedSetOf<String>()
        val compRegex = Regex("""([a-zA-Z][a-zA-Z0-9_]*\.[a-zA-Z0-9_.]+)/""")
        val pkgFieldRegex = Regex("""pkg[:=]\s*([a-zA-Z][a-zA-Z0-9_]*\.[a-zA-Z0-9_.]+)""")
        for (line in res.stdout.lineSequence()) {
            compRegex.findAll(line).forEach { out += it.groupValues[1] }
            pkgFieldRegex.findAll(line).forEach { out += it.groupValues[1] }
        }
        return out
    }

    fun performOneKeyBoost(apps: List<ManagedAppInfo>, config: NoctisConfig): BoostResult {
        val (availBefore, totalMb) = readMemInfoMb()
        val protectedPkgs = collectActiveProtectedPackages()
        val runningSet = apps.asSequence().filter { it.isRunning }.map { it.userPkg }.toSet()

        // Safe boost: ONLY force-stop running apps in bgRestrictPkgs
        val targets = PolicyEngine.packagesForOneKeyBoost(config, runningSet, protectedPkgs)
        val stopped = if (targets.isNotEmpty()) RootAppController.forceStopAll(targets) else 0

        // Optional: freeze smartFreezePkgs during boost when oneKeyBoostFreezeAppEnabled is on
        var frozenCount = 0
        if (config.oneKeyBoostFreezeAppEnabled && config.smartFreezePkgs.isNotEmpty()) {
            val freezeTargets = config.smartFreezePkgs
                .filterNot { PolicyEngine.isProtectedCorePackage(it.packageName) }
                .filterNot { it in config.residentPkgs }
                .filterNot { it.packageName in protectedPkgs }
            if (freezeTargets.isNotEmpty()) {
                frozenCount = RootAppController.freezeAll(freezeTargets, config.freezeMethod)
            }
        }

        // Gentle Android cached/empty background process trim (never kills foreground/bound services)
        RootShell.exec("am kill-all >/dev/null 2>&1 || true", timeoutSeconds = 8)
        Thread.sleep(250)
        val (availAfter, _) = readMemInfoMb()
        return BoostResult(
            stoppedCount = stopped,
            stoppedPackages = targets.map { it.toKey() },
            frozenCount = frozenCount,
            protectedCount = protectedPkgs.size + config.residentPkgs.size,
            bgListEmpty = config.bgRestrictPkgs.isEmpty(),
            freedMb = (availAfter - availBefore).coerceAtLeast(0),
            availBeforeMb = availBefore,
            availAfterMb = availAfter,
            totalMb = totalMb
        )
    }

    fun applySmartStandbyNow(targets: Collection<UserPkg>, config: NoctisConfig): Int {
        val safe = targets.filterNot { PolicyEngine.isProtectedCorePackage(it.packageName) }
        if (safe.isEmpty()) return 0
        val script = buildString {
            appendLine("COUNT=0")
            for (t in safe) {
                val pkg = RootShell.quoteArg(t.packageName)
                if (config.standbySetInactive) {
                    appendLine("am set-inactive --user ${t.userId} $pkg true >/dev/null 2>&1 || true")
                }
                appendLine("COUNT=\$((COUNT+1))")
            }
            appendLine("echo \$COUNT")
        }
        val res = RootShell.exec(script, timeoutSeconds = 25)
        return res.stdout.lines().lastOrNull()?.trim()?.toIntOrNull() ?: 0
    }

    /**
     * Android 16 native sensorservice UID restriction (hardware-level shake-ad blocker).
     */
    fun setSensorUidState(target: UserPkg, idle: Boolean): ShellResult {
        val pkg = RootShell.quoteArg(target.packageName)
        val cmd = if (idle) {
            "cmd sensorservice set-uid-state $pkg idle --user ${target.userId}"
        } else {
            "cmd sensorservice reset-uid-state $pkg --user ${target.userId}"
        }
        return RootShell.exec(cmd, timeoutSeconds = 8)
    }

    fun loadRecentUsageStats(context: Context): List<RecentUsageItem> {
        val res = RootShell.exec(
            "dumpsys usagestats | grep -E 'package=.*lastTimeUsed=' | head -n 220",
            timeoutSeconds = 12
        )
        if (!res.isSuccess || res.stdout.isBlank()) return emptyList()

        val pm = context.packageManager
        val pkgRegex = Regex("package=([a-zA-Z0-9._-]+)")
        val lastUsedRegex = Regex("lastTimeUsed=\"([^\"]+)\"")
        val fgRegex = Regex("totalTimeInForeground=\"([^\"]+)\"")
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

        val latestByPkg = linkedMapOf<String, RecentUsageItem>()
        for (line in res.stdout.lineSequence()) {
            val pkg = pkgRegex.find(line)?.groupValues?.get(1) ?: continue
            val lastStr = lastUsedRegex.find(line)?.groupValues?.get(1) ?: continue
            val fgStr = fgRegex.find(line)?.groupValues?.get(1) ?: "00:00"
            val ts = runCatching { dateFmt.parse(lastStr)?.time ?: 0L }.getOrDefault(0L)
            if (ts <= 0L) continue
            val existing = latestByPkg[pkg]
            if (existing == null || ts > existing.lastUsedMs) {
                val label = runCatching {
                    val info = pm.getApplicationInfo(
                        pkg,
                        PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
                    )
                    pm.getApplicationLabel(info).toString()
                }.getOrDefault(pkg)
                latestByPkg[pkg] = RecentUsageItem(
                    packageName = pkg,
                    label = label,
                    lastUsedText = lastStr,
                    lastUsedMs = ts,
                    foregroundText = fgStr
                )
            }
        }
        return latestByPkg.values.sortedByDescending { it.lastUsedMs }.take(80)
    }

    @Suppress("DEPRECATION")
    fun loadAppComponents(context: Context, packageName: String, userId: Int): List<AppComponentItem> {
        val pm = context.packageManager
        val flags = PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            PackageManager.MATCH_DISABLED_COMPONENTS or
            PackageManager.MATCH_UNINSTALLED_PACKAGES

        val pi = runCatching { pm.getPackageInfo(packageName, flags) }.getOrNull() ?: return emptyList()

        val disabledByRoot = if (userId != 0) {
            val pkg = RootShell.quoteArg(packageName)
            val res = RootShell.exec("dumpsys package $pkg | grep -A 40 'User $userId:' | grep 'disabledComponents' -A 30", timeoutSeconds = 8)
            res.stdout.lineSequence().map { it.trim() }.toSet()
        } else emptySet()

        val items = mutableListOf<AppComponentItem>()
        fun addList(names: List<Pair<String, Boolean>>, type: ComponentType) {
            for ((cls, defaultEnabled) in names) {
                val enabled = if (userId == 0) {
                    val state = runCatching {
                        pm.getComponentEnabledSetting(ComponentName(packageName, cls))
                    }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                    when (state) {
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER -> false
                        else -> defaultEnabled
                    }
                } else {
                    cls !in disabledByRoot && defaultEnabled
                }
                items += AppComponentItem(packageName, cls, type, enabled)
            }
        }

        pi.activities?.let { arr -> addList(arr.map { it.name to it.enabled }, ComponentType.ACTIVITY) }
        pi.services?.let { arr -> addList(arr.map { it.name to it.enabled }, ComponentType.SERVICE) }
        pi.receivers?.let { arr -> addList(arr.map { it.name to it.enabled }, ComponentType.RECEIVER) }
        pi.providers?.let { arr -> addList(arr.map { it.name to it.enabled }, ComponentType.PROVIDER) }
        return items
    }

    fun setComponentEnabled(userId: Int, packageName: String, className: String, enable: Boolean): ShellResult {
        val target = RootShell.quoteArg("$packageName/$className")
        val action = if (enable) "enable" else "disable"
        return RootShell.exec("pm $action --user $userId $target", timeoutSeconds = 8)
    }

    fun restoreAllDisabledComponents(context: Context, target: UserPkg): Int {
        val disabled = loadAppComponents(context, target.packageName, target.userId).filterNot { it.enabled }
        if (disabled.isEmpty()) return 0
        val script = buildString {
            appendLine("COUNT=0")
            for (c in disabled) {
                val comp = RootShell.quoteArg("${target.packageName}/${c.className}")
                appendLine("pm default-state --user ${target.userId} $comp >/dev/null 2>&1 && COUNT=\$((COUNT+1))")
            }
            appendLine("echo \$COUNT")
        }
        val res = RootShell.exec(script, timeoutSeconds = 20)
        return res.stdout.lines().lastOrNull()?.trim()?.toIntOrNull() ?: 0
    }

    fun loadAppOps(target: UserPkg): List<AppOpEntry> {
        val pkg = RootShell.quoteArg(target.packageName)
        val res = RootShell.exec("appops get --user ${target.userId} $pkg", timeoutSeconds = 10)
        val modeMap = linkedMapOf<String, String>()
        val lineRegex = Regex("""^([A-Z0-9_]+):\s+([a-z]+)""")
        for (raw in res.stdout.lineSequence()) {
            val m = lineRegex.find(raw.trim()) ?: continue
            modeMap[m.groupValues[1]] = m.groupValues[2]
        }
        return MANAGED_APP_OPS.map { meta ->
            AppOpEntry(
                opName = meta.opName,
                displayName = meta.displayName,
                mode = modeMap[meta.opName] ?: "default",
                category = meta.category
            )
        }
    }

    /**
     * Queries current mode of a single AppOp across all apps for "By Permission" batch management.
     */
    fun loadAppOpAcrossApps(opName: String, userId: Int = 0): Map<String, String> {
        val op = RootShell.quoteArg(opName)
        val script = """
            for M in ignore deny foreground allow; do
              echo "===MODE:${'$'}M==="
              cmd appops query-op --user $userId $op "${'$'}M" 2>/dev/null || true
            done
        """.trimIndent()
        val res = RootShell.exec(script, timeoutSeconds = 12)
        val out = linkedMapOf<String, String>()
        var currentMode: String? = null
        val pkgRegex = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$""")
        for (raw in res.stdout.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("===MODE:") && line.endsWith("===")) {
                currentMode = line.removePrefix("===MODE:").removeSuffix("===")
            } else if (currentMode != null && pkgRegex.matches(line)) {
                out.putIfAbsent(line, currentMode)
            }
        }
        return out
    }

    fun setAppOpMode(target: UserPkg, opName: String, mode: String): ShellResult {
        val pkg = RootShell.quoteArg(target.packageName)
        val op = RootShell.quoteArg(opName)
        val m = RootShell.quoteArg(mode)
        return RootShell.exec("appops set --user ${target.userId} $pkg $op $m", timeoutSeconds = 8)
    }

    fun batchSetAppOpMode(targets: Collection<UserPkg>, opName: String, mode: String): Int {
        if (targets.isEmpty()) return 0
        val op = RootShell.quoteArg(opName)
        val m = RootShell.quoteArg(mode)
        val script = buildString {
            appendLine("COUNT=0")
            for (t in targets) {
                val pkg = RootShell.quoteArg(t.packageName)
                appendLine("appops set --user ${t.userId} $pkg $op $m >/dev/null 2>&1 && COUNT=\$((COUNT+1))")
            }
            appendLine("echo \$COUNT")
        }
        val res = RootShell.exec(script, timeoutSeconds = 25)
        return res.stdout.lines().lastOrNull()?.trim()?.toIntOrNull() ?: 0
    }

    fun listAndroidUsersDetailed(): List<AndroidUserRecord> {
        val res = RootShell.exec("pm list users", timeoutSeconds = 8)
        if (!res.isSuccess) return listOf(AndroidUserRecord(0, "主空间", true))
        val regex = Regex("""UserInfo\{(\d+):([^:]+):[^\}]+\}(.*)""")
        val out = mutableListOf<AndroidUserRecord>()
        for (line in res.stdout.lineSequence()) {
            val m = regex.find(line.trim()) ?: continue
            val id = m.groupValues[1].toIntOrNull() ?: continue
            val name = m.groupValues[2]
            val running = m.groupValues[3].contains("running")
            out += AndroidUserRecord(id, name, running)
        }
        return if (out.isEmpty()) listOf(AndroidUserRecord(0, "主空间", true)) else out
    }

    fun createCloneUser(name: String = "NoctisDual"): ShellResult {
        val qName = RootShell.quoteArg(name)
        val script = """
            OUT=${'$'}(pm create-user --profileOf 0 --user-type android.os.usertype.profile.CLONE $qName 2>&1)
            if echo "${'$'}OUT" | grep -qi "Success"; then
              echo "${'$'}OUT"
              exit 0
            fi
            pm create-user $qName 2>&1
        """.trimIndent()
        return RootShell.exec(script, timeoutSeconds = 15)
    }

    fun cloneAppToUser(packageName: String, cloneUserId: Int): ShellResult {
        val pkg = RootShell.quoteArg(packageName)
        return RootShell.exec("am start-user $cloneUserId >/dev/null 2>&1 || true; pm install-existing --user $cloneUserId $pkg", timeoutSeconds = 15)
    }

    fun removeClonedApp(packageName: String, cloneUserId: Int): ShellResult {
        val pkg = RootShell.quoteArg(packageName)
        return RootShell.exec("pm uninstall --user $cloneUserId $pkg", timeoutSeconds = 15)
    }

    fun clearAppCache(target: UserPkg): ShellResult {
        val pkg = RootShell.quoteArg(target.packageName)
        val script = "rm -rf /data/user/${target.userId}/$pkg/cache/* /data/user/${target.userId}/$pkg/code_cache/* 2>/dev/null || true"
        return RootShell.exec(script, timeoutSeconds = 10)
    }

    fun writeAppLockUnlockToken(token: String): Boolean =
        writeSystemTokenFile(ConfigCodec.SYSTEM_UNLOCK_PATH, token)

    fun writeLaunchOtherAllowToken(token: String): Boolean =
        writeSystemTokenFile(ConfigCodec.SYSTEM_LAUNCH_ALLOW_PATH, token)

    private fun writeSystemTokenFile(path: String, token: String): Boolean {
        val safe = RootShell.quoteArg(token)
        val script = """
            mkdir -p ${ConfigCodec.SYSTEM_DIR}
            printf '%s' $safe > $path.tmp
            chown 1000:1000 $path.tmp 2>/dev/null || true
            chmod 644 $path.tmp
            mv $path.tmp $path
        """.trimIndent()
        return RootShell.exec(script, timeoutSeconds = 6).isSuccess
    }

    fun fetchMemoryOptSnapshotRoot(config: NoctisConfig): MemoryOptSnapshot {
        val (availMb, totalMb) = readMemInfoMb()
        val usedMb = (totalMb - availMb).coerceAtLeast(0)
        val usedPct = if (totalMb > 0) (usedMb * 100 / totalMb).coerceIn(0, 100) else 0
        val swapRes = RootShell.exec("grep -E '^(SwapTotal|SwapFree):' /proc/meminfo 2>/dev/null", timeoutSeconds = 5)
        var swapTotalKb = 0L
        var swapFreeKb = 0L
        swapRes.stdout.lines().forEach { line ->
            val v = line.split(Regex("\\s+")).getOrNull(1)?.toLongOrNull() ?: 0L
            if (line.startsWith("SwapTotal:")) swapTotalKb = v
            else if (line.startsWith("SwapFree:")) swapFreeKb = v
        }
        val swapTotalMb = (swapTotalKb / 1024L).toInt()
        val swapUsedMb = ((swapTotalKb - swapFreeKb).coerceAtLeast(0L) / 1024L).toInt()
        val swapPct = if (swapTotalMb > 0) (swapUsedMb * 100 / swapTotalMb).coerceIn(0, 100) else 0
        val protectedPkgs = collectActiveProtectedPackages()

        val psRes = RootShell.exec("ps -A -o PID,UID,RSS,NAME 2>/dev/null | grep ':'", timeoutSeconds = 6)
        val children = mutableListOf<ParasiticChildEntry>()
        psRes.stdout.lines().forEach { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 4) return@forEach
            val pid = parts[0].toIntOrNull() ?: return@forEach
            val uid = parts[1].toIntOrNull() ?: return@forEach
            val rssKb = parts[2].toLongOrNull() ?: 0L
            val procName = parts[3]
            val userId = uid / 100000
            if (!MemoryOptPolicy.isSafeToCleanChild(procName, uid, userId, config, protectedPkgs)) return@forEach
            val cat = MemoryOptPolicy.classifyParasiticChild(procName) ?: return@forEach
            children += ParasiticChildEntry(
                pid = pid,
                uid = uid,
                userId = userId,
                packageName = procName.substringBefore(':'),
                processName = procName,
                pssKb = rssKb,
                category = cat
            )
        }
        return MemoryOptSnapshot(
            memTotalMb = totalMb,
            memUsedMb = usedMb,
            memAvailMb = availMb,
            memUsedPct = usedPct,
            swapTotalMb = swapTotalMb,
            swapUsedMb = swapUsedMb,
            swapUsedPct = swapPct,
            cachedCompactorAvailable = false,
            parasiticChildren = children.sortedByDescending { it.pssKb },
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun runGentleMemoryTrimRoot(config: NoctisConfig): MemoryGentleTrimResult {
        val (availBefore, _) = readMemInfoMb()
        val protectedPkgs = collectActiveProtectedPackages()
        val psRes = RootShell.exec("ps -A -o UID,NAME 2>/dev/null", timeoutSeconds = 6)
        val targets = linkedSetOf<Pair<Int, String>>()
        psRes.stdout.lines().forEach { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 2) return@forEach
            val uid = parts[0].toIntOrNull() ?: return@forEach
            if (uid < 10000) return@forEach
            val pname = parts[1]
            val basePkg = pname.substringBefore(':')
            val userId = uid / 100000
            if (basePkg in protectedPkgs || PolicyEngine.isProtectedCorePackage(basePkg)) return@forEach
            if (UserPkg(userId, basePkg) in config.residentPkgs) return@forEach
            targets += userId to pname
        }
        var trimmed = 0
        if (targets.isNotEmpty()) {
            val script = buildString {
                for ((u, p) in targets.take(60)) {
                    appendLine("am send-trim-memory --user $u ${RootShell.quoteArg(p)} COMPLETE >/dev/null 2>&1 || true")
                }
            }
            RootShell.exec(script, timeoutSeconds = 15)
            trimmed = targets.size.coerceAtMost(60)
        }
        runCatching { Thread.sleep(400) }
        val (availAfter, _) = readMemInfoMb()
        return MemoryGentleTrimResult(
            trimmedCount = trimmed,
            compactedCount = 0,
            compactorSupported = false,
            freedMb = (availAfter - availBefore).coerceAtLeast(0),
            availBeforeMb = availBefore,
            availAfterMb = availAfter
        )
    }

    fun runCleanParasiticChildrenRoot(config: NoctisConfig, singleProcessName: String? = null): ChildProcessCleanResult {
        val (availBefore, _) = readMemInfoMb()
        val snap = fetchMemoryOptSnapshotRoot(config)
        val targets = snap.parasiticChildren.filter { singleProcessName == null || it.processName == singleProcessName }
        if (targets.isEmpty()) return ChildProcessCleanResult()
        val script = targets.joinToString("\n") { "kill -9 ${it.pid} >/dev/null 2>&1 || true" }
        RootShell.exec(script, timeoutSeconds = 8)
        runCatching { Thread.sleep(250) }
        val (availAfter, _) = readMemInfoMb()
        return ChildProcessCleanResult(
            killedCount = targets.size,
            freedMb = (availAfter - availBefore).coerceAtLeast(0),
            killedProcesses = targets.map { it.processName }
        )
    }

    private fun probePackageArtMetricsRoot(packageName: String): Pair<String, Long> {
        if (packageName.isBlank()) return "" to -1L
        val qPkg = RootShell.quoteArg(packageName)
        val script = """
            FILTER=$(dumpsys package $qPkg | grep -m1 'status=' || true)
            APK=$(pm path $qPkg 2>/dev/null | head -n1 | sed 's/^package://')
            BYTES=-1
            if [ -n "${'$'}APK" ]; then
              OAT_DIR="$(dirname "${'$'}APK")/oat"
              if [ -d "${'$'}OAT_DIR" ]; then
                BYTES=$(du -sb "${'$'}OAT_DIR" 2>/dev/null | awk '{print ${'$'}1}')
                if [ -z "${'$'}BYTES" ]; then
                  KB=$(du -sk "${'$'}OAT_DIR" 2>/dev/null | awk '{print ${'$'}1}')
                  if [ -n "${'$'}KB" ]; then BYTES=$((KB * 1024)); fi
                fi
              else
                BYTES=0
              fi
            fi
            echo "NOCTIS_FILTER:${'$'}FILTER"
            echo "NOCTIS_BYTES:${'$'}BYTES"
        """.trimIndent()
        val r = RootShell.exec(script, timeoutSeconds = 8)
        val lines = r.stdout.lines()
        val filterRaw = lines.firstOrNull { it.startsWith("NOCTIS_FILTER:") }?.removePrefix("NOCTIS_FILTER:").orEmpty()
        val bytesRaw = lines.firstOrNull { it.startsWith("NOCTIS_BYTES:") }?.removePrefix("NOCTIS_BYTES:")?.trim().orEmpty()
        val filter = MemoryOptPolicy.parseCompilerFilterFromDumpsys(filterRaw)
        val bytes = bytesRaw.toLongOrNull() ?: -1L
        return filter to bytes
    }

    fun runArtCompileRoot(packageName: String, filter: String, force: Boolean = false): ArtCompileResult {
        val safeFilter = MemoryOptPolicy.sanitizeCompilerFilter(filter)
            ?: return ArtCompileResult(packageName, filter, false, "不支持的编译模式")
        val startMs = System.currentTimeMillis()
        if (safeFilter == "bg-dexopt") {
            val res = RootShell.exec("cmd package bg-dexopt-job", timeoutSeconds = 45)
            val out = (res.stdout + " " + res.stderr).trim()
            val ok = res.isSuccess || out.contains("Success", ignoreCase = true)
            return ArtCompileResult(
                packageName = packageName,
                mode = safeFilter,
                ok = ok,
                detail = out.take(120).ifBlank { if (ok) "已调度系统 ART 后台整理" else "执行失败" },
                elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L),
                channel = "Root"
            )
        }

        val (beforeFilter, beforeBytes) = probePackageArtMetricsRoot(packageName)
        val effectiveForce = force || MemoryOptPolicy.isCompilerFilterDowngrade(beforeFilter, safeFilter)
        val fFlag = if (effectiveForce) "-f " else ""
        val compileStartMs = System.currentTimeMillis()
        val cmd = "cmd package compile -m $safeFilter $fFlag${RootShell.quoteArg(packageName)}"
        val res = RootShell.exec(cmd, timeoutSeconds = 120)
        val elapsedMs = (System.currentTimeMillis() - compileStartMs).coerceAtLeast(0L)
        val (afterFilter, afterBytes) = probePackageArtMetricsRoot(packageName)

        val out = (res.stdout + " " + res.stderr).trim()
        val ok = (res.isSuccess && !out.contains("Failure", ignoreCase = true)) ||
            out.contains("Success", ignoreCase = true)
        val likelySkipped = ok && !force && elapsedMs < 400L &&
            beforeFilter.isNotBlank() && beforeFilter == afterFilter &&
            beforeBytes >= 0L && beforeBytes == afterBytes

        return ArtCompileResult(
            packageName = packageName,
            mode = safeFilter,
            ok = ok,
            detail = when {
                !ok -> out.take(120).ifBlank { "执行失败" }
                likelySkipped -> "已是最新（系统跳过，可开启强制重编）"
                else -> "已编译 ($safeFilter)"
            },
            skipped = likelySkipped,
            beforeFilter = beforeFilter,
            afterFilter = afterFilter.ifBlank { if (ok) safeFilter else beforeFilter },
            beforeOatBytes = beforeBytes,
            afterOatBytes = afterBytes,
            elapsedMs = elapsedMs,
            channel = "Root"
        )
    }

    /**
     * Batch-probes ALL installed packages' compiler filter and oat size in ONE fast Root shell call.
     */
    fun probeArtStatusesRoot(packages: List<String>): Map<String, ArtAppStatus> {
        if (packages.isEmpty()) return emptyMap()
        val script = """
            echo "===DEXOPT==="
            dumpsys package dexopt 2>/dev/null || true
            echo "===OATDU==="
            du -sk /data/app/*/*/oat /data/app/*/oat 2>/dev/null || true
        """.trimIndent()
        val res = RootShell.exec(script, timeoutSeconds = 12)
        val stdout = res.stdout
        val dexSection = stdout.substringAfter("===DEXOPT===", "").substringBefore("===OATDU===")
        val duSection = stdout.substringAfter("===OATDU===", "")
        val filters = MemoryOptPolicy.parseAllDexoptStatuses(dexSection)
        val sizes = MemoryOptPolicy.parseOatDirSizesKb(duSection)
        val out = LinkedHashMap<String, ArtAppStatus>(packages.size)
        for (pkg in packages) {
            out[pkg] = ArtAppStatus(
                packageName = pkg,
                compilerFilter = filters[pkg].orEmpty(),
                oatBytes = sizes[pkg] ?: 0L
            )
        }
        return out
    }

    private fun readDataStorageMb(): Pair<Long, Long> {
        return runCatching {
            val sf = StatFs(Environment.getDataDirectory().path)
            val freeMb = sf.availableBytes / (1024L * 1024L)
            val totalMb = sf.totalBytes / (1024L * 1024L)
            freeMb to totalMb
        }.getOrDefault(0L to 0L)
    }

    fun readSystemTuningSnapshot(rootAvailable: Boolean): SystemTuningSnapshot {
        val (freeMb, totalMb) = readDataStorageMb()
        if (!rootAvailable) {
            val swappiness = runCatching { File("/proc/sys/vm/swappiness").readText().trim().toInt() }.getOrDefault(-1)
            val pageCluster = runCatching { File("/proc/sys/vm/page-cluster").readText().trim().toInt() }.getOrDefault(-1)
            val watermark = runCatching { File("/proc/sys/vm/watermark_scale_factor").readText().trim().toInt() }.getOrDefault(-1)
            val zramAlgo = runCatching {
                MemoryOptPolicy.parseActiveZramAlgorithm(File("/sys/block/zram0/comp_algorithm").readText())
            }.getOrDefault("")
            return SystemTuningSnapshot(
                zramAlgorithm = zramAlgo,
                swappiness = swappiness,
                pageCluster = pageCluster,
                watermarkScaleFactor = watermark,
                freezerSetting = "default",
                cgroupFreezerSupported = File("/sys/fs/cgroup/uid_0/cgroup.freeze").exists(),
                dataFreeMb = freeMb,
                dataTotalMb = totalMb,
                updatedAtMs = System.currentTimeMillis()
            )
        }

        val script = """
            echo "ALGO:$(cat /sys/block/zram0/comp_algorithm 2>/dev/null || true)"
            echo "SWAP:$(cat /proc/sys/vm/swappiness 2>/dev/null || echo -1)"
            echo "CLUST:$(cat /proc/sys/vm/page-cluster 2>/dev/null || echo -1)"
            echo "WMARK:$(cat /proc/sys/vm/watermark_scale_factor 2>/dev/null || echo -1)"
            echo "FRZ:$(settings get global cached_apps_freezer 2>/dev/null || echo default)"
            if [ -e /sys/fs/cgroup/uid_0/cgroup.freeze ] || [ -e /sys/fs/cgroup/cgroup.procs ]; then
              echo "CG:1"
            else
              echo "CG:0"
            fi
        """.trimIndent()
        val r = RootShell.exec(script, timeoutSeconds = 6)
        val map = r.stdout.lines().mapNotNull { line ->
            val idx = line.indexOf(':')
            if (idx > 0) line.substring(0, idx) to line.substring(idx + 1).trim() else null
        }.toMap()
        val rawFrz = map["FRZ"].orEmpty().lowercase()
        val normFrz = when {
            rawFrz == "enabled" -> "enabled"
            rawFrz == "disabled" -> "disabled"
            else -> "default"
        }
        return SystemTuningSnapshot(
            zramAlgorithm = MemoryOptPolicy.parseActiveZramAlgorithm(map["ALGO"].orEmpty()),
            swappiness = map["SWAP"]?.toIntOrNull() ?: -1,
            pageCluster = map["CLUST"]?.toIntOrNull() ?: -1,
            watermarkScaleFactor = map["WMARK"]?.toIntOrNull() ?: -1,
            freezerSetting = normFrz,
            cgroupFreezerSupported = map["CG"] == "1",
            dataFreeMb = freeMb,
            dataTotalMb = totalMb,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun applyZramTuningPresetRoot(preset: ZramTuningPreset): Pair<Boolean, String> {
        val script = """
            echo ${preset.swappiness} > /proc/sys/vm/swappiness
            echo ${preset.pageCluster} > /proc/sys/vm/page-cluster
            if [ -w /proc/sys/vm/watermark_scale_factor ]; then
              echo ${preset.watermarkScaleFactor} > /proc/sys/vm/watermark_scale_factor
            fi
        """.trimIndent()
        val res = RootShell.exec(script, timeoutSeconds = 6)
        return if (res.isSuccess) {
            true to "已应用「${preset.label}」（swappiness=${preset.swappiness}, page-cluster=${preset.pageCluster}）"
        } else {
            false to (res.stderr.ifBlank { "写入内核虚拟内存参数失败" })
        }
    }

    fun setCachedAppsFreezerRoot(enabled: Boolean): Pair<Boolean, String> {
        val value = if (enabled) "enabled" else "default"
        val res = RootShell.exec("settings put global cached_apps_freezer $value", timeoutSeconds = 6)
        return if (res.isSuccess) {
            true to if (enabled) "已开启系统原生 Freezer（重开应用或重启后全面生效）" else "已恢复系统默认 Freezer 策略"
        } else {
            false to (res.stderr.ifBlank { "设置 Freezer 失败" })
        }
    }

    fun runTrimCachesRoot(): StorageMaintenanceResult {
        val (beforeFreeMb, _) = readDataStorageMb()
        val start = System.currentTimeMillis()
        val res = RootShell.exec("pm trim-caches 999G", timeoutSeconds = 30)
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(0L)
        val (afterFreeMb, _) = readDataStorageMb()
        val freedMb = (afterFreeMb - beforeFreeMb).coerceAtLeast(0L)
        return StorageMaintenanceResult(
            action = "trim-caches",
            ok = res.isSuccess,
            freedMb = freedMb,
            elapsedMs = elapsed,
            detail = if (res.isSuccess) {
                if (freedMb > 0L) "安全回收系统缓存 ${freedMb} MB（不删账号与聊天记录）"
                else "已完成系统缓存回收（当前已较干净）"
            } else {
                res.stderr.ifBlank { "缓存回收失败" }
            }
        )
    }

    fun runFsTrimRoot(): StorageMaintenanceResult {
        val start = System.currentTimeMillis()
        val res = RootShell.exec("sm fstrim", timeoutSeconds = 60)
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(0L)
        return StorageMaintenanceResult(
            action = "fstrim",
            ok = res.isSuccess,
            elapsedMs = elapsed,
            detail = if (res.isSuccess) {
                "闪存 TRIM 整理完成（耗时 ${MemoryOptPolicy.formatElapsedSec(elapsed)}）"
            } else {
                res.stderr.ifBlank { "触发 sm fstrim 失败" }
            }
        )
    }
}
