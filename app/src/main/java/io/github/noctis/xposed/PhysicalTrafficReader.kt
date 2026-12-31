package io.github.noctis.xposed

import android.net.TrafficStats
import io.github.noctis.model.TrafficStatsFormatter
import java.io.File
import java.lang.reflect.Method
import java.net.NetworkInterface
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Reads exact 1x physical-interface traffic totals `(rxBytes, txBytes)` without double-counting
 * root/Magisk TUN devices (`utun`, `tun0`, `wg0`), loopback (`lo`), or Qualcomm IPA aggregates (`rmnet_ipa0`).
 *
 * Why NOT `TrafficStats.getTotalRxBytes()` directly?
 * On Android 12-16, `INetworkStatsService.getTotalStats()` sums eBPF `mIfaceStatsMap` across ALL
 * interfaces including raw root TUN (`utun` from mihomo/clash_for_magisk) AND `lo`, causing real-time
 * speed to report ~2x actual throughput whenever a transparent TUN proxy is active.
 */
object PhysicalTrafficReader {

    private val knownPhysicalIfaces = CopyOnWriteArraySet(
        listOf("wlan0", "wlan1", "rmnet_data0", "rmnet_data1", "rmnet_data2", "rmnet_data3", "rmnet_data4", "eth0")
    )

    @Volatile
    private var procNetDevDenied = false

    private val getRxBytesMethod: Method? by lazy {
        runCatching {
            TrafficStats::class.java.getMethod("getRxBytes", String::class.java)
        }.getOrNull()
    }

    private val getTxBytesMethod: Method? by lazy {
        runCatching {
            TrafficStats::class.java.getMethod("getTxBytes", String::class.java)
        }.getOrNull()
    }

    private fun readIfaceBytes(iface: String): Pair<Long, Long>? {
        val mRx = getRxBytesMethod ?: return null
        val mTx = getTxBytesMethod ?: return null
        return runCatching {
            val rx = (mRx.invoke(null, iface) as? Long) ?: -1L
            val tx = (mTx.invoke(null, iface) as? Long) ?: -1L
            if (rx >= 0L && tx >= 0L) rx to tx else null
        }.getOrNull()
    }

    /**
     * 3-tier physical NIC reader shared by both `system_server` and `SystemUI`:
     * 1. `/proc/net/dev` filtered through [TrafficStatsFormatter.parseProcNetDev] (zero Binder overhead).
     * 2. Per-interface `TrafficStats.getRxBytes(iface)` over discovered physical interfaces (SELinux-safe in SystemUI).
     * 3. Last-resort `TrafficStats.getTotalRxBytes()` minus known virtual tunnel / loopback interfaces.
     */
    fun readPhysicalTotalBytes(): Pair<Long, Long> {
        // Tier 1: /proc/net/dev direct physical filter
        if (!procNetDevDenied) {
            val parsed = runCatching {
                val raw = File("/proc/net/dev").readText(Charsets.UTF_8)
                if (raw.contains("Inter-|")) {
                    TrafficStatsFormatter.parseProcNetDev(raw)
                } else null
            }.onFailure { err ->
                if (err is SecurityException || err.message?.contains("EACCES", ignoreCase = true) == true) {
                    procNetDevDenied = true
                }
            }.getOrNull()
            if (parsed != null) return parsed
        }

        // Tier 2: Per-interface eBPF stats filtered to physical interfaces only (works even when /proc/net/dev is denied)
        if (getRxBytesMethod != null && getTxBytesMethod != null) {
            runCatching {
                val en = NetworkInterface.getNetworkInterfaces()
                while (en != null && en.hasMoreElements()) {
                    val name = en.nextElement().name ?: continue
                    if (TrafficStatsFormatter.isCountablePhysicalInterface(name)) {
                        knownPhysicalIfaces.add(name)
                    }
                }
            }
            var sumRx = 0L
            var sumTx = 0L
            var anyValid = false
            for (iface in knownPhysicalIfaces) {
                val pair = readIfaceBytes(iface) ?: continue
                sumRx += pair.first
                sumTx += pair.second
                anyValid = true
            }
            if (anyValid) return sumRx to sumTx
        }

        // Tier 3: Last-resort total minus virtual tunnels & loopback
        val totalRx = runCatching { TrafficStats.getTotalRxBytes() }.getOrDefault(-1L)
        val totalTx = runCatching { TrafficStats.getTotalTxBytes() }.getOrDefault(-1L)
        if (totalRx < 0L || totalTx < 0L) return 0L to 0L

        var subtractRx = 0L
        var subtractTx = 0L
        for (virtualIface in listOf("lo", "utun", "tun0", "tun1", "wg0")) {
            readIfaceBytes(virtualIface)?.let { (r, t) ->
                subtractRx += r
                subtractTx += t
            }
        }
        return (totalRx - subtractRx).coerceAtLeast(0L) to (totalTx - subtractTx).coerceAtLeast(0L)
    }
}
