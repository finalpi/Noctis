package io.github.noctis.proxy

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin binary Android XML (AXML) StringPool patcher and resources.arsc package-name patcher.
 * Enables generating valid standalone Proxy APKs on-device in <10ms with zero native dependencies.
 */
object BinaryXmlStringPoolEditor {

    private const val RES_XML_TYPE = 0x0003
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_TABLE_TYPE = 0x0002
    private const val RES_TABLE_PACKAGE_TYPE = 0x0200
    private const val FLAG_SORTED = 1 shl 0
    private const val FLAG_UTF8 = 1 shl 8

    /**
     * Replaces exact string entries inside an Android binary XML file's top-level StringPool.
     * Supports arbitrary replacement string lengths (rebuilds offsets, stringsStart, chunkSize, and total size).
     */
    fun patchBinaryXmlStrings(xmlBytes: ByteArray, replacements: Map<String, String>): ByteArray {
        require(xmlBytes.size >= 36) { "AXML too short" }
        val buf = ByteBuffer.wrap(xmlBytes).order(ByteOrder.LITTLE_ENDIAN)

        val rootType = buf.getShort(0).toInt() and 0xFFFF
        val rootHeaderSize = buf.getShort(2).toInt() and 0xFFFF
        require(rootType == RES_XML_TYPE) { "Not an AXML file (type=0x${rootType.toString(16)})" }

        val spStart = rootHeaderSize
        val spType = buf.getShort(spStart).toInt() and 0xFFFF
        val spHeaderSize = buf.getShort(spStart + 2).toInt() and 0xFFFF
        val spChunkSize = buf.getInt(spStart + 4)
        require(spType == RES_STRING_POOL_TYPE) { "Missing StringPool chunk at $spStart" }

        val stringCount = buf.getInt(spStart + 8)
        val styleCount = buf.getInt(spStart + 12)
        val flags = buf.getInt(spStart + 16)
        val stringsStart = buf.getInt(spStart + 20)
        val stylesStart = buf.getInt(spStart + 24)
        val isUtf8 = (flags and FLAG_UTF8) != 0

        val offsetsBase = spStart + spHeaderSize
        val stringsDataAbs = spStart + stringsStart

        val strings = ArrayList<String>(stringCount)
        for (i in 0 until stringCount) {
            val relOff = buf.getInt(offsetsBase + i * 4)
            val pos = stringsDataAbs + relOff
            val decoded = if (isUtf8) readUtf8String(xmlBytes, pos) else readUtf16String(xmlBytes, pos)
            strings += replacements[decoded] ?: decoded
        }

        // Preserve any trailing style offset table + style data verbatim
        val styleOffsetsBytes = if (styleCount > 0) {
            xmlBytes.copyOfRange(offsetsBase + stringCount * 4, offsetsBase + (stringCount + styleCount) * 4)
        } else ByteArray(0)
        val stylesDataBytes = if (styleCount > 0 && stylesStart > 0) {
            xmlBytes.copyOfRange(spStart + stylesStart, spStart + spChunkSize)
        } else ByteArray(0)

        // Rebuild encoded string data + offset table
        val newOffsets = IntArray(stringCount)
        val newStringsOut = ByteArrayOutputStream()
        for (i in 0 until stringCount) {
            newOffsets[i] = newStringsOut.size()
            if (isUtf8) {
                writeUtf8String(newStringsOut, strings[i])
            } else {
                writeUtf16String(newStringsOut, strings[i])
            }
        }
        // Align string pool payload to 4-byte boundary
        while (newStringsOut.size() % 4 != 0) {
            newStringsOut.write(0)
        }
        val newStringsData = newStringsOut.toByteArray()

        val newStringsStart = spHeaderSize + (stringCount + styleCount) * 4
        val newStylesStart = if (styleCount > 0) newStringsStart + newStringsData.size else 0
        var newChunkSize = newStringsStart + newStringsData.size + stylesDataBytes.size
        val extraPad = (4 - (newChunkSize % 4)) % 4
        newChunkSize += extraPad

        val tailStart = spStart + spChunkSize
        val tailLen = xmlBytes.size - tailStart
        val newTotalSize = rootHeaderSize + newChunkSize + tailLen

        val out = ByteArray(newTotalSize)
        val ob = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)

        // Root AXML header
        System.arraycopy(xmlBytes, 0, out, 0, rootHeaderSize)
        ob.putInt(4, newTotalSize)

        // StringPool header (clear SORTED flag since replacements may alter lexicographical order)
        System.arraycopy(xmlBytes, spStart, out, spStart, spHeaderSize)
        ob.putInt(spStart + 4, newChunkSize)
        ob.putInt(spStart + 8, stringCount)
        ob.putInt(spStart + 12, styleCount)
        ob.putInt(spStart + 16, flags and FLAG_SORTED.inv())
        ob.putInt(spStart + 20, newStringsStart)
        ob.putInt(spStart + 24, newStylesStart)

