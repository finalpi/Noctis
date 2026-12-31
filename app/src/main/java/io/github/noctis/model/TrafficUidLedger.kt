package io.github.noctis.model

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

data class UidDayTraffic(
    var wifiRx: Long = 0L,
    var wifiTx: Long = 0L,
    var mobileRx: Long = 0L,
    var mobileTx: Long = 0L
) {
    val total: Long get() = wifiRx + wifiTx + mobileRx + mobileTx
}

/**
 * Pure, event-driven per-UID daily traffic ledger designed to restore accurate multi-day
 * per-application traffic attribution under transparent TUN/TPROXY proxies (e.g. mihomo / clash_for_magisk).
 *
 * Why needed:
 * Android's `NetworkStatsManager` persists only ConnectivityManager-registered physical interfaces
 * (`wlan0`, `rmnet_data*`) where outbound packets originate from proxy `uid=0`, discarding raw `utun`
 * per-UID counters on disk. Meanwhile, the kernel eBPF `mAppUidStatsMap` (`TrafficStats.getUidRxBytes`)
 * DOES track real per-UID bytes across `utun` for the current boot. Checkpointing those monotonically
 * increasing counters on screen-off / screen-on / network-switch / history-query persists accurate
 * per-app daily usage with zero background polling.
 */
class TrafficUidLedger(
    private val maxRetentionDays: Int = 32
) {
    var bootEpochSec: Long = 0L
        private set

    private val lastBaseline = HashMap<Int, Pair<Long, Long>>(96)
    private val days = linkedMapOf<String, HashMap<Int, UidDayTraffic>>()

    @Synchronized
    fun recordCheckpoint(
        nowMs: Long,
        currentBootEpochSec: Long,
        isWifi: Boolean,
        uidTotals: Map<Int, Pair<Long, Long>>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        val dayKey = formatLocalDay(nowMs, timeZone)
        val rebooted = bootEpochSec > 0L && currentBootEpochSec > 0L && abs(currentBootEpochSec - bootEpochSec) > 90L
        var dirty = false

        if (rebooted) {
            lastBaseline.clear()
            dirty = true
        }
        if (currentBootEpochSec > 0L && (bootEpochSec == 0L || rebooted)) {
            bootEpochSec = currentBootEpochSec
            dirty = true
        }

        val dayMap = days.getOrPut(dayKey) { HashMap(64) }
        for ((uid, pair) in uidTotals) {
            if (uid < 10_000) continue
            val curRx = pair.first.coerceAtLeast(0L)
            val curTx = pair.second.coerceAtLeast(0L)
            if (curRx == 0L && curTx == 0L) continue

            val prev = lastBaseline[uid]
            val deltaRx = if (prev == null || curRx < prev.first) curRx else (curRx - prev.first)
            val deltaTx = if (prev == null || curTx < prev.second) curTx else (curTx - prev.second)
            lastBaseline[uid] = curRx to curTx

            if (deltaRx > 0L || deltaTx > 0L) {
                val acc = dayMap.getOrPut(uid) { UidDayTraffic() }
                if (isWifi) {
                    acc.wifiRx += deltaRx
                    acc.wifiTx += deltaTx
                } else {
                    acc.mobileRx += deltaRx
                    acc.mobileTx += deltaTx
                }
                dirty = true
            }
        }

        if (pruneOldDays(nowMs, timeZone)) {
            dirty = true
        }
        return dirty
    }

    @Synchronized
    fun queryRange(
        startMs: Long,
        endMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Map<Int, UidDayTraffic> {
        if (endMs <= startMs || days.isEmpty()) return emptyMap()
        val targetKeys = collectDayKeysInRange(startMs, endMs, timeZone)
        val result = HashMap<Int, UidDayTraffic>(64)
        for (key in targetKeys) {
            val dayMap = days[key] ?: continue
            for ((uid, rec) in dayMap) {
                val acc = result.getOrPut(uid) { UidDayTraffic() }
                acc.wifiRx += rec.wifiRx
                acc.wifiTx += rec.wifiTx
                acc.mobileRx += rec.mobileRx
                acc.mobileTx += rec.mobileTx
            }
        }
        return result
    }

    @Synchronized
    fun encodeJson(): String {
        val root = JSONObject()
        root.put("v", 1)
        root.put("b", bootEpochSec)

        val blObj = JSONObject()
        for ((uid, pair) in lastBaseline) {
            blObj.put(uid.toString(), JSONArray().put(pair.first).put(pair.second))
        }
        root.put("bl", blObj)

        val daysObj = JSONObject()
        for ((dayKey, map) in days) {
            if (map.isEmpty()) continue
            val uidObj = JSONObject()
            for ((uid, rec) in map) {
                if (rec.total <= 0L) continue
                uidObj.put(
                    uid.toString(),
                    JSONArray().put(rec.wifiRx).put(rec.wifiTx).put(rec.mobileRx).put(rec.mobileTx)
                )
            }
            if (uidObj.length() > 0) {
                daysObj.put(dayKey, uidObj)
            }
        }
        root.put("d", daysObj)
        return root.toString()
    }

    @Synchronized
    fun loadFromJson(raw: String) {
        lastBaseline.clear()
        days.clear()
        bootEpochSec = 0L
        if (raw.isBlank()) return
        runCatching {
            val root = JSONObject(raw)
            bootEpochSec = root.optLong("b", 0L)

            val blObj = root.optJSONObject("bl")
            if (blObj != null) {
                val it = blObj.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    val uid = k.toIntOrNull() ?: continue
                    val arr = blObj.optJSONArray(k) ?: continue
                    if (arr.length() >= 2) {
                        lastBaseline[uid] = arr.optLong(0, 0L).coerceAtLeast(0L) to arr.optLong(1, 0L).coerceAtLeast(0L)
                    }
                }
            }

            val daysObj = root.optJSONObject("d")
            if (daysObj != null) {
                val dayKeys = daysObj.keys()
                while (dayKeys.hasNext()) {
                    val dayKey = dayKeys.next()
                    val uidObj = daysObj.optJSONObject(dayKey) ?: continue
                    val map = HashMap<Int, UidDayTraffic>(uidObj.length())
                    val uIt = uidObj.keys()
                    while (uIt.hasNext()) {
                        val uk = uIt.next()
                        val uid = uk.toIntOrNull() ?: continue
                        val arr = uidObj.optJSONArray(uk) ?: continue
                        if (arr.length() >= 4) {
                            map[uid] = UidDayTraffic(
                                wifiRx = arr.optLong(0, 0L).coerceAtLeast(0L),
                                wifiTx = arr.optLong(1, 0L).coerceAtLeast(0L),
                                mobileRx = arr.optLong(2, 0L).coerceAtLeast(0L),
                                mobileTx = arr.optLong(3, 0L).coerceAtLeast(0L)
                            )
                        }
                    }
                    if (map.isNotEmpty()) {
                        days[dayKey] = map
                    }
                }
            }
        }
    }

    private fun pruneOldDays(nowMs: Long, timeZone: TimeZone): Boolean {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = TrafficHistoryPolicy.startOfLocalDay(nowMs, timeZone)
            add(Calendar.DAY_OF_YEAR, -(maxRetentionDays - 1))
        }
        val cutoffKey = formatLocalDay(cal.timeInMillis, timeZone)
        var removed = false
        val iter = days.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.key < cutoffKey) {
                iter.remove()
                removed = true
            }
        }
        return removed
    }

    companion object {
        fun formatLocalDay(epochMs: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { this.timeZone = timeZone }
            return fmt.format(Date(epochMs))
        }

        fun collectDayKeysInRange(
            startMs: Long,
            endMs: Long,
            timeZone: TimeZone = TimeZone.getDefault()
        ): List<String> {
            if (endMs <= startMs) return emptyList()
            val out = mutableListOf<String>()
            val cal = Calendar.getInstance(timeZone).apply {
                timeInMillis = TrafficHistoryPolicy.startOfLocalDay(startMs, timeZone)
            }
            val lastInclusiveMs = (endMs - 1L).coerceAtLeast(startMs)
            val endDayStart = TrafficHistoryPolicy.startOfLocalDay(lastInclusiveMs, timeZone)
            var guard = 0
            while (cal.timeInMillis <= endDayStart && guard < 64) {
                out += formatLocalDay(cal.timeInMillis, timeZone)
                cal.add(Calendar.DAY_OF_YEAR, 1)
                guard++
            }
            return out
        }
    }
}
