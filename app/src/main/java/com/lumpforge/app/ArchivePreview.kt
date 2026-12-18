package com.lumpforge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.util.Locale

internal data class ArchivePreviewResult(
    val bitmap: Bitmap? = null,
    val text: String? = null,
    val message: String? = null,
    val truncated: Boolean = false,
    val textEncodingName: String = "UTF-8",
    val textByteOrderMark: ByteArray = byteArrayOf(),
    val audio: Boolean = false
)

internal object ArchivePreviewLoader {
    private const val MAX_IMAGE_PREVIEW_BYTES = 64L * 1024L * 1024L
    private const val MAX_TEXT_PREVIEW_BYTES = 512 * 1024
    const val MAX_AUDIO_PREVIEW_BYTES = 64L * 1024L * 1024L
    private const val MAX_IMAGE_DIMENSION = 1536

    private val imageExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    private val audioExtensions = setOf("wav", "wave", "ogg", "oga", "mp3", "m4a", "aac", "flac", "3gp", "amr")
    private val textExtensions = setOf(
        "txt", "text", "ini", "cfg", "conf", "def", "dec", "decorate", "acs",
        "bcs", "mapinfo", "umapinfo", "zmapinfo", "textures", "sndinfo",
        "deh", "bex", "csv", "json", "xml", "html", "htm", "css", "js",
        "md", "sh", "c", "h", "cpp", "hpp", "frag", "vert", "shader",
        "glsl", "anim", "terrain", "modeldef", "lockdefs", "gameinfo", "zsc",
        "keyconf", "language", "loadacs", "decorate", "wadscript"
    )
    private val textResourceNames = setOf(
        "DECORATE", "MAPINFO", "UMAPINFO", "ZMAPINFO", "TEXTURES", "SNDINFO",
        "GLDEFS", "ANIMDEFS", "MODELDEF", "TERRAIN", "LOCKDEFS", "GAMEINFO",
        "KEYCONF", "LANGUAGE", "LOADACS", "CVARINFO", "MENUDEF", "FONTDEFS",
        "SBARINFO", "DEHACKED", "BEHAVIOR", "TEXTMAP", "ZSCRIPT", "MUSINFO", "VOXELDEF"
    )

    fun isImageFileName(name: String): Boolean {
        val extension = name.substringAfterLast('/', name).substringAfterLast('.', "").lowercase(Locale.ROOT)
        return extension in imageExtensions
    }

    fun isAudioFileName(name: String): Boolean {
        val extension = name.substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.ROOT)
        return extension in audioExtensions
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
            isAudioFileName(entry.name) -> {
                if (entry.size > MAX_AUDIO_PREVIEW_BYTES) {
                    ArchivePreviewResult(message = "El audio supera el límite de 64 MB para reproducción.")
                } else {
                    ArchivePreviewResult(
                        audio = true,
                        message = "Recurso de audio compatible. Pulsa «Reproducir audio» para escucharlo."
                    )
                }
            }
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
        val decoded = ArchiveTextCodec.decode(bytes)
            ?: return ArchivePreviewResult(
                message = "Este archivo no parece contener texto legible."
            )
        return ArchivePreviewResult(
            text = decoded.text,
            truncated = entry.size > bytes.size.toLong(),
            textEncodingName = decoded.encodingName,
            textByteOrderMark = decoded.byteOrderMark
        )
    }
}
