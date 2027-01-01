package io.github.noctis.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class TrafficOverlayStyle {
    CAPSULE,
    STATUS_BAR;

    companion object {
        fun fromName(raw: String?): TrafficOverlayStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CAPSULE
    }
}

enum class TrafficOverlayLayout {
    DUAL_LINE,
    SINGLE_BOTH,
    SINGLE_DOWN;

    companion object {
        fun fromName(raw: String?): TrafficOverlayLayout =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DUAL_LINE
    }
}

/**
 * Insertion slot when embedded natively inside SystemUI's status bar layout (auto-reflow, zero overlap).
 */
enum class TrafficStatusBarSlot {
    LEFT_OF_ICONS,
    RIGHT_OF_CLOCK,
    LEFT_OF_CLOCK;

    companion object {
        fun fromName(raw: String?): TrafficStatusBarSlot =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LEFT_OF_ICONS
    }
}

enum class TrafficFontStyle(val label: String) {
    CONDENSED_BOLD("紧凑粗体"),
    NORMAL("标准体"),
    MONOSPACE("等宽体");

    companion object {
        fun fromName(raw: String?): TrafficFontStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CONDENSED_BOLD
    }
}

/**
 * Configuration for Noctis traffic speed display:
 * - In STATUS_BAR style with SystemUI scope enabled: embeds natively into status bar with auto-reflow
 * - Otherwise (or in CAPSULE style): renders via system_server native overlay with DisplayCutout alignment
 */
data class TrafficOverlayConfig(
    val enabled: Boolean = false,
    val style: TrafficOverlayStyle = TrafficOverlayStyle.STATUS_BAR,
    val layout: TrafficOverlayLayout = TrafficOverlayLayout.DUAL_LINE,
    val statusBarSlot: TrafficStatusBarSlot = TrafficStatusBarSlot.LEFT_OF_ICONS,
    val touchThrough: Boolean = false,
    val showTopApp: Boolean = false,
    val hideWhenIdle: Boolean = false,
    val hideThresholdKBps: Int = 0, // 0 = always show; >0 = auto-hide when total speed < N KB/s for 3s
    val hideInLandscape: Boolean = true,
    val snapToEdge: Boolean = false,
    val autoStatusBarColor: Boolean = true,
    val fontStyle: TrafficFontStyle = TrafficFontStyle.CONDENSED_BOLD,
    val fontSizeSp: Int = 10,
    val opacityPercent: Int = 90,
    val refreshIntervalMs: Int = 1000,
    val posXDp: Int = 72,
    val posYDp: Int = 10
) {
    val effectiveHideThresholdBytes: Long
        get() {
            val kb = if (hideThresholdKBps > 0) hideThresholdKBps else if (hideWhenIdle) 1 else 0
            return kb.toLong() * 1024L
        }
}

data class AppTrafficItem(
    val uid: Int,
    val userId: Int,
    val packageName: String,
    val label: String,
    val rxBytesPerSec: Long,
    val txBytesPerSec: Long,
    val sessionRxBytes: Long,
    val sessionTxBytes: Long
) {
    val totalBytesPerSec: Long get() = rxBytesPerSec + txBytesPerSec
    val sessionTotalBytes: Long get() = sessionRxBytes + sessionTxBytes
}

data class TrafficSnapshot(
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L,
    val todayRxBytes: Long = 0L,
    val todayTxBytes: Long = 0L,
    val networkType: String = "NONE",
    val overlayAttached: Boolean = false,
    val overlayWindowType: Int = 0,
    val overlayError: String = "",
    val systemUiNativeActive: Boolean = false,
    val statusBarHeightDp: Int = 0,
    val cutoutLeftDp: Int = 0,
    val cutoutRightDp: Int = 0,
    val livePosXDp: Int = -1,
    val livePosYDp: Int = -1,
    val isLightStatusBar: Boolean = false,
    val topApps: List<AppTrafficItem> = emptyList()
) {
    val totalBytesPerSec: Long get() = rxBytesPerSec + txBytesPerSec
    val todayTotalBytes: Long get() = todayRxBytes + todayTxBytes
}

