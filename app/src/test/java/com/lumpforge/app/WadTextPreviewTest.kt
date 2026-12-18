package com.lumpforge.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WadTextPreviewTest {
    private lateinit var folder: File

    @Before
    fun setUp() {
        folder = Files.createTempDirectory("lumpforge-wad-text-test").toFile()
    }

    @After
    fun tearDown() {
        folder.deleteRecursively()
    }

    @Test
    fun extensionlessDecorateLumpIsClassifiedAndPreviewedAsText() {
        val sourceText = """
            // Example DECORATE actor
            Actor PreviewTest : DoomImp
            {
                Health 60
            }
        """.trimIndent()
        val wadFile = File(folder, "decorate.wad")
        wadFile.writeBytes(createWad(listOf("DECORATE" to sourceText.toByteArray(Charsets.UTF_8))))

        val wadIndex = LumpArchiveReader.read(wadFile)
        val lump = WadReader.read(wadFile.inputStream(), wadFile.length()).lumps.single()
        val preview = ArchivePreviewLoader.load(wadFile, wadIndex.entries.single(), folder)

        assertEquals("Script", lumpCategory(listOf(lump), lump.index))
        assertTrue(ArchivePreviewLoader.isTextFileName("DECORATE"))
        assertEquals(sourceText, preview.text)
        assertNull(preview.bitmap)
    }

    @Test
    fun texturesLumpRemainsInTextureDefinitionCategory() {
        val textures = WadLump(index = 0, name = "TEXTURES", offset = 12L, size = 1L)
        assertEquals("Definición de textura", lumpCategory(listOf(textures), 0))
    }

    private fun createWad(entries: List<Pair<String, ByteArray>>): ByteArray {
        val output = ByteArrayOutputStream()
        output.write("PWAD".toByteArray(Charsets.US_ASCII))
        writeU32(output, entries.size.toLong())
        writeU32(output, 0L)

        val offsets = ArrayList<Long>(entries.size)
        entries.forEach { (_, bytes) ->
            offsets += output.size().toLong()
            output.write(bytes)
        }

        val directoryOffset = output.size().toLong()
        entries.forEachIndexed { index, (name, bytes) ->
            writeU32(output, offsets[index])
            writeU32(output, bytes.size.toLong())
            val nameBytes = ByteArray(8)
            val rawName = name.toByteArray(Charsets.US_ASCII)
            System.arraycopy(rawName, 0, nameBytes, 0, minOf(rawName.size, nameBytes.size))
            output.write(nameBytes)
        }

        val wad = output.toByteArray()
        repeat(4) { shift ->
            wad[8 + shift] = ((directoryOffset ushr (shift * 8)) and 0xFFL).toByte()
        }
        return wad
    }

    private fun writeU32(output: ByteArrayOutputStream, value: Long) {
        repeat(4) { shift ->
            output.write(((value ushr (shift * 8)) and 0xFFL).toInt())
        }
    }
}
