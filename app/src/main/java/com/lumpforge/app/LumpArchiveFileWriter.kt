package com.lumpforge.app

import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.OutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Calendar
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipInputStream

/**
 * Disk-backed WAD/PK3 rebuild used by the archive workspace.
 * The source archive is never modified during the rebuild.
 */
internal data class LumpArchiveReplacement(
    val entryIndex: Int,
    val entryName: String,
    val replacementBytes: ByteArray,
    val removeDuplicateSiblings: Boolean = false
)

internal object LumpArchiveFileWriter {
    private const val BUFFER_SIZE = 64 * 1024
    private const val MAX_METADATA_ENTRIES = 100_000L

    fun rewriteToFile(
        source: File,
        output: File,
        targetEntryIndex: Int,
        replacementBytes: ByteArray,
        replacementEntryName: String? = null,
        preserveDuplicates: Boolean = true
    ) = rewriteToFile(
        source,
        output,
        listOf(
            LumpArchiveReplacement(
                entryIndex = targetEntryIndex,
                entryName = replacementEntryName.orEmpty(),
                replacementBytes = replacementBytes,
                removeDuplicateSiblings = !preserveDuplicates
            )
        )
    )

    /**
     * Rebuilds an archive once with every queued replacement. A duplicate group is
     * collapsed only when a queued replacement requests it; all explicitly edited
     * occurrences in that same group remain in the output.
     */
    fun rewriteToFile(
        source: File,
        output: File,
        replacements: List<LumpArchiveReplacement>
    ) {
        require(source.isFile && source.canRead()) { "The source archive cannot be read." }
        require(source.absoluteFile != output.absoluteFile) { "The output must not be the source archive." }
        require(output.parentFile?.isDirectory == true) { "The output directory is unavailable." }
        require(replacements.isNotEmpty()) { "There are no archive changes to write." }
        require(replacements.map { it.entryIndex }.distinct().size == replacements.size) {
            "An archive entry has more than one pending replacement."
        }
        replacements.forEach { replacement ->
            require(replacement.entryIndex >= 0) { "Invalid archive entry index." }
            require(replacement.replacementBytes.isNotEmpty()) { "A replacement resource cannot be empty." }
        }

        when {
            LumpArchiveReader.isWad(source) -> rewriteWad(source, output, replacements)
            LumpArchiveReader.isZip(source) -> rewriteZip(source, output, replacements)
            else -> throw IllegalArgumentException("The source is not a supported WAD or PK3/ZIP archive.")
        }
    }

    /**
     * Creates one validated sibling archive, then atomically installs it with a
     * single backup of the original regardless of how many lumps were edited.
     */
    fun overwriteSafely(
        source: File,
        targetEntryIndex: Int,
        replacementBytes: ByteArray,
        replacementEntryName: String? = null,
        preserveDuplicates: Boolean = true,
        createBackup: Boolean = true
    ): File? = overwriteSafely(
        source,
        listOf(
            LumpArchiveReplacement(
                targetEntryIndex,
                replacementEntryName.orEmpty(),
                replacementBytes,
                removeDuplicateSiblings = !preserveDuplicates
            )
        ),
        createBackup
    )

    fun overwriteSafely(
        source: File,
        replacements: List<LumpArchiveReplacement>,
        createBackup: Boolean = true
    ): File? {
        val parent = source.absoluteFile.parentFile
            ?: throw IllegalArgumentException("The original archive has no parent directory.")
        require(source.isFile && source.canWrite()) {
            "The original archive is not writable. Choose Save archive copy instead."
        }

        val temp = File.createTempFile(".lumpforge-rebuild-", ".tmp", parent)
        try {
            rewriteToFile(source, temp, replacements)
            LumpArchiveReader.read(temp)
            return installValidatedReplacement(temp, source, createBackup)
        } finally {
            temp.delete()
        }
    }

    /**
     * Encodes the image before this call, writes it to a sibling temporary file,
     * then installs it using the same optional .bk/atomic-replace procedure.
     */
    fun overwriteStandaloneImageSafely(
        source: File,
        replacementBytes: ByteArray,
        createBackup: Boolean = true
    ): File? {
        val parent = source.absoluteFile.parentFile
            ?: throw IllegalArgumentException("The original image has no parent directory.")
        require(source.isFile && source.canWrite()) {
            "The original image is not writable."
        }
        require(replacementBytes.isNotEmpty()) { "The replacement image is empty." }

        val temp = File.createTempFile(".lumpforge-image-", ".tmp", parent)
        try {
            FileOutputStream(temp).use { output ->
                output.write(replacementBytes)
                output.flush()
                output.fd.sync()
            }
            return installValidatedReplacement(temp, source, createBackup)
        } finally {
            temp.delete()
        }
    }