/**
 * Pure formatting, rate-calculation, and /proc/net/dev deduplication helpers
 * shared between system_server and app UI (100% JVM unit-testable).
 */
object TrafficStatsFormatter {

    private val EXCLUDED_IFACE_PREFIXES = listOf(
        "lo", "dummy", "ifb", "tun", "utun", "tap", "gre", "sit",
        "ip6", "ip_vti", "erspan", "v4-", "rmnet_ipa", "r_rmnet",
        "p2p", "wifi-aware", "awdl", "clat", "bond", "bridge"
    )

    private val INCLUDED_IFACE_PREFIXES = listOf(
        "wlan", "eth", "rmnet_data", "rmnet0", "rmnet1", "rmnet2", "rmnet3",
        "ccmni", "wwan", "usb", "rndis", "seth_lte"
    )

    /**
     * Prevents double-counting on Android devices where both hardware aggregate interfaces
     * (e.g. `rmnet_ipa0`), VPN tunnels (`utun`/`tun0`), and real physical sub-interfaces coexist.
     */
    fun isCountablePhysicalInterface(rawName: String): Boolean {
        val name = rawName.trim().lowercase(Locale.ROOT)
        if (name.isEmpty()) return false
        if (EXCLUDED_IFACE_PREFIXES.any { name == it || name.startsWith(it) }) return false
        return INCLUDED_IFACE_PREFIXES.any { name.startsWith(it) }
    }

    /**
     * Parses `/proc/net/dev` and sums only deduplicated physical interfaces as `(rxBytes, txBytes)`.
     */
    fun parseProcNetDev(raw: String): Pair<Long, Long> {
        var totalRx = 0L
        var totalTx = 0L
        for (line in raw.lineSequence()) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val iface = line.substring(0, colon).trim()
            if (!isCountablePhysicalInterface(iface)) continue
            val cols = line.substring(colon + 1).trim().split(Regex("\\s+"))
            if (cols.size < 9) continue
            val rx = cols[0].toLongOrNull() ?: 0L
            val tx = cols[8].toLongOrNull() ?: 0L
            if (rx >= 0L) totalRx += rx
            if (tx >= 0L) totalTx += tx
        }
        return totalRx to totalTx
    }

    /**
     * Computes bytes/sec safely, filtering out interface counter resets and post-sleep time gaps.
     */
    fun computeSafeRate(prevBytes: Long, currBytes: Long, deltaMs: Long): Long {
        if (prevBytes < 0L || currBytes < 0L) return 0L
        if (deltaMs < 200L || deltaMs > 15_000L) return 0L
        val deltaBytes = currBytes - prevBytes
        if (deltaBytes <= 0L) return 0L
        return (deltaBytes * 1000L) / deltaMs
    }

    fun formatSpeed(bytesPerSec: Long, compact: Boolean = false): String {
        val bps = bytesPerSec.coerceAtLeast(0L)
        return when {
            bps < 1024L -> if (compact) "${bps}B" else "${bps} B/s"
            bps < 100L * 1024L -> {
                val kb = bps / 1024.0
                if (compact) String.format(Locale.US, "%.1fK", kb)
                else String.format(Locale.US, "%.1f KB/s", kb)
            }
            bps < 1024L * 1024L -> {
                val kb = bps / 1024L
                if (compact) "${kb}K" else "$kb KB/s"
            }
            bps < 100L * 1024L * 1024L -> {
                val mb = bps / (1024.0 * 1024.0)
                if (compact) String.format(Locale.US, "%.1fM", mb)
                else String.format(Locale.US, "%.1f MB/s", mb)
            }
            else -> {
                val mb = bps / (1024L * 1024L)
                if (compact) "${mb}M" else "$mb MB/s"
            }
        }
    }

    fun formatBytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b < 1024L -> "$b B"
            b < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", b / 1024.0)
            b < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024.0 * 1024.0))
        }
    }

    /**
     * Computes cutout-aware `(xDp, yDp)` coordinates for the fallback system_server status-bar overlay
     * so it avoids top camera punch-holes and aligns vertically with the real status bar center.
     */
    fun computeSmartCutoutPosition(
        screenWidthDp: Int,
        statusBarHeightDp: Int,
        cutoutLeftDp: Int,
        cutoutRightDp: Int,
        alignRightSide: Boolean,
        estimatedWidthDp: Int = 36,
        estimatedHeightDp: Int = 21
    ): Pair<Int, Int> {
        val safeW = screenWidthDp.coerceAtLeast(320)
        val safeSbH = statusBarHeightDp.coerceIn(24, 68)
        val centerY = ((safeSbH - estimatedHeightDp) / 2).coerceIn(4, (safeSbH - 12).coerceAtLeast(4))
        val hasCutout = cutoutRightDp > cutoutLeftDp && cutoutRightDp <= safeW

        val x = if (hasCutout) {
            val cutoutCenter = (cutoutLeftDp + cutoutRightDp) / 2f
            val isCenterCutout = cutoutCenter in (safeW * 0.34f)..(safeW * 0.66f)
            val isLeftCutout = cutoutCenter < safeW * 0.34f
            when {
                isCenterCutout && alignRightSide -> (cutoutRightDp + 6).coerceAtMost(safeW - estimatedWidthDp - 8)
                isCenterCutout && !alignRightSide -> (cutoutLeftDp - estimatedWidthDp - 6).coerceAtLeast(56)
                isLeftCutout && !alignRightSide -> (cutoutRightDp + 8).coerceAtMost(safeW - estimatedWidthDp - 8)
                alignRightSide -> (safeW - 196).coerceAtLeast(160)
                else -> 70
            }
        } else {
            if (alignRightSide) (safeW - 196).coerceAtLeast(160) else 70
        }
        return x.coerceIn(0, (safeW - estimatedWidthDp).coerceAtLeast(0)) to centerY
    }
}

