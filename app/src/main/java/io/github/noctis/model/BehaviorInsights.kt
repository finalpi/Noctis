package io.github.noctis.model

import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.root.RecentUsageItem
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Strictly metadata-only per-app daily behavior counters.
 * NEVER stores notification text, clipboard, URLs, file names, or account data.
 */
data class DailyAppTelemetry(
    val launches: Int = 0,
    val foregroundSeconds: Long = 0L,
    val hourBuckets: IntArray = IntArray(24),
    val freezes: Int = 0,
    val unfreezes: Int = 0,
    val quickUnfreezes: Int = 0, // Unfrozen within 5 min after freeze -> friction signal
    val bgBlocked: Int = 0,
    val forceStops: Int = 0,
    val childCleans: Int = 0,
    val alarms: Int = 0,
    val peakPssMb: Int = 0,
    val lastSeenMs: Long = 0L
) {
    fun mergeWith(other: DailyAppTelemetry): DailyAppTelemetry {
        val mergedHours = IntArray(24) { i ->
            (hourBuckets.getOrElse(i) { 0 } + other.hourBuckets.getOrElse(i) { 0 }).coerceAtLeast(0)
        }
        return DailyAppTelemetry(
            launches = launches + other.launches,
            foregroundSeconds = foregroundSeconds + other.foregroundSeconds,
            hourBuckets = mergedHours,
            freezes = freezes + other.freezes,
            unfreezes = unfreezes + other.unfreezes,
            quickUnfreezes = quickUnfreezes + other.quickUnfreezes,
            bgBlocked = bgBlocked + other.bgBlocked,
            forceStops = forceStops + other.forceStops,
            childCleans = childCleans + other.childCleans,
            alarms = alarms + other.alarms,
            peakPssMb = maxOf(peakPssMb, other.peakPssMb),
            lastSeenMs = maxOf(lastSeenMs, other.lastSeenMs)
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DailyAppTelemetry) return false
        return launches == other.launches &&
            foregroundSeconds == other.foregroundSeconds &&
            hourBuckets.contentEquals(other.hourBuckets) &&
            freezes == other.freezes &&
            unfreezes == other.unfreezes &&
            quickUnfreezes == other.quickUnfreezes &&
            bgBlocked == other.bgBlocked &&
            forceStops == other.forceStops &&
            childCleans == other.childCleans &&
            alarms == other.alarms &&
            peakPssMb == other.peakPssMb &&
            lastSeenMs == other.lastSeenMs
    }

    override fun hashCode(): Int {
        var r = launches
        r = 31 * r + foregroundSeconds.hashCode()
        r = 31 * r + hourBuckets.contentHashCode()
        r = 31 * r + freezes
        r = 31 * r + unfreezes
        r = 31 * r + quickUnfreezes
        r = 31 * r + bgBlocked
        r = 31 * r + forceStops
        r = 31 * r + childCleans
        r = 31 * r + alarms
        r = 31 * r + peakPssMb
        r = 31 * r + lastSeenMs.hashCode()
        return r
    }
}

data class DrainOffender(
    val packageName: String,
    val wakelocks: Int = 0,
    val alarms: Int = 0,
    val bgWakes: Int = 0
) {
    val score: Int get() = wakelocks * 3 + alarms * 2 + bgWakes
}

data class StandbyDrainSession(
    val startMs: Long,
    val endMs: Long,
    val durationMinutes: Int,
    val startBatteryPct: Int,
    val endBatteryPct: Int,
    val drainPct: Int,
    val topOffenders: List<DrainOffender> = emptyList()
) {
    val drainPerHourPct: Float
        get() = if (durationMinutes > 0) (drainPct * 60f) / durationMinutes else 0f
}

/**
 * Rolling local behavior store persisted in Noctis private storage (0600, excluded from backups).
 */
data class TelemetryStore(
    val days: Map<String, Map<String, DailyAppTelemetry>> = emptyMap(), // yyyy-MM-dd -> pkg -> stats
    val coLaunches: Map<String, Int> = emptyMap(), // "pkgA->pkgB" -> count
    val standbySessions: List<StandbyDrainSession> = emptyList(),
    val trimSessions: Int = 0,
    val totalTrimFreedMb: Long = 0L,
    val updatedAtMs: Long = 0L
)

