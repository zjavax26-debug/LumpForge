package com.lumpforge.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertArrayEquals
import org.junit.Before
import org.junit.Test

class LumpArchiveReaderTest {
    private lateinit var folder: File

    @Before fun setUp() {
        folder = Files.createTempDirectory("lumpforge-reader-test").toFile()
    }

    @After fun tearDown() {
        folder.deleteRecursively()
    }

    @Test fun indexesAllZipFilesAndPreservesDuplicateOccurrences() {
        val file = File(folder, "sample.pk3")
        createZip(file,
            "sprites/TROOA1.png" to byteArrayOf(1, 2, 3),
            "MAPINFO" to "map info".toByteArray(),
            "sprites/TROOA1.png" to byteArrayOf(4, 5, 6)
        )
        val index = LumpArchiveReader.read(file)
        assertEquals("PK3/ZIP", index.archiveType)
        assertEquals(3, index.entries.size)
        assertEquals(listOf(0, 2), index.duplicates.single().entryIndices)
        assertTrue(index.entries[0].zipDuplicate)
        assertTrue(index.entries[2].zipDuplicate)
        assertEquals(byteArrayOf(1, 2, 3).toList(), LumpArchiveReader.readEntry(file, index.entries[0]).toList())
        assertEquals(byteArrayOf(4, 5, 6).toList(), LumpArchiveReader.readEntry(file, index.entries[2]).toList())
    }

    @Test fun recoversDeflatedZipEntriesWhenCentralDirectoryIsMissing() {
        val file = File(folder, "recovery.pk3")
        val sprite = ByteArray(48 * 1024) { index -> (index % 251).toByte() }
        val mapInfo = "map MAP01 { levelname = \"Recovery test\" }".toByteArray()
        createZip(
            file,
            "sprites/RECOVA0.png" to sprite,
            "MAPINFO" to mapInfo
        )

        val original = file.readBytes()
        val centralSignature = byteArrayOf(0x50, 0x4B, 0x01, 0x02)
        val centralOffset = (0..original.size - centralSignature.size).firstOrNull { offset ->
            original.copyOfRange(offset, offset + centralSignature.size).contentEquals(centralSignature)
        } ?: throw AssertionError("The ZIP central directory was not found.")
        file.writeBytes(original.copyOfRange(0, centralOffset))

        val index = LumpArchiveReader.read(file)
        assertTrue(index.recoveredFromLocalHeaders)
        assertEquals(listOf("sprites/RECOVA0.png", "MAPINFO"), index.entries.map { it.name })
        assertArrayEquals(sprite, LumpArchiveReader.readEntry(file, index.entries[0]))
        assertArrayEquals(mapInfo, LumpArchiveReader.readEntry(file, index.entries[1]))
    }

    @Test fun keepsZipArchiveCommentAndEntryMetadataInIndex() {
        val file = File(folder, "metadata.pk3")
        val extra = byteArrayOf(0xFE.toByte(), 0xCA.toByte(), 2, 0, 7, 8)
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.setComment("LumpForge archive comment")
            val entry = ZipEntry("scripts/MAPINFO").apply {
                comment = "resource comment"
                time = 1_700_000_000_000L
                this.extra = extra
            }
            zip.putNextEntry(entry)
            zip.write("map MAP01 {}".toByteArray())
            zip.closeEntry()
        }