        // String offsets
        var cursor = offsetsBase
        for (off in newOffsets) {
            ob.putInt(cursor, off)
            cursor += 4
        }
        if (styleOffsetsBytes.isNotEmpty()) {
            System.arraycopy(styleOffsetsBytes, 0, out, cursor, styleOffsetsBytes.size)
            cursor += styleOffsetsBytes.size
        }

        // String data + optional styles + tail XML chunks verbatim
        System.arraycopy(newStringsData, 0, out, spStart + newStringsStart, newStringsData.size)
        if (stylesDataBytes.isNotEmpty()) {
            System.arraycopy(stylesDataBytes, 0, out, spStart + newStylesStart, stylesDataBytes.size)
        }
        System.arraycopy(xmlBytes, tailStart, out, spStart + newChunkSize, tailLen)
        return out
    }

    /**
     * Patches the fixed 128-char UTF-16LE package name inside resources.arsc's ResTable_package header
     * so AssetManager2 / PackageManager sees the exact same package name as AndroidManifest.xml.
     */
    fun patchResourcesArscPackageName(arscBytes: ByteArray, newPackageName: String): ByteArray {
        require(newPackageName.length < 128) { "Package name too long for resources.arsc" }
        val out = arscBytes.copyOf()
        val buf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        if (out.size < 12) return out
        val rootType = buf.getShort(0).toInt() and 0xFFFF
        val rootHeaderSize = buf.getShort(2).toInt() and 0xFFFF
        if (rootType != RES_TABLE_TYPE) return out

        var pos = rootHeaderSize
        while (pos + 8 <= out.size) {
            val type = buf.getShort(pos).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize <= 0 || pos + chunkSize > out.size) break
            if (type == RES_TABLE_PACKAGE_TYPE && chunkSize >= 268) {
                val nameOffset = pos + 12
                // Zero out full 256-byte char16_t[128] slot, then write UTF-16LE chars
                for (i in 0 until 256) out[nameOffset + i] = 0
                for (i in newPackageName.indices) {
                    buf.putShort(nameOffset + i * 2, newPackageName[i].code.toShort())
                }
                break
            }
            pos += chunkSize
        }
        return out
    }

    private fun readUtf8String(data: ByteArray, offset: Int): String {
        var pos = offset
        // Skip UTF-16 length (1 or 2 bytes)
        val u16First = data[pos++].toInt() and 0xFF
        if ((u16First and 0x80) != 0) pos++
        // Read UTF-8 byte length (1 or 2 bytes)
        var u8Len = data[pos++].toInt() and 0xFF
        if ((u8Len and 0x80) != 0) {
            u8Len = ((u8Len and 0x7F) shl 8) or (data[pos++].toInt() and 0xFF)
        }
        return String(data, pos, u8Len, Charsets.UTF_8)
    }

    private fun writeUtf8String(out: ByteArrayOutputStream, s: String) {
        val u16Len = s.length
        val u8Bytes = s.toByteArray(Charsets.UTF_8)
        writeLength8(out, u16Len)
        writeLength8(out, u8Bytes.size)
        out.write(u8Bytes)
        out.write(0)
    }

    private fun writeLength8(out: ByteArrayOutputStream, len: Int) {
        if (len > 0x7F) {
            out.write(((len shr 8) and 0x7F) or 0x80)
            out.write(len and 0xFF)
        } else {
            out.write(len and 0x7F)
        }
    }

    private fun readUtf16String(data: ByteArray, offset: Int): String {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var pos = offset
        var len = buf.getShort(pos).toInt() and 0xFFFF
        pos += 2
        if ((len and 0x8000) != 0) {
            val low = buf.getShort(pos).toInt() and 0xFFFF
            pos += 2
            len = ((len and 0x7FFF) shl 16) or low
        }
        return String(data, pos, len * 2, Charsets.UTF_16LE)
    }

    private fun writeUtf16String(out: ByteArrayOutputStream, s: String) {
        val len = s.length
        if (len > 0x7FFF) {
            val high = ((len shr 16) and 0x7FFF) or 0x8000
            val low = len and 0xFFFF
            out.write(high and 0xFF); out.write((high shr 8) and 0xFF)
            out.write(low and 0xFF); out.write((low shr 8) and 0xFF)
        } else {
            out.write(len and 0xFF); out.write((len shr 8) and 0xFF)
        }
        out.write(s.toByteArray(Charsets.UTF_16LE))
        out.write(0)
        out.write(0)
    }
}
