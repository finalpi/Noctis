package io.github.noctis.proxy

import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure-Kotlin zero-dependency APK Signature Scheme v2 signer (RSASSA-PKCS1-v1_5 with SHA-256)
 * + minimal ASN.1 DER X.509 v3 self-signed certificate generator.
 * Produces APKs that pass Android 12-17 PackageInstaller and apksigner v2 verification cleanly.
 */
object ApkV2Signer {

    private const val APK_SIG_BLOCK_V2_ID = 0x7109871A
    private const val SIG_ALG_RSA_PKCS1_V1_5_SHA256 = 0x0103
    private const val CHUNK_SIZE = 1024 * 1024 // 1 MiB
    private const val EOCD_SIGNATURE = 0x06054B50
    private val APK_SIG_BLOCK_MAGIC = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)

    data class SigningMaterial(
        val privateKey: PrivateKey,
        val publicKey: PublicKey,
        val certificateDer: ByteArray
    )

    /** Loads or generates a persistent per-device RSA-2048 signing keypair & self-signed X.509 certificate. */
    fun loadOrCreateSigningMaterial(storageDir: File): SigningMaterial {
        val privFile = File(storageDir, "proxy_signing_priv.pk8")
        val pubFile = File(storageDir, "proxy_signing_pub.spki")
        val certFile = File(storageDir, "proxy_signing_cert.der")
        if (privFile.isFile && pubFile.isFile && certFile.isFile) {
            runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                val cert = certFile.readBytes()
                if (cert.size > 100) return SigningMaterial(priv, pub, cert)
            }
        }
        val created = generateSigningMaterial()
        runCatching {
            if (!storageDir.exists()) storageDir.mkdirs()
            privFile.writeBytes(created.privateKey.encoded)
            pubFile.writeBytes(created.publicKey.encoded)
            certFile.writeBytes(created.certificateDer)
        }
        return created
    }

    fun generateSigningMaterial(): SigningMaterial {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val kp = kpg.generateKeyPair()
        val certDer = buildSelfSignedX509Cert(kp)
        return SigningMaterial(kp.private, kp.public, certDer)
    }

    /** Signs an unsigned APK byte array using APK Signature Scheme v2 and returns the signed APK bytes. */
    fun signApkV2(unsignedApk: ByteArray, material: SigningMaterial): ByteArray {
        val eocdOffset = findEocdOffset(unsignedApk)
        require(eocdOffset >= 0) { "ZIP EOCD record not found" }

        val eocdBuf = ByteBuffer.wrap(unsignedApk).order(ByteOrder.LITTLE_ENDIAN)
        val cdSize = eocdBuf.getInt(eocdOffset + 12)
        val cdOffset = eocdBuf.getInt(eocdOffset + 16)
        require(cdOffset >= 0 && cdOffset + cdSize == eocdOffset) {
            "Unexpected ZIP layout: cdOffset=$cdOffset cdSize=$cdSize eocdOffset=$eocdOffset"
        }

        // Section 1: ZIP entries [0..cdOffset)
        // Section 3: Central Directory [cdOffset..eocdOffset)
        // Section 4: EOCD [eocdOffset..end) (with original cdOffset, as required by APK v2 spec)
        val topDigest = computeChunkedSha256(
            unsignedApk,
            intArrayOf(0, cdOffset, eocdOffset),
            intArrayOf(cdOffset, cdSize, unsignedApk.size - eocdOffset)
        )

        // Build SignedData
        val digestEntry = ByteArrayOutputStream().apply {
            writeInt32LE(SIG_ALG_RSA_PKCS1_V1_5_SHA256)
            writeLengthPrefixed(topDigest)
        }.toByteArray()
        val digestsSeq = ByteArrayOutputStream().apply { writeLengthPrefixed(digestEntry) }.toByteArray()
        val certsSeq = ByteArrayOutputStream().apply { writeLengthPrefixed(material.certificateDer) }.toByteArray()

        val signedData = ByteArrayOutputStream().apply {
            writeLengthPrefixed(digestsSeq)
            writeLengthPrefixed(certsSeq)
            writeLengthPrefixed(ByteArray(0)) // additional attributes
        }.toByteArray()

        // Sign SignedData with SHA256withRSA
        val signerEngine = Signature.getInstance("SHA256withRSA")
        signerEngine.initSign(material.privateKey)
        signerEngine.update(signedData)
        val sigBytes = signerEngine.sign()

        val sigEntry = ByteArrayOutputStream().apply {
            writeInt32LE(SIG_ALG_RSA_PKCS1_V1_5_SHA256)
            writeLengthPrefixed(sigBytes)
        }.toByteArray()
        val sigsSeq = ByteArrayOutputStream().apply { writeLengthPrefixed(sigEntry) }.toByteArray()

        val signerBlock = ByteArrayOutputStream().apply {
            writeLengthPrefixed(signedData)
            writeLengthPrefixed(sigsSeq)
            writeLengthPrefixed(material.publicKey.encoded)
        }.toByteArray()

        val v2SchemeValue = ByteArrayOutputStream().apply {
            writeLengthPrefixed(ByteArrayOutputStream().apply { writeLengthPrefixed(signerBlock) }.toByteArray())
        }.toByteArray()

        // Build APK Signing Block: uint64 size | pairs | uint64 size | "APK Sig Block 42"
        val pairLen = 4L + v2SchemeValue.size.toLong()
        val sizeOfBlock = (8L + pairLen) + 8L + 16L
        val apkSigBlock = ByteArrayOutputStream().apply {
            writeInt64LE(sizeOfBlock)
            writeInt64LE(pairLen)
            writeInt32LE(APK_SIG_BLOCK_V2_ID)
            write(v2SchemeValue)
            writeInt64LE(sizeOfBlock)
            write(APK_SIG_BLOCK_MAGIC)
        }.toByteArray()

        // Assemble final signed APK and patch EOCD central-directory offset
        val newCdOffset = cdOffset + apkSigBlock.size
        val out = ByteArray(unsignedApk.size + apkSigBlock.size)
        System.arraycopy(unsignedApk, 0, out, 0, cdOffset)
        System.arraycopy(apkSigBlock, 0, out, cdOffset, apkSigBlock.size)
        System.arraycopy(unsignedApk, cdOffset, out, newCdOffset, unsignedApk.size - cdOffset)

        val newEocdOffset = eocdOffset + apkSigBlock.size
        ByteBuffer.wrap(out)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(newEocdOffset + 16, newCdOffset)

        return out
    }

    private fun findEocdOffset(zip: ByteArray): Int {
        val minOffset = (zip.size - 22 - 65535).coerceAtLeast(0)
        for (pos in (zip.size - 22) downTo minOffset) {
            val sig = (zip[pos].toInt() and 0xFF) or
                ((zip[pos + 1].toInt() and 0xFF) shl 8) or
                ((zip[pos + 2].toInt() and 0xFF) shl 16) or
                ((zip[pos + 3].toInt() and 0xFF) shl 24)
            if (sig == EOCD_SIGNATURE) {
                val commentLen = (zip[pos + 20].toInt() and 0xFF) or ((zip[pos + 21].toInt() and 0xFF) shl 8)
                if (pos + 22 + commentLen == zip.size) return pos
            }
        }
        return -1
    }

    private fun computeChunkedSha256(data: ByteArray, offsets: IntArray, lengths: IntArray): ByteArray {
        val chunkDigests = ArrayList<ByteArray>()
        val md = MessageDigest.getInstance("SHA-256")
        val header = ByteArray(5)
        header[0] = 0xA5.toByte()
        val hb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)

        for (s in offsets.indices) {
            var pos = offsets[s]
            var rem = lengths[s]
            while (rem > 0) {
                val take = rem.coerceAtMost(CHUNK_SIZE)
                hb.putInt(1, take)
                md.reset()
                md.update(header)
                md.update(data, pos, take)
                chunkDigests += md.digest()
                pos += take
                rem -= take
            }
        }

        val topHeader = ByteArray(5)
        topHeader[0] = 0x5A.toByte()
        ByteBuffer.wrap(topHeader).order(ByteOrder.LITTLE_ENDIAN).putInt(1, chunkDigests.size)
        md.reset()
        md.update(topHeader)
        for (d in chunkDigests) md.update(d)
        return md.digest()
    }

    // --- Minimal ASN.1 DER Self-Signed X.509 v3 Certificate Generator (zero BouncyCastle) ---

    private fun buildSelfSignedX509Cert(kp: KeyPair): ByteArray {
        val serial = BigInteger(63, SecureRandom()).abs().add(BigInteger.ONE)
        val sha256WithRsaAlgId = derSeq(
            derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)), // sha256WithRSAEncryption
            derNull()
        )
        val subjectDn = derSeq(
            derSet(derSeq(derOid(intArrayOf(2, 5, 4, 3)), derUtf8("Noctis Proxy"))),
            derSet(derSeq(derOid(intArrayOf(2, 5, 4, 10)), derUtf8("Noctis")))
        )
        val nowMs = System.currentTimeMillis()
        val notBefore = Date(nowMs - 86_400_000L) // -1 day clock skew safety
        val notAfter = Date(nowMs + 25L * 365L * 86_400_000L) // +25 years
        val validity = derSeq(derTime(notBefore), derTime(notAfter))

        val tbsCert = derSeq(
            derExplicit(0, derInteger(BigInteger.valueOf(2))), // v3
            derInteger(serial),
            sha256WithRsaAlgId,
            subjectDn, // issuer
            validity,
            subjectDn, // subject
            kp.public.encoded // SubjectPublicKeyInfo (already DER encoded)
        )

        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(kp.private)
        signer.update(tbsCert)
        val sig = signer.sign()

        return derSeq(
            tbsCert,
            sha256WithRsaAlgId,
            derBitString(sig)
        )
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = content.size
        when {
            len < 0x80 -> out.write(len)
            len <= 0xFF -> { out.write(0x81); out.write(len) }
            len <= 0xFFFF -> { out.write(0x82); out.write(len shr 8); out.write(len and 0xFF) }
            else -> {
                out.write(0x83)
                out.write((len shr 16) and 0xFF)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
        out.write(content)
        return out.toByteArray()
    }

    private fun derSeq(vararg items: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(it) }
        return derTag(0x30, out.toByteArray())
    }

    private fun derSet(vararg items: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(it) }
        return derTag(0x31, out.toByteArray())
    }

    private fun derExplicit(tagNo: Int, inner: ByteArray): ByteArray = derTag(0xA0 or tagNo, inner)
    private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)
    private fun derInteger(v: BigInteger): ByteArray = derTag(0x02, v.toByteArray())
    private fun derUtf8(s: String): ByteArray = derTag(0x0C, s.toByteArray(Charsets.UTF_8))

    private fun derBitString(bytes: ByteArray): ByteArray {
        val padded = ByteArray(bytes.size + 1)
        padded[0] = 0 // 0 unused bits
        System.arraycopy(bytes, 0, padded, 1, bytes.size)
        return derTag(0x03, padded)
    }

    private fun derOid(arcs: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val stack = IntArray(8)
            var n = 0
            stack[n++] = v and 0x7F
            v = v ushr 7
            while (v > 0) {
                stack[n++] = (v and 0x7F) or 0x80
                v = v ushr 7
            }
            for (k in n - 1 downTo 0) out.write(stack[k])
        }
        return derTag(0x06, out.toByteArray())
    }

    private fun derTime(date: Date): ByteArray {
        val yearFmt = SimpleDateFormat("yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val year = yearFmt.format(date).toInt()
        return if (year in 1950..2049) {
            val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            derTag(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII)) // UTCTime
        } else {
            val fmt = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            derTag(0x18, fmt.format(date).toByteArray(Charsets.US_ASCII)) // GeneralizedTime
        }
    }

    private fun ByteArrayOutputStream.writeInt32LE(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
        write((v ushr 16) and 0xFF)
        write((v ushr 24) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeInt64LE(v: Long) {
        for (i in 0..7) write(((v ushr (i * 8)) and 0xFFL).toInt())
    }

    private fun ByteArrayOutputStream.writeLengthPrefixed(bytes: ByteArray) {
        writeInt32LE(bytes.size)
        write(bytes)
    }
}
