package com.lumpforge.app

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

internal const val MAX_EDITABLE_ARCHIVE_TEXT_BYTES = 256L * 1024L

internal data class DecodedArchiveText(
    val text: String,
    val encodingName: String,
    val byteOrderMark: ByteArray
)

internal object ArchiveTextCodec {
    private val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val utf16LeBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
    private val utf16BeBom = byteArrayOf(0xFE.toByte(), 0xFF.toByte())

    fun decode(bytes: ByteArray): DecodedArchiveText? {
        if (bytes.isEmpty()) {
            return DecodedArchiveText("", StandardCharsets.UTF_8.name(), byteArrayOf())
        }

        val charset: Charset
        val bom: ByteArray
        val offset: Int
        when {
            bytes.startsWith(utf8Bom) -> {
                charset = StandardCharsets.UTF_8
                bom = utf8Bom
                offset = utf8Bom.size
            }
            bytes.startsWith(utf16LeBom) -> {
                charset = StandardCharsets.UTF_16LE
                bom = utf16LeBom
                offset = utf16LeBom.size
            }
            bytes.startsWith(utf16BeBom) -> {
                charset = StandardCharsets.UTF_16BE
                bom = utf16BeBom
                offset = utf16BeBom.size
            }
            else -> {
                val utf8 = decodeStrict(bytes, StandardCharsets.UTF_8)
                if (utf8 != null) {
                    return validate(utf8)?.let {
                        DecodedArchiveText(it, StandardCharsets.UTF_8.name(), byteArrayOf())
                    }
                }
                charset = Charset.forName("windows-1252")
                bom = byteArrayOf()
                offset = 0
            }
        }

        val decoded = decodeStrict(bytes.copyOfRange(offset, bytes.size), charset)
            ?: return null
        val valid = validate(decoded) ?: return null
        return DecodedArchiveText(valid, charset.name(), bom)
    }

    fun encode(text: String, encodingName: String, byteOrderMark: ByteArray): ByteArray {
        val charset = runCatching { Charset.forName(encodingName) }
            .getOrDefault(StandardCharsets.UTF_8)
        require(charset.newEncoder().canEncode(text)) {
            "El texto contiene caracteres que no admite la codificación original (" + encodingName + ")."
        }
        val textBytes = text.toByteArray(charset)
        return if (byteOrderMark.isEmpty()) {
            textBytes
        } else {
            byteOrderMark + textBytes
        }
    }

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

    private fun validate(text: String): String? {
        if (text.any { it == '\u0000' }) return null
        val controls = text.count {
            it.code < 0x20 && it != '\n' && it != '\r' && it != '\t' && it != '\u000C'
        }
        if (text.isNotEmpty() && controls.toDouble() / text.length.toDouble() > 0.02) {
            return null
        }
        return text
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean {
        if (size < prefix.size) return false
        return prefix.indices.all { this[it] == prefix[it] }
    }
}
