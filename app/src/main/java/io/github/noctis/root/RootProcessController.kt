package io.github.noctis.root

import io.github.noctis.model.UserPkg
import java.util.Locale
import kotlin.math.roundToInt

data class SystemOverviewStats(
    val cpuPercent: Int = 0,
    val memUsedMb: Int = 0,
    val memAvailMb: Int = 0,
    val memTotalMb: Int = 0,
    val memUsedPercent: Int = 0,
    val swapEnabled: Boolean = false,
    val swapUsedMb: Int = 0,
    val swapTotalMb: Int = 0,
    val swapUsedPercent: Int = 0
)

data class RunningServiceEntry(
    val pid: Int,
    val userId: Int,
    val componentShort: String,
    val packageName: String,
    val className: String,
    val isForeground: Boolean,
    val createTimeText: String
)

data class RunningProcessEntry(
    val pid: Int,
    val userId: Int,
    val packageName: String,
    val processName: String,
    val adjLabel: String,
    val procState: String,
    val isCached: Boolean,
    val memKb: Long,
    val swapKb: Long,
    val cpuPercent: Float,
    val runningSeconds: Long,
    val services: List<RunningServiceEntry>,
    val isNative: Boolean = false,
    val linuxUid: Int = 0,
    val cmdline: String = ""
) {
    val isMain: Boolean get() = processName == packageName || isNative
}

data class RunningAppGroup(
    val userPkg: UserPkg,
    val label: String,
    val isSystem: Boolean,
    val isFrozen: Boolean,
    val isPlayingAudio: Boolean,
    val allProcessesCached: Boolean,
    val totalMemKb: Long,
    val totalCpuPercent: Float,
    val maxRunningSeconds: Long,
    val processes: List<RunningProcessEntry>,
    val isNative: Boolean = false,
    val linuxUid: Int = 0
) {
    val processCount: Int get() = processes.size
    val serviceCount: Int get() = processes.sumOf { it.services.size }
}

data class ExactProcessMem(
    val pssKb: Long,
    val swapPssKb: Long,
    val rssKb: Long
)

data class ProcessSnapshot(
    val overview: SystemOverviewStats,
    val runningApps: List<RunningAppGroup>,
    val cachedApps: List<RunningAppGroup>,
    val runningKeys: Set<UserPkg>
)

/**
 * High-speed Android 12-17 Root process, CPU, memory (RAM/Swap/PSS), and running-service monitor.
 * Uses a single zero-fork shell pass (~200-350ms for all processes) over /proc + dumpsys activity lru/services.
 */
object RootProcessController {

    private data class CpuSample(val total: Long, val idle: Long)

    @Volatile
    private var prevCpuSample: CpuSample? = null

    @Volatile
    private var prevPidTicks: Map<Int, Long> = emptyMap()

    @Volatile
    private var prevCpuTotalForPids: Long = 0L

    @Volatile
    private var prevNativePidTicks: Map<Int, Long> = emptyMap()

    @Volatile
    private var prevNativeCpuTotal: Long = 0L

    const val NATIVE_PKG_PREFIX = "native:"

    private val LRU_LINE_REGEX = Regex(
        """#\s*\d+:\s+([a-zA-Z0-9_-]+(?:\+\s*\d+)?)\s+(\S+)\s+\S+\s+(\d+):([^\s/]+)/(\S+)"""
    )
    private val USER_UID_REGEX = Regex("""u(\d+)a\d+""")
    private val SVC_RECORD_REGEX = Regex("""\* ServiceRecord\{[^\s]+\s+u(\d+)\s+([^\s\}]+)""")
    private val SVC_APP_PID_REGEX = Regex("""app=ProcessRecord\{[^\s]+\s+(\d+):""")
    private val SVC_CREATE_REGEX = Regex("""createTime=([^\s]+)""")
    private val AUDIO_PKG_REGEX = Regex("""pkg[:=]\s*([a-zA-Z][a-zA-Z0-9_]*\.[a-zA-Z0-9_.]+)""")

    private val CACHED_STATES = setOf("CAC", "CACC", "CEM", "LAST")

