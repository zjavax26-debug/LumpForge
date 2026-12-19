package com.lumpforge.app

import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Exports selected archive resources into one portable ZIP without extracting
 * archive paths to the filesystem.
 */
internal object ArchiveBatchExporter {
    const val MAX_SELECTED_ENTRIES = 500
    const val MAX_TOTAL_BYTES = 256L * 1024L * 1024L

    fun write(source: File, entries: List<LumpArchiveEntry>, output: OutputStream) {
        require(source.isFile && source.canRead()) { "The source archive cannot be read." }
        require(entries.isNotEmpty()) { "Select at least one resource to export." }
        require(entries.size <= MAX_SELECTED_ENTRIES) {
            "A maximum of 500 resources can be exported at once."
        }
        require(entries.map { it.index }.distinct().size == entries.size) {
            "The selection contains the same archive entry more than once."
        }

        var totalBytes = 0L
        entries.forEach { entry ->
            require(!entry.isDirectory && !entry.unsafePath) {
                "Unsafe or directory entries cannot be included in a batch export."
            }
            require(entry.size in 0L..LumpArchiveReader.MAX_SELECTED_ENTRY_BYTES) {
                "Entry " + entry.name + " exceeds the 64 MB batch export limit."
            }
            totalBytes = Math.addExact(totalBytes, entry.size)
            require(totalBytes <= MAX_TOTAL_BYTES) {
                "The selected resources exceed the 256 MB batch export limit."
            }
        }

        val usedNames = HashSet<String>()
        ZipOutputStream(BufferedOutputStream(output, 64 * 1024)).use { zip ->
            entries.sortedBy { it.index }.forEach { entry ->
                val archivePath = entry.name.replace('\\', '/')
                require(LumpArchiveReader.isSafeArchivePath(archivePath)) {
                    "The entry path is not safe to export: " + entry.name
                }
                val uniqueName = uniqueEntryName(archivePath, entry.index, usedNames)
                val bytes = LumpArchiveReader.readEntry(source, entry)
                require(bytes.size.toLong() == entry.size) {
                    "The entry changed while the batch export was being prepared: " + entry.name
                }
                zip.putNextEntry(ZipEntry(uniqueName))
                zip.write(bytes)
                zip.closeEntry()
            }
            zip.finish()
        }
    }

    private fun uniqueEntryName(
        requested: String,
        entryIndex: Int,
        usedNames: MutableSet<String>
    ): String {
        fun key(value: String) = value.lowercase(Locale.ROOT)
        if (usedNames.add(key(requested))) return requested

        val slash = requested.lastIndexOf('/')
        val directory = if (slash >= 0) requested.substring(0, slash + 1) else ""
        val fileName = requested.substring(slash + 1)
        val dot = fileName.lastIndexOf('.')
        val stem = if (dot > 0) fileName.substring(0, dot) else fileName
        val extension = if (dot > 0) fileName.substring(dot) else ""
        var suffix = 2
        while (suffix <= MAX_SELECTED_ENTRIES + 1) {
            val candidate = directory + stem + "_copy_" + suffix + extension
            if (usedNames.add(key(candidate))) return candidate
            suffix++
        }
        val indexed = directory + stem + "_entry_" + entryIndex + extension
        require(usedNames.add(key(indexed))) {
            "Could not create a unique name for " + requested + "."
        }
        return indexed
    }
}
