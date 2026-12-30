package io.github.noctis.proxy

import io.github.noctis.model.UserPkg
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * Pure-JVM builder for standalone Noctis Proxy APKs (io.github.noctis.proxy.*).
 * Takes the compiled proxy-stub template APK, patches AndroidManifest.xml & resources.arsc,
 * replaces the launcher icon PNG, writes a deterministic 4-byte-aligned ZIP (identical on JVM and Android ART),
 * and signs the result with APK Signature Scheme v2.
 */
object ProxyApkBuilder {

    const val PROXY_PKG_PREFIX = "io.github.noctis.proxy."
    const val TEMPLATE_ASSET_NAME = "proxy_stub_template.apk"

    private const val PLACEHOLDER_PKG = "io.github.noctis.proxy.placeholder000000000000"
    private const val PLACEHOLDER_LABEL = "NOCTIS_PROXY_LABEL_PLACEHOLDER"
    private const val PLACEHOLDER_TARGET_PKG = "NOCTIS_TARGET_PKG_PLACEHOLDER"
    private const val PLACEHOLDER_TARGET_USER = "NOCTIS_TARGET_USER_PLACEHOLDER"

    fun isProxyPackage(packageName: String): Boolean = packageName.startsWith(PROXY_PKG_PREFIX)

    /**
     * Default launcher label for a proxy app.
     * By default preserves the clean original app name (e.g. "微信" / "微信(双开)");
     * pass [appendProxySuffix] = true to append "代理" (e.g. "微信代理" / "微信代理(双开)").
     */
    fun defaultProxyLabel(
        appLabel: String,
        userId: Int,
        appendProxySuffix: Boolean = false
    ): String {
        val base = appLabel.trim()
        val suffix = if (appendProxySuffix) "代理" else ""
        return if (userId != 0) "$base$suffix(双开)" else "$base$suffix"
    }

    /** Deterministic valid Android package name for a target UserPkg. */
    fun proxyPackageNameFor(target: UserPkg): String {
        val sanitized = target.packageName.lowercase()
            .replace(Regex("[^a-z0-9_]"), "_")
            .trim('_')
        val candidate = "${PROXY_PKG_PREFIX}u${target.userId}_$sanitized"
        if (candidate.length <= 95) return candidate
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(target.toKey().toByteArray(Charsets.UTF_8))
            .take(10)
            .joinToString("") { "%02x".format(it) }
        return "${PROXY_PKG_PREFIX}u${target.userId}_$hash"
    }

    /**
     * Builds a ready-to-install, 4-byte-aligned, V2-signed standalone Proxy APK byte array.
     */
    fun buildSignedProxyApk(
        templateApkBytes: ByteArray,
        target: UserPkg,
        displayLabel: String,
        iconPngBytes: ByteArray?,
        signingMaterial: ApkV2Signer.SigningMaterial
    ): Pair<String, ByteArray> {
        val proxyPkg = proxyPackageNameFor(target)
        val cleanLabel = displayLabel.trim().ifBlank { target.packageName.substringAfterLast('.') }

        val replacements = mapOf(
            PLACEHOLDER_PKG to proxyPkg,
            PLACEHOLDER_LABEL to cleanLabel,
            PLACEHOLDER_TARGET_PKG to target.packageName,
            PLACEHOLDER_TARGET_USER to target.userId.toString()
        )

        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(templateApkBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name
                if (entry.isDirectory || name.startsWith("META-INF/")) {
                    zis.closeEntry()
                    continue
                }
                val raw = zis.readBytes()
                zis.closeEntry()
                val transformed = when {
                    name == "AndroidManifest.xml" ->
                        BinaryXmlStringPoolEditor.patchBinaryXmlStrings(raw, replacements)
                    name == "resources.arsc" ->
                        BinaryXmlStringPoolEditor.patchResourcesArscPackageName(raw, proxyPkg)
                    iconPngBytes != null && name.startsWith("res/") && name.endsWith(".png") ->
                        iconPngBytes
                    else -> raw
                }
                entries[name] = transformed
            }
        }
        require("AndroidManifest.xml" in entries && "classes.dex" in entries && "resources.arsc" in entries) {
            "Invalid proxy stub template APK"
        }