    /**
     * Installs a completed multi-entry archive rebuild. The prepared output is
     * copied beside the source, parsed for validation, then atomically installed
     * using the same optional .bk backup policy as a single-entry overwrite.
     */
    fun overwritePreparedArchiveSafely(
        source: File,
        preparedArchive: File,
        createBackup: Boolean = true
    ): File? {
        require(source.absoluteFile != preparedArchive.absoluteFile) {
            "The prepared archive must not be the original file."
        }
        require(source.isFile && source.canWrite()) {
            "The original archive is not writable. Choose Save archive copy instead."
        }
        require(preparedArchive.isFile && preparedArchive.canRead() && preparedArchive.length() > 0L) {
            "The prepared archive is missing or empty."
        }
        val parent = source.absoluteFile.parentFile
            ?: throw IllegalArgumentException("The original archive has no parent directory.")
        val sibling = File.createTempFile(".lumpforge-rebuild-", ".tmp", parent)
        try {
            FileInputStream(preparedArchive).use { input ->
                FileOutputStream(sibling).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
            LumpArchiveReader.read(sibling)
            return installValidatedReplacement(sibling, source, createBackup)
        } finally {
            sibling.delete()
        }
    }

    /**
     * No backup: replace the original atomically in one operation.
     * Backup enabled: atomically rename original to a sibling .bk, then rename
     * the validated temp into the original name. If the second rename fails,
     * attempt to restore the original; never delete the .bk on a failed install.
     */
    private fun installValidatedReplacement(
        temp: File,
        source: File,
        createBackup: Boolean
    ): File? {
        if (!createBackup) {
            try {
                Files.move(
                    temp.toPath(),
                    source.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (error: Exception) {
                throw IllegalStateException(
                    "Atomic replacement is not supported here. The original was left untouched.",
                    error
                )
            }
            return null
        }

        val backup = nextBackupFile(source)
        try {
            Files.move(source.toPath(), backup.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (error: Exception) {
            throw IllegalStateException(
                "Could not rename the original to its .bk backup. The original was left untouched.",
                error
            )
        }

        try {
            // The original name is now free; do not replace anything that appeared there.
            Files.move(temp.toPath(), source.toPath(), StandardCopyOption.ATOMIC_MOVE)
            return backup
        } catch (installError: Exception) {
            try {
                Files.move(backup.toPath(), source.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (restoreError: Exception) {
                throw IllegalStateException(
                    "The new file could not be installed and automatic restoration failed. The original is preserved at " + backup.absolutePath,
                    restoreError
                )
            }
            throw IllegalStateException(
                "The new file could not be installed. The original was restored.",
                installError
            )
        }
    }

    private fun nextBackupFile(source: File): File {
        val parent = source.absoluteFile.parentFile
            ?: throw IllegalArgumentException("The source file has no parent directory.")
        val base = source.name
        var candidate = File(parent, base + ".bk")
        if (!candidate.exists()) return candidate

        val extensionIndex = base.lastIndexOf('.')
        val stem = if (extensionIndex > 0) base.substring(0, extensionIndex) else base
        val extension = if (extensionIndex > 0) base.substring(extensionIndex) else ""
        var suffix = 1
        do {
            candidate = File(parent, stem + "-" + suffix + extension + ".bk")
            suffix++
        } while (candidate.exists())
        return candidate
    }

    private data class WadEntry(
        val index: Int,
        val offset: Long,
        val size: Long,
        val name: String,
        val rawName: ByteArray
    )

    private fun rewriteWad(
        source: File,
        output: File,
        replacements: List<LumpArchiveReplacement>
    ) {
        RandomAccessFile(source, "r").use { input ->
            val sourceLength = input.length()
            require(sourceLength >= 12L) { "Incomplete WAD header." }
            input.seek(0L)
            val magic = ByteArray(4).also { input.readFully(it) }
            val lumpCount = readU32LE(input)
            val directoryOffset = readU32LE(input)
            require(lumpCount in 0L..MAX_METADATA_ENTRIES) {
                "The WAD directory is too large to rebuild safely."
            }
            require(directoryOffset >= 12L && directoryOffset <= sourceLength &&
                lumpCount * 16L <= sourceLength - directoryOffset) {
                "The WAD directory is outside the source file."
            }

            val entries = ArrayList<WadEntry>(lumpCount.toInt())
            for (index in 0 until lumpCount.toInt()) {
                input.seek(directoryOffset + index * 16L)
                val offset = readU32LE(input)
                val size = readU32LE(input)
                val rawName = ByteArray(8).also { input.readFully(it) }
                val name = String(rawName, Charsets.US_ASCII).trimEnd('\u0000', ' ')
                require(offset <= sourceLength && size <= sourceLength - offset) {
                    "WAD lump " + name + " points outside the source file."
                }
                entries.add(WadEntry(index, offset, size, name, rawName))
            }

            val replacementsByIndex = replacements.associateBy { it.entryIndex }
            require(replacementsByIndex.keys.all { it in entries.indices }) {
                "A selected WAD lump no longer exists."
            }

            val duplicateGroups = LinkedHashMap<String, MutableList<Int>>()
            var currentMapMarker: String? = null
            entries.forEach { entry ->
                val isMapMarker = LumpArchiveReader.isWadMapMarker(entry.name, entry.size)
                if (LumpArchiveReader.isWadNamespaceMarker(entry.name)) {
                    currentMapMarker = null
                } else {
                    val key = LumpArchiveReader.wadDuplicateKey(entry.name, currentMapMarker, isMapMarker)
                    if (key != null) duplicateGroups.getOrPut(key) { ArrayList() }.add(entry.index)
                    if (isMapMarker) currentMapMarker = entry.name.uppercase(Locale.ROOT)
                }
            }

            val keep = BooleanArray(entries.size) { true }
            val explicitlyEditedIndices = replacementsByIndex.keys
            replacements.filter { it.removeDuplicateSiblings }.forEach { replacement ->
                val entry = entries[replacement.entryIndex]
                val isMapMarker = LumpArchiveReader.isWadMapMarker(entry.name, entry.size)
                var marker: String? = null
                for (candidate in entries.take(entry.index)) {
                    if (LumpArchiveReader.isWadNamespaceMarker(candidate.name)) marker = null
                    else if (LumpArchiveReader.isWadMapMarker(candidate.name, candidate.size)) {
                        marker = candidate.name.uppercase(Locale.ROOT)
                    }
                }
                val key = LumpArchiveReader.wadDuplicateKey(entry.name, marker, isMapMarker)
                val group = key?.let { duplicateGroups[it] }
                if (group != null && group.size > 1) {
                    group.filterNot { it in explicitlyEditedIndices }.forEach { keep[it] = false }
                }
            }

            RandomAccessFile(output, "rw").use { destination ->
                destination.setLength(0L)
                destination.write(magic)
                writeU32LE(destination, 0L)
                writeU32LE(destination, 0L)
                val newDirectory = ArrayList<ByteArray>(entries.size)

                entries.forEach { entry ->
                    if (!keep[entry.index]) return@forEach
                    val newOffset = destination.filePointer
                    val replacement = replacementsByIndex[entry.index]
                    if (replacement != null) {
                        destination.write(replacement.replacementBytes)
                    } else if (entry.size > 0L) {
                        input.seek(entry.offset)
                        copyRange(input, destination, entry.size)
                    }
                    val newSize = replacement?.replacementBytes?.size?.toLong() ?: entry.size
                    require(newOffset <= 0xFFFF_FFFFL && newSize <= 0xFFFF_FFFFL) {
                        "The rebuilt WAD exceeds the format's 32-bit offset/size range."
                    }
                    val record = java.io.ByteArrayOutputStream(16)
                    writeU32LE(record, newOffset)
                    writeU32LE(record, newSize)
                    record.write(entry.rawName)
                    newDirectory.add(record.toByteArray())
                }

                val finalDirectoryOffset = destination.filePointer
                require(finalDirectoryOffset <= 0xFFFF_FFFFL) {
                    "The rebuilt WAD directory exceeds the format's 32-bit offset range."
                }
                newDirectory.forEach { destination.write(it) }
                destination.seek(4L)
                writeU32LE(destination, newDirectory.size.toLong())
                writeU32LE(destination, finalDirectoryOffset)
                destination.fd.sync()
            }
        }
    }

    private data class ZipOutputRecord(
        val nameBytes: ByteArray,
        val commentBytes: ByteArray,
        val localExtraBytes: ByteArray,
        val centralExtraBytes: ByteArray,
        val dosTime: Int,
        val dosDate: Int,
        val versionMadeBy: Int,
        val versionNeeded: Int,
        val localVersionNeeded: Int,
        val flags: Int,
        val method: Int,
        val internalAttributes: Int,
        val externalAttributes: Long,
        val crc32: Long,
        val uncompressedSize: Long,
        val compressedSize: Long,
        val localHeaderOffset: Long
    )

    private class CountingOutputStream(private val target: OutputStream) : OutputStream() {
        var count: Long = 0L
            private set

        override fun write(value: Int) {
            target.write(value)
            count++
        }

        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            target.write(buffer, offset, length)
            count += length.toLong()
        }

        override fun flush() = target.flush()
        override fun close() = target.close()
    }

    private fun rewriteZip(
        source: File,
        output: File,
        replacements: List<LumpArchiveReplacement>
    ) {
        val sourceIndex = LumpArchiveReader.read(source)
        require(sourceIndex.archiveType == "PK3/ZIP") {
            "The source is not a PK3/ZIP archive."
        }
        val entries = sourceIndex.entries
        val replacementsByIndex = replacements.associateBy { it.entryIndex }
        require(replacementsByIndex.keys.all { it in entries.indices }) {
            "A selected PK3/ZIP entry no longer exists."
        }
        replacements.forEach { replacement ->
            val entry = entries[replacement.entryIndex]
            require(!entry.isDirectory) { "A directory cannot be replaced as a file." }
            require(entry.zipGeneralPurposeFlags and 0x0001 == 0) {
                "Encrypted ZIP entries cannot be replaced."
            }
        }

        val duplicateGroupByIndex = HashMap<Int, List<Int>>()
        sourceIndex.duplicates.forEach { group ->
            group.entryIndices.forEach { index -> duplicateGroupByIndex[index] = group.entryIndices }
        }
        val keep = BooleanArray(entries.size) { true }
        val explicitlyEditedIndices = replacementsByIndex.keys
        replacements.filter { it.removeDuplicateSiblings }.forEach { replacement ->
            duplicateGroupByIndex[replacement.entryIndex]
                ?.filterNot { it in explicitlyEditedIndices }
                ?.forEach { keep[it] = false }
        }

        val records = ArrayList<ZipOutputRecord>(entries.size)
        val fileOutput = FileOutputStream(output)
        val zipOutput = CountingOutputStream(BufferedOutputStream(fileOutput, BUFFER_SIZE))
        try {
            RandomAccessFile(source, "r").use { input ->
                entries.forEach { entry ->
                    if (!keep[entry.index]) return@forEach
                    val replacement = replacementsByIndex[entry.index]
                    val outputName = replacement?.entryName
                        ?.takeIf { it.isNotBlank() } ?: entry.name
                    val renamed = outputName != entry.name
                    val nameBytes = if (renamed) {
                        outputName.toByteArray(Charsets.UTF_8)
                    } else {
                        entry.zipRawNameBytes ?: outputName.toByteArray(Charsets.UTF_8)
                    }
                    require(nameBytes.size <= 0xFFFF) {
                        "A ZIP entry path is too long to rebuild."
                    }
                    val commentBytes = entry.zipComment
                    require(commentBytes.size <= 0xFFFF) {
                        "A ZIP entry comment is too long to rebuild."
                    }

                    val flags = (entry.zipGeneralPurposeFlags and 0x0008.inv()) or
                        if (renamed) 0x0800 else 0
                    val localExtraBase = filterZipExtraFields(
                        entry.zipLocalExtra,
                        removeUnicodePath = renamed
                    )
                    val centralExtraBase = filterZipExtraFields(
                        entry.zipCentralExtra,
                        removeUnicodePath = renamed
                    )

                    val compressedTemp: File?
                    val method: Int
                    val crc32: Long
                    val uncompressedSize: Long
                    val compressedSize: Long
                    val localExtra: ByteArray
                    val centralExtra: ByteArray
                    val versionNeeded: Int
                    val localVersionNeeded: Int

                    if (replacement != null) {
                        compressedTemp = File.createTempFile(
                            ".lumpforge-entry-", ".deflate", output.absoluteFile.parentFile
                        )
                        val crc = CRC32()
                        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
                        try {
                            DeflaterOutputStream(
                                FileOutputStream(compressedTemp),
                                deflater,
                                BUFFER_SIZE
                            ).use { compressed ->
                                ByteArrayInputStream(replacement.replacementBytes).use { replacementInput ->
                                    compressZipEntryData(replacementInput, compressed, crc)
                                }
                            }
                        } finally {
                            deflater.end()
                        }

                        method = 8
                        crc32 = crc.value
                        uncompressedSize = replacement.replacementBytes.size.toLong()
                        compressedSize = compressedTemp.length()
                        versionNeeded = maxOf(entry.zipVersionNeeded, 20)
                        localVersionNeeded = maxOf(entry.zipLocalVersionNeeded, 20)
                        localExtra = mergeZip64Extra(
                            localExtraBase,
                            includeSizes = needsZip64Size(uncompressedSize, compressedSize),
                            includeOffset = false,
                            uncompressedSize = uncompressedSize,
                            compressedSize = compressedSize,
                            localHeaderOffset = 0L
                        )
                        centralExtra = mergeZip64Extra(
                            centralExtraBase,
                            includeSizes = needsZip64Size(uncompressedSize, compressedSize),
                            includeOffset = false,
                            uncompressedSize = uncompressedSize,
                            compressedSize = compressedSize,
                            localHeaderOffset = 0L
                        )
                    } else {
                        compressedTemp = null
                        method = entry.zipCompressionMethod
                        crc32 = entry.crc32
                        uncompressedSize = entry.size
                        compressedSize = entry.compressedSize
                        require(entry.zipDataOffset != null &&
                            entry.zipDataOffset >= 0L &&
                            entry.zipDataOffset <= input.length() &&
                            compressedSize >= 0L &&
                            compressedSize <= input.length() - entry.zipDataOffset) {
                            "The compressed data for " + entry.name + " is outside the source archive."
                        }
                        versionNeeded = entry.zipVersionNeeded
                        localVersionNeeded = entry.zipLocalVersionNeeded
                        localExtra = mergeZip64Extra(
                            localExtraBase,
                            includeSizes = needsZip64Size(uncompressedSize, compressedSize),
                            includeOffset = false,
                            uncompressedSize = uncompressedSize,
                            compressedSize = compressedSize,
                            localHeaderOffset = 0L
                        )
                        centralExtra = mergeZip64Extra(
                            centralExtraBase,
                            includeSizes = needsZip64Size(uncompressedSize, compressedSize),
                            includeOffset = false,
                            uncompressedSize = uncompressedSize,
                            compressedSize = compressedSize,
                            localHeaderOffset = 0L
                        )
                    }

                    try {
                        val localHeaderOffset = zipOutput.count
                        val record = ZipOutputRecord(
                            nameBytes = nameBytes,
                            commentBytes = commentBytes,
                            localExtraBytes = localExtra,
                            centralExtraBytes = centralExtra,
                            dosTime = entry.zipDosTime,
                            dosDate = entry.zipDosDate,
                            versionMadeBy = entry.zipVersionMadeBy,
                            versionNeeded = versionNeeded,
                            localVersionNeeded = localVersionNeeded,
                            flags = flags,
                            method = method,
                            internalAttributes = entry.zipInternalAttributes,
                            externalAttributes = entry.zipExternalAttributes,
                            crc32 = crc32,
                            uncompressedSize = uncompressedSize,
                            compressedSize = compressedSize,
                            localHeaderOffset = localHeaderOffset
                        )
                        writeZipLocalHeader(zipOutput, record)
                        if (compressedTemp != null) {
                            FileInputStream(compressedTemp).use { copyStream(it, zipOutput) }
                        } else {
                            copyFileRange(
                                input = input,
                                output = zipOutput,
                                offset = requireNotNull(entry.zipDataOffset),
                                length = entry.compressedSize
                            )
                        }
                        records.add(record)
                    } finally {
                        compressedTemp?.delete()
                    }
                }
            }

            val centralDirectoryOffset = zipOutput.count
            records.forEach { record -> writeZipCentralHeader(zipOutput, record) }
            val centralDirectorySize = zipOutput.count - centralDirectoryOffset
            writeZipEndRecords(
                zipOutput,
                records.size.toLong(),
                centralDirectorySize,
                centralDirectoryOffset,
                sourceIndex.archiveComment
            )
            zipOutput.flush()
            fileOutput.fd.sync()
        } finally {
            zipOutput.close()
        }
    }

    private fun needsZip64Size(uncompressedSize: Long, compressedSize: Long): Boolean =
        uncompressedSize >= 0xFFFF_FFFFL || compressedSize >= 0xFFFF_FFFFL

    private fun filterZipExtraFields(
        original: ByteArray,
        removeUnicodePath: Boolean
    ): ByteArray {
        if (original.isEmpty()) return ByteArray(0)
        val output = java.io.ByteArrayOutputStream(original.size)
        var cursor = 0
        while (cursor + 4 <= original.size) {
            val fieldStart = cursor
            val id = (original[cursor].toInt() and 0xFF) or
                ((original[cursor + 1].toInt() and 0xFF) shl 8)
            val length = (original[cursor + 2].toInt() and 0xFF) or
                ((original[cursor + 3].toInt() and 0xFF) shl 8)
            cursor += 4
            require(length <= original.size - cursor) { "A ZIP extra field is truncated." }
            val keep = id != 0x0001 && !(removeUnicodePath && id == 0x7075)
            if (keep) output.write(original, fieldStart, length + 4)
            cursor += length
        }
        require(cursor == original.size) { "The ZIP extra field sequence is malformed." }
        return output.toByteArray()
    }

    private fun mergeZip64Extra(
        base: ByteArray,
        includeSizes: Boolean,
        includeOffset: Boolean,
        uncompressedSize: Long,
        compressedSize: Long,
        localHeaderOffset: Long
    ): ByteArray {
        val zip64 = zip64Extra(
            includeSizes = includeSizes,
            includeOffset = includeOffset,
            uncompressedSize = uncompressedSize,
            compressedSize = compressedSize,
            localHeaderOffset = localHeaderOffset
        )
        if (zip64.isEmpty()) return base
        return ByteArray(base.size + zip64.size).also {
            System.arraycopy(base, 0, it, 0, base.size)
            System.arraycopy(zip64, 0, it, base.size, zip64.size)
        }
    }

    private fun compressZipEntryData(
        input: java.io.InputStream,
        compressed: OutputStream,
        crc: CRC32
    ): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            crc.update(buffer, 0, count)
            compressed.write(buffer, 0, count)
            total += count.toLong()
        }
        return total
    }

    private fun zipDosTimestamp(epochMillis: Long): ZipDosTimestamp {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = if (epochMillis >= 0L) epochMillis else 315532800000L
        }
        val year = calendar.get(Calendar.YEAR).coerceIn(1980, 2107)
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)
        val second = calendar.get(Calendar.SECOND)
        val dosTime = (hour shl 11) or (minute shl 5) or (second / 2)
        val dosDate = ((year - 1980) shl 9) or (month shl 5) or day
        return ZipDosTimestamp(dosTime, dosDate)
    }

    private fun writeZipLocalHeader(output: OutputStream, record: ZipOutputRecord) {
        writeZipU32(output, 0x04034b50L)
        val localVersion = if (needsZip64Size(record.uncompressedSize, record.compressedSize)) {
            maxOf(record.localVersionNeeded, 45)
        } else {
            record.localVersionNeeded.coerceAtLeast(10)
        }
        writeZipU16(output, localVersion)
        writeZipU16(output, record.flags)
        writeZipU16(output, record.method)
        writeZipU16(output, record.dosTime)
        writeZipU16(output, record.dosDate)
        writeZipU32(output, record.crc32)
        writeZipU32(
            output,
            if (needsZip64Size(record.uncompressedSize, record.compressedSize))
                0xFFFF_FFFFL else record.compressedSize
        )
        writeZipU32(
            output,
            if (needsZip64Size(record.uncompressedSize, record.compressedSize))
                0xFFFF_FFFFL else record.uncompressedSize
        )
        writeZipU16(output, record.nameBytes.size)
        writeZipU16(output, record.localExtraBytes.size)
        output.write(record.nameBytes)
        output.write(record.localExtraBytes)
    }

    private fun writeZipCentralHeader(output: OutputStream, record: ZipOutputRecord) {
        val offsetNeedsZip64 = record.localHeaderOffset >= 0xFFFF_FFFFL
        val extra = mergeZip64Extra(
            record.centralExtraBytes,
            includeSizes = needsZip64Size(record.uncompressedSize, record.compressedSize),
            includeOffset = offsetNeedsZip64,
            uncompressedSize = record.uncompressedSize,
            compressedSize = record.compressedSize,
            localHeaderOffset = record.localHeaderOffset
        )
        val needsZip64 = needsZip64Size(record.uncompressedSize, record.compressedSize) || offsetNeedsZip64
        writeZipU32(output, 0x02014b50L)
        writeZipU16(output, record.versionMadeBy)
        writeZipU16(output, if (needsZip64) maxOf(record.versionNeeded, 45) else record.versionNeeded)
        writeZipU16(output, record.flags)
        writeZipU16(output, record.method)
        writeZipU16(output, record.dosTime)
        writeZipU16(output, record.dosDate)
        writeZipU32(output, record.crc32)
        writeZipU32(
            output,
            if (needsZip64Size(record.uncompressedSize, record.compressedSize))
                0xFFFF_FFFFL else record.compressedSize
        )
        writeZipU32(
            output,
            if (needsZip64Size(record.uncompressedSize, record.compressedSize))
                0xFFFF_FFFFL else record.uncompressedSize
        )
        writeZipU16(output, record.nameBytes.size)
        writeZipU16(output, extra.size)
        writeZipU16(output, record.commentBytes.size)
        writeZipU16(output, 0) // Disk number start
        writeZipU16(output, record.internalAttributes)
        writeZipU32(output, record.externalAttributes)
        writeZipU32(output, if (offsetNeedsZip64) 0xFFFF_FFFFL else record.localHeaderOffset)
        output.write(record.nameBytes)
        output.write(extra)
        output.write(record.commentBytes)
    }

    private fun zip64Extra(
        includeSizes: Boolean,
        includeOffset: Boolean,
        uncompressedSize: Long,
        compressedSize: Long,
        localHeaderOffset: Long
    ): ByteArray {
        if (!includeSizes && !includeOffset) return ByteArray(0)
        val data = java.io.ByteArrayOutputStream()
        if (includeSizes) {
            writeZipU64(data, uncompressedSize)
            writeZipU64(data, compressedSize)
        }
        if (includeOffset) writeZipU64(data, localHeaderOffset)
        val payload = data.toByteArray()
        val extra = java.io.ByteArrayOutputStream()
        writeZipU16(extra, 0x0001)
        writeZipU16(extra, payload.size)
        extra.write(payload)
        return extra.toByteArray()
    }

    private fun writeZipEndRecords(
        output: OutputStream,
        entryCount: Long,
        centralDirectorySize: Long,
        centralDirectoryOffset: Long,
        archiveComment: ByteArray
    ) {
        require(archiveComment.size <= 0xFFFF) { "The ZIP archive comment is too long." }
        val needsZip64 = entryCount >= 0xFFFFL ||
            centralDirectorySize >= 0xFFFF_FFFFL ||
            centralDirectoryOffset >= 0xFFFF_FFFFL
        if (needsZip64) {
            val zip64EndOffset = (output as? CountingOutputStream)?.count
                ?: throw IllegalStateException("ZIP output stream is not countable.")
            writeZipU32(output, 0x06064b50L)
            writeZipU64(output, 44L)
            writeZipU16(output, 45)
            writeZipU16(output, 45)
            writeZipU32(output, 0L)
            writeZipU32(output, 0L)
            writeZipU64(output, entryCount)
            writeZipU64(output, entryCount)
            writeZipU64(output, centralDirectorySize)
            writeZipU64(output, centralDirectoryOffset)

            writeZipU32(output, 0x07064b50L)
            writeZipU32(output, 0L)
            writeZipU64(output, zip64EndOffset)
            writeZipU32(output, 1L)
        }

        writeZipU32(output, 0x06054b50L)
        writeZipU16(output, 0)
        writeZipU16(output, 0)
        writeZipU16(output, if (needsZip64) 0xFFFF else entryCount.toInt())
        writeZipU16(output, if (needsZip64) 0xFFFF else entryCount.toInt())
        writeZipU32(output, if (needsZip64) 0xFFFF_FFFFL else centralDirectorySize)
        writeZipU32(output, if (needsZip64) 0xFFFF_FFFFL else centralDirectoryOffset)
        writeZipU16(output, archiveComment.size)
        output.write(archiveComment)
    }

    private fun writeZipU16(output: OutputStream, value: Int) {
        require(value in 0..0xFFFF) { "ZIP 16-bit field is out of range." }
        output.write(value and 0xFF)
        output.write((value ushr 8) and 0xFF)
    }

    private fun writeZipU32(output: OutputStream, value: Long) {
        require(value in 0L..0xFFFF_FFFFL) { "ZIP 32-bit field is out of range." }
        output.write((value and 0xFFL).toInt())
        output.write(((value ushr 8) and 0xFFL).toInt())
        output.write(((value ushr 16) and 0xFFL).toInt())
        output.write(((value ushr 24) and 0xFFL).toInt())
    }

    private fun writeZipU64(output: OutputStream, value: Long) {
        require(value >= 0L) { "ZIP 64-bit field cannot be negative." }
        output.write((value and 0xFFL).toInt())
        output.write(((value ushr 8) and 0xFFL).toInt())
        output.write(((value ushr 16) and 0xFFL).toInt())
        output.write(((value ushr 24) and 0xFFL).toInt())
        output.write(((value ushr 32) and 0xFFL).toInt())
        output.write(((value ushr 40) and 0xFFL).toInt())
        output.write(((value ushr 48) and 0xFFL).toInt())
        output.write(((value ushr 56) and 0xFFL).toInt())
    }

    private fun normalizePath(path: String): String =
        path.replace('\\', '/').lowercase(Locale.ROOT)

    private fun uniqueReplacementName(
        requested: String,
        names: List<String>,
        keep: BooleanArray,
        targetIndex: Int
    ): String {
        val existing = names.indices
            .filter { keep[it] && it != targetIndex }
            .map { normalizePath(names[it]) }
            .toHashSet()
        if (normalizePath(requested) !in existing) return requested

        val slash = requested.lastIndexOf('/')
        val directory = if (slash >= 0) requested.substring(0, slash + 1) else ""
        val filename = requested.substring(slash + 1)
        val dot = filename.lastIndexOf('.')
        val stem = if (dot > 0) filename.substring(0, dot) else filename
        val extension = if (dot > 0) filename.substring(dot) else ""
        for (suffix in 1..100_000) {
            val marker = if (suffix == 1) "_converted" else "_converted_" + suffix
            val candidate = directory + stem + marker + extension
            if (normalizePath(candidate) !in existing) return candidate
        }
        throw IllegalArgumentException("Could not create a unique replacement filename.")
    }

    private fun copyRange(input: RandomAccessFile, output: RandomAccessFile, length: Long) {
        val buffer = ByteArray(BUFFER_SIZE)
        var remaining = length
        while (remaining > 0L) {
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (count < 0) throw IllegalArgumentException("Unexpected end of WAD data.")
            output.write(buffer, 0, count)
            remaining -= count.toLong()
        }
    }

    private fun copyStream(input: java.io.InputStream, output: java.io.OutputStream) {
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
        }
    }

    private fun copyFileRange(
        input: RandomAccessFile,
        output: OutputStream,
        offset: Long,
        length: Long
    ) {
        require(offset >= 0L && offset <= input.length() && length >= 0L &&
            length <= input.length() - offset) {
            "The compressed ZIP entry points outside the source archive."
        }
        input.seek(offset)
        val buffer = ByteArray(BUFFER_SIZE)
        var remaining = length
        while (remaining > 0L) {
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (count < 0) throw java.io.EOFException("Unexpected end of compressed ZIP data.")
            if (count == 0) continue
            output.write(buffer, 0, count)
            remaining -= count.toLong()
        }
    }

    private fun drainEntry(input: java.io.InputStream) {
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) { val count = input.read(buffer); if (count < 0) break }
    }

    private fun readU32LE(input: RandomAccessFile): Long {
        val b0 = input.readUnsignedByte().toLong()
        val b1 = input.readUnsignedByte().toLong()
        val b2 = input.readUnsignedByte().toLong()
        val b3 = input.readUnsignedByte().toLong()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun writeU32LE(output: RandomAccessFile, value: Long) {
        require(value in 0L..0xFFFF_FFFFL) { "WAD value exceeds 32-bit range." }
        output.write((value and 0xFFL).toInt())
        output.write(((value ushr 8) and 0xFFL).toInt())
        output.write(((value ushr 16) and 0xFFL).toInt())
        output.write(((value ushr 24) and 0xFFL).toInt())
    }

    private fun writeU32LE(output: java.io.ByteArrayOutputStream, value: Long) {
        require(value in 0L..0xFFFF_FFFFL)
        output.write((value and 0xFFL).toInt())
        output.write(((value ushr 8) and 0xFFL).toInt())
        output.write(((value ushr 16) and 0xFFL).toInt())
        output.write(((value ushr 24) and 0xFFL).toInt())
    }
}
