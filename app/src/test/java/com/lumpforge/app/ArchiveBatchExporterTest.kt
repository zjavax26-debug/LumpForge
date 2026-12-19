package com.lumpforge.app

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ArchiveBatchExporterTest {
    private lateinit var directory: File

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("lumpforge-batch-export").toFile()
    }

    @After
    fun tearDown() {
        directory.deleteRecursively()
    }

    @Test
    fun exportsSelectedEntriesAndKeepsTheirFolders() {
        val source = File(directory, "source.pk3")
        ZipOutputStream(source.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("sprites/TROOA1.png"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("maps/MAP01.txt"))
            zip.write("map MAP01".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("sounds/pistol.wav"))
            zip.write(byteArrayOf(4, 5))
            zip.closeEntry()
        }
        val index = LumpArchiveReader.read(source)
        val selected = listOf(index.entries[2], index.entries[0])
        val output = ByteArrayOutputStream()

        ArchiveBatchExporter.write(source, selected, output)

        val exported = readZip(output.toByteArray())
        assertEquals(listOf("sprites/TROOA1.png", "sounds/pistol.wav"), exported.map { it.first })
        assertTrue(exported[0].second.contentEquals(byteArrayOf(1, 2, 3)))
        assertTrue(exported[1].second.contentEquals(byteArrayOf(4, 5)))
    }

    @Test
    fun duplicateNamesAreRenamedWithoutOverwritingEitherResource() {
        val source = File(directory, "duplicates.zip")
        ZipOutputStream(source.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("sprites/A.png"))
            zip.write(byteArrayOf(1))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("sprites/a.PNG"))
            zip.write(byteArrayOf(2))
            zip.closeEntry()
        }
        val index = LumpArchiveReader.read(source)
        val output = ByteArrayOutputStream()

        ArchiveBatchExporter.write(source, index.entries, output)

        val exported = readZip(output.toByteArray())
        assertEquals(listOf("sprites/A.png", "sprites/a_copy_2.PNG"), exported.map { it.first })
        assertTrue(exported[0].second.contentEquals(byteArrayOf(1)))
        assertTrue(exported[1].second.contentEquals(byteArrayOf(2)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAnEmptySelection() {
        val source = File(directory, "empty.pk3")
        ZipOutputStream(source.outputStream()).use { }
        ArchiveBatchExporter.write(source, emptyList(), ByteArrayOutputStream())
    }

    private fun readZip(bytes: ByteArray): List<Pair<String, ByteArray>> {
        val result = ArrayList<Pair<String, ByteArray>>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                result += entry.name to zip.readBytes()
                zip.closeEntry()
            }
        }
        return result
    }
}
