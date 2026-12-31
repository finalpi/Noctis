package io.github.noctis.model

/**
 * ART dex2oat compiler filter choices with honest RAM vs speed trade-offs.
 */
enum class ArtCompileMode(
    val filter: String,
    val label: String,
    val shortTag: String,
    val description: String,
    val memoryFriendly: Boolean
) {
    SPEED_PROFILE(
        filter = "speed-profile",
        label = "流畅均衡（推荐）",
        shortTag = "主力推荐",
        description = "只编译真正常用的热点代码，流畅度接近全量编译，且不会大幅增加内存映射体积。",
        memoryFriendly = true
    ),
    SPACE_PROFILE(
        filter = "space-profile",
        label = "省内存 / 省空间",
        shortTag = "低频推荐",
        description = "对热点代码做紧凑编译，显著减小 .odex 体积与常驻内存映射，适合低频与冻结列表应用。",
        memoryFriendly = true
    ),
    VERIFY(
        filter = "verify",
        label = "极致省内存（仅校验）",
        shortTag = "最省 RAM",
        description = "清除臃肿 AOT 机器码仅做字节码校验，最大程度减少闪存与代码页内存占用。",
        memoryFriendly = true
    ),
    SPEED(
        filter = "speed",
        label = "全量编译（慎用）",
        shortTag = "反增内存",
        description = "全量预编译所有方法，冷启动可能略快，但会明显增大 .odex 体积并提高常驻 RAM 占用。",
        memoryFriendly = false
    );

    companion object {
        fun fromFilter(filter: String?): ArtCompileMode =
            entries.firstOrNull { it.filter.equals(filter, ignoreCase = true) } ?: SPEED_PROFILE
    }
}

data class ParasiticChildEntry(
    val pid: Int,
    val uid: Int,
    val userId: Int,
    val packageName: String,
    val processName: String,
    val pssKb: Long,
    val category: String
) {
    val pssMb: Int get() = (pssKb / 1024L).toInt()
}

data class MemoryOptSnapshot(
    val memTotalMb: Int = 0,
    val memUsedMb: Int = 0,
    val memAvailMb: Int = 0,
    val memUsedPct: Int = 0,
    val swapTotalMb: Int = 0,
    val swapUsedMb: Int = 0,
    val swapUsedPct: Int = 0,
    val cachedCompactorAvailable: Boolean = false,
    val parasiticChildren: List<ParasiticChildEntry> = emptyList(),
    val updatedAtMs: Long = 0L
) {
    val parasiticTotalMb: Int
        get() = (parasiticChildren.sumOf { it.pssKb } / 1024L).toInt()
}

data class MemoryGentleTrimResult(
    val trimmedCount: Int = 0,
    val compactedCount: Int = 0,
    val compactorSupported: Boolean = false,
    val freedMb: Int = 0,
    val availBeforeMb: Int = 0,
    val availAfterMb: Int = 0,
    val swapBeforeMb: Int = 0,
    val swapAfterMb: Int = 0
)

data class ChildProcessCleanResult(
    val killedCount: Int = 0,
    val freedMb: Int = 0,
    val killedProcesses: List<String> = emptyList()
)

data class ArtCompileResult(
    val packageName: String,
    val mode: String,
    val ok: Boolean,
    val detail: String = "",
    val skipped: Boolean = false,
    val beforeFilter: String = "",
    val afterFilter: String = "",
    val beforeOatBytes: Long = -1L,
    val afterOatBytes: Long = -1L,
    val elapsedMs: Long = 0L,
    val channel: String = ""
) {
    val oatDeltaBytes: Long
        get() = if (beforeOatBytes >= 0L && afterOatBytes >= 0L) afterOatBytes - beforeOatBytes else 0L
}

/**
 * Live per-package ART optimization status inspected from ArtManagerLocal / dumpsys dexopt.
 */
data class ArtAppStatus(
    val packageName: String,
    val compilerFilter: String = "",
    val oatBytes: Long = -1L
) {
    val isOptimized: Boolean
        get() = compilerFilter in setOf("speed-profile", "speed", "everything", "space-profile", "space")

    val statusLabel: String
        get() = when (compilerFilter.lowercase()) {
            "speed", "everything" -> "全量已加速"
            "speed-profile" -> "热点已加速"
            "space-profile", "space" -> "已瘦身"
            "verify" -> "仅校验 (verify)"
            "extract", "quicken", "assume-verified", "run-from-apk", "run-from-apk-fallback" -> "未编译"
            "" -> "未检测"
            else -> compilerFilter
        }
}

