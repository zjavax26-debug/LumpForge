package com.lumpforge.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipEntry
import java.nio.file.Files
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LumpArchiveFileWriterTest {
    private lateinit var testDirectory: File

    @Before
    fun setUp() {
        testDirectory = Files.createTempDirectory("lumpforge-archive-test").toFile()
    }

    @After
    fun tearDown() {
        testDirectory.deleteRecursively()
    }

    @Test
    fun overwriteStandaloneImageKeepsVerifiedRecoveryCopy() {
        val source = File(testDirectory, "sprite.png")
        val original = "original-image-content".toByteArray(Charsets.UTF_8)
        val replacement = "edited-image-content".toByteArray(Charsets.UTF_8)
        source.writeBytes(original)

        val backup = LumpArchiveFileWriter.overwriteStandaloneImageSafely(source, replacement)

        val actualBackup = backup ?: error("Expected the original image to be renamed to .bk")
        assertArrayEquals(replacement, source.readBytes())
        assertArrayEquals(original, actualBackup.readBytes())
        assertEquals("sprite.png.bk", actualBackup.name)
    }

    @Test
    fun overwriteStandaloneImageWithoutBackupLeavesNoBkFile() {
        val source = File(testDirectory, "sprite.png")
        val original = "original-image-content".toByteArray(Charsets.UTF_8)
        val replacement = "edited-image-content".toByteArray(Charsets.UTF_8)
        source.writeBytes(original)

        val backup = LumpArchiveFileWriter.overwriteStandaloneImageSafely(
            source,
            replacement,
            createBackup = false
        )

        assertNull(backup)
        assertArrayEquals(replacement, source.readBytes())
        assertFalse(File(testDirectory, "sprite.png.bk").exists())
    }

    @Test
    fun overwriteArchiveWithBackupRenamesOriginalToBk() {
        val source = File(testDirectory, "source.wad")
        val originalEntries = listOf(
            "MAP01" to ByteArray(0),
            "THINGS" to "original things".toByteArray(Charsets.UTF_8),
            "LINEDEFS" to "original lines".toByteArray(Charsets.UTF_8)
        )
        source.writeBytes(createWad(originalEntries))
        val original = source.readBytes()
        val replacement = "edited things".toByteArray(Charsets.UTF_8)

        val backup = LumpArchiveFileWriter.overwriteSafely(
            source = source,
            targetEntryIndex = 1,
            replacementBytes = replacement,
            createBackup = true
        )

        assertEquals("source.wad.bk", backup?.name)
        assertArrayEquals(original, backup!!.readBytes())
        assertArrayEquals(replacement, readWadEntries(source)[1].second)
    }

    @Test
    fun editingExtensionlessDecorateWadLumpPreservesOtherResources() {
        val source = File(testDirectory, "decorate.wad")
        val output = File(testDirectory, "decorate-edited.wad")
        val originalEntries = listOf(
            "PLAYPAL" to byteArrayOf(1, 2, 3),
            "DECORATE" to "Actor Old : DoomImp {}".toByteArray(Charsets.UTF_8),
            "SNDINFO" to "foo DSPISTOL".toByteArray(Charsets.UTF_8)
        )
        source.writeBytes(createWad(originalEntries))
        val editedText = "Actor New : DoomImp { Health 60 }"
        val replacement = ArchiveTextCodec.encode(
            editedText,
            Charsets.UTF_8.name(),
            byteArrayOf()
        )

        LumpArchiveFileWriter.rewriteToFile(
            source = source,
            output = output,
            targetEntryIndex = 1,
            replacementBytes = replacement,
            preserveDuplicates = true
        )

        val entries = readWadEntries(output)
        assertEquals(listOf("PLAYPAL", "DECORATE", "SNDINFO"), entries.map { it.first })
        assertArrayEquals(originalEntries[0].second, entries[0].second)
        assertArrayEquals(replacement, entries[1].second)
        assertArrayEquals(originalEntries[2].second, entries[2].second)
    }

    @Test
    fun overwriteArchiveWithoutBackupLeavesNoBkFile() {
        val source = File(testDirectory, "source.wad")
        source.writeBytes(
            createWad(
                listOf(
                    "MAP01" to ByteArray(0),
                    "THINGS" to "original things".toByteArray(Charsets.UTF_8)
                )
            )
        )

        val backup = LumpArchiveFileWriter.overwriteSafely(
            source = source,
            targetEntryIndex = 1,
            replacementBytes = "edited things".toByteArray(Charsets.UTF_8),
            createBackup = false
        )

        assertNull(backup)
        assertArrayEquals("edited things".toByteArray(Charsets.UTF_8), readWadEntries(source)[1].second)
        assertFalse(File(testDirectory, "source.wad.bk").exists())
    }

    @Test
    fun existingBkFileIsNeverOverwritten() {
        val source = File(testDirectory, "source.wad")
        source.writeBytes(createWad(listOf("THINGS" to "old".toByteArray(Charsets.UTF_8))))
        val existingBackup = File(testDirectory, "source.wad.bk")
        val sentinel = "previous backup".toByteArray(Charsets.UTF_8)
        existingBackup.writeBytes(sentinel)

        val backup = LumpArchiveFileWriter.overwriteSafely(
            source = source,
            targetEntryIndex = 0,
            replacementBytes = "new".toByteArray(Charsets.UTF_8),
            createBackup = true
        )

        assertEquals("source-1.wad.bk", backup?.name)
        assertArrayEquals(sentinel, existingBackup.readBytes())
        assertArrayEquals("old".toByteArray(Charsets.UTF_8), readWadEntries(backup!!)[0].second)
    }

    @Test
    fun rewriteZipPreservesRepeatedEntryNamesAndOrder() {
        val source = File(testDirectory, "source.zip")
        val output = File(testDirectory, "output.zip")
        source.writeBytes(createZipWithDuplicateNames())

        val replacement = "edited sprite".toByteArray(Charsets.UTF_8)
        LumpArchiveFileWriter.rewriteToFile(
            source = source,
            output = output,
            targetEntryIndex = 1,
            replacementBytes = replacement,
            preserveDuplicates = true
        )

        val entries = readEntries(output)
        assertEquals(listOf("AR4CJ0.png", "AR4CJ0.png"), entries.map { it.first })
        assertArrayEquals("first sprite".toByteArray(Charsets.UTF_8), entries[0].second)
        assertArrayEquals(replacement, entries[1].second)
    }

    @Test
    fun batchEditKeepsEveryExplicitlyEditedDuplicateOccurrence() {
        val source = File(testDirectory, "duplicate-source.zip")
        val output = File(testDirectory, "duplicate-output.zip")
        source.writeBytes(createZipWithDuplicateNames())
        val firstReplacement = "edited first occurrence".toByteArray()
        val secondReplacement = "edited second occurrence".toByteArray()

        LumpArchiveFileWriter.rewriteToFile(
            source = source,
            output = output,
            replacements = listOf(
                LumpArchiveReplacement(
                    entryIndex = 0,
                    entryName = "AR4CJ0.png",
                    replacementBytes = firstReplacement,
                    removeDuplicateSiblings = true
                ),
                LumpArchiveReplacement(
                    entryIndex = 1,
                    entryName = "AR4CJ0.png",
                    replacementBytes = secondReplacement
                )
            )
        )

        val entries = readEntries(output)
        assertEquals(listOf("AR4CJ0.png", "AR4CJ0.png"), entries.map { it.first })
        assertArrayEquals(firstReplacement, entries[0].second)
        assertArrayEquals(secondReplacement, entries[1].second)
    }

    @Test
    fun batchOverwriteCreatesOnlyOneBackupForAllEdits() {
        val source = File(testDirectory, "batch-original.wad")
        val originals = listOf(
            "PLAYPAL" to byteArrayOf(1, 2, 3),
            "COLORMAP" to byteArrayOf(4, 5, 6),
            "MAPINFO" to "map MAP01 {}".toByteArray()
        )
        source.writeBytes(createWad(originals))
        val firstReplacement = byteArrayOf(7, 7, 7)
        val secondReplacement = "map MAP02 {}".toByteArray()

        val backup = LumpArchiveFileWriter.overwriteSafely(
            source = source,
            replacements = listOf(
                LumpArchiveReplacement(0, "PLAYPAL", firstReplacement),
                LumpArchiveReplacement(2, "MAPINFO", secondReplacement)
            ),
            createBackup = true
        )

        assertTrue(backup?.isFile == true)
        assertArrayEquals(originals[0].second, readWadEntries(requireNotNull(backup))[0].second)
        assertEquals("map MAP01 {}", String(readWadEntries(requireNotNull(backup))[2].second))
        val rewritten = readWadEntries(source)
        assertArrayEquals(firstReplacement, rewritten[0].second)
        assertEquals("map MAP02 {}", String(rewritten[2].second))
    }

    @Test
    fun editingZipTextResourcePreservesOtherEntriesAndTheirOrder() {
        val source = File(testDirectory, "scripts.pk3")
        val output = File(testDirectory, "edited.pk3")
        val originalMapInfo = "map MAP01 \"Original\"".toByteArray(Charsets.UTF_8)
        val originalSprite = byteArrayOf(1, 2, 3, 4)
        val zipBytes = ByteArrayOutputStream().also { buffer ->
            ZipOutputStream(buffer).use { zip ->
                zip.putNextEntry(ZipEntry("MAPINFO"))
                zip.write(originalMapInfo)
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("sprites/TROOA1.png"))
                zip.write(originalSprite)
                zip.closeEntry()
            }
        }.toByteArray()
        source.writeBytes(zipBytes)

        val editedText = "map MAP01 \"Edited\"\n"
        val replacement = ArchiveTextCodec.encode(
            text = editedText,
            encodingName = Charsets.UTF_8.name(),
            byteOrderMark = byteArrayOf()
        )
        LumpArchiveFileWriter.rewriteToFile(
            source = source,
            output = output,
            targetEntryIndex = 0,
            replacementBytes = replacement,
            replacementEntryName = "MAPINFO",
            preserveDuplicates = true
        )

        val entries = readEntries(output)
        assertEquals(listOf("MAPINFO", "sprites/TROOA1.png"), entries.map { it.first })
        assertArrayEquals(replacement, entries[0].second)
        assertArrayEquals(originalSprite, entries[1].second)
        assertEquals(editedText, ArchiveTextCodec.decode(entries[0].second)?.text)
    }

    @Test
    fun removeDuplicatesKeepsTheEditedOccurrence() {
        val source = File(testDirectory, "source.zip")
        val output = File(testDirectory, "output.zip")
        source.writeBytes(createZipWithDuplicateNames())

        val replacement = "edited sprite".toByteArray(Charsets.UTF_8)
        LumpArchiveFileWriter.rewriteToFile(
            source = source,
            output = output,
            targetEntryIndex = 1,
            replacementBytes = replacement,
            preserveDuplicates = false
        )

        val entries = readEntries(output)
        assertEquals(1, entries.size)
        assertEquals("AR4CJ0.png", entries.single().first)
        assertArrayEquals(replacement, entries.single().second)
    }

    @Test
    fun removeDuplicatesKeepsSameNamedLumpsInDifferentMaps() {
        val source = File(testDirectory, "source.wad")
        val output = File(testDirectory, "output.wad")
        source.writeBytes(
            createWad(
                listOf(
                    "MAP01" to ByteArray(0),
                    "THINGS" to "map one things".toByteArray(),
                    "LINEDEFS" to "map one lines".toByteArray(),
                    "MAP02" to ByteArray(0),
                    "THINGS" to "map two things".toByteArray(),
                    "LINEDEFS" to "map two lines".toByteArray(),
                    "DUPLUMP" to "first global copy".toByteArray(),
                    "DUPLUMP" to "second global copy".toByteArray()
                )
            )
        )
        LumpArchiveFileWriter.rewriteToFile(
            source = source, output = output, targetEntryIndex = 1,
            replacementBytes = "edited map one things".toByteArray(),
            preserveDuplicates = false
        )
        val entries = readWadEntries(output)
        assertEquals(
            listOf(
                "MAP01", "THINGS", "LINEDEFS", "MAP02",
                "THINGS", "LINEDEFS", "DUPLUMP", "DUPLUMP"
            ),
            entries.map { it.first }
        )
        assertArrayEquals("edited map one things".toByteArray(), entries[1].second)
        assertArrayEquals("map two things".toByteArray(), entries[4].second)
        assertArrayEquals("first global copy".toByteArray(), entries[6].second)
        assertArrayEquals("second global copy".toByteArray(), entries[7].second)
    }

    @Test
    fun removeSelectedWadDuplicateGroupDoesNotRemoveOtherDuplicateGroups() {
        val source = File(testDirectory, "duplicates.wad")
        val output = File(testDirectory, "duplicates-edited.wad")
        source.writeBytes(
            createWad(
                listOf(
                    "MAP01" to ByteArray(0),
                    "DUPLUMP" to "first selected group".toByteArray(),
                    "DUPLUMP" to "second selected group".toByteArray(),
                    "OTHER" to "first unrelated group".toByteArray(),
                    "OTHER" to "second unrelated group".toByteArray()
                )
            )
        )

        LumpArchiveFileWriter.rewriteToFile(
            source = source,
            output = output,
            targetEntryIndex = 2,
            replacementBytes = "edited selected duplicate".toByteArray(),
            preserveDuplicates = false
        )

        val entries = readWadEntries(output)
        assertEquals(
            listOf("MAP01", "DUPLUMP", "OTHER", "OTHER"),
            entries.map { it.first }
        )
        assertArrayEquals("edited selected duplicate".toByteArray(), entries[1].second)
        assertArrayEquals("first unrelated group".toByteArray(), entries[2].second)
        assertArrayEquals("second unrelated group".toByteArray(), entries[3].second)
    }

    @Test
    fun batchRewriteWadAppliesMultipleLumpEditsInOnePass() {
        val source = File(testDirectory, "batch-source.wad")
        val output = File(testDirectory, "batch-output.wad")
        val original = listOf(
            "PLAYPAL" to byteArrayOf(1, 2, 3),
            "DECORATE" to "Actor Old {}".toByteArray(),
            "MAPINFO" to "map MAP01 {}".toByteArray(),
            "SNDINFO" to "foo DSPISTOL".toByteArray()
        )
        source.writeBytes(createWad(original))
        val decorate = "Actor New {}".toByteArray()
        val mapInfo = "map MAP02 {}".toByteArray()

        LumpArchiveFileWriter.rewriteToFile(
            source = source,
            output = output,
            replacements = listOf(
                LumpArchiveReplacement(1, "DECORATE", decorate),
                LumpArchiveReplacement(2, "MAPINFO", mapInfo)
            )
        )

        val entries = readWadEntries(output)
        assertEquals(listOf("PLAYPAL", "DECORATE", "MAPINFO", "SNDINFO"), entries.map { it.first })
        assertArrayEquals(original[0].second, entries[0].second)
        assertArrayEquals(decorate, entries[1].second)
        assertArrayEquals(mapInfo, entries[2].second)
        assertArrayEquals(original[3].second, entries[3].second)
    }

    @Test
    fun batchRewriteZipCopiesUntouchedCompressedPayloadsVerbatim() {
        val source = File(testDirectory, "raw-copy-source.pk3")
        val output = File(testDirectory, "raw-copy-output.pk3")
        val first = ByteArray(96 * 1024) { (it % 239).toByte() }
        val changed = ByteArray(64 * 1024) { (it % 181).toByte() }
        val last = ByteArray(80 * 1024) { (it % 197).toByte() }
        ZipOutputStream(source.outputStream()).use { zip ->
            listOf(
                "sprites/FIRST.png" to first,
                "sprites/CHANGED.png" to changed,
                "scripts/MAPINFO" to last
            ).forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        val sourceIndex = LumpArchiveReader.read(source)

        LumpArchiveFileWriter.rewriteToFile(
            source = source,
            output = output,
            replacements = listOf(
                LumpArchiveReplacement(
                    entryIndex = 1,
                    entryName = "sprites/CHANGED.png",
                    replacementBytes = "new sprite content".toByteArray()
                )
            )
        )

        val outputIndex = LumpArchiveReader.read(output)
        assertArrayEquals(
            readCompressedPayload(source, sourceIndex.entries[0]),
            readCompressedPayload(output, outputIndex.entries[0])
        )
        assertArrayEquals(
            readCompressedPayload(source, sourceIndex.entries[2]),
            readCompressedPayload(output, outputIndex.entries[2])
        )
        assertArrayEquals(
            "new sprite content".toByteArray(),
            LumpArchiveReader.readEntry(output, outputIndex.entries[1])
        )
    }

    @Test
    fun batchRewriteZipPreservesArchiveAndEntryCommentsAndExtraFields() {
        val source = File(testDirectory, "metadata-source.pk3")
        val output = File(testDirectory, "metadata-output.pk3")
        val extra = byteArrayOf(0xFE.toByte(), 0xCA.toByte(), 2, 0, 7, 8)
        ZipOutputStream(source.outputStream()).use { zip ->
            zip.setComment("PK3 archive metadata")
            zip.putNextEntry(ZipEntry("scripts/EDITME.txt"))
            zip.write("before".toByteArray())
            zip.closeEntry()
            val metadataEntry = ZipEntry("sprites/METADATA.png").apply {
                comment = "sprite entry comment"
                time = 1_700_000_000_000L
                this.extra = extra
            }
            zip.putNextEntry(metadataEntry)
            zip.write(byteArrayOf(1, 2, 3, 4))
            zip.closeEntry()
        }
        val originalIndex = LumpArchiveReader.read(source)
        val originalMetadata = originalIndex.entries[1]

        LumpArchiveFileWriter.rewriteToFile(
            source = source,
            output = output,
            replacements = listOf(
                LumpArchiveReplacement(0, "scripts/EDITME.txt", "after".toByteArray())
            )
        )

        val rebuilt = LumpArchiveReader.read(output)
        val rebuiltMetadata = rebuilt.entries[1]
        assertEquals("PK3 archive metadata", String(rebuilt.archiveComment))
        assertEquals("sprite entry comment", String(rebuiltMetadata.zipComment))
        assertEquals(originalMetadata.zipDosTime, rebuiltMetadata.zipDosTime)
        assertEquals(originalMetadata.zipDosDate, rebuiltMetadata.zipDosDate)
        assertArrayEquals(originalMetadata.zipLocalExtra, rebuiltMetadata.zipLocalExtra)
        assertArrayEquals(originalMetadata.zipCentralExtra, rebuiltMetadata.zipCentralExtra)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), LumpArchiveReader.readEntry(output, rebuiltMetadata))
    }

    @Test
    fun batchWadSectorLumpReplacementPreservesOtherSectorsAndResources() {
        val source = File(testDirectory, "sector-source.wad")
        val output = File(testDirectory, "sector-output.wad")
        val originalSectors = ByteArray(WadSectorCodec.RECORD_SIZE * 3) { it.toByte() }
        source.writeBytes(
            createWad(
                listOf(
                    "MAP01" to ByteArray(0),
                    "SECTORS" to originalSectors,
                    "THINGS" to byteArrayOf(7, 8, 9)
                )
            )
        )
        val replacementSectors = originalSectors.copyOf()
        val firstSector = ByteArray(WadSectorCodec.RECORD_SIZE) { 0x11.toByte() }
        val secondSector = ByteArray(WadSectorCodec.RECORD_SIZE) { 0x5A.toByte() }
        System.arraycopy(firstSector, 0, replacementSectors, 0, firstSector.size)
        System.arraycopy(
            secondSector,
            0,
            replacementSectors,
            WadSectorCodec.RECORD_SIZE,
            secondSector.size
        )

        LumpArchiveFileWriter.rewriteToFile(
            source = source,
            output = output,
            replacements = listOf(
                LumpArchiveReplacement(
                    entryIndex = 1,
                    entryName = "SECTORS",
                    replacementBytes = replacementSectors
                )
            )
        )

        val entries = readWadEntries(output)
        assertArrayEquals(replacementSectors, entries[1].second)
        assertArrayEquals(byteArrayOf(7, 8, 9), entries[2].second)
    }

    @Test
    fun batchRewriteZipEditsSeveralEntriesAndKeepsTheirOrder() {
        val source = File(testDirectory, "batch-source.pk3")
        val output = File(testDirectory, "batch-output.pk3")
        val originals = listOf(
            "MAPINFO" to "map MAP01 {}".toByteArray(),
            "sprites/TROOA1.png" to byteArrayOf(1, 2, 3),
            "SNDINFO" to "foo DSPISTOL".toByteArray()
        )
        ZipOutputStream(source.outputStream()).use { zip ->
            originals.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        val mapInfo = "map MAP02 {}".toByteArray()
        val sprite = byteArrayOf(9, 8, 7, 6)

        LumpArchiveFileWriter.rewriteToFile(
            source = source,
            output = output,
            replacements = listOf(
                LumpArchiveReplacement(0, "MAPINFO", mapInfo),
                LumpArchiveReplacement(1, "sprites/TROOA1.png", sprite)
            )
        )

        val entries = readEntries(output)
        assertEquals(listOf("MAPINFO", "sprites/TROOA1.png", "SNDINFO"), entries.map { it.first })
        assertArrayEquals(mapInfo, entries[0].second)
        assertArrayEquals(sprite, entries[1].second)
        assertArrayEquals(originals[2].second, entries[2].second)
    }

    private fun createWad(entries: List<Pair<String, ByteArray>>): ByteArray {
        val output = ByteArrayOutputStream()
        output.write("PWAD".toByteArray(Charsets.US_ASCII))
        writeU32(output, entries.size.toLong())
        writeU32(output, 0L)
        val offsets = ArrayList<Long>(entries.size)
        entries.forEach { (_, bytes) ->
            offsets.add(output.size().toLong())
            output.write(bytes)
        }
        val directoryOffset = output.size().toLong()
        entries.forEachIndexed { index, (name, bytes) ->
            writeU32(output, offsets[index])
            writeU32(output, bytes.size.toLong())
            val nameBytes = ByteArray(8)
            val sourceName = name.toByteArray(Charsets.US_ASCII)
            System.arraycopy(sourceName, 0, nameBytes, 0, minOf(8, sourceName.size))
            output.write(nameBytes)
        }
        val wad = output.toByteArray()
        writeU32At(wad, 8, directoryOffset)
        return wad
    }

    private fun readWadEntries(file: File): List<Pair<String, ByteArray>> {
        val result = ArrayList<Pair<String, ByteArray>>()
        java.io.RandomAccessFile(file, "r").use { input ->
            input.seek(4L)
            val count = readU32(input)
            val directoryOffset = readU32(input)
            for (index in 0 until count.toInt()) {
                input.seek(directoryOffset + index * 16L)
                val offset = readU32(input)
                val size = readU32(input)
                val nameBytes = ByteArray(8).also { input.readFully(it) }
                val name = String(nameBytes, Charsets.US_ASCII).trimEnd { it == 0.toChar() || it == ' ' }
                val bytes = ByteArray(size.toInt())
                input.seek(offset)
                input.readFully(bytes)
                result.add(name to bytes)
            }
        }
        return result
    }

    private fun writeU32(output: ByteArrayOutputStream, value: Long) {
        repeat(4) { shift -> output.write(((value ushr (shift * 8)) and 0xFFL).toInt()) }
    }

    private fun writeU32At(output: ByteArray, offset: Int, value: Long) {
        repeat(4) { shift ->
            output[offset + shift] = ((value ushr (shift * 8)) and 0xFFL).toByte()
        }
    }

    private fun readU32(input: java.io.RandomAccessFile): Long {
        val b0 = input.readUnsignedByte().toLong()
        val b1 = input.readUnsignedByte().toLong()
        val b2 = input.readUnsignedByte().toLong()
        val b3 = input.readUnsignedByte().toLong()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun readCompressedPayload(file: File, entry: LumpArchiveEntry): ByteArray {
        val offset = requireNotNull(entry.zipDataOffset)
        require(entry.compressedSize in 0L..Int.MAX_VALUE.toLong())
        return java.io.RandomAccessFile(file, "r").use { input ->
            input.seek(offset)
            ByteArray(entry.compressedSize.toInt()).also { input.readFully(it) }
        }
    }

    private fun createZipWithDuplicateNames(): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("AR4CJ0.png"))
            zip.write("first sprite".toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            // Use a temporary distinct name because the JDK writer refuses
            // duplicate names. The local and central directory names are
            // patched to the same length after the fixture is complete.
            zip.putNextEntry(ZipEntry("BR4CJ0.png"))
            zip.write("second sprite".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return replaceAll(
            output.toByteArray(),
            "BR4CJ0.png".toByteArray(Charsets.UTF_8),
            "AR4CJ0.png".toByteArray(Charsets.UTF_8)
        )
    }

    private fun replaceAll(data: ByteArray, search: ByteArray, replacement: ByteArray): ByteArray {
        require(search.size == replacement.size)
        val result = data.copyOf()
        var replacements = 0
        var index = 0
        while (index <= result.size - search.size) {
            var matches = true
            for (offset in search.indices) {
                if (result[index + offset] != search[offset]) {
                    matches = false
                    break
                }
            }
            if (matches) {
                System.arraycopy(replacement, 0, result, index, replacement.size)
                replacements++
                index += search.size
            } else {
                index++
            }
        }
        check(replacements >= 2) { "Expected to patch both ZIP entry names." }
        return result
    }

    private fun readEntries(file: File): List<Pair<String, ByteArray>> {
        val result = ArrayList<Pair<String, ByteArray>>()
        ZipInputStream(FileInputStream(file)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val bytes = if (entry.isDirectory) ByteArray(0) else zip.readBytes()
                result.add(entry.name to bytes)
                zip.closeEntry()
            }
        }
        return result
    }
}
