package com.lumpforge.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.nio.charset.Charset
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

internal data class LumpArchiveEntry(
    val index: Int,
    val name: String,
    val size: Long,
    val isDirectory: Boolean = false,
    val offset: Long? = null,
    val compressedSize: Long = -1L,
    val crc32: Long = -1L,
    val unsafePath: Boolean = false,
    val zipDuplicate: Boolean = false,
    val zipLocalHeaderOffset: Long? = null,
    val zipDataOffset: Long? = null,
    val zipCompressionMethod: Int = -1,
    val zipGeneralPurposeFlags: Int = 0,
    val zipRawNameBytes: ByteArray? = null,
    val zipLocalExtra: ByteArray = ByteArray(0),
    val zipCentralExtra: ByteArray = ByteArray(0),
    val zipComment: ByteArray = ByteArray(0),
    val zipDosTime: Int = 0,
    val zipDosDate: Int = 0,
    val zipVersionMadeBy: Int = 20,
    val zipVersionNeeded: Int = 20,
    val zipLocalVersionNeeded: Int = 20,
    val zipInternalAttributes: Int = 0,
    val zipExternalAttributes: Long = 0L
)

internal data class LumpArchiveDuplicate(
    val key: String,
    val displayName: String,
    val entryIndices: List<Int>
)

internal data class LumpArchiveIndex(
    val format: String,
    val archiveType: String,
    val fileSize: Long,
    val entries: List<LumpArchiveEntry>,
    val duplicates: List<LumpArchiveDuplicate>,
    val expandedSize: Long,
    val archiveComment: ByteArray = ByteArray(0),
    val recoveredFromLocalHeaders: Boolean = false,
    val recoveryReason: String? = null
) {
    val duplicateEntryCount: Int get() = duplicates.sumOf { it.entryIndices.size - 1 }
}

internal object LumpArchiveReader {
    const val MAX_ENTRIES = 100_000
    const val MAX_SELECTED_ENTRY_BYTES = 64L * 1024L * 1024L
    const val MAX_ZIP_ENTRY_BYTES = 256L * 1024L * 1024L
    const val MAX_ZIP_EXPANDED_BYTES = 8L * 1024L * 1024L * 1024L
    private const val MAX_PATH_LENGTH = 4096
    private const val MAX_PATH_DEPTH = 64
    private const val MAX_COMPRESSION_RATIO = 1000.0
    private const val ZIP_BUFFER_SIZE = 32 * 1024
    private const val ZIP_METHOD_STORED = 0
    private const val ZIP_METHOD_DEFLATED = 8
    private const val ZIP_END_OF_CENTRAL_DIRECTORY_SIGNATURE = 0x06054b50L
    private const val ZIP_CENTRAL_FILE_HEADER_SIGNATURE = 0x02014b50L
    private const val ZIP_LOCAL_FILE_HEADER_SIGNATURE = 0x04034b50L
    private const val ZIP_DATA_DESCRIPTOR_SIGNATURE = 0x08074b50L
    private const val ZIP64_END_LOCATOR_SIGNATURE = 0x07064b50L
    private const val ZIP64_END_OF_CENTRAL_DIRECTORY_SIGNATURE = 0x06064b50L
    private const val ZIP64_EXTRA_FIELD_ID = 0x0001

    private val ASCII = Charsets.US_ASCII
    private val mapMarkers = Regex("^(?:MAP[0-9]{1,4}|E[0-9]M[0-9]|GL_MAP[0-9]{1,2})$")
    private val mapLocalNames = setOf(
        "THINGS", "LINEDEFS", "SIDEDEFS", "VERTEXES", "SEGS", "SSECTORS",
        "NODES", "SECTORS", "REJECT", "BLOCKMAP", "BEHAVIOR", "SCRIPTS",
        "DIALOGUE", "ZNODES", "TEXTMAP", "ENDMAP", "GL_VERT", "GL_SEGS",
        "GL_SSECT", "GL_NODES", "GL_PVS", "GL_LIGHT", "GL_BSP", "LEAFS", "LIGHTS"
    )

    fun isWad(file: File): Boolean {
        if (!file.isFile || file.length() < 12L) return false
        return RandomAccessFile(file, "r").use { input ->
            val magic = ByteArray(4)
            input.readFully(magic)
            val value = String(magic, ASCII)
            value == "IWAD" || value == "PWAD"
        }
    }

    fun isZip(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        return RandomAccessFile(file, "r").use { input ->
            val signature = ByteArray(4)
            input.readFully(signature)
            signature[0] == 0x50.toByte() && signature[1] == 0x4B.toByte() &&
                (signature[2] == 0x03.toByte() || signature[2] == 0x05.toByte() ||
                    signature[2] == 0x07.toByte())
        }
    }

    fun isArchive(file: File): Boolean = isWad(file) || isZip(file)

    fun read(file: File): LumpArchiveIndex {
        require(file.isFile && file.canRead()) { "The archive file is unavailable or unreadable." }
        require(file.length() >= 4L) { "The archive is empty or incomplete." }
        return when {
            isWad(file) -> readWad(file)
            isZip(file) -> readZip(file)
            else -> throw IllegalArgumentException("Unsupported archive. Choose a WAD, PK3 or ZIP file.")
        }
    }

