package com.lumpforge.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.util.Locale
import java.util.zip.ZipInputStream
import java.util.zip.ZipFile
import java.util.zip.CRC32

internal data class LumpArchiveEntry(
    val index: Int,
    val name: String,
    val size: Long,
    val isDirectory: Boolean = false,
    val offset: Long? = null,
    val compressedSize: Long = -1L,
    val crc32: Long = -1L,
    val unsafePath: Boolean = false,
    val zipDuplicate: Boolean = false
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
    val expandedSize: Long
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
     * Opens a ZIP entry directly from its central-directory record.
     * Duplicate names are intentionally read through ZipInputStream because ZipFile's
     * name-based lookup cannot reliably distinguish duplicate occurrences on Android.
     */
    private fun <T> withZipEntryInput(
        file: File,
        entry: LumpArchiveEntry,
        action: (java.io.InputStream) -> T
    ): T {
        if (entry.zipDuplicate) {
            ZipInputStream(FileInputStream(file)).use { input ->
                var index = 0
                while (true) {
                    val current = input.nextEntry
                        ?: throw IllegalArgumentException("The selected ZIP entry no longer exists.")
                    if (index == entry.index) {
                        require(!current.isDirectory) { "The selected ZIP entry is a directory." }
                        return action(input)
                    }
                    index++
                    input.closeEntry()
                }
            }
        }

        ZipFile(file).use { archive ->
            val current = archive.getEntry(entry.name)
                ?: throw IllegalArgumentException("The selected ZIP entry no longer exists.")
            require(!current.isDirectory) { "The selected ZIP entry is a directory." }
            return archive.getInputStream(current).use(action)
        }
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
            require(total <= maxBytes) { "The selected entry exceeds the safe export limit." }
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
     * Builds the PK3 index from ZIP's central directory only. No entry data is inflated
     * while opening the archive; actual content is decompressed only when selected.
     */
    private fun readZip(file: File): LumpArchiveIndex {
        val entries = ArrayList<LumpArchiveEntry>()
        val duplicateGroups = LinkedHashMap<String, MutableList<Int>>()
        var expandedTotal = 0L

        ZipFile(file).use { archive ->
            val enumeration = archive.entries()
            while (enumeration.hasMoreElements()) {
                val current = enumeration.nextElement()
                require(entries.size < MAX_ENTRIES) {
                    "The PK3/ZIP contains more than " + MAX_ENTRIES + " entries; safe indexing was stopped."
                }

                val index = entries.size
                val path = current.name
                val safeName = safeDisplayName(path)
                val pathSafe = isSafeArchivePath(path)
                val directory = current.isDirectory
                val declaredSize = current.size
                val compressed = current.compressedSize

                require(declaredSize >= 0L && declaredSize <= MAX_ZIP_ENTRY_BYTES) {
                    "ZIP entry " + safeName + " has an invalid size or exceeds the 256 MB per-entry safety limit."
                }
                require(declaredSize <= MAX_ZIP_EXPANDED_BYTES - expandedTotal) {
                    "The PK3/ZIP expands beyond the 8 GB safety limit."
                }
                require(directory || compressed >= 0L) {
                    "ZIP entry " + safeName + " has invalid compression metadata."
                }
                if (!directory && declaredSize >= 1024L * 1024L && compressed > 0L) {
                    require(declaredSize.toDouble() / compressed.toDouble() <= MAX_COMPRESSION_RATIO) {
                        "ZIP entry " + safeName + " has an unsafe compression ratio."
                    }
                }

                expandedTotal += declaredSize
                duplicateGroups.getOrPut(normalizeZipPath(path)) { ArrayList() }.add(index)
                entries += LumpArchiveEntry(
                    index = index,
                    name = path,
                    size = declaredSize,
                    isDirectory = directory,
                    compressedSize = compressed,
                    crc32 = current.crc,
                    unsafePath = !pathSafe
                )
            }
        }

        val duplicateKeys = duplicateGroups
            .filterValues { it.size > 1 }
            .keys
            .toHashSet()
        val indexedEntries = entries.map { entry ->
            entry.copy(zipDuplicate = normalizeZipPath(entry.name) in duplicateKeys)
        }
        return LumpArchiveIndex(
            format = "ZIP",
            archiveType = "PK3/ZIP",
            fileSize = file.length(),
            entries = indexedEntries,
            duplicates = duplicateGroups.entries
                .filter { it.value.size > 1 }
                .map { group ->
                    LumpArchiveDuplicate(
                        group.key,
                        indexedEntries[group.value.first()].name,
                        group.value.toList()
                    )
                },
            expandedSize = expandedTotal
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

    private fun readU32LE(input: RandomAccessFile): Long {
        val b0 = input.readUnsignedByte().toLong()
        val b1 = input.readUnsignedByte().toLong()
        val b2 = input.readUnsignedByte().toLong()
        val b3 = input.readUnsignedByte().toLong()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }
}