/**
 * Pure layout & visibility policy shared by both SystemUiTrafficHook and TrafficOverlayController
 * to guarantee zero vertical clipping in 2-line status bar mode and instant hiding whenever
 * the system status bar is hidden (fullscreen/immersive video, games, etc.).
 */
object TrafficLayoutPolicy {

    /**
     * Computes a deterministic dp font size (immune to Android fontScale bloat inside fixed-height status bars)
     * that fits comfortably inside [parentHeightPx] without clipping the 2nd line.
     */
    fun computeEffectiveFontSizeDp(
        configuredSizeSp: Int,
        layout: TrafficOverlayLayout,
        parentHeightPx: Int,
        density: Float
    ): Float {
        val safeDensity = density.coerceAtLeast(1f)
        val parentDp = if (parentHeightPx > 0) parentHeightPx / safeDensity else 0f
        return when (layout) {
            TrafficOverlayLayout.DUAL_LINE -> {
                // Default 10 -> 7.8dp per line (~49px total at 480dpi inside 66px system_icons)
                val targetDp = (configuredSizeSp.coerceIn(7, 16) * 0.78f).coerceIn(5.8f, 9.0f)
                if (parentDp > 0f) {
                    val maxFitDp = ((parentDp - 2.0f) / 2.25f).coerceIn(5.2f, 9.2f)
                    minOf(targetDp, maxFitDp)
                } else {
                    targetDp
                }
            }
            TrafficOverlayLayout.SINGLE_BOTH,
            TrafficOverlayLayout.SINGLE_DOWN -> {
                val targetDp = configuredSizeSp.coerceIn(7, 15).toFloat()
                if (parentDp > 0f) {
                    val maxFitDp = (parentDp * 0.72f).coerceIn(7.0f, 15.0f)
                    minOf(targetDp, maxFitDp)
                } else {
                    targetDp
                }
            }
        }
    }