    fun readEntry(file: File, entry: LumpArchiveEntry): ByteArray {
        require(file.isFile && file.canRead()) { "The archive file is unavailable or unreadable." }
        require(!entry.isDirectory) { "The selected archive entry is a directory." }
        require(entry.size in 0L..MAX_SELECTED_ENTRY_BYTES) {
            "The selected entry exceeds the 64 MB preview/read limit."
        }

        if (entry.offset != null) {
            RandomAccessFile(file, "r").use { input ->
                require(entry.offset >= 0L && entry.offset <= input.length() &&
                    entry.size <= input.length() - entry.offset) {
                    "The selected WAD lump points outside the archive."
                }
                val bytes = ByteArray(entry.size.toInt())
                input.seek(entry.offset)
                input.readFully(bytes)
                return bytes
            }
        }

        return withZipEntryInput(file, entry) { input ->
            val output = ByteArrayOutputStream(entry.size.toInt())
            val crc = CRC32()
            val buffer = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                total += count.toLong()
                require(total <= MAX_SELECTED_ENTRY_BYTES) {
                    "The selected ZIP entry exceeds the 64 MB preview/read limit."
                }
                crc.update(buffer, 0, count)
                output.write(buffer, 0, count)
            }
            require(total == entry.size) {
                "The selected ZIP entry changed or has an inconsistent size."
            }
            verifyZipEntryCrc(entry, crc.value)
            output.toByteArray()
        }
    }

    fun readEntryPreview(
        file: File,
        entry: LumpArchiveEntry,
        maxBytes: Int = 512 * 1024
    ): ByteArray {
        require(file.isFile && file.canRead()) { "The archive file is unavailable or unreadable." }
        require(!entry.isDirectory) { "The selected archive entry is a directory." }
        require(maxBytes > 0) { "The preview size limit must be positive." }
        require(entry.size >= 0L) { "The selected archive entry has an invalid size." }
        require(entry.size <= MAX_ZIP_ENTRY_BYTES) {
            "The selected archive entry exceeds the 256 MB safety limit."
        }

        val bytesToRead = minOf(entry.size, maxBytes.toLong()).toInt()
        if (entry.offset != null) {
            RandomAccessFile(file, "r").use { input ->
                require(entry.offset >= 0L && entry.offset <= input.length() &&
                    entry.size <= input.length() - entry.offset) {
                    "The selected WAD lump points outside the archive."
                }
                val bytes = ByteArray(bytesToRead)
                input.seek(entry.offset)
                input.readFully(bytes)
                return bytes
            }
        }

        return withZipEntryInput(file, entry) { input ->
            val output = ByteArrayOutputStream(bytesToRead)
            val crc = CRC32()
            val buffer = ByteArray(32 * 1024)
            var remaining = bytesToRead
            while (remaining > 0) {
                val count = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (count < 0) {
                    throw java.io.EOFException("The selected ZIP entry ended unexpectedly.")
                }
                if (count == 0) continue
                output.write(buffer, 0, count)
                crc.update(buffer, 0, count)
                remaining -= count
            }
            if (bytesToRead.toLong() == entry.size) {
                verifyZipEntryCrc(entry, crc.value)
            }
            output.toByteArray()
        }
    }

    fun copyEntryToFile(file: File, entry: LumpArchiveEntry, output: File) {
        require(file.isFile && file.canRead()) { "The source archive cannot be read." }
        require(output.absoluteFile != file.absoluteFile) { "The output must not be the archive itself." }
        require(output.parentFile?.isDirectory == true) { "The destination folder is unavailable." }
        require(!entry.isDirectory) { "The selected archive entry is a directory." }

        output.outputStream().buffered().use { out ->
            if (entry.offset != null) {
                RandomAccessFile(file, "r").use { input ->
                    require(entry.offset >= 0L && entry.offset <= input.length() &&
                        entry.size <= input.length() - entry.offset) {
                        "The selected WAD lump points outside the archive."
                    }
                    input.seek(entry.offset)
                    copyFileRange(input, out, entry.offset, entry.size)
                }
            } else {
                withZipEntryInput(file, entry) { input ->
                    copyZipEntryValidated(input, out, entry, MAX_ZIP_ENTRY_BYTES)
                }
            }
        }
    }

    /**
     * Reads one ZIP occurrence using its own central-directory record. This avoids
     * ZipFile's name-only lookup and therefore supports duplicate entry names.
     */
    private fun <T> withZipEntryInput(
        file: File,
        entry: LumpArchiveEntry,
        action: (java.io.InputStream) -> T
    ): T {
        require(entry.zipGeneralPurposeFlags and 0x0001 == 0) {
            "Encrypted ZIP entries are not supported."
        }
        val localOffset = entry.zipLocalHeaderOffset
            ?: throw IllegalArgumentException("The selected ZIP entry has no local-header offset.")

        RandomAccessFile(file, "r").use { input ->
            require(localOffset >= 0L && localOffset <= input.length() - 30L) {
                "The selected ZIP entry points outside the archive."
            }
            input.seek(localOffset)
            require(readU32LE(input) == ZIP_LOCAL_FILE_HEADER_SIGNATURE) {
                "The selected ZIP entry has an invalid local header."
            }
            input.skipBytes(2) // version needed
            val localFlags = readU16LE(input)
            val localMethod = readU16LE(input)
            input.skipBytes(16) // timestamp, CRC and size fields
            val nameLength = readU16LE(input)
            val extraLength = readU16LE(input)
            require(localMethod == entry.zipCompressionMethod) {
                "ZIP local and central compression methods do not match."
            }
            require(localFlags and 0x0001 == 0) {
                "Encrypted ZIP entries are not supported."
            }
            require((localFlags and 0x0800) == (entry.zipGeneralPurposeFlags and 0x0800)) {
                "ZIP local and central filename encodings do not match."
            }
            val variableLength = nameLength.toLong() + extraLength.toLong()
            require(variableLength <= input.length() - input.filePointer) {
                "The selected ZIP entry has an incomplete local header."
            }
            input.seek(input.filePointer + variableLength)
            val dataOffset = input.filePointer
            require(entry.compressedSize >= 0L &&
                dataOffset <= input.length() &&
                entry.compressedSize <= input.length() - dataOffset) {
                "The compressed ZIP entry points outside the archive."
            }

            val compressedInput = FileRangeInputStream(input, entry.compressedSize)
            return when (entry.zipCompressionMethod) {
                ZIP_METHOD_STORED -> {
                    require(entry.compressedSize == entry.size) {
                        "A stored ZIP entry has inconsistent compressed and uncompressed sizes."
                    }
                    compressedInput.use(action)
                }
                ZIP_METHOD_DEFLATED -> {
                    val inflater = Inflater(true)
                    try {
                        InflaterInputStream(compressedInput, inflater, ZIP_BUFFER_SIZE).use(action)
                    } finally {
                        inflater.end()
                    }
                }
                else -> throw IllegalArgumentException(
                    "ZIP compression method " + entry.zipCompressionMethod + " is not supported."
                )
            }
        }
    }

    private class FileRangeInputStream(
        private val source: RandomAccessFile,
        length: Long
    ) : java.io.InputStream() {
        private var remaining = length

        override fun read(): Int {
            if (remaining <= 0L) return -1
            val value = source.read()
            if (value < 0) throw java.io.EOFException("Compressed ZIP data ended unexpectedly.")
            remaining--
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (offset < 0 || length < 0 || length > buffer.size - offset) {
                throw IndexOutOfBoundsException()
            }
            if (length == 0) return 0
            if (remaining <= 0L) return -1
            val requested = minOf(length.toLong(), remaining).toInt()
            val count = source.read(buffer, offset, requested)
            if (count < 0) throw java.io.EOFException("Compressed ZIP data ended unexpectedly.")
            if (count > 0) remaining -= count.toLong()
            return count
        }

        // The owning RandomAccessFile is closed by withZipEntryInput.
        override fun close() = Unit
    }

    private fun copyZipEntryValidated(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        entry: LumpArchiveEntry,
        maxBytes: Long
    ) {
        val buffer = ByteArray(64 * 1024)
        val crc = CRC32()
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            total += count.toLong()
            require(total <= maxBytes) {
                "The selected entry exceeds the safe export limit."
            }
            crc.update(buffer, 0, count)
            output.write(buffer, 0, count)
        }
        require(total == entry.size) {
            "The selected ZIP entry changed or has an inconsistent size."
        }
        verifyZipEntryCrc(entry, crc.value)
    }

    private fun verifyZipEntryCrc(entry: LumpArchiveEntry, actualCrc: Long) {
        if (entry.crc32 >= 0L) {
            require(actualCrc == entry.crc32) {
                "The selected ZIP entry failed its CRC check."
            }
        }
    }

    private data class ZipEndDirectory(
        val entryCount: Long,
        val centralDirectorySize: Long,
        val centralDirectoryOffset: Long,
        val centralDirectoryEndOffset: Long,
        val endRecordOffset: Long,
        val archiveComment: ByteArray
    )

    private data class ZipLocalHeader(
        val localOffset: Long,
        val dataOffset: Long,
        val versionNeeded: Int,
        val flags: Int,
        val method: Int,
        val dosTime: Int,
        val dosDate: Int,
        val crc32: Long,
        val compressedSize32: Long,
        val uncompressedSize32: Long,
        val nameBytes: ByteArray,
        val extra: ByteArray
    )

    private fun findZipEndDirectory(input: RandomAccessFile): ZipEndDirectory {
        val fileLength = input.length()
        require(fileLength >= 22L) { "The ZIP end-of-central-directory record is missing." }
        val tailLength = minOf(fileLength, 22L + 0xFFFFL).toInt()
        val tail = ByteArray(tailLength)
        val tailOffset = fileLength - tailLength
        input.seek(tailOffset)
        input.readFully(tail)

        var relativeOffset = -1
        for (candidate in tail.size - 22 downTo 0) {
            if (readU32LE(tail, candidate) != ZIP_END_OF_CENTRAL_DIRECTORY_SIGNATURE) continue
            val commentLength = readU16LE(tail, candidate + 20)
            if (candidate + 22 + commentLength == tail.size) {
                relativeOffset = candidate
                break
            }
        }
        require(relativeOffset >= 0) { "The ZIP end-of-central-directory record is invalid." }

        val endOffset = tailOffset + relativeOffset
        input.seek(endOffset)
        require(readU32LE(input) == ZIP_END_OF_CENTRAL_DIRECTORY_SIGNATURE)
        val diskNumber = readU16LE(input)
        val centralDirectoryDisk = readU16LE(input)
        val entriesOnDisk = readU16LE(input).toLong()
        val totalEntries16 = readU16LE(input).toLong()
        val centralSize32 = readU32LE(input)
        val centralOffset32 = readU32LE(input)
        val archiveCommentLength = readU16LE(input)
        val archiveComment = ByteArray(archiveCommentLength).also { input.readFully(it) }

        require(diskNumber == 0 && centralDirectoryDisk == 0) {
            "Multi-disk ZIP archives are not supported."
        }

        val needsZip64 = entriesOnDisk == 0xFFFFL ||
            totalEntries16 == 0xFFFFL ||
            centralSize32 == 0xFFFF_FFFFL ||
            centralOffset32 == 0xFFFF_FFFFL
        if (!needsZip64) {
            require(entriesOnDisk == totalEntries16) {
                "The ZIP central directory spans multiple disks."
            }
            return ZipEndDirectory(
                entryCount = totalEntries16,
                centralDirectorySize = centralSize32,
                centralDirectoryOffset = centralOffset32,
                centralDirectoryEndOffset = endOffset,
                endRecordOffset = endOffset,
                archiveComment = archiveComment
            )
        }

        require(endOffset >= 20L) { "The ZIP64 locator is missing." }
        input.seek(endOffset - 20L)
        require(readU32LE(input) == ZIP64_END_LOCATOR_SIGNATURE) {
            "The ZIP64 locator is invalid."
        }
        val zip64Disk = readU32LE(input)
        val zip64EndOffset = readU64LE(input)
        val totalDisks = readU32LE(input)
        require(zip64Disk == 0L && totalDisks == 1L) {
            "Multi-disk ZIP64 archives are not supported."
        }
        require(zip64EndOffset >= 0L && zip64EndOffset <= input.length() - 56L) {
            "The ZIP64 end record points outside the archive."
        }
        input.seek(zip64EndOffset)
        require(readU32LE(input) == ZIP64_END_OF_CENTRAL_DIRECTORY_SIGNATURE) {
            "The ZIP64 end record is invalid."
        }
        val zip64RecordSize = readU64LE(input)
        require(zip64RecordSize >= 44L && zip64RecordSize <= input.length() - zip64EndOffset - 12L) {
            "The ZIP64 end record has an invalid length."
        }
        input.skipBytes(4) // version made by and version needed
        val zip64DiskNumber = readU32LE(input)
        val zip64CentralDisk = readU32LE(input)
        val zip64EntriesOnDisk = readU64LE(input)
        val zip64TotalEntries = readU64LE(input)
        val zip64CentralSize = readU64LE(input)
        val zip64CentralOffset = readU64LE(input)
        require(zip64DiskNumber == 0L && zip64CentralDisk == 0L &&
            zip64EntriesOnDisk == zip64TotalEntries) {
            "The ZIP64 central directory spans multiple disks."
        }
        return ZipEndDirectory(
            entryCount = zip64TotalEntries,
            centralDirectorySize = zip64CentralSize,
            centralDirectoryOffset = zip64CentralOffset,
            centralDirectoryEndOffset = zip64EndOffset,
            endRecordOffset = endOffset,
            archiveComment = archiveComment
        )
    }

    private fun readZip64Extra(
        extra: ByteArray,
        uncompressed32: Long,
        compressed32: Long,
        localOffset32: Long,
        diskStart16: Int
    ): LongArray {
        var uncompressed = uncompressed32
        var compressed = compressed32
        var localOffset = localOffset32
        var diskStart = diskStart16.toLong()
        var cursor = 0
        while (cursor + 4 <= extra.size) {
            val fieldId = readU16LE(extra, cursor)
            val fieldLength = readU16LE(extra, cursor + 2)
            cursor += 4
            require(fieldLength <= extra.size - cursor) { "A ZIP extra field is truncated." }
            if (fieldId == ZIP64_EXTRA_FIELD_ID) {
                var fieldCursor = cursor
                val fieldEnd = cursor + fieldLength
                if (uncompressed32 == 0xFFFF_FFFFL) {
                    require(fieldCursor + 8 <= fieldEnd) { "The ZIP64 uncompressed size is missing." }
                    uncompressed = readU64LE(extra, fieldCursor)
                    fieldCursor += 8
                }
                if (compressed32 == 0xFFFF_FFFFL) {
                    require(fieldCursor + 8 <= fieldEnd) { "The ZIP64 compressed size is missing." }
                    compressed = readU64LE(extra, fieldCursor)
                    fieldCursor += 8
                }
                if (localOffset32 == 0xFFFF_FFFFL) {
                    require(fieldCursor + 8 <= fieldEnd) { "The ZIP64 local-header offset is missing." }
                    localOffset = readU64LE(extra, fieldCursor)
                    fieldCursor += 8
                }
                if (diskStart16 == 0xFFFF) {
                    require(fieldCursor + 4 <= fieldEnd) { "The ZIP64 disk number is missing." }
                    diskStart = readU32LE(extra, fieldCursor)
                }
                return longArrayOf(uncompressed, compressed, localOffset, diskStart)
            }
            cursor += fieldLength
        }
        if (uncompressed32 == 0xFFFF_FFFFL || compressed32 == 0xFFFF_FFFFL ||
            localOffset32 == 0xFFFF_FFFFL || diskStart16 == 0xFFFF
        ) {
            throw IllegalArgumentException("The ZIP64 extra field is missing.")
        }
        return longArrayOf(uncompressed, compressed, localOffset, diskStart)
    }

    fun isWadNamespaceMarker(name: String): Boolean {
        val canonical = name.trim().uppercase(Locale.ROOT)
        return canonical.endsWith("_START") || canonical.endsWith("_END")
    }

    fun isWadMapMarker(name: String, size: Long): Boolean {
        if (size != 0L) return false
        return mapMarkers.matches(name.trim().uppercase(Locale.ROOT))
    }

    fun wadDuplicateKey(name: String, currentMapMarker: String?, isMapMarker: Boolean): String? {
        val canonical = name.trim().uppercase(Locale.ROOT)
        if (canonical.isBlank() || isWadNamespaceMarker(canonical)) return null
        if (isMapMarker) return "MAP_MARKER:$canonical"
        return if (currentMapMarker != null && canonical in mapLocalNames) {
            "MAP:$currentMapMarker:$canonical"
        } else {
            "GLOBAL:$canonical"
        }
    }

    fun normalizeZipPath(path: String): String =
        path.replace('\\', '/').lowercase(Locale.ROOT)

    fun isSafeArchivePath(path: String): Boolean {
        if (path.isEmpty() || path.length > MAX_PATH_LENGTH) return false
        if (path.any { it == '\u0000' || it.code < 0x20 || it.code == 0x7f }) return false
        val normalized = path.replace('\\', '/')
        if (normalized.startsWith('/') || normalized.startsWith("//")) return false
        if (Regex("^[A-Za-z]:").containsMatchIn(normalized)) return false
        val segments = normalized.split('/')
        if (segments.size > MAX_PATH_DEPTH) return false
        if (segments.any { it == ".." || it == "." }) return false
        return true
    }

    fun safeDisplayName(name: String): String {
        val safe = buildString(name.length) {
            name.forEach { char ->
                append(if (char == '\u0000' || char.code < 0x20 || char.code == 0x7f) '\uFFFD' else char)
            }
        }
        return if (safe.length > 180) safe.take(80) + "…" + safe.takeLast(80) else safe
    }

    private fun readWad(file: File): LumpArchiveIndex {
        RandomAccessFile(file, "r").use { input ->
            val fileLength = input.length()
            require(fileLength >= 12L) { "Incomplete WAD header." }
            input.seek(0L)
            val magic = ByteArray(4).also { input.readFully(it) }
            val wadType = String(magic, ASCII)
            val count = readU32LE(input)
            val directoryOffset = readU32LE(input)
            require(count in 0L..MAX_ENTRIES.toLong()) {
                "The WAD contains too many directory entries for safe indexing."
            }
            val directoryLength = count * 16L
            require(directoryOffset >= 12L && directoryOffset <= fileLength &&
                directoryLength <= fileLength - directoryOffset) {
                "The WAD directory is outside the archive."
            }

            val entries = ArrayList<LumpArchiveEntry>(count.toInt())
            val duplicateGroups = LinkedHashMap<String, MutableList<Int>>()
            var currentMapMarker: String? = null
            for (index in 0 until count.toInt()) {
                input.seek(directoryOffset + index.toLong() * 16L)
                val offset = readU32LE(input)
                val size = readU32LE(input)
                val rawName = ByteArray(8).also { input.readFully(it) }
                val name = String(rawName, ASCII).trimEnd('\u0000', ' ')
                require(offset <= fileLength && size <= fileLength - offset) {
                    "WAD lump " + safeDisplayName(name) + " points outside the archive."
                }
                val isMap = isWadMapMarker(name, size)
                if (isWadNamespaceMarker(name)) {
                    currentMapMarker = null
                } else {
                    val key = wadDuplicateKey(name, currentMapMarker, isMap)
                    if (key != null) duplicateGroups.getOrPut(key) { ArrayList() }.add(index)
                    if (isMap) currentMapMarker = name.uppercase(Locale.ROOT)
                }
                entries += LumpArchiveEntry(
                    index = index,
                    name = name,
                    size = size,
                    offset = offset
                )
            }
            return LumpArchiveIndex(
                format = wadType,
                archiveType = if (wadType == "IWAD") "IWAD" else "PWAD",
                fileSize = fileLength,
                entries = entries,
                duplicates = duplicateGroups.entries
                    .filter { it.value.size > 1 }
                    .map { LumpArchiveDuplicate(it.key, it.key.substringAfterLast(':'), it.value.toList()) },
                expandedSize = entries.sumOf { it.size }
            )
        }
    }

    /**
     * Prefer the central directory. If it is missing or damaged, fall back to a
     * bounded local-header scan that can recover stored and raw-deflate entries.
     */
    private fun readZip(file: File): LumpArchiveIndex {
        val centralResult = runCatching { readZipCentralDirectory(file) }
        return centralResult.getOrElse { centralError ->
            runCatching { readZipLocalHeaders(file, centralError.localizedMessage) }.getOrElse { recoveryError ->
                throw IllegalArgumentException(
                    (centralError.localizedMessage ?: "The ZIP central directory is invalid.") +
                        " Local-header recovery also failed: " +
                        (recoveryError.localizedMessage ?: "unknown ZIP error."),
                    centralError
                )
            }
        }
    }

    private data class DeflateScanResult(
        val compressedSize: Long,
        val uncompressedSize: Long,
        val crc32: Long
    )

    private fun readZipLocalHeaders(file: File, recoveryReason: String?): LumpArchiveIndex {
        RandomAccessFile(file, "r").use { input ->
            val fileLength = input.length()
            require(fileLength >= 30L) {
                "The ZIP is too short to contain a local file header."
            }
            val entries = ArrayList<LumpArchiveEntry>()
            var cursor = findNextZipLocalHeader(input, 0L)
            var expandedTotal = 0L

            while (cursor >= 0L) {
                require(entries.size < MAX_ENTRIES) {
                    "Local-header recovery found more than " + MAX_ENTRIES + " entries."
                }
                val local = readZipLocalHeader(input, cursor)
                require(local.flags and 0x0001 == 0) {
                    "Local-header recovery cannot index encrypted ZIP entries."
                }
                require(local.nameBytes.isNotEmpty()) {
                    "Local-header recovery found an entry with an empty name."
                }

                val zip64Local = readZip64Extra(
                    local.extra,
                    local.uncompressedSize32,
                    local.compressedSize32,
                    0L,
                    0
                )
                val hasDescriptor = local.flags and 0x0008 != 0
                var compressedSize = zip64Local[1]
                var uncompressedSize = zip64Local[0]
                var crc32 = local.crc32
                var nextOffset: Long

                if (hasDescriptor) {
                    val measured = when (local.method) {
                        ZIP_METHOD_DEFLATED -> scanDeflatedEntry(
                            input,
                            local.dataOffset,
                            fileLength
                        )
                        ZIP_METHOD_STORED -> scanStoredEntryWithDescriptor(
                            input,
                            local.dataOffset,
                            fileLength
                        )
                        else -> throw IllegalArgumentException(
                            "Local-header recovery cannot determine the size of compression method " +
                                local.method + " when a data descriptor is present."
                        )
                    }
                    compressedSize = measured.compressedSize
                    uncompressedSize = measured.uncompressedSize
                    crc32 = measured.crc32
                    nextOffset = readZipDataDescriptorEnd(
                        input = input,
                        offset = local.dataOffset + compressedSize,
                        expectedCompressedSize = compressedSize,
                        expectedUncompressedSize = uncompressedSize,
                        expectedCrc32 = crc32,
                        preferZip64 = local.compressedSize32 == 0xFFFF_FFFFL ||
                            local.uncompressedSize32 == 0xFFFF_FFFFL ||
                            local.versionNeeded >= 45
                    )
                } else {
                    require(compressedSize >= 0L && uncompressedSize >= 0L) {
                        "A local ZIP header has invalid sizes."
                    }
                    require(crc32 in 0L..0xFFFF_FFFFL) {
                        "A local ZIP header has an invalid CRC."
                    }
                    nextOffset = local.dataOffset + compressedSize
                }

                require(compressedSize >= 0L && compressedSize <= fileLength - local.dataOffset) {
                    "A recovered ZIP entry points outside the archive."
                }
                require(uncompressedSize in 0L..MAX_ZIP_ENTRY_BYTES) {
                    "A recovered ZIP entry exceeds the 256 MB per-entry safety limit."
                }
                require(uncompressedSize <= MAX_ZIP_EXPANDED_BYTES - expandedTotal) {
                    "The recovered ZIP expands beyond the 8 GB safety limit."
                }
                if (uncompressedSize >= 1024L * 1024L && compressedSize > 0L) {
                    require(uncompressedSize.toDouble() / compressedSize.toDouble() <= MAX_COMPRESSION_RATIO) {
                        "A recovered ZIP entry has an unsafe compression ratio."
                    }
                }
                require(nextOffset <= fileLength) {
                    "A recovered ZIP entry ends outside the source file."
                }

                val name = String(local.nameBytes, zipNameCharset(local.flags))
                val safe = isSafeArchivePath(name)
                val directory = name.endsWith("/") || name.endsWith("\\")
                expandedTotal += uncompressedSize
                entries += LumpArchiveEntry(
                    index = entries.size,
                    name = name,
                    size = uncompressedSize,
                    isDirectory = directory,
                    compressedSize = compressedSize,
                    crc32 = crc32,
                    unsafePath = !safe,
                    zipLocalHeaderOffset = cursor,
                    zipDataOffset = local.dataOffset,
                    zipCompressionMethod = local.method,
                    zipGeneralPurposeFlags = local.flags and 0x0008.inv(),
                    zipRawNameBytes = local.nameBytes,
                    zipLocalExtra = local.extra,
                    zipCentralExtra = local.extra,
                    zipComment = ByteArray(0),
                    zipDosTime = local.dosTime,
                    zipDosDate = local.dosDate,
                    zipVersionMadeBy = local.versionNeeded,
                    zipVersionNeeded = local.versionNeeded,
                    zipLocalVersionNeeded = local.versionNeeded,
                    zipInternalAttributes = 0,
                    zipExternalAttributes = 0L
                )
                cursor = findNextZipLocalHeader(input, nextOffset)
            }

            require(entries.isNotEmpty()) {
                "No recoverable ZIP local-file headers were found."
            }
            return buildZipIndex(
                file = file,
                entriesInPhysicalOrder = entries,
                archiveComment = ByteArray(0),
                recovered = true,
                recoveryReason = recoveryReason
            )
        }
    }

    private fun findNextZipLocalHeader(input: RandomAccessFile, startOffset: Long): Long {
        val fileLength = input.length()
        if (startOffset < 0L || startOffset > fileLength - 4L) return -1L
        val buffer = ByteArray(64 * 1024 + 3)
        var position = startOffset
        while (position <= fileLength - 4L) {
            input.seek(position)
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), fileLength - position).toInt())
            if (count < 4) return -1L
            for (index in 0..count - 4) {
                when (readU32LE(buffer, index)) {
                    ZIP_LOCAL_FILE_HEADER_SIGNATURE -> return position + index
                    ZIP_CENTRAL_FILE_HEADER_SIGNATURE,
                    ZIP_END_OF_CENTRAL_DIRECTORY_SIGNATURE,
                    ZIP64_END_OF_CENTRAL_DIRECTORY_SIGNATURE -> return -1L
                }
            }
            position += (count - 3).toLong()
        }
        return -1L
    }

    private fun scanDeflatedEntry(
        input: RandomAccessFile,
        dataOffset: Long,
        fileLength: Long
    ): DeflateScanResult {
        val inflater = Inflater(true)
        val inputBuffer = ByteArray(32 * 1024)
        val outputBuffer = ByteArray(32 * 1024)
        val crc = CRC32()
        var feedOffset = dataOffset
        var expanded = 0L
        try {
            while (!inflater.finished()) {
                if (inflater.needsInput()) {
                    require(feedOffset < fileLength) {
                        "A deflated entry ended before its data stream finished."
                    }
                    input.seek(feedOffset)
                    val count = input.read(inputBuffer, 0, minOf(inputBuffer.size.toLong(), fileLength - feedOffset).toInt())
                    require(count > 0) { "A deflated entry has no compressed data." }
                    inflater.setInput(inputBuffer, 0, count)
                    feedOffset += count.toLong()
                }

                val decoded = inflater.inflate(outputBuffer)
                if (decoded > 0) {
                    expanded += decoded.toLong()
                    require(expanded <= MAX_ZIP_ENTRY_BYTES) {
                        "A recovered ZIP entry exceeds the 256 MB per-entry safety limit."
                    }
                    crc.update(outputBuffer, 0, decoded)
                } else if (inflater.needsDictionary()) {
                    throw IllegalArgumentException("A recovered ZIP entry requires a preset dictionary.")
                } else if (!inflater.needsInput() && !inflater.finished()) {
                    throw IllegalArgumentException("A deflated ZIP entry made no progress.")
                }
                require(expanded <= MAX_ZIP_ENTRY_BYTES) {
                    "A recovered ZIP entry exceeds the 256 MB per-entry safety limit."
                }
            }
            val compressed = inflater.bytesRead
            require(compressed > 0L && compressed <= fileLength - dataOffset) {
                "A recovered deflate stream has an invalid compressed length."
            }
            return DeflateScanResult(compressed, expanded, crc.value)
        } catch (error: java.util.zip.DataFormatException) {
            throw IllegalArgumentException("A recovered deflate stream is damaged.", error)
        } finally {
            inflater.end()
        }
    }

    private fun scanStoredEntryWithDescriptor(
        input: RandomAccessFile,
        dataOffset: Long,
        fileLength: Long
    ): DeflateScanResult {
        val crc = CRC32()
        val pending = ByteArray(4)
        var bytesRead = 0L
        var rolling = 0

        while (dataOffset + bytesRead < fileLength) {
            input.seek(dataOffset + bytesRead)
            val value = input.read()
            if (value < 0) break
            val slot = (bytesRead % 4L).toInt()
            val outgoing = pending[slot].toInt() and 0xFF
            pending[slot] = value.toByte()
            rolling = (rolling ushr 8) or (value shl 24)
            if (bytesRead >= 4L) crc.update(outgoing)
            bytesRead++

            if (bytesRead >= 4L && rolling == ZIP_DATA_DESCRIPTOR_SIGNATURE.toInt()) {
                val dataLength = bytesRead - 4L
                val descriptorStart = dataOffset + bytesRead
                if (descriptorStart > fileLength - 12L) continue
                val saved = input.filePointer
                val descriptor = runCatching {
                    val descriptorCrc = readU32LE(input)
                    val compressed = readU32LE(input)
                    val uncompressed = readU32LE(input)
                    Triple(descriptorCrc, compressed, uncompressed)
                }.getOrNull()
                input.seek(saved)
                if (descriptor != null &&
                    descriptor.first == crc.value &&
                    descriptor.second == dataLength &&
                    descriptor.third == dataLength
                ) {
                    return DeflateScanResult(dataLength, dataLength, crc.value)
                }
            }
        }
        throw IllegalArgumentException("A stored ZIP entry's data descriptor could not be located.")
    }

    private fun readZipDataDescriptorEnd(
        input: RandomAccessFile,
        offset: Long,
        expectedCompressedSize: Long,
        expectedUncompressedSize: Long,
        expectedCrc32: Long,
        preferZip64: Boolean
    ): Long {
        require(offset >= 0L && offset <= input.length() - 12L) {
            "A ZIP data descriptor is incomplete."
        }
        val saved = input.filePointer
        try {
            input.seek(offset)
            val first = readU32LE(input)
            val hasSignature = first == ZIP_DATA_DESCRIPTOR_SIGNATURE
            val descriptorStart = if (hasSignature) offset + 4L else offset

            fun matches(zip64: Boolean): Long? {
                input.seek(descriptorStart)
                val crc = readU32LE(input)
                val compressed = if (zip64) readU64LE(input) else readU32LE(input)
                val uncompressed = if (zip64) readU64LE(input) else readU32LE(input)
                if (crc != expectedCrc32 ||
                    compressed != expectedCompressedSize ||
                    uncompressed != expectedUncompressedSize
                ) return null
                return input.filePointer
            }

            val candidates = if (preferZip64) listOf(true, false) else listOf(false, true)
            for (zip64 in candidates) {
                val end = runCatching { matches(zip64) }.getOrNull()
                if (end != null && end <= input.length()) return end
            }
            throw IllegalArgumentException("The ZIP data descriptor does not match its compressed data.")
        } finally {
            input.seek(saved)
        }
    }

    private fun readZipCentralDirectory(file: File): LumpArchiveIndex {
        RandomAccessFile(file, "r").use { input ->
            val end = findZipEndDirectory(input)
            require(end.entryCount in 0L..MAX_ENTRIES.toLong()) {
                "The PK3/ZIP contains more than " + MAX_ENTRIES + " entries; safe indexing was stopped."
            }

            val declaredStart = end.centralDirectoryOffset
            val centralStart = resolveCentralDirectoryStart(input, end)
            val offsetCorrection = centralStart - declaredStart
            val directoryEnd = centralStart + end.centralDirectorySize
            require(centralStart >= 0L &&
                end.centralDirectorySize >= 0L &&
                directoryEnd <= end.centralDirectoryEndOffset &&
                directoryEnd <= input.length()) {
                "The ZIP central directory points outside the archive."
            }

            val entries = ArrayList<LumpArchiveEntry>(end.entryCount.toInt())
            var expandedTotal = 0L
            input.seek(centralStart)

            repeat(end.entryCount.toInt()) { index ->
                require(input.filePointer <= directoryEnd - 46L) {
                    "The ZIP central directory is incomplete."
                }
                require(readU32LE(input) == ZIP_CENTRAL_FILE_HEADER_SIGNATURE) {
                    "The ZIP central directory contains an invalid file header."
                }
                val versionMadeBy = readU16LE(input)
                val versionNeeded = readU16LE(input)
                val flags = readU16LE(input)
                val method = readU16LE(input)
                val dosTime = readU16LE(input)
                val dosDate = readU16LE(input)
                val crc32 = readU32LE(input)
                val compressed32 = readU32LE(input)
                val uncompressed32 = readU32LE(input)
                val nameLength = readU16LE(input)
                val extraLength = readU16LE(input)
                val commentLength = readU16LE(input)
                val diskStart16 = readU16LE(input)
                val internalAttributes = readU16LE(input)
                val externalAttributes = readU32LE(input)
                val localOffset32 = readU32LE(input)

                val variableLength = nameLength.toLong() + extraLength.toLong() + commentLength.toLong()
                require(variableLength <= directoryEnd - input.filePointer) {
                    "The ZIP central directory contains a truncated entry."
                }
                val nameBytes = ByteArray(nameLength).also { input.readFully(it) }
                val extra = ByteArray(extraLength).also { input.readFully(it) }
                val comment = ByteArray(commentLength).also { input.readFully(it) }
                val nextCentralEntryPosition = input.filePointer

                val zip64 = readZip64Extra(
                    extra,
                    uncompressed32,
                    compressed32,
                    localOffset32,
                    diskStart16
                )
                val uncompressedSize = zip64[0]
                val compressedSize = zip64[1]
                val storedLocalOffset = zip64[2]
                val diskStart = zip64[3]
                require(diskStart == 0L) { "Multi-disk ZIP entries are not supported." }
                require(uncompressedSize in 0L..MAX_ZIP_ENTRY_BYTES) {
                    "ZIP entry " + safeDisplayName(String(nameBytes, Charsets.UTF_8)) +
                        " has an invalid size or exceeds the 256 MB per-entry safety limit."
                }
                require(compressedSize >= 0L) {
                    "A ZIP entry has an invalid compressed size."
                }
                require(uncompressedSize <= MAX_ZIP_EXPANDED_BYTES - expandedTotal) {
                    "The PK3/ZIP expands beyond the 8 GB safety limit."
                }
                if (uncompressedSize >= 1024L * 1024L && compressedSize > 0L) {
                    require(uncompressedSize.toDouble() / compressedSize.toDouble() <= MAX_COMPRESSION_RATIO) {
                        "ZIP entry " + safeDisplayName(String(nameBytes, Charsets.UTF_8)) +
                            " has an unsafe compression ratio."
                    }
                }

                val localOffset = storedLocalOffset + offsetCorrection
                require(localOffset >= 0L && localOffset <= input.length() - 30L) {
                    "A ZIP local-header offset points outside the archive."
                }
                val localHeader = readZipLocalHeader(
                    input = input,
                    offset = localOffset,
                    expectedFlags = flags,
                    expectedMethod = method
                )
                require(localHeader.nameBytes.contentEquals(nameBytes)) {
                    "ZIP local and central entry names do not match."
                }
                if (flags and 0x0008 == 0) {
                    val localZip64 = readZip64Extra(
                        localHeader.extra,
                        localHeader.uncompressedSize32,
                        localHeader.compressedSize32,
                        0L,
                        0
                    )
                    require(localHeader.crc32 == crc32 &&
                        localZip64[0] == uncompressedSize &&
                        localZip64[1] == compressedSize) {
                        "ZIP local and central sizes or CRC values do not match."
                    }
                }
                require(localHeader.dataOffset <= input.length() &&
                    compressedSize <= input.length() - localHeader.dataOffset) {
                    "The compressed ZIP entry points outside the archive."
                }
                // Local-header inspection seeks away from the central directory. Restore
                // the cursor so the next entry is parsed from its central record.
                input.seek(nextCentralEntryPosition)

                val encoding = zipNameCharset(flags)
                val name = String(nameBytes, encoding)
                val directory = name.endsWith("/") || name.endsWith("\\")
                val pathSafe = isSafeArchivePath(name)
                expandedTotal += uncompressedSize
                entries += LumpArchiveEntry(
                    index = index,
                    name = name,
                    size = uncompressedSize,
                    isDirectory = directory,
                    compressedSize = compressedSize,
                    crc32 = crc32,
                    unsafePath = !pathSafe,
                    zipLocalHeaderOffset = localOffset,
                    zipDataOffset = localHeader.dataOffset,
                    zipCompressionMethod = method,
                    zipGeneralPurposeFlags = flags,
                    zipRawNameBytes = nameBytes,
                    zipLocalExtra = localHeader.extra,
                    zipCentralExtra = extra,
                    zipComment = comment,
                    zipDosTime = dosTime,
                    zipDosDate = dosDate,
                    zipVersionMadeBy = versionMadeBy,
                    zipVersionNeeded = versionNeeded,
                    zipLocalVersionNeeded = localHeader.versionNeeded,
                    zipInternalAttributes = internalAttributes,
                    zipExternalAttributes = externalAttributes
                )
            }

            require(input.filePointer == directoryEnd) {
                "The ZIP central directory length does not match its declared size. " +
                    "Parsed through ${input.filePointer - centralStart} bytes; " +
                    "declared ${end.centralDirectorySize} bytes."
            }
            return buildZipIndex(
                file = file,
                entriesInPhysicalOrder = entries.sortedBy { it.zipLocalHeaderOffset },
                archiveComment = end.archiveComment,
                recovered = false
            )
        }
    }

    private fun resolveCentralDirectoryStart(
        input: RandomAccessFile,
        end: ZipEndDirectory
    ): Long {
        val declared = end.centralDirectoryOffset
        val expectedPhysical = end.centralDirectoryEndOffset - end.centralDirectorySize
        fun hasCentralHeader(position: Long): Boolean {
            if (position < 0L || position > input.length() - 4L) return false
            input.seek(position)
            return readU32LE(input) == ZIP_CENTRAL_FILE_HEADER_SIGNATURE ||
                end.entryCount == 0L
        }

        if (hasCentralHeader(declared)) return declared
        if (hasCentralHeader(expectedPhysical)) return expectedPhysical

        // Some self-extracting ZIPs place a small archive prefix before all ZIP records.
        // Search only around the end-derived directory position, never through file data.
        val searchStart = maxOf(0L, expectedPhysical - 1024L * 1024L)
        var candidate = expectedPhysical
        while (candidate >= searchStart) {
            if (hasCentralHeader(candidate)) return candidate
            candidate--
        }
        throw IllegalArgumentException("The ZIP central directory signature could not be located.")
    }

    private fun readZipLocalHeader(
        input: RandomAccessFile,
        offset: Long,
        expectedFlags: Int? = null,
        expectedMethod: Int? = null
    ): ZipLocalHeader {
        require(offset >= 0L && offset <= input.length() - 30L) {
            "A ZIP local header points outside the archive."
        }
        input.seek(offset)
        require(readU32LE(input) == ZIP_LOCAL_FILE_HEADER_SIGNATURE) {
            "A ZIP local header signature is invalid."
        }
        val versionNeeded = readU16LE(input)
        val flags = readU16LE(input)
        val method = readU16LE(input)
        val dosTime = readU16LE(input)
        val dosDate = readU16LE(input)
        val crc32 = readU32LE(input)
        val compressedSize32 = readU32LE(input)
        val uncompressedSize32 = readU32LE(input)
        val nameLength = readU16LE(input)
        val extraLength = readU16LE(input)
        val variableLength = nameLength.toLong() + extraLength.toLong()
        require(variableLength <= input.length() - input.filePointer) {
            "A ZIP local header has incomplete filename or extra data."
        }
        val nameBytes = ByteArray(nameLength).also { input.readFully(it) }
        val extra = ByteArray(extraLength).also { input.readFully(it) }
        if (expectedFlags != null) {
            require((flags and 0x0849) == (expectedFlags and 0x0849)) {
                "ZIP local and central general-purpose flags do not match."
            }
        }
        if (expectedMethod != null) {
            require(method == expectedMethod) {
                "ZIP local and central compression methods do not match."
            }
        }
        return ZipLocalHeader(
            localOffset = offset,
            dataOffset = input.filePointer,
            versionNeeded = versionNeeded,
            flags = flags,
            method = method,
            dosTime = dosTime,
            dosDate = dosDate,
            crc32 = crc32,
            compressedSize32 = compressedSize32,
            uncompressedSize32 = uncompressedSize32,
            nameBytes = nameBytes,
            extra = extra
        )
    }

    private fun zipNameCharset(flags: Int): Charset =
        if (flags and 0x0800 != 0) Charsets.UTF_8
        else runCatching { Charset.forName("IBM437") }.getOrDefault(Charsets.UTF_8)

    private fun buildZipIndex(
        file: File,
        entriesInPhysicalOrder: List<LumpArchiveEntry>,
        archiveComment: ByteArray,
        recovered: Boolean,
        recoveryReason: String? = null
    ): LumpArchiveIndex {
        val physicalDuplicateGroups = LinkedHashMap<String, MutableList<Int>>()
        var expandedTotal = 0L
        val entries = entriesInPhysicalOrder.mapIndexed { index, entry ->
            require(entry.size <= MAX_ZIP_EXPANDED_BYTES - expandedTotal) {
                "The PK3/ZIP expands beyond the 8 GB safety limit."
            }
            expandedTotal += entry.size
            physicalDuplicateGroups
                .getOrPut(normalizeZipPath(entry.name)) { ArrayList() }
                .add(index)
            entry.copy(index = index)
        }
        val duplicateKeys = physicalDuplicateGroups
            .filterValues { it.size > 1 }
            .keys
        val indexedEntries = entries.map { entry ->
            entry.copy(zipDuplicate = normalizeZipPath(entry.name) in duplicateKeys)
        }
        return LumpArchiveIndex(
            format = "ZIP",
            archiveType = "PK3/ZIP",
            fileSize = file.length(),
            entries = indexedEntries,
            duplicates = physicalDuplicateGroups.entries
                .filter { it.value.size > 1 }
                .map { group ->
                    LumpArchiveDuplicate(
                        group.key,
                        indexedEntries[group.value.first()].name,
                        group.value.toList()
                    )
                },
            expandedSize = expandedTotal,
            archiveComment = archiveComment,
            recoveredFromLocalHeaders = recovered,
            recoveryReason = recoveryReason
        )
    }

    private fun copyFileRange(
        input: RandomAccessFile,
        output: java.io.OutputStream,
        offset: Long,
        length: Long
    ) {
        require(offset >= 0L && offset <= input.length() && length <= input.length() - offset) {
            "The selected WAD lump points outside the archive."
        }
        input.seek(offset)
        val buffer = ByteArray(64 * 1024)
        var remaining = length
        while (remaining > 0L) {
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (count < 0) throw java.io.EOFException("Unexpected end of WAD lump data.")
            if (count == 0) continue
            output.write(buffer, 0, count)
            remaining -= count.toLong()
        }
    }

    private fun copyBounded(input: java.io.InputStream, output: java.io.OutputStream, maxBytes: Long) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            total += count.toLong()
            require(total <= maxBytes) { "The selected entry exceeds the safe export limit." }
            output.write(buffer, 0, count)
        }
    }

    private fun readU16LE(input: RandomAccessFile): Int {
        val b0 = input.readUnsignedByte()
        val b1 = input.readUnsignedByte()
        return b0 or (b1 shl 8)
    }

    private fun readU64LE(input: RandomAccessFile): Long {
        val low = readU32LE(input)
        val high = readU32LE(input)
        require(high <= 0x7FFF_FFFFL) { "A ZIP64 value exceeds the supported signed file range." }
        return (high shl 32) or low
    }

    private fun readU16LE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun readU32LE(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)

    private fun readU64LE(bytes: ByteArray, offset: Int): Long {
        val low = readU32LE(bytes, offset)
        val high = readU32LE(bytes, offset + 4)
        require(high <= 0x7FFF_FFFFL) { "A ZIP64 value exceeds the supported signed file range." }
        return (high shl 32) or low
    }

    private fun readU32LE(input: RandomAccessFile): Long {
        val b0 = input.readUnsignedByte().toLong()
        val b1 = input.readUnsignedByte().toLong()
        val b2 = input.readUnsignedByte().toLong()
        val b3 = input.readUnsignedByte().toLong()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }
}