enum class ZramTuningPreset(
    val label: String,
    val subtitle: String,
    val swappiness: Int,
    val pageCluster: Int,
    val watermarkScaleFactor: Int
) {
    BALANCED("均衡流畅", "推荐 · 减少预读、适度压缩", 80, 0, 25),
    KEEP_ALIVE("多后台保活", "积极压入 ZRAM · 减少重载", 100, 0, 35),
    DEFAULT("系统保守", "恢复温和默认参数", 60, 3, 10)
}

data class SystemTuningSnapshot(
    val zramAlgorithm: String = "",
    val swappiness: Int = -1,
    val pageCluster: Int = -1,
    val watermarkScaleFactor: Int = -1,
    val freezerSetting: String = "default", // enabled / disabled / default
    val cgroupFreezerSupported: Boolean = false,
    val freezerActive: Boolean = false,
    val dataFreeMb: Long = 0L,
    val dataTotalMb: Long = 0L,
    val updatedAtMs: Long = 0L
)

data class StorageMaintenanceResult(
    val action: String,
    val ok: Boolean,
    val freedMb: Long = 0L,
    val elapsedMs: Long = 0L,
    val detail: String = ""
)

/**
 * Pure policy helpers for Memory Optimizer (safe child-process classification & target filtering).
 */
object MemoryOptPolicy {

    private val MINI_PROGRAM_TOKENS = listOf("appbrand", "liteapp", "wxa", "miniapp", "miniprogram")
    private val WEBVIEW_RENDER_TOKENS = listOf(
        "toolsmp", "tools", "sandboxed_process", "privileged_process",
        "webview", "render", "gpu", "child_process", "isolated_process"
    )
    private val PUSH_DAEMON_TOKENS = listOf(
        "push", "channel", "xg_vip_service", "bdservice", "tpush", "mipush",
        "hms", "daemon", "remote", "keepalive", "guard", "sync", "report", "stat"
    )
    private val PLUGIN_AUX_TOKENS = listOf(
        "plugin", "patch", "exdevice", "hotpot", "downloader", "download", "splash", "adservice"
    )
    private val SYSTEM_WEBVIEW_PROVIDERS = setOf(
        "com.google.android.webview",
        "com.android.webview",
        "com.google.android.trichromelibrary",
        "com.android.trichromelibrary"
    )

    /**
     * Classifies a running process name as a safe-to-reclaim idle parasitic child process.
     * Returns a Chinese category label if matched, or null for main processes / unknown processes.
     */
    fun classifyParasiticChild(processName: String): String? {
        val colonIdx = processName.indexOf(':')
        if (colonIdx <= 0 || colonIdx >= processName.lastIndex) return null
        val basePkg = processName.substring(0, colonIdx)
        if (PolicyEngine.isProtectedCorePackage(basePkg)) return null
        if (basePkg in SYSTEM_WEBVIEW_PROVIDERS || basePkg.startsWith("com.google.android.trichromelibrary")) {
            return null
        }
        val suffix = processName.substring(colonIdx + 1).lowercase()
        if (suffix.isBlank()) return null

        return when {
            MINI_PROGRAM_TOKENS.any { suffix.contains(it) } -> "小程序"
            WEBVIEW_RENDER_TOKENS.any { suffix.contains(it) } -> "WebView/渲染"
            PUSH_DAEMON_TOKENS.any { suffix.contains(it) } -> "推送/守护"
            PLUGIN_AUX_TOKENS.any { suffix.contains(it) } -> "插件/辅助"
            else -> null
        }
    }

    fun isParasiticChildProcess(processName: String): Boolean =
        classifyParasiticChild(processName) != null

    /**
     * Whether a running child process is safe to kill without disrupting foreground/protected apps.
     */
    fun isSafeToCleanChild(
        processName: String,
        uid: Int,
        userId: Int,
        config: NoctisConfig,
        protectedPkgs: Set<String>
    ): Boolean {
        if (uid < 10000) return false
        if (classifyParasiticChild(processName) == null) return false
        val basePkg = processName.substringBefore(':')
        if (basePkg in protectedPkgs) return false
        if (PolicyEngine.isProtectedCorePackage(basePkg)) return false
        if (UserPkg(userId, basePkg) in config.residentPkgs) return false
        return true
    }

    /**
     * Validates compiler filter names passed to system_server / Root dexopt commands.
     */
    fun sanitizeCompilerFilter(raw: String): String? {
        val cleaned = raw.trim().lowercase()
        return when (cleaned) {
            "speed-profile", "space-profile", "verify", "speed", "quicken", "bg-dexopt" -> cleaned
            else -> null
        }
    }

