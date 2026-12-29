package io.github.noctis

import io.github.noctis.config.LegacyConfigImporter
import io.github.noctis.config.NoctisRpcProtocol
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.UserPkg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SystemRpcProtocolTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun extractRpcCallHandlesAndroid12To17TransportSignatures() {
        // 3-arg ContentProvider.call(method, arg, extras)
        val c3 = NoctisRpcProtocol.extractRpcCall(listOf(NoctisRpcProtocol.METHOD_NOCTIS_RPC, NoctisRpcProtocol.CMD_PING, "extras"))
        assertNotNull(c3)
        assertEquals(NoctisRpcProtocol.CMD_PING, c3!!.cmd)
        assertEquals(2, c3.extrasIndex)

        // 5-arg Transport.call(attributionSource, authority, method, arg, extras) -> index shifted
        val c5 = NoctisRpcProtocol.extractRpcCall(
            listOf("attrSource", "settings", NoctisRpcProtocol.METHOD_NOCTIS_RPC, NoctisRpcProtocol.CMD_FREEZE_ACTIVE, "bundle")
        )
        assertNotNull(c5)
        assertEquals(NoctisRpcProtocol.CMD_FREEZE_ACTIVE, c5!!.cmd)
        assertEquals(4, c5.extrasIndex)

        // Non-matching SettingsProvider call passes through untouched
        val normal = NoctisRpcProtocol.extractRpcCall(listOf("attrSource", "settings", "GET_secure", "android_id", null))
        assertNull(normal)

        // Missing cmd arg returns null
        val broken = NoctisRpcProtocol.extractRpcCall(listOf("attrSource", NoctisRpcProtocol.METHOD_NOCTIS_RPC, 123))
        assertNull(broken)

        // Self-update FD RPC command extraction
        val selfUpd = NoctisRpcProtocol.extractRpcCall(
            listOf("attrSource", "settings", NoctisRpcProtocol.METHOD_NOCTIS_RPC, NoctisRpcProtocol.CMD_INSTALL_SELF_UPDATE, "bundle")
        )
        assertNotNull(selfUpd)
        assertEquals(NoctisRpcProtocol.CMD_INSTALL_SELF_UPDATE, selfUpd!!.cmd)
        assertEquals(4, selfUpd.extrasIndex)
    }

    @Test
    fun isAuthorizedCallerStrictlyRestrictsToNoctisAndSystem() {
        // Allowed: root (0), system_server (1000), and io.github.noctis app UID
        assertTrue(NoctisRpcProtocol.isAuthorizedCaller(0, emptyArray()))
        assertTrue(NoctisRpcProtocol.isAuthorizedCaller(1000, emptyArray()))
        assertTrue(NoctisRpcProtocol.isAuthorizedCaller(10425, arrayOf(PolicyEngine.SELF_PACKAGE)))
        assertTrue(NoctisRpcProtocol.isAuthorizedCaller(10425, arrayOf("com.other.shared", PolicyEngine.SELF_PACKAGE)))

        // Strictly denied: arbitrary third-party apps, shell (2000), radio (1001), empty packages
        assertFalse(NoctisRpcProtocol.isAuthorizedCaller(2000, arrayOf("com.android.shell")))
        assertFalse(NoctisRpcProtocol.isAuthorizedCaller(1001, arrayOf("com.android.phone")))
        assertFalse(NoctisRpcProtocol.isAuthorizedCaller(10300, arrayOf("com.evil.spoof")))
        assertFalse(NoctisRpcProtocol.isAuthorizedCaller(10300, emptyArray()))

        // SystemUI authorization gate strictly matches com.android.systemui only
        assertTrue(NoctisRpcProtocol.isAuthorizedSystemUi(arrayOf("com.android.systemui")))
        assertFalse(NoctisRpcProtocol.isAuthorizedSystemUi(arrayOf("com.evil.spoof")))
        assertFalse(NoctisRpcProtocol.isAuthorizedSystemUi(emptyArray()))
    }

    @Test
    fun scanDirectFromFilesystemParsesMultiUserLegacyDirWithoutRoot() {
        val fakeSystem = tempFolder.newFolder("system")
        val legacyRoot = File(fakeSystem, "thanos_TestProfile/data/u")
        val u0 = File(legacyRoot, "0").apply { mkdirs() }
        val u999 = File(legacyRoot, "999").apply { mkdirs() }
        File(legacyRoot, "-2").apply { mkdirs() } // Negative user dir must be ignored

        File(u0, "thanos.xml").writeText(
            """
            <map>
              <setting name="PREF_BG_RESTRICT_ENABLED" value="true" />
              <setting name="PREF_SMART_FREEZE_SCREEN_OFF_CHECK_ENABLED" value="true" />
            </map>
            """.trimIndent()
        )
        File(u0, "smart_freeze_pkgs.xml").writeText("<set><string>com.tencent.mm</string><string>com.taobao.taobao</string></set>")
        File(u0, "enable_on_launch_pkgs.xml").writeText("<set><string>com.tencent.mm</string></set>")
        File(u0, "bg_restrict_pkgs.xml").writeText("<set><string>com.taobao.taobao</string></set>")
        File(u0, "resident_pkgs.xml").writeText("<set><string>com.termux</string></set>")
        File(u0, "reminding_ops.xml").writeText("<set><string>26</string><string>27</string></set>")
        File(u999, "smart_freeze_pkgs.xml").writeText("<set><string>com.tencent.mm</string></set>")

        val res = LegacyConfigImporter.scanDirectFromFilesystem(fakeSystem)
        assertNotNull(res)
        assertEquals(listOf(0, 999), res!!.detectedUsers)
        assertTrue(UserPkg(0, "com.tencent.mm") in res.smartFreezePkgs)
        assertTrue(UserPkg(999, "com.tencent.mm") in res.smartFreezePkgs)
        assertTrue(UserPkg(0, "com.taobao.taobao") in res.bgRestrictPkgs)
        assertTrue(UserPkg(0, "com.termux") in res.residentPkgs)
        assertEquals(setOf(26, 27), res.remindingOpCodes)
        assertTrue(res.bgRestrictEnabled)
        assertTrue(res.smartFreezeScreenOffEnabled)
    }
}