        val unsignedZip = writeAlignedZip(entries)
        val signed = ApkV2Signer.signApkV2(unsignedZip, signingMaterial)
        return proxyPkg to signed
    }

    private data class CentralRecord(
        val nameBytes: ByteArray,
        val method: Int,
        val crc: Long,
        val compressedSize: Int,
        val uncompressedSize: Int,
        val localHeaderOffset: Int
    )

    /**
     * Deterministic ZIP writer with exact 4-byte data alignment for STORED entries (resources.arsc & PNGs)
     * and zero platform-dependent extra headers (identical output on JVM 17 and Android 12-17 ART).
     */
    private fun writeAlignedZip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        val centralRecords = ArrayList<CentralRecord>(entries.size)

        for ((name, rawBytes) in entries) {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            val crc = CRC32().apply { update(rawBytes) }.value
            val mustStoreAligned = name == "resources.arsc" || name.endsWith(".png")
            val method = if (mustStoreAligned) ZipEntry.STORED else ZipEntry.DEFLATED
            val payload = if (mustStoreAligned) rawBytes else deflateRaw(rawBytes)

            val localOffset = out.size()
            val extra = if (mustStoreAligned) {
                val dataOffsetWithoutExtra = localOffset + 30 + nameBytes.size
                val rem = dataOffsetWithoutExtra % 4
                if (rem == 0) ByteArray(0) else ByteArray(4 - rem)
            } else {
                ByteArray(0)
            }

            // Local File Header (30 bytes + name + extra)
            out.writeUInt32LE(0x04034B50) // signature
            out.writeUInt16LE(20) // version needed (2.0)
            out.writeUInt16LE(0x0800) // UTF-8 flag, no data descriptor
            out.writeUInt16LE(method)
            out.writeUInt16LE(0) // mod time
            out.writeUInt16LE(0) // mod date
            out.writeUInt32LE(crc.toInt())
            out.writeUInt32LE(payload.size)
            out.writeUInt32LE(rawBytes.size)
            out.writeUInt16LE(nameBytes.size)
            out.writeUInt16LE(extra.size)
            out.write(nameBytes)
            if (extra.isNotEmpty()) out.write(extra)
            out.write(payload)

            centralRecords += CentralRecord(
                nameBytes = nameBytes,
                method = method,
                crc = crc,
                compressedSize = payload.size,
                uncompressedSize = rawBytes.size,
                localHeaderOffset = localOffset
            )
        }

        val cdOffset = out.size()
        for (r in centralRecords) {
            out.writeUInt32LE(0x02014B50) // central file header signature
            out.writeUInt16LE(20) // version made by
            out.writeUInt16LE(20) // version needed
            out.writeUInt16LE(0x0800) // UTF-8 flag
            out.writeUInt16LE(r.method)
            out.writeUInt16LE(0) // mod time
            out.writeUInt16LE(0) // mod date
            out.writeUInt32LE(r.crc.toInt())
            out.writeUInt32LE(r.compressedSize)
            out.writeUInt32LE(r.uncompressedSize)
            out.writeUInt16LE(r.nameBytes.size)
            out.writeUInt16LE(0) // extra length
            out.writeUInt16LE(0) // comment length
            out.writeUInt16LE(0) // disk start
            out.writeUInt16LE(0) // internal attrs
            out.writeUInt32LE(0) // external attrs
            out.writeUInt32LE(r.localHeaderOffset)
            out.write(r.nameBytes)
        }
        val cdSize = out.size() - cdOffset

        // End of Central Directory (22 bytes)
        out.writeUInt32LE(0x06054B50)
        out.writeUInt16LE(0) // disk number
        out.writeUInt16LE(0) // cd start disk
        out.writeUInt16LE(centralRecords.size)
        out.writeUInt16LE(centralRecords.size)
        out.writeUInt32LE(cdSize)
        out.writeUInt32LE(cdOffset)
        out.writeUInt16LE(0) // comment length

        return out.toByteArray()
    }

    private fun deflateRaw(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream(input.size)
            val buf = ByteArray(4096)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) out.write(buf, 0, n)
            }
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun ByteArrayOutputStream.writeUInt16LE(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeUInt32LE(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
        write((v ushr 16) and 0xFF)
        write((v ushr 24) and 0xFF)
    }
}
