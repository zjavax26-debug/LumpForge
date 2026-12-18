package com.lumpforge.app

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ArchiveTextCodecTest {
    @Test
    fun decodesAndReencodesUtf8WithBom() {
        val text = "MAPINFO\nmap MAP01 \"Example\""
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val original = bom + text.toByteArray(StandardCharsets.UTF_8)

        val decoded = ArchiveTextCodec.decode(original)
        assertNotNull(decoded)
        assertEquals(text, decoded!!.text)
        assertEquals("UTF-8", decoded.encodingName)
        assertArrayEquals(bom, decoded.byteOrderMark)
        assertArrayEquals(original, ArchiveTextCodec.encode(decoded.text, decoded.encodingName, decoded.byteOrderMark))
    }

    @Test
    fun decodesAndReencodesUtf16LittleEndian() {
        val text = "SNDINFO\nfoo \"DSPISTOL\""
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val original = bom + text.toByteArray(StandardCharsets.UTF_16LE)

        val decoded = ArchiveTextCodec.decode(original)
        assertNotNull(decoded)
        assertEquals(text, decoded!!.text)
        assertEquals("UTF-16LE", decoded.encodingName)
        assertArrayEquals(original, ArchiveTextCodec.encode(decoded.text, decoded.encodingName, decoded.byteOrderMark))
    }

    @Test
    fun fallsBackToWindows1252ForLegacyDoomScripts() {
        val text = " // Caf\u00e9 \u2013 script comment"
        val original = text.toByteArray(Charset.forName("windows-1252"))

        val decoded = ArchiveTextCodec.decode(original)
        assertNotNull(decoded)
        assertEquals(text, decoded!!.text)
        assertEquals("windows-1252", decoded.encodingName.lowercase())
        assertArrayEquals(original, ArchiveTextCodec.encode(decoded.text, decoded.encodingName, decoded.byteOrderMark))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCharactersNotRepresentableByTheOriginalEncoding() {
        ArchiveTextCodec.encode(
            text = "English text with an emoji \uD83D\uDE80",
            encodingName = "windows-1252",
            byteOrderMark = byteArrayOf()
        )
    }

    @Test
    fun rejectsBinaryContentWithNullBytes() {
        assertEquals(null, ArchiveTextCodec.decode(byteArrayOf(0x00, 0x01, 0x02, 0x03)))
    }
}
