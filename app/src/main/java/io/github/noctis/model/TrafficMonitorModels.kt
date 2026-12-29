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
 * Configuration for the system_server native floating traffic speed overlay.
 * Coordinates are stored in dp relative to top-start so positions survive DPI changes cleanly.
 */
data class TrafficOverlayConfig(
    val enabled: Boolean = false,
    val style: TrafficOverlayStyle = TrafficOverlayStyle.CAPSULE,
    val layout: TrafficOverlayLayout = TrafficOverlayLayout.DUAL_LINE,
    val touchThrough: Boolean = false,
    val showTopApp: Boolean = true,
    val hideWhenIdle: Boolean = false,
    val hideInLandscape: Boolean = true,
    val snapToEdge: Boolean = true,
    val fontSizeSp: Int = 11,
    val opacityPercent: Int = 88,
    val refreshIntervalMs: Int = 1000,
    val posXDp: Int = 18,
    val posYDp: Int = 46
)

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
}
