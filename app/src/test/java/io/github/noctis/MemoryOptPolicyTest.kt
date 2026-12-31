package io.github.noctis

import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.NoctisRpcProtocol
import io.github.noctis.model.ArtCompileMode
import io.github.noctis.model.MemoryOptPolicy
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.UserPkg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryOptPolicyTest {

    @Test
    fun parasiticChildClassificationMatchesKnownSuffixesAndSkipsMainProcesses() {
        assertNull(MemoryOptPolicy.classifyParasiticChild("com.tencent.mm"))
        assertNull(MemoryOptPolicy.classifyParasiticChild("com.android.systemui:foo"))
        assertNull(MemoryOptPolicy.classifyParasiticChild("io.github.noctis:tools"))
        assertNull(MemoryOptPolicy.classifyParasiticChild("com.google.android.webview:sandboxed_process0:org.chromium.content.app.SandboxedProcessService0:0"))
        assertNull(MemoryOptPolicy.classifyParasiticChild("com.android.webview:sandboxed_process0"))

        assertEquals("小程序", MemoryOptPolicy.classifyParasiticChild("com.tencent.mm:appbrand0"))
        assertEquals("小程序", MemoryOptPolicy.classifyParasiticChild("com.tencent.mm:appbrand2"))
        assertEquals("WebView/渲染", MemoryOptPolicy.classifyParasiticChild("com.tencent.mm:tools"))
        assertEquals("WebView/渲染", MemoryOptPolicy.classifyParasiticChild("com.android.chrome:sandboxed_process0"))
        assertEquals("推送/守护", MemoryOptPolicy.classifyParasiticChild("com.taobao.taobao:channel"))
        assertEquals("推送/守护", MemoryOptPolicy.classifyParasiticChild("com.tencent.mm:push"))
        assertEquals("插件/辅助", MemoryOptPolicy.classifyParasiticChild("com.example.app:plugin_helper"))
    }

    @Test
    fun safeToCleanChildRespectsUidProtectedAndResidentLists() {
        val cfg = NoctisConfig(
            residentPkgs = setOf(UserPkg(0, "com.keep.me"))
        )
        val protectedPkgs = setOf("com.foreground.app")

        assertFalse(MemoryOptPolicy.isSafeToCleanChild("com.tencent.mm:push", 1000, 0, cfg, protectedPkgs))
        assertFalse(MemoryOptPolicy.isSafeToCleanChild("com.foreground.app:tools", 10200, 0, cfg, protectedPkgs))
        assertFalse(MemoryOptPolicy.isSafeToCleanChild("com.keep.me:push", 10201, 0, cfg, protectedPkgs))
        assertFalse(MemoryOptPolicy.isSafeToCleanChild("com.tencent.mm", 10202, 0, cfg, protectedPkgs))

        assertTrue(MemoryOptPolicy.isSafeToCleanChild("com.tencent.mm:appbrand0", 10202, 0, cfg, protectedPkgs))
        assertTrue(MemoryOptPolicy.isSafeToCleanChild("com.taobao.taobao:channel", 10203, 0, cfg, protectedPkgs))
    }

    @Test
    fun compilerFilterSanitizationAllowsOnlySafeModes() {
        assertEquals("speed-profile", MemoryOptPolicy.sanitizeCompilerFilter("speed-profile"))
        assertEquals("space-profile", MemoryOptPolicy.sanitizeCompilerFilter("SPACE-PROFILE"))
        assertEquals("verify", MemoryOptPolicy.sanitizeCompilerFilter(" verify "))
        assertEquals("bg-dexopt", MemoryOptPolicy.sanitizeCompilerFilter("bg-dexopt"))
        assertNull(MemoryOptPolicy.sanitizeCompilerFilter("speed; rm -rf /"))
        assertNull(MemoryOptPolicy.sanitizeCompilerFilter("everything"))

        assertTrue(ArtCompileMode.SPEED_PROFILE.memoryFriendly)
        assertTrue(ArtCompileMode.SPACE_PROFILE.memoryFriendly)
        assertTrue(ArtCompileMode.VERIFY.memoryFriendly)
        assertFalse(ArtCompileMode.SPEED.memoryFriendly)
    }

    @Test
    fun configCodecRoundTripsMemoryOptimizerFields() {
        val original = NoctisConfig(
            memAutoTrimOnScreenOff = true,
            memAutoTrimDelaySeconds = 12,
            memAutoCleanChildOnScreenOff = true
        )
        val json = ConfigCodec.encodeConfig(original)
        val decoded = ConfigCodec.decodeConfig(json)

        assertTrue(decoded.memAutoTrimOnScreenOff)
        assertEquals(12, decoded.memAutoTrimDelaySeconds)
        assertTrue(decoded.memAutoCleanChildOnScreenOff)
        assertEquals("mem_snapshot", NoctisRpcProtocol.CMD_MEM_SNAPSHOT)
        assertEquals("mem_gentle_trim", NoctisRpcProtocol.CMD_MEM_GENTLE_TRIM)
        assertEquals("mem_clean_children", NoctisRpcProtocol.CMD_MEM_CLEAN_CHILDREN)
        assertEquals("mem_dexopt", NoctisRpcProtocol.CMD_MEM_DEXOPT)
    }

    @Test
    fun artMetricsFormattingAndDumpsysFilterParsingWork() {
        assertEquals(
            "speed-profile",
            MemoryOptPolicy.parseCompilerFilterFromDumpsys("    arm64: [status=speed-profile] [reason=bg-dexopt]")
        )
        assertEquals(
            "verify",
            MemoryOptPolicy.parseCompilerFilterFromDumpsys("    arm64: [status=verify] [reason=install]")
        )
        assertEquals("512 KB", MemoryOptPolicy.formatOatSize(512L * 1024L))
        assertEquals("24.5 MB", MemoryOptPolicy.formatOatSize((24.5 * 1024 * 1024).toLong()))
        assertEquals("释放 10.0 MB", MemoryOptPolicy.formatOatDelta(-10L * 1024L * 1024L))
        assertEquals("增加 4.0 MB", MemoryOptPolicy.formatOatDelta(4L * 1024L * 1024L))
        assertEquals("体积基本无变化", MemoryOptPolicy.formatOatDelta(1024L))
        assertEquals("1.5s", MemoryOptPolicy.formatElapsedSec(1500L))

        val dexDump = """
            [com.tencent.mm]
              arm64: [status=speed-profile] [reason=bg-dexopt]
            [com.taobao.taobao]
              arm64: [status=verify] [reason=install]
        """.trimIndent()
        val parsedDex = MemoryOptPolicy.parseAllDexoptStatuses(dexDump)
        assertEquals("speed-profile", parsedDex["com.tencent.mm"])
        assertEquals("verify", parsedDex["com.taobao.taobao"])

        val duOut = """
            68400	/data/app/~~abc123==/com.tencent.mm-xyz==/oat
            1200	/data/app/~~def456==/com.taobao.taobao-uvw==/oat
        """.trimIndent()
        val parsedSizes = MemoryOptPolicy.parseOatDirSizesKb(duOut)
        assertEquals(68400L * 1024L, parsedSizes["com.tencent.mm"])
        assertEquals(1200L * 1024L, parsedSizes["com.taobao.taobao"])

        assertEquals("lz4", MemoryOptPolicy.parseActiveZramAlgorithm("lzo lzo-rle [lz4] zstd"))
        assertEquals("zstd", MemoryOptPolicy.parseActiveZramAlgorithm("[zstd] lz4"))
    }

    @Test
    fun compilerFilterDowngradeAndStatusLabelsWork() {
        assertTrue(MemoryOptPolicy.isCompilerFilterDowngrade("speed", "speed-profile"))
        assertTrue(MemoryOptPolicy.isCompilerFilterDowngrade("speed-profile", "space-profile"))
        assertTrue(MemoryOptPolicy.isCompilerFilterDowngrade("speed-profile", "verify"))
        assertTrue(MemoryOptPolicy.isCompilerFilterDowngrade("space-profile", "verify"))

        assertFalse(MemoryOptPolicy.isCompilerFilterDowngrade("verify", "speed-profile"))
        assertFalse(MemoryOptPolicy.isCompilerFilterDowngrade("speed-profile", "speed"))
        assertFalse(MemoryOptPolicy.isCompilerFilterDowngrade("speed-profile", "speed-profile"))
        assertFalse(MemoryOptPolicy.isCompilerFilterDowngrade("", "verify"))
        assertFalse(MemoryOptPolicy.isCompilerFilterDowngrade("run-from-apk", "verify"))

        assertEquals("全量已加速", io.github.noctis.model.ArtAppStatus("a", "speed").statusLabel)
        assertEquals("热点已加速", io.github.noctis.model.ArtAppStatus("a", "speed-profile").statusLabel)
        assertEquals("已瘦身", io.github.noctis.model.ArtAppStatus("a", "space-profile").statusLabel)
        assertEquals("仅校验 (verify)", io.github.noctis.model.ArtAppStatus("a", "verify").statusLabel)
        assertEquals("未编译", io.github.noctis.model.ArtAppStatus("a", "run-from-apk").statusLabel)
        assertEquals("未检测", io.github.noctis.model.ArtAppStatus("a", "").statusLabel)
    }
}