    /**
     * Relative optimization level matching AOSP ART CompilerFilter ordering.
     * Used to decide when ArtFlags.FLAG_SHOULD_DOWNGRADE must be passed so downgrades
     * (e.g. speed-profile -> space-profile or verify) are not silently skipped by artd.
     */
    fun compilerFilterRank(filter: String): Int = when (filter.trim().lowercase()) {
        "verify" -> 1
        "quicken" -> 2
        "space-profile" -> 3
        "space" -> 4
        "speed-profile" -> 5
        "speed" -> 6
        "everything-profile" -> 7
        "everything" -> 8
        else -> 0
    }

    fun isCompilerFilterDowngrade(currentFilter: String, targetFilter: String): Boolean {
        val cur = compilerFilterRank(currentFilter)
        val dst = compilerFilterRank(targetFilter)
        return cur > 0 && dst > 0 && cur > dst
    }

    fun formatOatSize(bytes: Long): String {
        if (bytes < 0L) return "--"
        if (bytes < 1024L * 1024L) {
            val kb = bytes / 1024.0
            return if (kb < 10.0) "%.1f KB".format(kb) else "%d KB".format(kb.toLong())
        }
        val mb = bytes / (1024.0 * 1024.0)
        return "%.1f MB".format(mb)
    }

    fun formatOatDelta(deltaBytes: Long): String {
        val absBytes = kotlin.math.abs(deltaBytes)
        if (absBytes < 16L * 1024L) return "体积基本无变化"
        val sizeText = formatOatSize(absBytes)
        return if (deltaBytes < 0L) "释放 $sizeText" else "增加 $sizeText"
    }

    fun formatElapsedSec(elapsedMs: Long): String {
        if (elapsedMs <= 0L) return "<0.1s"
        val sec = elapsedMs / 1000.0
        return if (sec < 10.0) "%.1fs".format(sec) else "%.0fs".format(sec)
    }

    /**
     * Parses the primary APK compiler filter (e.g. `status=speed-profile`) from `dumpsys package <pkg>`.
     */
    fun parseCompilerFilterFromDumpsys(raw: String): String {
        val regex = Regex("""status=([a-zA-Z0-9_-]+)""")
        return regex.find(raw)?.groupValues?.getOrNull(1)?.lowercase().orEmpty()
    }

    /**
     * Parses ALL package compiler filters from a single `dumpsys package dexopt` dump.
     */
    fun parseAllDexoptStatuses(raw: String): Map<String, String> {
        val result = LinkedHashMap<String, String>(256)
        var currentPkg: String? = null
        val pkgRegex = Regex("""^\s*\[([a-zA-Z0-9._-]+)]\s*$""")
        val altPkgRegex = Regex("""^\s*Package\s+\[([a-zA-Z0-9._-]+)]""")
        val statusRegex = Regex("""status=([a-zA-Z0-9_-]+)""")
        for (line in raw.lineSequence()) {
            val m1 = pkgRegex.find(line) ?: altPkgRegex.find(line)
            if (m1 != null) {
                currentPkg = m1.groupValues[1]
                continue
            }
            val pkg = currentPkg ?: continue
            if (pkg in result) continue
            val sm = statusRegex.find(line)
            if (sm != null) {
                result[pkg] = sm.groupValues[1].lowercase()
            }
        }
        return result
    }

    /**
     * Parses `du -sk` output on app oat directories into a packageName -> bytes map.
     * Supports both Android 11+ randomized dirs (`/data/app/~~hash==/com.pkg-hash==/oat`)
     * and legacy dirs (`/data/app/com.pkg-1/oat`).
     */
    fun parseOatDirSizesKb(raw: String): Map<String, Long> {
        val result = LinkedHashMap<String, Long>(256)
        val pkgDirRegex = Regex("""/([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)-[^/]+/oat/?$""")
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split(Regex("""\s+"""), limit = 2)
            if (parts.size < 2) continue
            val kb = parts[0].toLongOrNull() ?: continue
            val path = parts[1]
            val pkg = pkgDirRegex.find(path)?.groupValues?.getOrNull(1) ?: continue
            val bytes = kb * 1024L
            val prev = result[pkg] ?: 0L
            result[pkg] = maxOf(prev, bytes)
        }
        return result
    }

    /**
     * Parses the active ZRAM compression algorithm (bracketed token like `[lz4]` or `[zstd]`)
     * from `/sys/block/zram0/comp_algorithm`.
     */
    fun parseActiveZramAlgorithm(raw: String): String {
        val bracketed = Regex("""\[([a-zA-Z0-9_-]+)]""").find(raw)?.groupValues?.getOrNull(1)
        return (bracketed ?: raw.trim().substringBefore(' ')).trim()
    }
}