data class AppBehaviorProfile(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val isFrozen: Boolean,
    val isRunning: Boolean,
    val inSmartFreeze: Boolean,
    val inBgRestrict: Boolean,
    val inStandby: Boolean,
    val inResident: Boolean,
    val launches: Int,
    val activeDays: Int,
    val foregroundMinutes: Int,
    val daysSinceLastUse: Int, // -1 if unknown
    val peakHours: List<Int>,
    val freezes: Int,
    val unfreezes: Int,
    val quickUnfreezes: Int,
    val bgBlocked: Int,
    val forceStops: Int,
    val childCleans: Int,
    val alarms: Int = 0,
    val peakPssMb: Int,
    val insightLocked: Boolean = false,
    val tags: List<String>
)

data class CoLaunchPair(
    val fromPackage: String,
    val fromLabel: String,
    val toPackage: String,
    val toLabel: String,
    val count: Int,
    val alreadyLinked: Boolean
)

data class BehaviorInsightHint(
    val kind: String, // "UNFREEZE_FRICTION" | "FREEZE_CANDIDATE" | "BG_ACTIVE" | "DEPENDENCY_HINT"
    val packageName: String,
    val label: String,
    val summary: String,
    val suggestedAction: String,
    val secondaryPackage: String = ""
) {
    val hintKey: String get() = "$kind:$packageName${if (secondaryPackage.isNotBlank()) "->$secondaryPackage" else ""}"
}

data class BehaviorInsightsReport(
    val retentionDays: Int,
    val recordedDayCount: Int,
    val trackedAppCount: Int,
    val trimSessions: Int,
    val totalTrimFreedMb: Long,
    val profiles: List<AppBehaviorProfile>,
    val coLaunchPairs: List<CoLaunchPair>,
    val standbySessions: List<StandbyDrainSession>,
    val hints: List<BehaviorInsightHint>,
    val lockedPackages: Set<String> = emptySet(),
    val dismissedHintKeys: Set<String> = emptySet(),
    val generatedAtMs: Long
)

object BehaviorInsightsEngine {

    const val DEFAULT_RETENTION_DAYS = 30
    val RETENTION_PRESETS = listOf(7, 14, 30, 60, 90)
    private const val MAX_CO_LAUNCH_PAIRS = 60

    fun dayKeyFor(timeMs: Long, tz: TimeZone = TimeZone.getDefault()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = tz
        return fmt.format(Date(timeMs))
    }

