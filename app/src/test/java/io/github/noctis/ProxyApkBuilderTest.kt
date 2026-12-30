package io.github.noctis

import io.github.noctis.model.UserPkg
import io.github.noctis.proxy.ApkV2Signer
import io.github.noctis.proxy.ProxyApkBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

class ProxyApkBuilderTest {

    @Test
    fun proxyPackageNameIsDeterministicValidAndBounded() {
        assertEquals(
            "io.github.noctis.proxy.u0_com_tencent_mm",
            ProxyApkBuilder.proxyPackageNameFor(UserPkg(0, "com.tencent.mm"))
        )
        assertEquals(
            "io.github.noctis.proxy.u999_com_tencent_mm",
            ProxyApkBuilder.proxyPackageNameFor(UserPkg(999, "com.tencent.mm"))
        )
        val longPkg = "com." + "verylongsegment.".repeat(8) + "app"
        val hashed = ProxyApkBuilder.proxyPackageNameFor(UserPkg(0, longPkg))
        assertTrue(hashed.length <= 95)
        assertTrue(ProxyApkBuilder.isProxyPackage(hashed))
        assertFalse(ProxyApkBuilder.isProxyPackage("com.tencent.mm"))
        assertEquals("微信", ProxyApkBuilder.defaultProxyLabel("微信", 0))
        assertEquals("微信(双开)", ProxyApkBuilder.defaultProxyLabel("微信", 999))
        assertEquals("微信代理", ProxyApkBuilder.defaultProxyLabel("微信", 0, appendProxySuffix = true))
        assertEquals("微信代理(双开)", ProxyApkBuilder.defaultProxyLabel("微信", 999, appendProxySuffix = true))
    }

    @Test
    fun generatedSelfSignedCertIsValidX509AndVerifiesWithPublicKey() {
        val mat = ApkV2Signer.generateSigningMaterial()
        val cf = CertificateFactory.getInstance("X.509")
        val cert = cf.generateCertificate(ByteArrayInputStream(mat.certificateDer)) as X509Certificate
        cert.verify(mat.publicKey)
        assertTrue(cert.subjectX500Principal.name.contains("Noctis Proxy"))
    }

    @Test
    fun buildsValidV2SignedProxyApkFromCompiledStubTemplate() {
        val candidates = listOf(
            File("build/generated/proxyAssets/proxy_stub_template.apk"),
            File("../proxy-stub/build/outputs/apk/release/proxy-stub-release-unsigned.apk"),
            File("app/build/generated/proxyAssets/proxy_stub_template.apk")
        )
        val template = candidates.firstOrNull { it.isFile }
        assertTrue("proxy_stub_template.apk not found in $candidates", template != null)

        val png = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII="
        )
        val mat = ApkV2Signer.generateSigningMaterial()
        val (proxyPkg, signedApk) = ProxyApkBuilder.buildSignedProxyApk(
            templateApkBytes = template!!.readBytes(),
            target = UserPkg(0, "com.tencent.mm"),
            displayLabel = "微信",
            iconPngBytes = png,
            signingMaterial = mat
        )
        assertEquals("io.github.noctis.proxy.u0_com_tencent_mm", proxyPkg)
        assertTrue("Signed proxy APK should be compact (<100KB), was ${signedApk.size}", signedApk.size in 4000..100_000)

        // Confirm APK Signature Scheme v2 magic block exists
        val rawAscii = String(signedApk, Charsets.ISO_8859_1)
        assertTrue("Missing APK Sig Block 42", rawAscii.contains("APK Sig Block 42"))

        // Confirm entries parse cleanly via ZipInputStream and resources.arsc is uncompressed STORED
        val names = mutableSetOf<String>()
        var arscMethod = -1
        ZipInputStream(ByteArrayInputStream(signedApk)).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                names += e.name
                if (e.name == "resources.arsc") arscMethod = e.method
                zis.closeEntry()
            }
        }
        assertTrue("AndroidManifest.xml" in names)
        assertTrue("classes.dex" in names)
        assertTrue("resources.arsc" in names)
        assertEquals(ZipEntry.STORED, arscMethod)

        // Export sample proxy APK to build/tmp for external apksigner/aapt2 verification if requested
        val outFile = File("build/tmp/test_generated_proxy.apk")
        outFile.parentFile?.mkdirs()
        outFile.writeBytes(signedApk)
    }
}
