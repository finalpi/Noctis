package io.github.noctis

import io.github.noctis.root.RootProcessController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessControllerParserTest {

    @Test
    fun parsesAndroid16ActivityLruLinesIncludingDualUserAndCachedState() {
        val activeLine = "  #88: prcp   FGS  ---NFUAT 22720:com.termux/u0a327 act:activities|recents"
        val cachedLine = "  #90: cch    CAC  -------T 17979:org.telegram.messenger/u0a436 act:activities|recents"
        val dualUserLine = "  #81: cch+ 5 SVC  -------T 6502:com.google.android.gms/u999a154"
        val systemLine = "  #71: psvc   PER  LCMNFUAT 4891:com.android.bluetooth/1002"

        val active = RootProcessController.parseLruLine(activeLine)
        assertNotNull(active)
        assertEquals(22720, active!!.pid)
        assertEquals(0, active.userId)
        assertEquals("com.termux", active.processName)
        assertEquals("FGS", active.procState)
        assertFalse(active.isCached)

        val cached = RootProcessController.parseLruLine(cachedLine)
        assertNotNull(cached)
        assertEquals(17979, cached!!.pid)
        assertTrue(cached.isCached)

        // Note: "cch+ 5" has a space between "cch+" and "5" on Android 16!
        val dual = RootProcessController.parseLruLine(dualUserLine)
        assertNotNull("Must parse Android 16 'cch+ 5' with internal space!", dual)
        assertEquals(6502, dual!!.pid)
        assertEquals(999, dual.userId)
        assertEquals("com.google.android.gms", dual.processName)
        assertTrue(dual.isCached)

        val sys = RootProcessController.parseLruLine(systemLine)
        assertNotNull(sys)
        assertEquals(4891, sys!!.pid)
        assertEquals(0, sys.userId)
        assertFalse(sys.isCached)
    }

    @Test
    fun parsesAndroid16DumpsysServicesBlock() {
        val lines = listOf(
            "  * ServiceRecord{4ee9aba u0 com.google.android.apps.youtube.music/com.google.android.libraries.youtube.player.background.service.BackgroundPlayerService c:com.google.android.apps.youtube.music}",
            "    app=ProcessRecord{5798bec 15525:com.google.android.apps.youtube.music/u0a375}",
            "    isForeground=true foregroundId=1",
            "    createTime=-6h41m18s700ms startingBgTimeout=--",
            "  * ServiceRecord{5c2d66 u999 com.tencent.mm/.booter.CoreService c:com.tencent.mm}",
            "    app=ProcessRecord{7d1a446 6502:com.tencent.mm:push/u999a154}",
            "    createTime=-1h12m5s100ms startingBgTimeout=--"
        )
        val parsed = RootProcessController.parseServicesBlock(lines)
        assertEquals(2, parsed.size)

        val yt = parsed[15525]?.single()
        assertNotNull(yt)
        assertEquals(0, yt!!.userId)
        assertEquals("com.google.android.apps.youtube.music", yt.packageName)
        assertTrue(yt.isForeground)
        assertEquals("-6h41m18s700ms", yt.createTimeText)

        val mm = parsed[6502]?.single()
        assertNotNull(mm)
        assertEquals(999, mm!!.userId)
        assertEquals("com.tencent.mm", mm.packageName)
        assertEquals(".booter.CoreService", mm.className)
        assertFalse(mm.isForeground)
    }

    @Test
    fun formatsMemoryAndDurationCleanly() {
        assertEquals("512 KB", RootProcessController.formatMemKb(512))
        assertEquals("128.0 MB", RootProcessController.formatMemKb(128 * 1024))
        assertEquals("1.50 GB", RootProcessController.formatMemKb(1536 * 1024))
        assertEquals("05:09", RootProcessController.formatDurationSeconds(309))
        assertEquals("2:01:05", RootProcessController.formatDurationSeconds(7265))
    }

    @Test
    fun parsesNativeBackgroundDaemonsLikeMihomoAndDeduplicatesAmsPids() {
        val sample = """
            99999 99998
            ===PS===
              PID   UID    RSS %CPU     ELAPSED ARGS
                2     0      0  0.0    08:59:06 [kthreadd]
             4257     0 151460  3.9    01:23:15 mihomo -d /data/adb/clash/mihomo -f /data/adb/clash/mihomo/config.yaml
             2852     0 201144  0.2  2-08:58:39 app_process64 /system/bin --nice-name=lspd lspd
            30668 10329 620252  1.2    03:10:00 com.tencent.mm
            99999     0   3616 12.0       00:00 sh -c echo ===PS===
            99997     0   4736 10.0       00:00 ps -A -w -o PID,UID,RSS,%CPU,ETIME,ARGS
        """.trimIndent()

        val groups = RootProcessController.parseNativePsSnapshot(
            stdout = sample,
            existingPids = setOf(30668) // already reported by AMS
        )

        assertEquals(2, groups.size) // mihomo + lspd (kernel thread, AMS pid, self sh & ps excluded)

        val mihomo = groups.firstOrNull { it.label == "mihomo" }
        assertNotNull(mihomo)
        assertTrue(mihomo!!.isNative)
        assertEquals(0, mihomo.linuxUid)
        assertEquals(151460L, mihomo.totalMemKb)
        assertEquals(3.9f, mihomo.totalCpuPercent, 0.05f)
        assertEquals(4995L, mihomo.maxRunningSeconds) // 1*3600 + 23*60 + 15
        assertTrue(mihomo.processes.single().cmdline.contains("config.yaml"))

        val lspd = groups.firstOrNull { it.label == "lspd" }
        assertNotNull(lspd)
        assertTrue(lspd!!.isNative)
        assertEquals(2L * 86400L + 8L * 3600L + 58L * 60L + 39L, lspd.maxRunningSeconds)
        assertEquals(260L, RootProcessController.parseElapsedTimeSeconds("04:20"))
    }
}