    fun formatMemKb(kb: Long): String {
        val safe = kb.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0))
            safe >= 1024L -> String.format(Locale.US, "%.1f MB", safe / 1024.0)
            else -> "$safe KB"
        }
    }

    fun formatMemMb(mb: Int): String {
        val safe = mb.coerceAtLeast(0)
        return if (safe >= 1024) String.format(Locale.US, "%.1f GB", safe / 1024.0) else "$safe MB"
    }

    fun formatDurationSeconds(seconds: Long): String {
        val s = seconds.coerceAtLeast(0L)
        val h = s / 3600L
        val m = (s % 3600L) / 60L
        val rem = s % 60L
        return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, rem)
        else String.format(Locale.US, "%02d:%02d", m, rem)
    }

    fun readSystemOverview(): SystemOverviewStats {
        val needInitialDelta = prevCpuSample == null
        val script = if (needInitialDelta) {
            """
                head -n 1 /proc/stat
                grep -E '^(MemTotal|MemAvailable|SwapTotal|SwapFree):' /proc/meminfo
                sleep 0.15
                echo "===CPU2==="
                head -n 1 /proc/stat
            """.trimIndent()
        } else {
            """
                head -n 1 /proc/stat
                grep -E '^(MemTotal|MemAvailable|SwapTotal|SwapFree):' /proc/meminfo
            """.trimIndent()
        }
        val res = RootShell.exec(script, timeoutSeconds = 6)
        if (!res.isSuccess || res.stdout.isBlank()) return SystemOverviewStats()

        var cpu1: CpuSample? = null
        var cpu2: CpuSample? = null
        var inCpu2 = false
        val memLines = mutableListOf<String>()
        for (line in res.stdout.lineSequence()) {
            val trimmed = line.trim()
            when {
                trimmed == "===CPU2===" -> inCpu2 = true
                trimmed.startsWith("cpu ") -> {
                    val sample = parseProcStatCpuLine(trimmed)
                    if (inCpu2) cpu2 = sample else cpu1 = sample
                }
                trimmed.startsWith("Mem") || trimmed.startsWith("Swap") -> memLines += trimmed
            }
        }
        val cpuPct = if (cpu2 != null && cpu1 != null) {
            prevCpuSample = cpu2
            computeCpuPercent(cpu1, cpu2)
        } else if (cpu1 != null) {
            val prev = prevCpuSample
            prevCpuSample = cpu1
            if (prev != null) computeCpuPercent(prev, cpu1) else 0
        } else 0

        return buildOverviewStats(cpuPct, parseMemInfoLines(memLines))
    }

    fun loadProcessSnapshot(apps: List<ManagedAppInfo>): ProcessSnapshot {
        val needCpuBaseline = prevCpuSample == null
        val script = """
            echo "===SYS==="
            head -n 1 /proc/stat
            grep -E '^(MemTotal|MemAvailable|SwapTotal|SwapFree):' /proc/meminfo
            cat /proc/uptime
            echo "===LRU==="
            LRU=${'$'}(dumpsys activity lru 2>/dev/null)
            printf '%s\n' "${'$'}LRU"
            echo "===METRICS==="
            PIDS=${'$'}(printf '%s\n' "${'$'}LRU" | sed -n 's/.* \([0-9][0-9]*\):[^ ]*\/u[0-9].*/\1/p; s/.* \([0-9][0-9]*\):[^ ]*\/100[0-9].*/\1/p')
            for PID in ${'$'}PIDS; do
              [ -r "/proc/${'$'}PID/stat" ] || continue
              read -r S < "/proc/${'$'}PID/stat" 2>/dev/null || continue
              AFTER=${'$'}{S##*)}
              set -- ${'$'}AFTER
              TICKS=${'$'}((${'$'}{12} + ${'$'}{13}))
              START=${'$'}{20}
              ANON=0; SHM=0; SWAP=0; RSS=0
              if [ -r "/proc/${'$'}PID/status" ]; then
                while read -r K V U; do
                  case "${'$'}K" in
                    RssAnon:) ANON=${'$'}V ;;
                    RssShmem:) SHM=${'$'}V ;;
                    VmSwap:) SWAP=${'$'}V ;;
                    VmRSS:) RSS=${'$'}V ;;
                  esac
                done < "/proc/${'$'}PID/status"
              fi
              MEM=${'$'}((ANON + SHM + SWAP))
              [ "${'$'}MEM" -le 0 ] && MEM=${'$'}RSS
              echo "${'$'}PID|${'$'}MEM|${'$'}SWAP|${'$'}TICKS|${'$'}START"
            done
            echo "===SVCS==="
            dumpsys activity services 2>/dev/null | grep -E '^  \* ServiceRecord\{|app=ProcessRecord\{|isForeground=true|createTime=' || true
            echo "===AUDIO==="
            dumpsys audio 2>/dev/null | grep -E 'source:|pkg:' | head -n 16 || true
            ${if (needCpuBaseline) "echo \"===CPU2===\"; head -n 1 /proc/stat" else ""}
        """.trimIndent()

        val res = RootShell.exec(script, timeoutSeconds = 15)
        if (!res.isSuccess || res.stdout.isBlank()) {
            return ProcessSnapshot(SystemOverviewStats(), emptyList(), emptyList(), emptySet())
        }
        return parseFullSnapshot(res.stdout, apps)
    }

    /**
     * Ultra-lightweight (~40ms) CPU-only refresh for live 1.5-2s polling on ProcessManage / Detail screens.
     */
    fun pollLiveCpuPercent(pids: List<Int>): Pair<Int, Map<Int, Float>> {
        if (pids.isEmpty()) return (readSystemOverview().cpuPercent to emptyMap())
        val pidArg = pids.distinct().joinToString(" ")
        val script = """
            head -n 1 /proc/stat
            for PID in $pidArg; do
              [ -r "/proc/${'$'}PID/stat" ] || continue
              read -r S < "/proc/${'$'}PID/stat" 2>/dev/null || continue
              AFTER=${'$'}{S##*)}
              set -- ${'$'}AFTER
              echo "${'$'}PID|${'$'}((${'$'}{12} + ${'$'}{13}))"
            done
        """.trimIndent()
        val res = RootShell.exec(script, timeoutSeconds = 5)
        if (!res.isSuccess || res.stdout.isBlank()) return 0 to emptyMap()

        var cpuSample: CpuSample? = null
        val curTicks = linkedMapOf<Int, Long>()
        for (raw in res.stdout.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("cpu ")) {
                cpuSample = parseProcStatCpuLine(line)
            } else if ('|' in line) {
                val p = line.split('|')
                val pid = p.getOrNull(0)?.toIntOrNull() ?: continue
                val ticks = p.getOrNull(1)?.toLongOrNull() ?: continue
                curTicks[pid] = ticks
            }
        }
        val sample = cpuSample ?: return 0 to emptyMap()
        val prevSample = prevCpuSample
        prevCpuSample = sample
        val sysCpu = if (prevSample != null) computeCpuPercent(prevSample, sample) else 0

        val prevTotal = prevCpuTotalForPids
        val prevMap = prevPidTicks
        val deltaTotal = (sample.total - prevTotal).coerceAtLeast(0L)
        val pidCpuMap = linkedMapOf<Int, Float>()
        if (prevTotal > 0L && deltaTotal > 0L) {
            for ((pid, ticks) in curTicks) {
                val old = prevMap[pid] ?: continue
                val delta = (ticks - old).coerceAtLeast(0L)
                pidCpuMap[pid] = ((delta.toDouble() / deltaTotal.toDouble()) * 100.0).toFloat().coerceIn(0f, 100f)
            }
        }
        prevCpuTotalForPids = sample.total
        prevPidTicks = curTicks
        return sysCpu to pidCpuMap
    }

    /**
     * Reads exact kernel Pss / SwapPss / Rss from /proc/<pid>/smaps_rollup for a single app's processes (~30ms).
     */
    fun readExactProcessMemory(pids: List<Int>): Map<Int, ExactProcessMem> {
        if (pids.isEmpty()) return emptyMap()
        val pidArg = pids.distinct().joinToString(" ")
        val script = """
            for PID in $pidArg; do
              [ -r "/proc/${'$'}PID/smaps_rollup" ] || continue
              PSS=0; SWAPPSS=0; RSS=0
              while read -r K V U; do
                case "${'$'}K" in
                  Pss:) PSS=${'$'}V ;;
                  SwapPss:) SWAPPSS=${'$'}V ;;
                  Rss:) RSS=${'$'}V ;;
                esac
              done < "/proc/${'$'}PID/smaps_rollup"
              echo "${'$'}PID|${'$'}PSS|${'$'}SWAPPSS|${'$'}RSS"
            done
        """.trimIndent()
        val res = RootShell.exec(script, timeoutSeconds = 6)
        val out = linkedMapOf<Int, ExactProcessMem>()
        for (line in res.stdout.lineSequence()) {
            val p = line.trim().split('|')
            if (p.size == 4) {
                val pid = p[0].toIntOrNull() ?: continue
                val pss = p[1].toLongOrNull() ?: 0L
                val swapPss = p[2].toLongOrNull() ?: 0L
                val rss = p[3].toLongOrNull() ?: 0L
                out[pid] = ExactProcessMem(pss, swapPss, rss)
            }
        }
        return out
    }

    fun killSingleProcess(pid: Int): ShellResult =
        RootShell.exec("kill -15 $pid 2>/dev/null; sleep 0.15; [ -d /proc/$pid ] && kill -9 $pid 2>/dev/null; true", timeoutSeconds = 6)

    /**
     * Fast single-pass scan of non-AMS userspace/native background daemons (e.g. mihomo, lspd, sshd,
     * TrickyStoreOSS, surfaceflinger, netd, etc.) via root /proc traversal (~40ms, zero per-PID forks).
     */
    fun loadNativeProcessesSupplement(existingPids: Set<Int>): List<RunningAppGroup> {
        val script = """
            head -n 1 /proc/stat
            echo "===UPTIME==="
            cat /proc/uptime
            echo "===SELF==="
            echo "${'$'}${'$'} ${'$'}PPID"
            echo "===NATIVE==="
            for D in /proc/[0-9]*; do
              PID=${'$'}{D#/proc/}
              [ -r "${'$'}D/cmdline" ] || continue
              CMD=${'$'}(tr '\0' ' ' < "${'$'}D/cmdline" 2>/dev/null)
              [ -n "${'$'}CMD" ] || continue
              [ -r "${'$'}D/stat" ] || continue
              read -r S < "${'$'}D/stat" 2>/dev/null || continue
              AFTER=${'$'}{S##*)}
              set -- ${'$'}AFTER
              TICKS=${'$'}((${'$'}{12} + ${'$'}{13}))
              START=${'$'}{20}
              UIDV=0; ANON=0; SHM=0; SWAP=0; RSS=0; COMM=""
              if [ -r "${'$'}D/status" ]; then
                while read -r K V REST; do
                  case "${'$'}K" in
                    Name:) COMM=${'$'}V ;;
                    Uid:) UIDV=${'$'}V ;;
                    RssAnon:) ANON=${'$'}V ;;
                    RssShmem:) SHM=${'$'}V ;;
                    VmSwap:) SWAP=${'$'}V ;;
                    VmRSS:) RSS=${'$'}V ;;
                  esac
                done < "${'$'}D/status"
              fi
              MEM=${'$'}((ANON + SHM + SWAP))
              [ "${'$'}MEM" -le 0 ] && MEM=${'$'}RSS
              [ "${'$'}MEM" -le 0 ] && continue
              printf '%s|%s|%s|%s|%s|%s|%s|%s\n' "${'$'}PID" "${'$'}UIDV" "${'$'}MEM" "${'$'}SWAP" "${'$'}TICKS" "${'$'}START" "${'$'}COMM" "${'$'}CMD"
            done
        """.trimIndent()
        val res = RootShell.exec(script, timeoutSeconds = 8)
        if (!res.isSuccess || res.stdout.isBlank()) return emptyList()
        val (groups, nextCpuTotal, nextTicks) = parseNativeProcSnapshot(
            stdout = res.stdout,
            existingPids = existingPids,
            prevCpuTotal = prevNativeCpuTotal,
            prevTicks = prevNativePidTicks
        )
        if (nextCpuTotal > 0L) {
            prevNativeCpuTotal = nextCpuTotal
            prevNativePidTicks = nextTicks
        }
        return groups
    }

    /**
     * Merges root/system native daemon groups into an existing ProcessSnapshot while deduplicating PIDs.
     */
    fun mergeNativeGroups(snapshot: ProcessSnapshot, nativeGroups: List<RunningAppGroup>): ProcessSnapshot {
        if (nativeGroups.isEmpty()) return snapshot
        val seenPids = HashSet<Int>(128)
        snapshot.runningApps.forEach { g -> g.processes.forEach { seenPids += it.pid } }
        snapshot.cachedApps.forEach { g -> g.processes.forEach { seenPids += it.pid } }

        val mergedByKey = linkedMapOf<UserPkg, MutableList<RunningProcessEntry>>()
        val existingMeta = hashMapOf<UserPkg, RunningAppGroup>()
        for (g in snapshot.runningApps) {
            mergedByKey.getOrPut(g.userPkg) { mutableListOf() }.addAll(g.processes)
            existingMeta[g.userPkg] = g
        }
        for (ng in nativeGroups) {
            val freshProcs = ng.processes.filter { seenPids.add(it.pid) }
            if (freshProcs.isEmpty()) continue
            val list = mergedByKey.getOrPut(ng.userPkg) { mutableListOf() }
            list.addAll(freshProcs)
            if (ng.userPkg !in existingMeta) {
                existingMeta[ng.userPkg] = ng
            }
        }
        val mergedRunning = mergedByKey.map { (up, procs) ->
            val base = existingMeta[up]!!
            val sortedProcs = procs.sortedWith(
                compareByDescending<RunningProcessEntry> { it.isMain }
                    .thenByDescending { it.memKb }
            )
            base.copy(
                totalMemKb = sortedProcs.sumOf { it.memKb },
                totalCpuPercent = sortedProcs.sumOf { it.cpuPercent.toDouble() }.toFloat().coerceIn(0f, 100f),
                maxRunningSeconds = sortedProcs.maxOfOrNull { it.runningSeconds } ?: 0L,
                processes = sortedProcs
            )
        }.sortedByDescending { it.totalMemKb }

        val allKeys = HashSet<UserPkg>(snapshot.runningKeys)
        mergedRunning.forEach { allKeys += it.userPkg }
        return snapshot.copy(
            runningApps = mergedRunning,
            runningKeys = allKeys
        )
    }

    internal fun extractNativeDisplayName(comm: String, cmdline: String): String {
        val trimmedCmd = cmdline.trim()
        val firstToken = trimmedCmd.substringBefore(' ').trim()
        val baseFromArg0 = firstToken.substringAfterLast('/').trim()
        val isGenericRuntime = baseFromArg0 in setOf(
            "app_process", "app_process64", "app_process32",
            "sh", "busybox", "toybox", "su", "python", "python3", "node"
        )
        if (isGenericRuntime) {
            val args = trimmedCmd.split(Regex("\\s+")).drop(1)
            val interestingArg = args.firstOrNull { !it.startsWith("-") && it != "/system/bin" }
            if (!interestingArg.isNullOrBlank()) {
                return interestingArg.substringAfterLast('/').take(48)
            }
        }
        if (baseFromArg0.isNotBlank() && baseFromArg0.length <= 48) {
            return baseFromArg0
        }
        return comm.trim().ifBlank { "native" }
    }

    internal fun parseNativeProcSnapshot(
        stdout: String,
        existingPids: Set<Int>,
        prevCpuTotal: Long,
        prevTicks: Map<Int, Long>
    ): Triple<List<RunningAppGroup>, Long, Map<Int, Long>> {
        var section = "CPU"
        var curCpuTotal = 0L
        var uptimeSec = 0L
        val skipPids = HashSet<Int>(existingPids)
        val newTicks = hashMapOf<Int, Long>()
        val grouped = linkedMapOf<String, MutableList<RunningProcessEntry>>()
        val labelByKey = hashMapOf<String, String>()
        val uidByKey = hashMapOf<String, Int>()

        for (raw in stdout.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when (line) {
                "===UPTIME===" -> { section = "UPTIME"; continue }
                "===SELF===" -> { section = "SELF"; continue }
                "===NATIVE===" -> { section = "NATIVE"; continue }
            }
            when (section) {
                "CPU" -> {
                    if (line.startsWith("cpu ")) {
                        curCpuTotal = parseProcStatCpuLine(line)?.total ?: 0L
                    }
                }
                "UPTIME" -> {
                    uptimeSec = line.substringBefore(' ').substringBefore('.').toLongOrNull() ?: uptimeSec
                }
                "SELF" -> {
                    line.split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }.forEach { skipPids += it }
                }
                "NATIVE" -> {
                    val parts = line.split('|', limit = 8)
                    if (parts.size < 8) continue
                    val pid = parts[0].toIntOrNull() ?: continue
                    if (pid in skipPids) continue
                    val linuxUid = parts[1].toIntOrNull() ?: 0
                    val memKb = parts[2].toLongOrNull() ?: 0L
                    val swapKb = parts[3].toLongOrNull() ?: 0L
                    val ticks = parts[4].toLongOrNull() ?: -1L
                    val startTicks = parts[5].toLongOrNull() ?: 0L
                    val comm = parts[6].trim()
                    val cmdline = parts[7].trim()
                    if (cmdline.isBlank() || memKb <= 0L) continue
                    // Skip transient helper shells spawned by our own inspection
                    if (cmdline.contains("===NATIVE===") || (comm == "tr" && cmdline.startsWith("tr "))) continue
                    // Skip Noctis itself
                    if (cmdline.startsWith("io.github.noctis")) continue

                    if (ticks >= 0L) newTicks[pid] = ticks
                    val cpuDelta = (curCpuTotal - prevCpuTotal).coerceAtLeast(0L)
                    val cpuPct = if (ticks >= 0L && prevCpuTotal > 0L && cpuDelta > 0L && prevTicks.containsKey(pid)) {
                        val dt = (ticks - (prevTicks[pid] ?: ticks)).coerceAtLeast(0L)
                        ((dt.toDouble() / cpuDelta.toDouble()) * 100.0).toFloat().coerceIn(0f, 100f)
                    } else 0f
                    val runSec = if (uptimeSec > 0L && startTicks > 0L) {
                        (uptimeSec - startTicks / 100L).coerceAtLeast(0L)
                    } else 0L

                    val displayName = extractNativeDisplayName(comm, cmdline)
                    val pkgKey = "$NATIVE_PKG_PREFIX${displayName.lowercase(Locale.ROOT)}"
                    val userId = if (linuxUid >= 100_000) linuxUid / 100_000 else 0
                    labelByKey.putIfAbsent(pkgKey, displayName)
                    uidByKey.putIfAbsent(pkgKey, linuxUid)
                    grouped.getOrPut(pkgKey) { mutableListOf() } += RunningProcessEntry(
                        pid = pid,
                        userId = userId,
                        packageName = pkgKey,
                        processName = cmdline.take(180),
                        adjLabel = if (linuxUid == 0) "ROOT" else "NAT",
                        procState = "NAT",
                        isCached = false,
                        memKb = memKb,
                        swapKb = swapKb,
                        cpuPercent = cpuPct,
                        runningSeconds = runSec,
                        services = emptyList(),
                        isNative = true,
                        linuxUid = linuxUid,
                        cmdline = cmdline
                    )
                }
            }
        }

        val groups = grouped.map { (pkgKey, procs) ->
            val sorted = procs.sortedByDescending { it.memKb }
            val uid = uidByKey[pkgKey] ?: 0
            val userId = if (uid >= 100_000) uid / 100_000 else 0
            RunningAppGroup(
                userPkg = UserPkg(userId, pkgKey),
                label = labelByKey[pkgKey] ?: pkgKey.removePrefix(NATIVE_PKG_PREFIX),
                isSystem = true,
                isFrozen = false,
                isPlayingAudio = false,
                allProcessesCached = false,
                totalMemKb = sorted.sumOf { it.memKb },
                totalCpuPercent = sorted.sumOf { it.cpuPercent.toDouble() }.toFloat().coerceIn(0f, 100f),
                maxRunningSeconds = sorted.maxOfOrNull { it.runningSeconds } ?: 0L,
                processes = sorted,
                isNative = true,
                linuxUid = uid
            )
        }.sortedByDescending { it.totalMemKb }

        return Triple(groups, curCpuTotal, newTicks)
    }

    fun stopSingleService(userId: Int, packageName: String, className: String): ShellResult {
        val fullClass = if (className.startsWith(".")) packageName + className else className
        val comp = RootShell.quoteArg("$packageName/$fullClass")
        return RootShell.exec("am stopservice --user $userId $comp", timeoutSeconds = 8)
    }

    // --- Pure parsing helpers (public/internal for JVM unit testing) ---

    internal data class ParsedLruProcess(
        val pid: Int,
        val userId: Int,
        val processName: String,
        val adjLabel: String,
        val procState: String,
        val isCached: Boolean
    )

    internal fun parseLruLine(line: String): ParsedLruProcess? {
        val m = LRU_LINE_REGEX.find(line) ?: return null
        val adj = m.groupValues[1]
        val state = m.groupValues[2]
        val pid = m.groupValues[3].toIntOrNull() ?: return null
        val procName = m.groupValues[4]
        val uidStr = m.groupValues[5]
        val userId = USER_UID_REGEX.find(uidStr)?.groupValues?.get(1)?.toIntOrNull()
            ?: (uidStr.toIntOrNull()?.let { it / 100000 } ?: 0)
        val isCached = adj.startsWith("cch", ignoreCase = true) || state in CACHED_STATES
        return ParsedLruProcess(pid, userId, procName, adj, state, isCached)
    }

    internal fun parseServicesBlock(lines: List<String>): Map<Int, List<RunningServiceEntry>> {
        val out = linkedMapOf<Int, MutableList<RunningServiceEntry>>()
        var curUser = 0
        var curShort = ""
        var curPid = -1
        var curFg = false
        var curCreate = ""

        fun flush() {
            if (curPid > 0 && curShort.isNotBlank()) {
                val slash = curShort.indexOf('/')
                val pkg = if (slash > 0) curShort.substring(0, slash) else curShort
                val cls = if (slash > 0) curShort.substring(slash + 1) else ""
                out.getOrPut(curPid) { mutableListOf() }.add(
                    RunningServiceEntry(
                        pid = curPid,
                        userId = curUser,
                        componentShort = curShort,
                        packageName = pkg,
                        className = cls,
                        isForeground = curFg,
                        createTimeText = curCreate
                    )
                )
            }
            curPid = -1
            curShort = ""
            curFg = false
            curCreate = ""
        }

        for (raw in lines) {
            val line = raw.trim()
            val sr = SVC_RECORD_REGEX.find(line)
            if (sr != null) {
                flush()
                curUser = sr.groupValues[1].toIntOrNull() ?: 0
                curShort = sr.groupValues[2]
                continue
            }
            val ap = SVC_APP_PID_REGEX.find(line)
            if (ap != null) {
                curPid = ap.groupValues[1].toIntOrNull() ?: -1
                continue
            }
            if (line.contains("isForeground=true")) {
                curFg = true
                continue
            }
            val ct = SVC_CREATE_REGEX.find(line)
            if (ct != null) {
                curCreate = ct.groupValues[1]
            }
        }
        flush()
        return out
    }

    private fun parseFullSnapshot(stdout: String, apps: List<ManagedAppInfo>): ProcessSnapshot {
        var section = ""
        var cpu1: CpuSample? = null
        var cpu2: CpuSample? = null
        var uptimeSec = 0L
        val memLines = mutableListOf<String>()
        val lruProcs = mutableListOf<ParsedLruProcess>()
        val metricsByPid = linkedMapOf<Int, Triple<Long, Long, Pair<Long, Long>>>() // memKb, swapKb, (ticks, startTicks)
        val svcLines = mutableListOf<String>()
        val audioPkgs = linkedSetOf<String>()

        for (raw in stdout.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("===") && line.endsWith("===")) {
                section = line
                continue
            }
            when (section) {
                "===SYS===" -> {
                    when {
                        line.startsWith("cpu ") -> cpu1 = parseProcStatCpuLine(line)
                        line.startsWith("Mem") || line.startsWith("Swap") -> memLines += line
                        line.isNotEmpty() && line[0].isDigit() -> {
                            uptimeSec = line.substringBefore(' ').substringBefore('.').toLongOrNull() ?: uptimeSec
                        }
                    }
                }
                "===CPU2===" -> if (line.startsWith("cpu ")) cpu2 = parseProcStatCpuLine(line)
                "===LRU===" -> parseLruLine(line)?.let { lruProcs += it }
                "===METRICS===" -> {
                    val p = line.split('|')
                    if (p.size == 5) {
                        val pid = p[0].toIntOrNull() ?: continue
                        val memKb = p[1].toLongOrNull() ?: 0L
                        val swapKb = p[2].toLongOrNull() ?: 0L
                        val ticks = p[3].toLongOrNull() ?: 0L
                        val startTicks = p[4].toLongOrNull() ?: 0L
                        metricsByPid[pid] = Triple(memKb, swapKb, ticks to startTicks)
                    }
                }
                "===SVCS===" -> svcLines += raw
                "===AUDIO===" -> AUDIO_PKG_REGEX.findAll(line).forEach { audioPkgs += it.groupValues[1] }
            }
        }

        // Compute system CPU % and per-PID CPU %
        val sysCpu = when {
            cpu2 != null && cpu1 != null -> {
                prevCpuSample = cpu2
                computeCpuPercent(cpu1, cpu2)
            }
            cpu1 != null -> {
                val prev = prevCpuSample
                prevCpuSample = cpu1
                if (prev != null) computeCpuPercent(prev, cpu1) else 0
            }
            else -> 0
        }

        val currentSampleTotal = (cpu2 ?: cpu1)?.total ?: 0L
        val prevTotal = prevCpuTotalForPids
        val prevTicksMap = prevPidTicks
        val deltaTotal = (currentSampleTotal - prevTotal).coerceAtLeast(0L)
        val newTicksMap = linkedMapOf<Int, Long>()
        val pidCpuPercent = linkedMapOf<Int, Float>()
        for ((pid, m) in metricsByPid) {
            val curTicks = m.third.first
            newTicksMap[pid] = curTicks
            if (prevTotal > 0L && deltaTotal > 0L) {
                val old = prevTicksMap[pid]
                if (old != null) {
                    val delta = (curTicks - old).coerceAtLeast(0L)
                    pidCpuPercent[pid] = ((delta.toDouble() / deltaTotal.toDouble()) * 100.0).toFloat().coerceIn(0f, 100f)
                }
            }
        }
        if (currentSampleTotal > 0L) {
            prevCpuTotalForPids = currentSampleTotal
            prevPidTicks = newTicksMap
        }

        val overview = buildOverviewStats(sysCpu, parseMemInfoLines(memLines))
        val servicesByPid = parseServicesBlock(svcLines)
        val appMap = apps.associateBy { it.userPkg }
        val appByPkg0 = apps.filter { it.userPkg.userId == 0 }.associateBy { it.userPkg.packageName }

        // Group processes by resolved UserPkg
        val grouped = linkedMapOf<UserPkg, MutableList<RunningProcessEntry>>()
        for (lp in lruProcs) {
            val baseName = lp.processName.substringBefore(':')
            val resolvedPkg = resolvePackageName(baseName, lp.userId, appMap, appByPkg0)
            val up = UserPkg(lp.userId, resolvedPkg)
            val m = metricsByPid[lp.pid]
            val memKb = m?.first ?: 0L
            val swapKb = m?.second ?: 0L
            val startTicks = m?.third?.second ?: 0L
            val runSec = if (uptimeSec > 0L && startTicks > 0L) (uptimeSec - startTicks / 100L).coerceAtLeast(0L) else 0L
            val svcs = servicesByPid[lp.pid].orEmpty()
            val entry = RunningProcessEntry(
                pid = lp.pid,
                userId = lp.userId,
                packageName = resolvedPkg,
                processName = lp.processName,
                adjLabel = lp.adjLabel,
                procState = lp.procState,
                isCached = lp.isCached,
                memKb = memKb,
                swapKb = swapKb,
                cpuPercent = pidCpuPercent[lp.pid] ?: 0f,
                runningSeconds = runSec,
                services = svcs
            )
            grouped.getOrPut(up) { mutableListOf() }.add(entry)
        }

        val allGroups = grouped.map { (up, procList) ->
            val info = appMap[up] ?: appByPkg0[up.packageName]
            val sortedProcs = procList.sortedWith(
                compareByDescending<RunningProcessEntry> { it.isMain }
                    .thenByDescending { it.services.size }
                    .thenByDescending { it.memKb }
            )
            val allCached = sortedProcs.all { it.isCached } && sortedProcs.none { p -> p.services.any { it.isForeground } }
            RunningAppGroup(
                userPkg = up,
                label = info?.label ?: up.packageName,
                isSystem = info?.isSystem ?: false,
                isFrozen = info?.isFrozen ?: false,
                isPlayingAudio = up.packageName in audioPkgs,
                allProcessesCached = allCached,
                totalMemKb = sortedProcs.sumOf { it.memKb },
                totalCpuPercent = sortedProcs.sumOf { it.cpuPercent.toDouble() }.toFloat(),
                maxRunningSeconds = sortedProcs.maxOfOrNull { it.runningSeconds } ?: 0L,
                processes = sortedProcs
            )
        }.sortedByDescending { it.totalMemKb }

        val running = allGroups.filterNot { it.allProcessesCached }
        val cached = allGroups.filter { it.allProcessesCached }
        return ProcessSnapshot(
            overview = overview,
            runningApps = running,
            cachedApps = cached,
            runningKeys = allGroups.map { it.userPkg }.toSet()
        )
    }

    private fun resolvePackageName(
        baseName: String,
        userId: Int,
        appMap: Map<UserPkg, ManagedAppInfo>,
        appByPkg0: Map<String, ManagedAppInfo>
    ): String {
        if (UserPkg(userId, baseName) in appMap || baseName in appByPkg0) return baseName
        // Handle sub-processes named with dot-suffix like com.google.android.gms.persistent
        var candidate = baseName
        while (candidate.contains('.')) {
            candidate = candidate.substringBeforeLast('.')
            if (UserPkg(userId, candidate) in appMap || candidate in appByPkg0) return candidate
        }
        return baseName
    }

    private fun parseProcStatCpuLine(line: String): CpuSample? {
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size < 5) return null
        val nums = parts.drop(1).mapNotNull { it.toLongOrNull() }
        if (nums.size < 4) return null
        val total = nums.sum()
        val idle = nums[3] + (nums.getOrNull(4) ?: 0L)
        return CpuSample(total, idle)
    }

    private fun computeCpuPercent(prev: CpuSample, cur: CpuSample): Int {
        val dt = cur.total - prev.total
        val di = cur.idle - prev.idle
        if (dt <= 0L) return 0
        val busy = (dt - di).coerceAtLeast(0L)
        return ((busy.toDouble() / dt.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
    }

    private fun parseMemInfoLines(lines: List<String>): Map<String, Long> {
        val map = linkedMapOf<String, Long>()
        for (line in lines) {
            val parts = line.trim().split(Regex("\\s+"))
            val key = parts.getOrNull(0)?.removeSuffix(":") ?: continue
            val value = parts.getOrNull(1)?.toLongOrNull() ?: continue
            map[key] = value
        }
        return map
    }

    private fun buildOverviewStats(cpuPct: Int, mem: Map<String, Long>): SystemOverviewStats {
        val totalMb = ((mem["MemTotal"] ?: 0L) / 1024L).toInt()
        val availMb = ((mem["MemAvailable"] ?: 0L) / 1024L).toInt()
        val usedMb = (totalMb - availMb).coerceAtLeast(0)
        val memPct = if (totalMb > 0) ((usedMb.toFloat() / totalMb.toFloat()) * 100f).roundToInt().coerceIn(0, 100) else 0

        val swapTotalMb = ((mem["SwapTotal"] ?: 0L) / 1024L).toInt()
        val swapFreeMb = ((mem["SwapFree"] ?: 0L) / 1024L).toInt()
        val swapUsedMb = (swapTotalMb - swapFreeMb).coerceAtLeast(0)
        val swapPct = if (swapTotalMb > 0) ((swapUsedMb.toFloat() / swapTotalMb.toFloat()) * 100f).roundToInt().coerceIn(0, 100) else 0

        return SystemOverviewStats(
            cpuPercent = cpuPct,
            memUsedMb = usedMb,
            memAvailMb = availMb,
            memTotalMb = totalMb,
            memUsedPercent = memPct,
            swapEnabled = swapTotalMb > 0,
            swapUsedMb = swapUsedMb,
            swapTotalMb = swapTotalMb,
            swapUsedPercent = swapPct
        )
    }
}
