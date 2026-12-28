package io.github.noctis.xposed

import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.BehaviorInsightsEngine
import io.github.noctis.model.DailyAppTelemetry
import io.github.noctis.model.DrainOffender
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.StandbyDrainSession
import io.github.noctis.model.TelemetryStore
import java.io.File
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

/**
 * Zero-polling, event-driven metadata collector inside system_server.
 * Accumulates lightweight per-day package counters in RAM (and optional 0600 uid-1000
 * checkpoint on screen-off) until Noctis app drains them over authorized Binder IPC.
 *
 * STRICT PRIVACY: ONLY package names, timestamps, and numeric counters.
 */
class BehaviorTelemetryCollector(
    private val enabledProvider: () -> Boolean
) {
    private val lock = Any()
    private val days = linkedMapOf<String, LinkedHashMap<String, DailyAppTelemetry>>()
    private val coLaunches = linkedMapOf<String, Int>()
    private val standbySessions = ArrayList<StandbyDrainSession>()
    private val lastFreezeAtMs = ConcurrentHashMap<String, Long>()
    private var trimSessions = 0
    private var totalTrimFreedMb = 0L
    private var dirty = false

    // Active screen-off standby drain tracking session
    private var screenOffActive = false
    private var screenOffStartMs = 0L
    private var screenOffStartBattPct = -1
    private var screenOffWasPlugged = false
    private val sessionWakelocks = linkedMapOf<String, Int>()
    private val sessionAlarms = linkedMapOf<String, Int>()
    private val sessionBgWakes = linkedMapOf<String, Int>()

    private var lastFgPkg: String? = null
    private var lastFgStartMs: Long = 0L

    private val systemDeltaFile = File(ConfigCodec.SYSTEM_DIR, "telemetry_delta.json")

    fun loadCheckpointOnBoot() {
        synchronized(lock) {
            runCatching {
                if (systemDeltaFile.isFile && systemDeltaFile.canRead()) {
                    val saved = BehaviorInsightsEngine.decodeStore(systemDeltaFile.readText(Charsets.UTF_8))
                    ingestLocked(saved)
                }
            }
        }
    }

    fun recordForeground(pkg: String, nowMs: Long = System.currentTimeMillis()) {
        if (!enabledProvider() || pkg.isBlank()) return
        synchronized(lock) {
            val prevPkg = lastFgPkg
            val prevStart = lastFgStartMs
            if (prevPkg != null && prevPkg != pkg && prevStart > 0L) {
                val elapsedSec = ((nowMs - prevStart) / 1000L).coerceIn(0L, 4 * 3600L)
                if (elapsedSec > 0L && !PolicyEngine.isProtectedCorePackage(prevPkg)) {
                    updateLocked(prevPkg, nowMs) { it.copy(foregroundSeconds = it.foregroundSeconds + elapsedSec, lastSeenMs = maxOf(it.lastSeenMs, nowMs)) }
                }
                // Detect tight co-launch A -> B within 4 seconds (suspected dependency / framework wake)
                val gapMs = nowMs - prevStart
                if (gapMs in 1L..4_000L &&
                    !PolicyEngine.isProtectedCorePackage(prevPkg) &&
                    !PolicyEngine.isProtectedCorePackage(pkg)
                ) {
                    val pairKey = "$prevPkg->$pkg"
                    if (coLaunches.size < 80 || pairKey in coLaunches) {
                        coLaunches[pairKey] = (coLaunches[pairKey] ?: 0) + 1
                        dirty = true
                    }
                }
            }
            lastFgPkg = pkg
            lastFgStartMs = nowMs

            if (PolicyEngine.isProtectedCorePackage(pkg)) return
            val hour = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
            updateLocked(pkg, nowMs) { cur ->
                val hours = cur.hourBuckets.copyOf()
                hours[hour] = hours[hour] + 1
                cur.copy(
                    launches = cur.launches + 1,
                    hourBuckets = hours,
                    lastSeenMs = maxOf(cur.lastSeenMs, nowMs)
                )
            }
        }
    }

    fun recordFreeze(pkg: String, nowMs: Long = System.currentTimeMillis()) {
        if (!enabledProvider() || pkg.isBlank() || PolicyEngine.isProtectedCorePackage(pkg)) return
        lastFreezeAtMs[pkg] = nowMs
        synchronized(lock) {
            updateLocked(pkg, nowMs) { it.copy(freezes = it.freezes + 1) }
        }
    }

    fun recordUnfreeze(pkg: String, nowMs: Long = System.currentTimeMillis()) {
        if (!enabledProvider() || pkg.isBlank() || PolicyEngine.isProtectedCorePackage(pkg)) return
        val lastFr = lastFreezeAtMs[pkg] ?: 0L
        val isQuickFriction = lastFr > 0L && (nowMs - lastFr) in 1L..(5 * 60_000L)
        synchronized(lock) {
            updateLocked(pkg, nowMs) {
                it.copy(
                    unfreezes = it.unfreezes + 1,
                    quickUnfreezes = it.quickUnfreezes + if (isQuickFriction) 1 else 0
                )
            }
        }
    }

    fun recordStartBlocked(pkg: String, nowMs: Long = System.currentTimeMillis()) {
        if (!enabledProvider() || pkg.isBlank() || PolicyEngine.isProtectedCorePackage(pkg)) return
        synchronized(lock) {
            updateLocked(pkg, nowMs) { it.copy(bgBlocked = it.bgBlocked + 1) }
            if (screenOffActive) {
                sessionBgWakes[pkg] = (sessionBgWakes[pkg] ?: 0) + 1
            }
        }
    }

    fun recordWakeLockActivity(pkg: String) {
        if (!enabledProvider() || pkg.isBlank() || PolicyEngine.isProtectedCorePackage(pkg)) return
        synchronized(lock) {
            if (screenOffActive) {
                sessionWakelocks[pkg] = (sessionWakelocks[pkg] ?: 0) + 1
            }
        }
    }

    fun recordAlarmWakeup(pkg: String, nowMs: Long = System.currentTimeMillis()) {
        if (!enabledProvider() || pkg.isBlank() || PolicyEngine.isProtectedCorePackage(pkg)) return
        synchronized(lock) {
            updateLocked(pkg, nowMs) { it.copy(alarms = it.alarms + 1) }
            if (screenOffActive) {
                sessionAlarms[pkg] = (sessionAlarms[pkg] ?: 0) + 1
            }
        }
    }

    fun onScreenOffBatterySnapshot(batteryPct: Int, isPlugged: Boolean, nowMs: Long = System.currentTimeMillis()) {
        if (!enabledProvider()) return
        synchronized(lock) {
            screenOffActive = true
            screenOffStartMs = nowMs
            screenOffStartBattPct = batteryPct
            screenOffWasPlugged = isPlugged
            sessionWakelocks.clear()
            sessionAlarms.clear()
            sessionBgWakes.clear()
        }
    }

    fun onScreenOnBatterySnapshot(batteryPct: Int, isPlugged: Boolean, nowMs: Long = System.currentTimeMillis()) {
        if (!enabledProvider()) return
        synchronized(lock) {
            if (!screenOffActive) return
            screenOffActive = false
            val durationMin = ((nowMs - screenOffStartMs) / 60_000L).toInt()
            // Only record meaningful unplugged standby intervals (>= 3 minutes)
            if (durationMin >= 3 && !screenOffWasPlugged && !isPlugged &&
                screenOffStartBattPct in 0..100 && batteryPct in 0..100
            ) {
                val allPkgs = LinkedHashSet<String>().apply {
                    addAll(sessionWakelocks.keys)
                    addAll(sessionAlarms.keys)
                    addAll(sessionBgWakes.keys)
                }
                val offenders = allPkgs.map { pkg ->
                    DrainOffender(
                        packageName = pkg,
                        wakelocks = sessionWakelocks[pkg] ?: 0,
                        alarms = sessionAlarms[pkg] ?: 0,
                        bgWakes = sessionBgWakes[pkg] ?: 0
                    )
                }.filter { it.score > 0 }
                    .sortedByDescending { it.score }
                    .take(6)

                val drainPct = (screenOffStartBattPct - batteryPct).coerceAtLeast(0)
                standbySessions.add(
                    0,
                    StandbyDrainSession(
                        startMs = screenOffStartMs,
                        endMs = nowMs,
                        durationMinutes = durationMin,
                        startBatteryPct = screenOffStartBattPct,
                        endBatteryPct = batteryPct,
                        drainPct = drainPct,
                        topOffenders = offenders
                    )
                )
                while (standbySessions.size > 25) {
                    standbySessions.removeAt(standbySessions.lastIndex)
                }
                dirty = true
            }
            sessionWakelocks.clear()
            sessionAlarms.clear()
            sessionBgWakes.clear()
        }
    }

    fun recordForceStop(pkg: String, nowMs: Long = System.currentTimeMillis()) {
        if (!enabledProvider() || pkg.isBlank() || PolicyEngine.isProtectedCorePackage(pkg)) return
        synchronized(lock) {
            updateLocked(pkg, nowMs) { it.copy(forceStops = it.forceStops + 1) }
        }
    }

    fun recordChildCleaned(pkg: String, nowMs: Long = System.currentTimeMillis()) {
        if (!enabledProvider() || pkg.isBlank() || PolicyEngine.isProtectedCorePackage(pkg)) return
        synchronized(lock) {
            updateLocked(pkg, nowMs) { it.copy(childCleans = it.childCleans + 1) }
        }
    }

    fun recordPeakPssMb(pkg: String, pssMb: Int, nowMs: Long = System.currentTimeMillis()) {
        if (!enabledProvider() || pssMb <= 0 || pkg.isBlank() || PolicyEngine.isProtectedCorePackage(pkg)) return
        synchronized(lock) {
            updateLocked(pkg, nowMs) { it.copy(peakPssMb = maxOf(it.peakPssMb, pssMb)) }
        }
    }

    fun recordTrimSession(freedMb: Int) {
        if (!enabledProvider()) return
        synchronized(lock) {
            trimSessions++
            totalTrimFreedMb += freedMb.coerceAtLeast(0)
            dirty = true
        }
    }

    /**
     * Flushes a uid-1000-only (0600) checkpoint on screen-off so unexpected reboots don't drop today's delta.
     */
    fun flushCheckpointIfDirty() {
        if (!enabledProvider()) return
        val json = synchronized(lock) {
            if (!dirty) return
            dirty = false
            BehaviorInsightsEngine.encodeStore(buildStoreLocked())
        }
        runCatching {
            val dir = systemDeltaFile.parentFile
            if (dir != null && !dir.exists()) dir.mkdirs()
            val tmp = File(systemDeltaFile.parentFile, "telemetry_delta.json.tmp")
            tmp.writeText(json, Charsets.UTF_8)
            tmp.setReadable(false, false)
            tmp.setReadable(true, true)
            tmp.setWritable(false, false)
            tmp.setWritable(true, true)
            if (!tmp.renameTo(systemDeltaFile)) {
                systemDeltaFile.writeText(json, Charsets.UTF_8)
                tmp.delete()
            }
            systemDeltaFile.setReadable(false, false)
            systemDeltaFile.setReadable(true, true)
            systemDeltaFile.setWritable(false, false)
            systemDeltaFile.setWritable(true, true)
        }
    }

    /**
     * Atomically returns accumulated delta JSON and clears in-memory + checkpoint buffers.
     */
    fun drainDeltaJson(): String {
        val json = synchronized(lock) {
            val store = buildStoreLocked()
            days.clear()
            coLaunches.clear()
            standbySessions.clear()
            trimSessions = 0
            totalTrimFreedMb = 0L
            dirty = false
            BehaviorInsightsEngine.encodeStore(store)
        }
        runCatching {
            if (systemDeltaFile.exists()) systemDeltaFile.delete()
        }
        return json
    }

    fun clearAll() {
        synchronized(lock) {
            days.clear()
            coLaunches.clear()
            standbySessions.clear()
            lastFreezeAtMs.clear()
            trimSessions = 0
            totalTrimFreedMb = 0L
            dirty = false
        }
        runCatching {
            if (systemDeltaFile.exists()) systemDeltaFile.delete()
        }
    }

    private fun buildStoreLocked(): TelemetryStore = TelemetryStore(
        days = days.mapValues { LinkedHashMap(it.value) },
        coLaunches = LinkedHashMap(coLaunches),
        standbySessions = ArrayList(standbySessions),
        trimSessions = trimSessions,
        totalTrimFreedMb = totalTrimFreedMb,
        updatedAtMs = System.currentTimeMillis()
    )

    private fun ingestLocked(saved: TelemetryStore) {
        saved.days.forEach { (dayKey, pkgMap) ->
            val bucket = days.getOrPut(dayKey) { linkedMapOf() }
            pkgMap.forEach { (pkg, stat) ->
                val prev = bucket[pkg]
                bucket[pkg] = if (prev == null) stat else prev.mergeWith(stat)
            }
        }
        saved.coLaunches.forEach { (k, v) ->
            if (v > 0) coLaunches[k] = (coLaunches[k] ?: 0) + v
        }
        standbySessions.addAll(saved.standbySessions)
        if (standbySessions.size > 25) {
            val trimmed = standbySessions.sortedByDescending { it.endMs }.take(25)
            standbySessions.clear()
            standbySessions.addAll(trimmed)
        }
        trimSessions += saved.trimSessions
        totalTrimFreedMb += saved.totalTrimFreedMb
    }

    private inline fun updateLocked(
        pkg: String,
        nowMs: Long,
        transform: (DailyAppTelemetry) -> DailyAppTelemetry
    ) {
        val dayKey = BehaviorInsightsEngine.dayKeyFor(nowMs)
        val bucket = days.getOrPut(dayKey) { linkedMapOf() }
        // Bound in-memory cardinality strictly to protect system_server RAM
        if (bucket.size >= 350 && pkg !in bucket) return
        val cur = bucket[pkg] ?: DailyAppTelemetry()
        bucket[pkg] = transform(cur)
        dirty = true
    }
}
