package com.lumpforge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Locale

internal data class ArchivePreviewResult(
    val bitmap: Bitmap? = null,
    val text: String? = null,
    val message: String? = null,
    val truncated: Boolean = false
)

internal object ArchivePreviewLoader {
    private const val MAX_IMAGE_PREVIEW_BYTES = 64L * 1024L * 1024L
    private const val MAX_TEXT_PREVIEW_BYTES = 512 * 1024
    private const val MAX_IMAGE_DIMENSION = 1536

    private val imageExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    private val textExtensions = setOf(
        "txt", "text", "ini", "cfg", "conf", "def", "dec", "decorate", "acs",
        "bcs", "mapinfo", "umapinfo", "zmapinfo", "textures", "sndinfo",
        "deh", "bex", "csv", "json", "xml", "html", "htm", "css", "js",
        "md", "sh", "c", "h", "cpp", "hpp", "frag", "vert", "shader",
        "glsl", "anim", "terrain", "modeldef", "lockdefs", "gameinfo",
        "keyconf", "language", "loadacs", "decorate", "wadscript"
    )
    private val textResourceNames = setOf(
        "DECORATE", "MAPINFO", "UMAPINFO", "ZMAPINFO", "TEXTURES", "SNDINFO",
        "GLDEFS", "ANIMDEFS", "MODELDEF", "TERRAIN", "LOCKDEFS", "GAMEINFO",
        "KEYCONF", "LANGUAGE", "LOADACS", "CVARINFO", "MENUDEF", "FONTDEFS",
        "SBARINFO", "DEHACKED", "BEHAVIOR"
    )

    fun isImageFileName(name: String): Boolean {
        val extension = name.substringAfterLast('/', name).substringAfterLast('.', "").lowercase(Locale.ROOT)
        return extension in imageExtensions
    }

    fun isTextFileName(name: String): Boolean {
        val baseName = name.substringAfterLast('/').trim()
        val extension = baseName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return extension in textExtensions || baseName.uppercase(Locale.ROOT) in textResourceNames
    }

    fun load(source: File, entry: LumpArchiveEntry, cacheDirectory: File): ArchivePreviewResult {
        require(!entry.isDirectory) { "Selecciona un archivo, no una carpeta." }
        require(!entry.unsafePath) { "No se pueden previsualizar rutas inseguras." }
        if (entry.size == 0L) return ArchivePreviewResult(message = "El recurso está vacío.")

        return when {
            isImageFileName(entry.name) -> loadImage(source, entry, cacheDirectory)
            isTextFileName(entry.name) -> loadText(source, entry)
            else -> ArchivePreviewResult(
                message = "Vista previa no disponible para este tipo de archivo todavía."
            )
        }
    }

    private fun loadImage(
        source: File,
        entry: LumpArchiveEntry,
        cacheDirectory: File
    ): ArchivePreviewResult {
        require(entry.size <= MAX_IMAGE_PREVIEW_BYTES) {
            "La imagen supera el límite de 64 MB para vista previa."
        }
        val temp = File.createTempFile("lumpforge-preview-", ".img", cacheDirectory)
        try {
            LumpArchiveReader.copyEntryToFile(source, entry, temp)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.absolutePath, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) {
                "Android no pudo decodificar este formato de imagen."
            }

            var sampleSize = 1
            while (
                bounds.outWidth / sampleSize > MAX_IMAGE_DIMENSION ||
                bounds.outHeight / sampleSize > MAX_IMAGE_DIMENSION
            ) {
                sampleSize *= 2
            }

            val bitmap = BitmapFactory.decodeFile(
                temp.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            ) ?: throw IllegalArgumentException("Android no pudo decodificar esta imagen.")

            return ArchivePreviewResult(
                bitmap = bitmap,
                message = "Vista previa de imagen · ${bounds.outWidth} × ${bounds.outHeight}"
            )
        } catch (error: OutOfMemoryError) {
            return ArchivePreviewResult(
                message = "No hay memoria suficiente para previsualizar esta imagen."
            )
        } finally {
            temp.delete()
        }
    }

    private fun loadText(source: File, entry: LumpArchiveEntry): ArchivePreviewResult {
        val bytes = LumpArchiveReader.readEntryPreview(
            source,
            entry,
            MAX_TEXT_PREVIEW_BYTES
        )
        val decoded = decodeText(bytes)
            ?: return ArchivePreviewResult(
                message = "Este archivo no parece contener texto legible."
            )
        return ArchivePreviewResult(
            text = decoded,
            truncated = entry.size > bytes.size.toLong()
        )
    }

    private fun decodeText(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return ""

        val charset: java.nio.charset.Charset
        val start: Int
        when {
            bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte() -> {
                charset = StandardCharsets.UTF_8
                start = 3
            }
            bytes.size >= 2 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xFE.toByte() -> {
                charset = StandardCharsets.UTF_16LE
                start = 2
            }
            bytes.size >= 2 &&
                bytes[0] == 0xFE.toByte() &&
                bytes[1] == 0xFF.toByte() -> {
                charset = StandardCharsets.UTF_16BE
                start = 2
            }
            else -> {
                charset = StandardCharsets.UTF_8
                start = 0
            }
        }

        val slice = bytes.copyOfRange(start, bytes.size)
        val decoded = try {
            charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(slice))
                .toString()
        } catch (_: CharacterCodingException) {
            if (start != 0) return null
            runCatching { String(bytes, java.nio.charset.Charset.forName("windows-1252")) }.getOrNull() ?: return null
        }

        if (decoded.any { it == '\u0000' }) return null
        val controlCount = decoded.count {
            it.code < 0x20 && it != '\n' && it != '\r' && it != '\t' && it != '\u000C'
        }
        if (decoded.isNotEmpty() && controlCount.toDouble() / decoded.length.toDouble() > 0.02) {
            return null
        }
        return decoded
    }
}
