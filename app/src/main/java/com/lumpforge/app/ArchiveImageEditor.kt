package com.lumpforge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

internal data class ImageEditPoint(
    val x: Float,
    val y: Float
)

internal data class ImageEditStroke(
    val points: List<ImageEditPoint>,
    val color: Int,
    val width: Float,
    val eraser: Boolean = false
)

/**
 * Lossless PNG editing for archive entries. The editor deliberately rejects
 * very large bitmaps instead of silently downscaling them, so saved sprites
 * retain their original pixel dimensions and alpha channel.
 */
internal object ArchiveImageEditor {
    const val MAX_IMAGE_BYTES = 64L * 1024L * 1024L
    const val MAX_IMAGE_DIMENSION = 4096
    const val MAX_IMAGE_PIXELS = 16_000_000L

    private val pngSignature = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    fun isSupportedPngName(name: String): Boolean =
        name.substringAfterLast('/', name)
            .substringAfterLast('.', "")
            .equals("png", ignoreCase = true)

    internal fun hasPngSignature(bytes: ByteArray): Boolean =
        bytes.size >= pngSignature.size &&
            pngSignature.indices.all { bytes[it] == pngSignature[it] }

    fun load(source: File, entry: LumpArchiveEntry): Bitmap {
        require(isSupportedPngName(entry.name)) {
            "La edición directa de imágenes está disponible para archivos PNG."
        }
        require(!entry.isDirectory && !entry.unsafePath) {
            "No se puede editar una carpeta ni una ruta insegura."
        }
        require(entry.size in 1L..MAX_IMAGE_BYTES) {
            "El PNG supera el límite de 64 MB para edición."
        }

        val bytes = LumpArchiveReader.readEntry(source, entry)
        require(hasPngSignature(bytes)) {
            "El recurso tiene extensión PNG, pero su contenido no es un PNG válido."
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) {
            "Android no pudo leer las dimensiones del PNG."
        }
        require(
            bounds.outWidth <= MAX_IMAGE_DIMENSION &&
                bounds.outHeight <= MAX_IMAGE_DIMENSION &&
                bounds.outWidth.toLong() * bounds.outHeight.toLong() <= MAX_IMAGE_PIXELS
        ) {
            "La imagen supera el límite de edición de 4096 px por lado y 16 megapíxeles."
        }

        val decoded = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
                inMutable = false
            }
        ) ?: throw IllegalArgumentException("Android no pudo decodificar el PNG original.")

        return try {
            decoded.copy(Bitmap.Config.ARGB_8888, true)
                ?: throw IllegalStateException("No hay memoria suficiente para preparar la imagen.")
        } finally {
            decoded.recycle()
        }
    }

    fun encodePng(original: Bitmap, strokes: List<ImageEditStroke>): ByteArray {
        require(!original.isRecycled && original.width > 0 && original.height > 0) {
            "La imagen original ya no está disponible."
        }
        val edited = original.copy(Bitmap.Config.ARGB_8888, true)
            ?: throw IllegalStateException("No hay memoria suficiente para guardar la imagen.")

        try {
            val canvas = Canvas(edited)
            strokes.forEach { stroke ->
                if (stroke.points.isEmpty()) return@forEach
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = stroke.color
                    style = Paint.Style.STROKE
                    strokeWidth = stroke.width.coerceIn(1f, 128f)
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    if (stroke.eraser) {
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                    }
                }

                if (stroke.points.size == 1) {
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(
                        stroke.points.first().x,
                        stroke.points.first().y,
                        paint.strokeWidth / 2f,
                        paint
                    )
                } else {
                    val path = Path().apply {
                        moveTo(stroke.points.first().x, stroke.points.first().y)
                        stroke.points.drop(1).forEach { point ->
                            lineTo(point.x, point.y)
                        }
                    }
                    canvas.drawPath(path, paint)
                }
            }

            val output = ByteArrayOutputStream()
            check(edited.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                "Android no pudo codificar la imagen editada como PNG."
            }
            return output.toByteArray()
        } finally {
            edited.recycle()
        }
    }
}
