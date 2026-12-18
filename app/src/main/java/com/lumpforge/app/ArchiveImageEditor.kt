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

internal data class ImageEditPoint(
    val x: Float,
    val y: Float
)

internal enum class ImageEditTool {
    BRUSH,
    ERASER,
    LINE,
    RECTANGLE,
    ELLIPSE,
    EYEDROPPER
}

internal data class ImageEditStroke(
    val points: List<ImageEditPoint>,
    val color: Int,
    val width: Float,
    val tool: ImageEditTool = ImageEditTool.BRUSH
)

internal data class ImageEditBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

internal fun imageEditBounds(points: List<ImageEditPoint>): ImageEditBounds? {
    if (points.isEmpty()) return null
    val first = points.first()
    val last = points.last()
    return ImageEditBounds(
        left = minOf(first.x, last.x),
        top = minOf(first.y, last.y),
        right = maxOf(first.x, last.x),
        bottom = maxOf(first.y, last.y)
    )
}

/**
 * View-only transform for the editor canvas. It never changes the bitmap
 * dimensions or the coordinates stored in drawing strokes.
 */
internal data class ImageViewportTransform(
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f
) {
    fun pixelScale(
        viewportWidth: Float,
        viewportHeight: Float,
        imageWidth: Int,
        imageHeight: Int
    ): Float {
        if (viewportWidth <= 0f || viewportHeight <= 0f ||
            imageWidth <= 0 || imageHeight <= 0
        ) return 0f
        val fit = minOf(
            viewportWidth / imageWidth.toFloat(),
            viewportHeight / imageHeight.toFloat()
        )
        return fit * zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
    }

    fun imageLeft(
        viewportWidth: Float,
        viewportHeight: Float,
        imageWidth: Int,
        imageHeight: Int
    ): Float = viewportWidth / 2f + panX -
        imageWidth * pixelScale(viewportWidth, viewportHeight, imageWidth, imageHeight) / 2f

    fun imageTop(
        viewportWidth: Float,
        viewportHeight: Float,
        imageWidth: Int,
        imageHeight: Int
    ): Float = viewportHeight / 2f + panY -
        imageHeight * pixelScale(viewportWidth, viewportHeight, imageWidth, imageHeight) / 2f

    fun toImagePoint(
        viewportX: Float,
        viewportY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        imageWidth: Int,
        imageHeight: Int
    ): ImageEditPoint? {
        val scale = pixelScale(viewportWidth, viewportHeight, imageWidth, imageHeight)
        if (scale <= 0f) return null
        val x = (viewportX - imageLeft(viewportWidth, viewportHeight, imageWidth, imageHeight)) / scale
        val y = (viewportY - imageTop(viewportWidth, viewportHeight, imageWidth, imageHeight)) / scale
        if (x < 0f || y < 0f || x >= imageWidth.toFloat() || y >= imageHeight.toFloat()) {
            return null
        }
        return ImageEditPoint(x, y)
    }

    fun panBy(
        deltaX: Float,
        deltaY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        imageWidth: Int,
        imageHeight: Int
    ): ImageViewportTransform = copy(
        panX = clampPan(
            panX + deltaX,
            imageWidth * pixelScale(viewportWidth, viewportHeight, imageWidth, imageHeight),
            viewportWidth
        ),
        panY = clampPan(
            panY + deltaY,
            imageHeight * pixelScale(viewportWidth, viewportHeight, imageWidth, imageHeight),
            viewportHeight
        )
    )

    fun zoomAround(
        zoomFactor: Float,
        previousCentroidX: Float,
        previousCentroidY: Float,
        currentCentroidX: Float,
        currentCentroidY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        imageWidth: Int,
        imageHeight: Int
    ): ImageViewportTransform {
        if (!zoomFactor.isFinite() || zoomFactor <= 0f || zoom <= 0f) return this
        val nextZoom = (zoom * zoomFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val actualRatio = nextZoom / zoom
        val nextPanX = currentCentroidX - viewportWidth / 2f -
            (previousCentroidX - viewportWidth / 2f - panX) * actualRatio
        val nextPanY = currentCentroidY - viewportHeight / 2f -
            (previousCentroidY - viewportHeight / 2f - panY) * actualRatio
        val scale = pixelScale(viewportWidth, viewportHeight, imageWidth, imageHeight) *
            actualRatio
        return copy(
            zoom = nextZoom,
            panX = clampPan(nextPanX, imageWidth * scale, viewportWidth),
            panY = clampPan(nextPanY, imageHeight * scale, viewportHeight)
        )
    }

    companion object {
        const val MIN_ZOOM = 1f
        const val MAX_ZOOM = 32f

        private fun clampPan(offset: Float, renderedSize: Float, viewportSize: Float): Float {
            if (renderedSize <= 0f || viewportSize <= 0f) return 0f
            val limit = kotlin.math.abs(renderedSize - viewportSize) / 2f
            return offset.coerceIn(-limit, limit)
        }
    }
}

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
                    if (stroke.tool == ImageEditTool.ERASER) {
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                    }
                }

                val first = stroke.points.first()
                val last = stroke.points.last()
                when (stroke.tool) {
                    ImageEditTool.LINE -> {
                        if (stroke.points.size == 1) {
                            paint.style = Paint.Style.FILL
                            canvas.drawCircle(first.x, first.y, paint.strokeWidth / 2f, paint)
                        } else {
                            canvas.drawLine(first.x, first.y, last.x, last.y, paint)
                        }
                    }
                    ImageEditTool.RECTANGLE -> {
                        if (stroke.points.size == 1) {
                            paint.style = Paint.Style.FILL
                            canvas.drawCircle(first.x, first.y, paint.strokeWidth / 2f, paint)
                        } else {
                            canvas.drawRect(
                                minOf(first.x, last.x),
                                minOf(first.y, last.y),
                                maxOf(first.x, last.x),
                                maxOf(first.y, last.y),
                                paint
                            )
                        }
                    }
                    ImageEditTool.ELLIPSE -> {
                        if (stroke.points.size == 1) {
                            paint.style = Paint.Style.FILL
                            canvas.drawCircle(first.x, first.y, paint.strokeWidth / 2f, paint)
                        } else {
                            canvas.drawOval(
                                minOf(first.x, last.x),
                                minOf(first.y, last.y),
                                maxOf(first.x, last.x),
                                maxOf(first.y, last.y),
                                paint
                            )
                        }
                    }
                    ImageEditTool.BRUSH, ImageEditTool.ERASER -> {
                        if (stroke.points.size == 1) {
                            paint.style = Paint.Style.FILL
                            canvas.drawCircle(
                                first.x,
                                first.y,
                                paint.strokeWidth / 2f,
                                paint
                            )
                        } else {
                            val path = Path().apply {
                                moveTo(first.x, first.y)
                                stroke.points.drop(1).forEach { point ->
                                    lineTo(point.x, point.y)
                                }
                            }
                            canvas.drawPath(path, paint)
                        }
                    }
                    ImageEditTool.EYEDROPPER -> Unit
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