    fun lineSpacingMultiplierFor(layout: TrafficOverlayLayout): Float =
        if (layout == TrafficOverlayLayout.DUAL_LINE) 0.82f else 1.0f

    fun shouldHideTrafficView(
        enabled: Boolean,
        screenInteractive: Boolean,
        statusBarHidden: Boolean,
        hideInLandscape: Boolean,
        isLandscape: Boolean,
        hideIdle: Boolean
    ): Boolean {
        if (!enabled || !screenInteractive) return true
        if (statusBarHidden) return true
        if (hideInLandscape && isLandscape) return true
        if (hideIdle) return true
        return false
    }

    /**
     * Determines whether native SystemUI traffic rendering should still own STATUS_BAR mode.
     * While the screen is off, SystemUI pauses its tick loop; granting a short grace window right
     * after screen-on prevents the system_server fallback overlay from flashing on top of the
     * native StatusBar view before SystemUI's wake heartbeat arrives.
     */
    fun isSystemUiHeartbeatValid(
        attached: Boolean,
        lastHeartbeatMs: Long,
        nowMs: Long,
        screenOnAtMs: Long,
        timeoutMs: Long = 15_000L,
        wakeGraceMs: Long = 5_000L
    ): Boolean {
        if (!attached || lastHeartbeatMs <= 0L) return false
        if (nowMs - lastHeartbeatMs < timeoutMs) return true
        if (screenOnAtMs > 0L && nowMs >= screenOnAtMs && nowMs - screenOnAtMs < wakeGraceMs) {
            return true
        }
        return false
    }
}

enum class TrafficHistoryRange(val label: String, val days: Int) {
    TODAY("今日", 1),
    DAYS_7("近 7 天", 7),
    DAYS_30("近 30 天", 30);

    companion object {
        fun fromName(raw: String?): TrafficHistoryRange =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TODAY
    }
}

enum class TrafficNetworkFilter(val label: String) {
    ALL("全部"),
    WIFI("Wi-Fi"),
    MOBILE("移动数据");

    companion object {
        fun fromName(raw: String?): TrafficNetworkFilter =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ALL
    }
}

enum class TrafficHistorySort(val label: String) {
    TOTAL("按总流量"),
    BACKGROUND("按后台偷跑")
}

data class TrafficTimeSlot(
    val label: String,
    val detailLabel: String,
    val startMs: Long,
    val endMs: Long
)

data class TrafficTrendBucket(
    val label: String,
    val detailLabel: String = label,
    val startMs: Long,
    val endMs: Long,
    val wifiRxBytes: Long = 0L,
    val wifiTxBytes: Long = 0L,
    val mobileRxBytes: Long = 0L,
    val mobileTxBytes: Long = 0L
) {
    val wifiTotalBytes: Long get() = wifiRxBytes + wifiTxBytes
    val mobileTotalBytes: Long get() = mobileRxBytes + mobileTxBytes
    val totalBytes: Long get() = wifiTotalBytes + mobileTotalBytes

    fun totalFor(filter: TrafficNetworkFilter): Long = when (filter) {
        TrafficNetworkFilter.ALL -> totalBytes
        TrafficNetworkFilter.WIFI -> wifiTotalBytes
        TrafficNetworkFilter.MOBILE -> mobileTotalBytes
    }
}

