package io.github.noctis.model

import java.util.Locale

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
}