        val index = LumpArchiveReader.read(file)
        assertFalse(
            "The valid central directory should be used. Fallback reason: " + index.recoveryReason,
            index.recoveredFromLocalHeaders
        )
        assertEquals(
            "archive comment bytes=" + index.archiveComment.toList(),
            "LumpForge archive comment",
            String(index.archiveComment, Charsets.UTF_8)
        )
        val entry = index.entries.single()
        assertEquals("resource comment", String(entry.zipComment))
        assertTrue(entry.zipLocalExtra.isNotEmpty())
        assertTrue(entry.zipCentralExtra.isNotEmpty())
        assertTrue(entry.zipDataOffset != null)
    }

    @Test fun flagsUnsafeZipPathsWithoutExtractingThem() {
        val file = File(folder, "unsafe.zip")
        createZip(file,
            "../outside.txt" to byteArrayOf(1),
            "/absolute/path.txt" to byteArrayOf(2),
            "safe/file.txt" to byteArrayOf(3)
        )
        val index = LumpArchiveReader.read(file)
        assertTrue(index.entries[0].unsafePath)
        assertTrue(index.entries[1].unsafePath)
        assertFalse(index.entries[2].unsafePath)
    }

    @Test fun countsWadLumpDuplicatesButScopesMapLocalNames() {
        val file = File(folder, "maps.wad")
        file.writeBytes(createWad(listOf(
            "MAP01" to ByteArray(0),
            "THINGS" to byteArrayOf(1),
            "LINEDEFS" to byteArrayOf(2),
            "MAP02" to ByteArray(0),
            "THINGS" to byteArrayOf(3),
            "LINEDEFS" to byteArrayOf(4),
            "GLOBAL" to byteArrayOf(5),
            "GLOBAL" to byteArrayOf(6)
        )))
        val index = LumpArchiveReader.read(file)
        assertEquals(1, index.duplicates.size)
        assertEquals("GLOBAL", index.duplicates.single().displayName)
    }

    @Test fun readsOnlyTheRequestedPrefixOfASelectedZipEntry() {
        val file = File(folder, "preview.pk3")
        val content = ByteArray(128 * 1024) { index ->
            ('A'.code + index % 26).toByte()
        }
        createZip(file, "scripts/MAPINFO" to content)

        val index = LumpArchiveReader.read(file)
        val preview = LumpArchiveReader.readEntryPreview(
            file,
            index.entries.single(),
            maxBytes = 1024
        )

        assertEquals(1024, preview.size)
        assertEquals(content.copyOfRange(0, 1024).toList(), preview.toList())
    }

    private fun createZip(file: File, vararg entries: Pair<String, ByteArray>) {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEachIndexed { index, pair ->
                val actualName = if (index == 2 && pair.first == "sprites/TROOA1.png") {
                    "sprites/TROOA2.png"
                } else pair.first
                zip.putNextEntry(ZipEntry(actualName))
                zip.write(pair.second)
                zip.closeEntry()
            }
        }
        val bytes = out.toByteArray()
        if (entries.size >= 3 && entries[0].first == entries[2].first) {
            val from = "sprites/TROOA2.png".toByteArray()
            val to = "sprites/TROOA1.png".toByteArray()
            for (i in 0..bytes.size - from.size) {
                if (bytes.copyOfRange(i, i + from.size).contentEquals(from)) {
                    System.arraycopy(to, 0, bytes, i, to.size)
                }
            }
        }
        file.writeBytes(bytes)
    }

    private fun createWad(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("PWAD".toByteArray(Charsets.US_ASCII))
        writeU32(out, entries.size.toLong())
        writeU32(out, 0L)
        val offsets = ArrayList<Long>()
        entries.forEach { (_, bytes) -> offsets += out.size().toLong(); out.write(bytes) }
        val directoryOffset = out.size().toLong()
        entries.forEachIndexed { index, entry ->
            writeU32(out, offsets[index])
            writeU32(out, entry.second.size.toLong())
            val name = ByteArray(8)
            val bytes = entry.first.toByteArray(Charsets.US_ASCII)
            System.arraycopy(bytes, 0, name, 0, minOf(bytes.size, 8))
            out.write(name)
        }
        val result = out.toByteArray()
        writeU32At(result, 8, directoryOffset)
        return result
    }

    private fun writeU32(out: ByteArrayOutputStream, value: Long) {
        repeat(4) { i -> out.write(((value ushr (i * 8)) and 0xFFL).toInt()) }
    }

    private fun writeU32At(out: ByteArray, offset: Int, value: Long) {
        repeat(4) { i -> out[offset + i] = ((value ushr (i * 8)) and 0xFFL).toByte() }
    }
}