    /**
     * Merges an incoming delta store into [current] and prunes all days older than [retentionDays].
     */
    fun mergeAndPrune(
        current: TelemetryStore,
        delta: TelemetryStore,
        retentionDays: Int,
        nowMs: Long = System.currentTimeMillis(),
        tz: TimeZone = TimeZone.getDefault()
    ): TelemetryStore {
        val safeDays = retentionDays.coerceIn(7, 180)
        val cal = Calendar.getInstance(tz).apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, -(safeDays - 1))
        }
        val cutoffKey = dayKeyFor(cal.timeInMillis, tz)

        val mergedDays = linkedMapOf<String, MutableMap<String, DailyAppTelemetry>>()
        fun ingest(src: Map<String, Map<String, DailyAppTelemetry>>) {
            src.forEach { (dayKey, pkgMap) ->
                if (dayKey < cutoffKey) return@forEach
                val bucket = mergedDays.getOrPut(dayKey) { linkedMapOf() }
                pkgMap.forEach { (pkg, stat) ->
                    if (pkg.isBlank() || PolicyEngine.isProtectedCorePackage(pkg)) return@forEach
                    val prev = bucket[pkg]
                    bucket[pkg] = if (prev == null) stat else prev.mergeWith(stat)
                }
            }
        }
        ingest(current.days)
        ingest(delta.days)

        val mergedCo = linkedMapOf<String, Int>()
        current.coLaunches.forEach { (k, v) -> if (v > 0) mergedCo[k] = v }
        delta.coLaunches.forEach { (k, v) -> if (v > 0) mergedCo[k] = (mergedCo[k] ?: 0) + v }
        val trimmedCo = mergedCo.entries
            .sortedByDescending { it.value }
            .take(MAX_CO_LAUNCH_PAIRS)
            .associate { it.key to it.value }

        val cutoffMs = cal.timeInMillis
        val mergedSessions = (current.standbySessions + delta.standbySessions)
            .filter { it.endMs >= cutoffMs }
            .distinctBy { it.startMs to it.endMs }
            .sortedByDescending { it.endMs }
            .take(30)

        return TelemetryStore(
            days = mergedDays.entries.sortedBy { it.key }.associate { it.key to it.value },
            coLaunches = trimmedCo,
            standbySessions = mergedSessions,
            trimSessions = current.trimSessions + delta.trimSessions,
            totalTrimFreedMb = current.totalTrimFreedMb + delta.totalTrimFreedMb,
            updatedAtMs = nowMs
        )
    }

    /**
     * Rolls up the retained daily buckets + Android local UsageStats into per-app behavior profiles
     * and structured AI-ready hints.
     */
    fun buildReport(
        store: TelemetryStore,
        config: NoctisConfig,
        apps: List<ManagedAppInfo>,
        recentUsage: List<RecentUsageItem> = emptyList(),
        retentionDays: Int = config.telemetryRetentionDays,
        nowMs: Long = System.currentTimeMillis()
    ): BehaviorInsightsReport {
        val safeDays = retentionDays.coerceIn(7, 180)
        val appByPkg = apps.associateBy { it.userPkg.packageName }
        val usageByPkg = recentUsage.associateBy { it.packageName }

        // Roll up per package across all retained days
        class Acc {
            var launches = 0
            var activeDays = 0
            var fgSec = 0L
            val hours = IntArray(24)
            var freezes = 0
            var unfreezes = 0
            var quickUnfreezes = 0
            var bgBlocked = 0
            var forceStops = 0
            var childCleans = 0
            var alarms = 0
            var peakPssMb = 0
            var lastSeenMs = 0L
        }

        val accMap = linkedMapOf<String, Acc>()
        store.days.values.forEach { pkgMap ->
            pkgMap.forEach { (pkg, d) ->
                val a = accMap.getOrPut(pkg) { Acc() }
                a.launches += d.launches
                if (d.launches > 0 || d.foregroundSeconds > 0L) a.activeDays++
                a.fgSec += d.foregroundSeconds
                for (h in 0 until 24) a.hours[h] += d.hourBuckets.getOrElse(h) { 0 }
                a.freezes += d.freezes
                a.unfreezes += d.unfreezes
                a.quickUnfreezes += d.quickUnfreezes
                a.bgBlocked += d.bgBlocked
                a.forceStops += d.forceStops
                a.childCleans += d.childCleans
                a.alarms += d.alarms
                if (d.peakPssMb > a.peakPssMb) a.peakPssMb = d.peakPssMb
                if (d.lastSeenMs > a.lastSeenMs) a.lastSeenMs = d.lastSeenMs
            }
        }
        // Also seed third-party apps known from UsageStats so Day 1 already has useful context
        recentUsage.forEach { u ->
            if (PolicyEngine.isProtectedCorePackage(u.packageName)) return@forEach
            val a = accMap.getOrPut(u.packageName) { Acc() }
            if (u.lastUsedMs > a.lastSeenMs) a.lastSeenMs = u.lastUsedMs
        }

        val freezePkgs = config.smartFreezePkgs.map { it.packageName }.toSet()
        val bgPkgs = config.bgRestrictPkgs.map { it.packageName }.toSet()
        val standbyPkgs = config.smartStandbyPkgs.map { it.packageName }.toSet()
        val residentPkgs = config.residentPkgs.map { it.packageName }.toSet()

        val profiles = accMap.entries.mapNotNull { (pkg, a) ->
            if (PolicyEngine.isProtectedCorePackage(pkg)) return@mapNotNull null
            val app = appByPkg[pkg]
            val usage = usageByPkg[pkg]
            val label = app?.label ?: usage?.label ?: pkg.substringAfterLast('.')
            val lastMs = maxOf(a.lastSeenMs, usage?.lastUsedMs ?: 0L)
            val daysSinceLast = if (lastMs > 0L && nowMs >= lastMs) {
                ((nowMs - lastMs) / 86_400_000L).toInt()
            } else -1
            val peakHours = a.hours.indices
                .filter { a.hours[it] > 0 }
                .sortedByDescending { a.hours[it] }
                .take(3)
            val fgMin = (a.fgSec / 60L).toInt()
            val inFreeze = pkg in freezePkgs
            val inBg = pkg in bgPkgs
            val inStandby = pkg in standbyPkgs
            val inResident = pkg in residentPkgs

            val tags = buildList {
                if (a.quickUnfreezes >= 3) add("疑似误冻摩擦")
                if (a.launches >= 15 || a.activeDays >= 5) add("高频主力")
                if (daysSinceLast >= 10 && a.launches <= 1) add("长期闲置")
                if (a.bgBlocked >= 10 || a.childCleans >= 3) add("后台活跃")
                if (a.peakPssMb >= 250) add("高内存")
            }

            AppBehaviorProfile(
                packageName = pkg,
                label = label,
                isSystem = app?.isSystem ?: false,
                isFrozen = app?.isFrozen ?: false,
                isRunning = app?.isRunning ?: false,
                inSmartFreeze = inFreeze,
                inBgRestrict = inBg,
                inStandby = inStandby,
                inResident = inResident,
                launches = a.launches,
                activeDays = a.activeDays,
                foregroundMinutes = fgMin,
                daysSinceLastUse = daysSinceLast,
                peakHours = peakHours,
                freezes = a.freezes,
                unfreezes = a.unfreezes,
                quickUnfreezes = a.quickUnfreezes,
                bgBlocked = a.bgBlocked,
                forceStops = a.forceStops,
                childCleans = a.childCleans,
                alarms = a.alarms,
                peakPssMb = a.peakPssMb,
                insightLocked = pkg in config.insightLockedPkgs,
                tags = tags
            )
        }.sortedWith(
            compareByDescending<AppBehaviorProfile> { it.quickUnfreezes * 10 + it.bgBlocked + it.launches }
                .thenByDescending { it.peakPssMb }
        )

        // Co-launch dependency pairs
        val configuredDeps = config.freezeDependencies.entries
            .flatMap { (m, deps) -> deps.map { d -> "${m.packageName}->${d.packageName}" } }
            .toSet()
        val coPairs = store.coLaunches.entries
            .filter { it.value >= 2 }
            .mapNotNull { (key, count) ->
                val parts = key.split("->", limit = 2)
                if (parts.size != 2) return@mapNotNull null
                val from = parts[0]
                val to = parts[1]
                if (from == to || PolicyEngine.isProtectedCorePackage(from) || PolicyEngine.isProtectedCorePackage(to)) {
                    return@mapNotNull null
                }
                CoLaunchPair(
                    fromPackage = from,
                    fromLabel = appByPkg[from]?.label ?: from.substringAfterLast('.'),
                    toPackage = to,
                    toLabel = appByPkg[to]?.label ?: to.substringAfterLast('.'),
                    count = count,
                    alreadyLinked = key in configuredDeps
                )
            }
            .sortedByDescending { it.count }
            .take(15)

        // High-confidence structured hints (respecting user-locked apps & dismissed hints)
        val locked = config.insightLockedPkgs
        val dismissed = config.insightDismissedKeys
        val hints = mutableListOf<BehaviorInsightHint>()
        fun addHintIfAllowed(hint: BehaviorInsightHint) {
            if (hint.packageName in locked) return
            if (hint.secondaryPackage.isNotBlank() && hint.secondaryPackage in locked) return
            if (hint.hintKey in dismissed) return
            hints += hint
        }
        profiles.filter { it.inSmartFreeze && it.quickUnfreezes >= 3 && it.packageName !in locked }.take(6).forEach { p ->
            addHintIfAllowed(
                BehaviorInsightHint(
                    kind = "UNFREEZE_FRICTION",
                    packageName = p.packageName,
                    label = p.label,
                    summary = "冻结后 5 分钟内被快速唤醒 ${p.quickUnfreezes} 次（共解冻 ${p.unfreezes} 次）",
                    suggestedAction = "建议移出智能冻结，改用「乖巧休眠」以减少等待与打断"
                )
            )
        }
        profiles.filter {
            !it.isSystem && !it.inSmartFreeze && !it.inResident && it.packageName !in locked &&
                ((it.daysSinceLastUse >= 7 && it.launches <= 1 && (it.bgBlocked >= 5 || it.peakPssMb >= 150 || it.isRunning)) ||
                    (it.launches <= 2 && it.bgBlocked >= 15))
        }.take(8).forEach { p ->
            val reason = buildString {
                if (p.daysSinceLastUse >= 7) append("已 ${p.daysSinceLastUse} 天未使用") else append("近期仅启动 ${p.launches} 次")
                if (p.bgBlocked > 0) append("，后台拦截 ${p.bgBlocked} 次")
                if (p.peakPssMb > 0) append("，峰值内存 ${p.peakPssMb} MB")
            }
            addHintIfAllowed(
                BehaviorInsightHint(
                    kind = "FREEZE_CANDIDATE",
                    packageName = p.packageName,
                    label = p.label,
                    summary = reason,
                    suggestedAction = "建议加入「智能冻结（挂起）」或「后台运行限制」"
                )
            )
        }
        profiles.filter { !it.isSystem && !it.inBgRestrict && !it.inResident && it.packageName !in locked && (it.bgBlocked >= 10 || it.alarms >= 15) }.take(5).forEach { p ->
            addHintIfAllowed(
                BehaviorInsightHint(
                    kind = "BG_ACTIVE",
                    packageName = p.packageName,
                    label = p.label,
                    summary = buildString {
                        append("周期内后台活跃（拦自启 ${p.bgBlocked}")
                        if (p.alarms > 0) append("，定时唤醒 ${p.alarms}")
                        if (p.childCleans > 0) append("，子进程清理 ${p.childCleans}")
                        append("）")
                    },
                    suggestedAction = "建议加入「息屏强停」与「后台启动拦截」"
                )
            )
        }
        coPairs.filter { !it.alreadyLinked && it.count >= 3 }.take(5).forEach { pair ->
            addHintIfAllowed(
                BehaviorInsightHint(
                    kind = "DEPENDENCY_HINT",
                    packageName = pair.fromPackage,
                    label = "${pair.fromLabel} → ${pair.toLabel}",
                    summary = "打开「${pair.fromLabel}」后频繁联动触发「${pair.toLabel}」（${pair.count} 次）",
                    suggestedAction = "一键在冻结依赖中关联 ${pair.fromLabel} → ${pair.toLabel}",
                    secondaryPackage = pair.toPackage
                )
            )
        }

        return BehaviorInsightsReport(
            retentionDays = safeDays,
            recordedDayCount = store.days.size,
            trackedAppCount = profiles.size,
            trimSessions = store.trimSessions,
            totalTrimFreedMb = store.totalTrimFreedMb,
            profiles = profiles,
            coLaunchPairs = coPairs,
            standbySessions = store.standbySessions,
            hints = hints,
            lockedPackages = locked,
            dismissedHintKeys = dismissed,
            generatedAtMs = nowMs
        )
    }

    fun encodeStore(store: TelemetryStore): String {
        val root = JSONObject()
        root.put("schema", 1)
        root.put("trimSessions", store.trimSessions)
        root.put("totalTrimFreedMb", store.totalTrimFreedMb)
        root.put("updatedAtMs", store.updatedAtMs)

        val daysObj = JSONObject()
        store.days.forEach { (dayKey, pkgMap) ->
            val pObj = JSONObject()
            pkgMap.forEach { (pkg, stat) ->
                val s = JSONObject().apply {
                    if (stat.launches != 0) put("l", stat.launches)
                    if (stat.foregroundSeconds != 0L) put("fg", stat.foregroundSeconds)
                    if (stat.freezes != 0) put("fr", stat.freezes)
                    if (stat.unfreezes != 0) put("uf", stat.unfreezes)
                    if (stat.quickUnfreezes != 0) put("quf", stat.quickUnfreezes)
                    if (stat.bgBlocked != 0) put("blk", stat.bgBlocked)
                    if (stat.forceStops != 0) put("fs", stat.forceStops)
                    if (stat.childCleans != 0) put("cc", stat.childCleans)
                    if (stat.alarms != 0) put("al", stat.alarms)
                    if (stat.peakPssMb != 0) put("pss", stat.peakPssMb)
                    if (stat.lastSeenMs != 0L) put("ls", stat.lastSeenMs)
                    if (stat.hourBuckets.any { it > 0 }) {
                        val hObj = JSONObject()
                        for (h in 0 until 24) {
                            if (stat.hourBuckets[h] > 0) hObj.put(h.toString(), stat.hourBuckets[h])
                        }
                        put("h", hObj)
                    }
                }
                if (s.length() > 0) pObj.put(pkg, s)
            }
            if (pObj.length() > 0) daysObj.put(dayKey, pObj)
        }
        root.put("days", daysObj)

        val coObj = JSONObject()
        store.coLaunches.forEach { (k, v) -> if (v > 0) coObj.put(k, v) }
        root.put("coLaunches", coObj)

        val sessArr = JSONArray()
        store.standbySessions.forEach { sess ->
            val offArr = JSONArray()
            sess.topOffenders.forEach { o ->
                offArr.put(
                    JSONObject()
                        .put("pkg", o.packageName)
                        .put("wl", o.wakelocks)
                        .put("al", o.alarms)
                        .put("bg", o.bgWakes)
                )
            }
            sessArr.put(
                JSONObject()
                    .put("s", sess.startMs)
                    .put("e", sess.endMs)
                    .put("m", sess.durationMinutes)
                    .put("sb", sess.startBatteryPct)
                    .put("eb", sess.endBatteryPct)
                    .put("d", sess.drainPct)
                    .put("o", offArr)
            )
        }
        root.put("standbySessions", sessArr)
        return root.toString()
    }

    fun decodeStore(raw: String): TelemetryStore {
        if (raw.isBlank()) return TelemetryStore()
        return runCatching {
            val root = JSONObject(raw)
            val days = linkedMapOf<String, Map<String, DailyAppTelemetry>>()
            root.optJSONObject("days")?.let { daysObj ->
                val dk = daysObj.keys()
                while (dk.hasNext()) {
                    val dayKey = dk.next()
                    val pObj = daysObj.optJSONObject(dayKey) ?: continue
                    val pkgMap = linkedMapOf<String, DailyAppTelemetry>()
                    val pk = pObj.keys()
                    while (pk.hasNext()) {
                        val pkg = pk.next()
                        val s = pObj.optJSONObject(pkg) ?: continue
                        val hours = IntArray(24)
                        s.optJSONObject("h")?.let { hObj ->
                            val hk = hObj.keys()
                            while (hk.hasNext()) {
                                val hStr = hk.next()
                                val idx = hStr.toIntOrNull()
                                if (idx != null && idx in 0..23) hours[idx] = hObj.optInt(hStr, 0)
                            }
                        }
                        pkgMap[pkg] = DailyAppTelemetry(
                            launches = s.optInt("l", 0),
                            foregroundSeconds = s.optLong("fg", 0L),
                            hourBuckets = hours,
                            freezes = s.optInt("fr", 0),
                            unfreezes = s.optInt("uf", 0),
                            quickUnfreezes = s.optInt("quf", 0),
                            bgBlocked = s.optInt("blk", 0),
                            forceStops = s.optInt("fs", 0),
                            childCleans = s.optInt("cc", 0),
                            alarms = s.optInt("al", 0),
                            peakPssMb = s.optInt("pss", 0),
                            lastSeenMs = s.optLong("ls", 0L)
                        )
                    }
                    if (pkgMap.isNotEmpty()) days[dayKey] = pkgMap
                }
            }
            val co = linkedMapOf<String, Int>()
            root.optJSONObject("coLaunches")?.let { coObj ->
                val ck = coObj.keys()
                while (ck.hasNext()) {
                    val k = ck.next()
                    val v = coObj.optInt(k, 0)
                    if (v > 0) co[k] = v
                }
            }
            val sessions = mutableListOf<StandbyDrainSession>()
            root.optJSONArray("standbySessions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val offs = mutableListOf<DrainOffender>()
                    o.optJSONArray("o")?.let { oa ->
                        for (j in 0 until oa.length()) {
                            val item = oa.optJSONObject(j) ?: continue
                            val p = item.optString("pkg")
                            if (p.isNotBlank()) {
                                offs += DrainOffender(
                                    packageName = p,
                                    wakelocks = item.optInt("wl", 0),
                                    alarms = item.optInt("al", 0),
                                    bgWakes = item.optInt("bg", 0)
                                )
                            }
                        }
                    }
                    sessions += StandbyDrainSession(
                        startMs = o.optLong("s", 0L),
                        endMs = o.optLong("e", 0L),
                        durationMinutes = o.optInt("m", 0),
                        startBatteryPct = o.optInt("sb", 0),
                        endBatteryPct = o.optInt("eb", 0),
                        drainPct = o.optInt("d", 0),
                        topOffenders = offs
                    )
                }
            }
            TelemetryStore(
                days = days,
                coLaunches = co,
                standbySessions = sessions,
                trimSessions = root.optInt("trimSessions", 0),
                totalTrimFreedMb = root.optLong("totalTrimFreedMb", 0L),
                updatedAtMs = root.optLong("updatedAtMs", 0L)
            )
        }.getOrDefault(TelemetryStore())
    }

    fun encodeReportJson(
        report: BehaviorInsightsReport,
        recordingEnabled: Boolean,
        storageBytes: Long,
        maxApps: Int = 120
    ): JSONObject = JSONObject().apply {
        put("ok", true)
        put("privacyGuarantee", "local_only_metadata_no_content_excluded_from_backup")
        put("recordingEnabled", recordingEnabled)
        put("retentionDays", report.retentionDays)
        put("recordedDayCount", report.recordedDayCount)
        put("trackedAppCount", report.trackedAppCount)
        put("storageKb", (storageBytes / 1024L).toInt())
        put("trimSessions", report.trimSessions)
        put("totalTrimFreedMb", report.totalTrimFreedMb)
        put("generatedAtMs", report.generatedAtMs)

        put("lockedPackages", JSONArray(report.lockedPackages.sorted()))
        put("dismissedHintKeys", JSONArray(report.dismissedHintKeys.sorted()))

        val drainArr = JSONArray()
        report.standbySessions.forEach { sess ->
            val offArr = JSONArray()
            sess.topOffenders.forEach { o ->
                offArr.put(
                    JSONObject()
                        .put("packageName", o.packageName)
                        .put("wakelocks", o.wakelocks)
                        .put("alarms", o.alarms)
                        .put("bgWakes", o.bgWakes)
                )
            }
            drainArr.put(
                JSONObject()
                    .put("startMs", sess.startMs)
                    .put("endMs", sess.endMs)
                    .put("durationMinutes", sess.durationMinutes)
                    .put("startBatteryPct", sess.startBatteryPct)
                    .put("endBatteryPct", sess.endBatteryPct)
                    .put("drainPct", sess.drainPct)
                    .put("drainPerHourPct", String.format(Locale.US, "%.2f", sess.drainPerHourPct).toDouble())
                    .put("topOffenders", offArr)
            )
        }
        put("standbyDrainSessions", drainArr)

        val hintsArr = JSONArray()
        report.hints.forEach { h ->
            hintsArr.put(
                JSONObject()
                    .put("kind", h.kind)
                    .put("packageName", h.packageName)
                    .put("secondaryPackage", h.secondaryPackage)
                    .put("label", h.label)
                    .put("summary", h.summary)
                    .put("suggestedAction", h.suggestedAction)
            )
        }
        put("aiHints", hintsArr)

        val coArr = JSONArray()
        report.coLaunchPairs.forEach { c ->
            coArr.put(
                JSONObject()
                    .put("fromPackage", c.fromPackage)
                    .put("fromLabel", c.fromLabel)
                    .put("toPackage", c.toPackage)
                    .put("toLabel", c.toLabel)
                    .put("count", c.count)
                    .put("alreadyLinked", c.alreadyLinked)
            )
        }
        put("coLaunchPairs", coArr)

        val appsArr = JSONArray()
        report.profiles.take(maxApps.coerceIn(10, 400)).forEach { p ->
            appsArr.put(
                JSONObject().apply {
                    put("packageName", p.packageName)
                    put("label", p.label)
                    put("isSystem", p.isSystem)
                    put("isFrozen", p.isFrozen)
                    put("isRunning", p.isRunning)
                    put("inSmartFreeze", p.inSmartFreeze)
                    put("inBgRestrict", p.inBgRestrict)
                    put("inStandby", p.inStandby)
                    put("inResident", p.inResident)
                    put("launches", p.launches)
                    put("activeDays", p.activeDays)
                    put("foregroundMinutes", p.foregroundMinutes)
                    put("daysSinceLastUse", p.daysSinceLastUse)
                    put("peakHours", JSONArray(p.peakHours))
                    put("freezes", p.freezes)
                    put("unfreezes", p.unfreezes)
                    put("quickUnfreezes", p.quickUnfreezes)
                    put("bgBlocked", p.bgBlocked)
                    put("forceStops", p.forceStops)
                    put("childCleans", p.childCleans)
                    put("alarms", p.alarms)
                    put("peakPssMb", p.peakPssMb)
                    put("insightLocked", p.insightLocked)
                    put("tags", JSONArray(p.tags))
                }
            )
        }
        put("apps", appsArr)
    }
}