data class HistoricalAppTraffic(
    val uid: Int,
    val userId: Int,
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val wifiRxBytes: Long = 0L,
    val wifiTxBytes: Long = 0L,
    val mobileRxBytes: Long = 0L,
    val mobileTxBytes: Long = 0L,
    val fgBytes: Long = 0L,
    val bgBytes: Long = 0L,
    val fromProxyLedger: Boolean = false
) {
    val wifiTotalBytes: Long get() = wifiRxBytes + wifiTxBytes
    val mobileTotalBytes: Long get() = mobileRxBytes + mobileTxBytes
    val rxBytes: Long get() = wifiRxBytes + mobileRxBytes
    val txBytes: Long get() = wifiTxBytes + mobileTxBytes
    val totalBytes: Long get() = rxBytes + txBytes
    val bgRatio: Float get() = if (totalBytes > 0L) (bgBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class TrafficHistoryReport(
    val range: TrafficHistoryRange = TrafficHistoryRange.TODAY,
    val networkFilter: TrafficNetworkFilter = TrafficNetworkFilter.ALL,
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val selectedBucketIndex: Int = -1,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
    val wifiTotalBytes: Long = 0L,
    val mobileTotalBytes: Long = 0L,
    val fgTotalBytes: Long = 0L,
    val bgTotalBytes: Long = 0L,
    val buckets: List<TrafficTrendBucket> = emptyList(),
    val apps: List<HistoricalAppTraffic> = emptyList(),
    val proxyDetected: Boolean = false,
    val proxyRestoredCount: Int = 0,
    val error: String = "",
    val generatedAtMs: Long = 0L
) {
    val totalBytes: Long get() = totalRxBytes + totalTxBytes
    val bgRatio: Float get() = if (totalBytes > 0L) (bgTotalBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

object TrafficHistoryPolicy {

    fun startOfLocalDay(nowMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    /**
     * Builds chronological trend slots for [range]:
     * - TODAY: 12 two-hour slots (`00`..`22`) covering today's local day
     * - DAYS_7 / DAYS_30: 7 or 30 local-calendar day slots ending today
     */
    fun buildTimeSlots(
        range: TrafficHistoryRange,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<TrafficTimeSlot> {
        val todayStart = startOfLocalDay(nowMs, timeZone)
        val cal = Calendar.getInstance(timeZone)
        return when (range) {
            TrafficHistoryRange.TODAY -> {
                val out = ArrayList<TrafficTimeSlot>(12)
                for (i in 0 until 12) {
                    val startHour = i * 2
                    cal.timeInMillis = todayStart
                    cal.set(Calendar.HOUR_OF_DAY, startHour)
                    val s = cal.timeInMillis
                    cal.add(Calendar.HOUR_OF_DAY, 2)
                    val e = cal.timeInMillis
                    val label = String.format(Locale.US, "%02d", startHour)
                    val detail = String.format(Locale.US, "%02d:00–%02d:00", startHour, startHour + 2)
                    out += TrafficTimeSlot(label = label, detailLabel = detail, startMs = s, endMs = e)
                }
                out
            }
            TrafficHistoryRange.DAYS_7,
            TrafficHistoryRange.DAYS_30 -> {
                val count = range.days
                val fmtShort = SimpleDateFormat("M/d", Locale.US).apply { this.timeZone = timeZone }
                val fmtFull = SimpleDateFormat("MM-dd", Locale.US).apply { this.timeZone = timeZone }
                val out = ArrayList<TrafficTimeSlot>(count)
                for (offset in (count - 1) downTo 0) {
                    cal.timeInMillis = todayStart
                    cal.add(Calendar.DAY_OF_YEAR, -offset)
                    val s = cal.timeInMillis
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                    val e = cal.timeInMillis
                    val d = Date(s)
                    val label = if (offset == 0) "今天" else fmtShort.format(d)
                    val detail = if (offset == 0) "今日 (${fmtFull.format(d)})" else fmtFull.format(d)
                    out += TrafficTimeSlot(label = label, detailLabel = detail, startMs = s, endMs = e)
                }
                out
            }
        }
    }

    fun sortApps(
        apps: List<HistoricalAppTraffic>,
        sort: TrafficHistorySort
    ): List<HistoricalAppTraffic> = when (sort) {
        TrafficHistorySort.TOTAL -> apps.sortedWith(
            compareByDescending<HistoricalAppTraffic> { it.totalBytes }
                .thenByDescending { it.bgBytes }
        )
        TrafficHistorySort.BACKGROUND -> apps.sortedWith(
            compareByDescending<HistoricalAppTraffic> { it.bgBytes }
                .thenByDescending { it.totalBytes }
        )
    }
}
