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
import java.util.BitSet

internal data class ImageEditPoint(
    val x: Float,
    val y: Float
)

internal data class ImageEditSelection(
    val points: List<ImageEditPoint>,
    val rectangular: Boolean
)

internal data class ImageEditPixelBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

internal data class ImageEditSelectionMask(
    val bounds: ImageEditPixelBounds,
    val selected: BooleanArray
)

internal data class ImageEditClipboard(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val pixels: IntArray,
    val mask: BooleanArray,
    val selection: ImageEditSelection
) {
    init {
        require(width > 0 && height > 0)
        require(width.toLong() * height.toLong() == pixels.size.toLong())
        require(pixels.size == mask.size)
    }
}

internal enum class ImageEditTool {
    BRUSH,
    ERASER,
    LINE,
    RECTANGLE,
    ELLIPSE,
    EYEDROPPER,
    FILL,
    SELECT_RECTANGLE,
    SELECT_FREE,
    MOVE_SELECTION,
    CUT_SELECTION,
    DELETE_SELECTION,
    PASTE_SELECTION,
    FLIP_HORIZONTAL_SELECTION,
    FLIP_VERTICAL_SELECTION,
    ROTATE_SELECTION_CLOCKWISE,
    ROTATE_SELECTION_COUNTERCLOCKWISE
}

internal enum class ImageEditTransform {
    FLIP_HORIZONTAL,
    FLIP_VERTICAL,
    ROTATE_CLOCKWISE,
    ROTATE_COUNTERCLOCKWISE
}

internal fun transformImageClipboard(
    clipboard: ImageEditClipboard,
    transform: ImageEditTransform
): ImageEditClipboard {
    val sourceWidth = clipboard.width
    val sourceHeight = clipboard.height
    val isRotation = transform == ImageEditTransform.ROTATE_CLOCKWISE ||
        transform == ImageEditTransform.ROTATE_COUNTERCLOCKWISE
    val outputWidth = if (isRotation) sourceHeight else sourceWidth
    val outputHeight = if (isRotation) sourceWidth else sourceHeight

    val outputPixels = IntArray(outputWidth * outputHeight)
    val outputMask = BooleanArray(outputPixels.size)

    fun destination(x: Int, y: Int): Pair<Int, Int> = when (transform) {
        ImageEditTransform.FLIP_HORIZONTAL -> sourceWidth - 1 - x to y
        ImageEditTransform.FLIP_VERTICAL -> x to sourceHeight - 1 - y
        ImageEditTransform.ROTATE_CLOCKWISE -> sourceHeight - 1 - y to x
        ImageEditTransform.ROTATE_COUNTERCLOCKWISE -> y to sourceWidth - 1 - x
    }

    for (y in 0 until sourceHeight) {
        for (x in 0 until sourceWidth) {
            val (newX, newY) = destination(x, y)
            val sourceIndex = y * sourceWidth + x
            val targetIndex = newY * outputWidth + newX
            outputPixels[targetIndex] = clipboard.pixels[sourceIndex]
            outputMask[targetIndex] = clipboard.mask[sourceIndex]
        }
    }

    val transformedSelection = clipboard.selection.copy(
        points = clipboard.selection.points.map { point ->
            val mapped = when (transform) {
                ImageEditTransform.FLIP_HORIZONTAL ->
                    ImageEditPoint(sourceWidth - 1f - point.x, point.y)
                ImageEditTransform.FLIP_VERTICAL ->
                    ImageEditPoint(point.x, sourceHeight - 1f - point.y)
                ImageEditTransform.ROTATE_CLOCKWISE ->
                    ImageEditPoint(sourceHeight - 1f - point.y, point.x)
                ImageEditTransform.ROTATE_COUNTERCLOCKWISE ->
                    ImageEditPoint(point.y, sourceWidth - 1f - point.x)
            }
            mapped
        }
    )

    return ImageEditClipboard(
        left = clipboard.left,
        top = clipboard.top,
        width = outputWidth,
        height = outputHeight,
        pixels = outputPixels,
        mask = outputMask,
        selection = transformedSelection
    )
}

internal data class ImageEditStroke(
    val points: List<ImageEditPoint>,
    val color: Int,
    val width: Float,
    val tool: ImageEditTool = ImageEditTool.BRUSH,
    val tolerance: Int = 0,
    val selection: ImageEditSelection? = null,
    val clipboard: ImageEditClipboard? = null,
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    val selectionBefore: ImageEditSelection? = null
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

internal fun rectangleImageSelection(
    first: ImageEditPoint,
    last: ImageEditPoint
): ImageEditSelection {
    val left = minOf(first.x, last.x)
    val top = minOf(first.y, last.y)
    val right = maxOf(first.x, last.x)
    val bottom = maxOf(first.y, last.y)
    return ImageEditSelection(
        points = listOf(
            ImageEditPoint(left, top),
            ImageEditPoint(right, top),
            ImageEditPoint(right, bottom),
            ImageEditPoint(left, bottom)
        ),
        rectangular = true
    )
}

internal fun imageSelectionBounds(
    selection: ImageEditSelection,
    imageWidth: Int,
    imageHeight: Int
): ImageEditPixelBounds {
    require(selection.points.isNotEmpty()) { "La selección está vacía." }
    require(imageWidth > 0 && imageHeight > 0) { "Las dimensiones de la imagen no son válidas." }
    val leftValue = selection.points.minOf { it.x }
    val topValue = selection.points.minOf { it.y }
    val rightValue = selection.points.maxOf { it.x }
    val bottomValue = selection.points.maxOf { it.y }
    val left = kotlin.math.floor(leftValue).toInt().coerceIn(0, imageWidth - 1)
    val top = kotlin.math.floor(topValue).toInt().coerceIn(0, imageHeight - 1)
    val right = kotlin.math.floor(rightValue).toInt().coerceIn(left, imageWidth - 1) + 1
    val bottom = kotlin.math.floor(bottomValue).toInt().coerceIn(top, imageHeight - 1) + 1
    return ImageEditPixelBounds(left, top, right, bottom)
}

internal fun imageSelectionContainsPixel(
    selection: ImageEditSelection,
    pixelX: Int,
    pixelY: Int
): Boolean {
    if (selection.points.isEmpty()) return false
    if (selection.rectangular) {
        val left = kotlin.math.floor(selection.points.minOf { it.x }).toInt()
        val top = kotlin.math.floor(selection.points.minOf { it.y }).toInt()
        val right = kotlin.math.floor(selection.points.maxOf { it.x }).toInt()
        val bottom = kotlin.math.floor(selection.points.maxOf { it.y }).toInt()
        return pixelX in left..right && pixelY in top..bottom
    }
    if (selection.points.size == 1) {
        return pixelX == kotlin.math.floor(selection.points[0].x).toInt() &&
            pixelY == kotlin.math.floor(selection.points[0].y).toInt()
    }

    val x = pixelX + 0.5f
    val y = pixelY + 0.5f
    var inside = false
    var previous = selection.points.last()
    for (current in selection.points) {
        val dx = current.x - previous.x
        val dy = current.y - previous.y
        val cross = (x - previous.x) * dy - (y - previous.y) * dx
        val onSegment = kotlin.math.abs(cross) < 0.0001f &&
            x >= minOf(previous.x, current.x) && x <= maxOf(previous.x, current.x) &&
            y >= minOf(previous.y, current.y) && y <= maxOf(previous.y, current.y)
        if (onSegment) return true
        if ((current.y > y) != (previous.y > y)) {
            val intersectionX = (previous.x - current.x) * (y - current.y) /
                (previous.y - current.y) + current.x
            if (x < intersectionX) inside = !inside
        }
        previous = current
    }
    return inside
}

internal fun createImageSelectionMask(
    selection: ImageEditSelection,
    imageWidth: Int,
    imageHeight: Int,
    maxPixels: Long = 8_000_000L
): ImageEditSelectionMask {
    require(selection.points.isNotEmpty()) { "La selección está vacía." }
    if (!selection.rectangular) {
        require(selection.points.size >= 3) { "La selección libre necesita al menos tres puntos." }
    }
    val bounds = imageSelectionBounds(selection, imageWidth, imageHeight)
    val area = bounds.width.toLong() * bounds.height.toLong()
    require(area in 1..maxPixels) {
        "La selección supera el límite de 8 megapíxeles para proteger la memoria."
    }
    val mask = BooleanArray(area.toInt())
    var selectedCount = 0
    if (selection.rectangular) {
        mask.fill(true)
        selectedCount = mask.size
    } else {
        // Scanline rasterization: calculate polygon edge intersections once
        // per image row instead of testing every pixel against every edge.
        for (y in bounds.top until bounds.bottom) {
            val scanY = y + 0.5f
            val intersections = ArrayList<Float>(selection.points.size)
            var previous = selection.points.last()
            for (current in selection.points) {
                val crossesScanline =
                    (previous.y <= scanY && current.y > scanY) ||
                        (current.y <= scanY && previous.y > scanY)
                if (crossesScanline) {
                    val fraction = (scanY - previous.y) / (current.y - previous.y)
                    intersections += previous.x + fraction * (current.x - previous.x)
                }
                previous = current
            }
            intersections.sort()
            var pair = 0
            while (pair + 1 < intersections.size) {
                val left = kotlin.math.ceil(intersections[pair] - 0.5f)
                    .toInt().coerceIn(bounds.left, bounds.right)
                // Include pixels whose centers lie exactly on the polygon edge.
                val rightExclusive = (kotlin.math.floor(intersections[pair + 1] - 0.5f).toInt() + 1)
                    .coerceIn(bounds.left, bounds.right)
                if (rightExclusive > left) {
                    val rowOffset = (y - bounds.top) * bounds.width
                    for (x in left until rightExclusive) {
                        val index = rowOffset + x - bounds.left
                        if (!mask[index]) {
                            mask[index] = true
                            selectedCount++
                        }
                    }
                }
                pair += 2
            }
        }
    }
    require(selectedCount > 0) { "La selección no contiene píxeles." }
    return ImageEditSelectionMask(bounds, mask)
}

internal fun translateImageSelection(
    selection: ImageEditSelection,
    deltaX: Int,
    deltaY: Int
): ImageEditSelection = selection.copy(
    points = selection.points.map { ImageEditPoint(it.x + deltaX, it.y + deltaY) }
)

internal fun clampImageSelectionOffset(
    selection: ImageEditSelection,
    deltaX: Int,
    deltaY: Int,
    imageWidth: Int,
    imageHeight: Int
): Pair<Int, Int> {
    val bounds = imageSelectionBounds(selection, imageWidth, imageHeight)
    return deltaX.coerceIn(-bounds.left, imageWidth - bounds.right) to
        deltaY.coerceIn(-bounds.top, imageHeight - bounds.bottom)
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
internal data class ArchiveImageDocument(
    val bitmap: Bitmap,
    val format: String,
    val leftOffset: Int = 0,
    val topOffset: Int = 0
)

internal object ArchiveImageEditor {
    const val MAX_IMAGE_BYTES = 64L * 1024L * 1024L
    const val MAX_IMAGE_DIMENSION = 4096
    const val MAX_IMAGE_PIXELS = 16_000_000L
    const val MAX_FLOOD_FILL_PIXELS = 8_000_000L
    const val MAX_SELECTION_PIXELS = 8_000_000L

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

    fun load(source: File, entry: LumpArchiveEntry): Bitmap =
        loadDocument(source, entry, palette = null).bitmap

    fun loadDocument(
        source: File,
        entry: LumpArchiveEntry,
        palette: ByteArray?
    ): ArchiveImageDocument {
        require(!entry.isDirectory && !entry.unsafePath) {
            "No se puede editar una carpeta ni una ruta insegura."
        }
        require(entry.size in 1L..MAX_IMAGE_BYTES) {
            "El recurso supera el límite de 64 MB para edición."
        }
        val bytes = LumpArchiveReader.readEntry(source, entry)
        if (hasPngSignature(bytes)) {
            val bitmap = decodePng(bytes)
            return ArchiveImageDocument(bitmap, "PNG")
        }

        require(palette != null && palette.size >= 768) {
            "El Doom Patch necesita una paleta PLAYPAL del WAD o IWAD para editarse."
        }
        val decoded = WadGraphicDecoder.decodePatch(bytes, palette)
            ?: throw IllegalArgumentException(
                "El recurso no es un PNG válido ni un Doom Patch compatible."
            )
        require(
            decoded.width <= MAX_IMAGE_DIMENSION &&
                decoded.height <= MAX_IMAGE_DIMENSION &&
                decoded.width.toLong() * decoded.height.toLong() <= MAX_IMAGE_PIXELS
        ) {
            decoded.recycle()
            "El Doom Patch supera el límite de edición de 4096 px por lado y 16 megapíxeles."
        }
        val left = readSigned16(bytes, 4)
        val top = readSigned16(bytes, 6)
        return ArchiveImageDocument(decoded, "DOOM_PATCH", left, top)
    }

    private fun decodePng(bytes: ByteArray): Bitmap {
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

    private fun readSigned16(bytes: ByteArray, offset: Int): Int {
        if (offset < 0 || offset + 1 >= bytes.size) return 0
        val value = (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)
        return if (value and 0x8000 != 0) value - 0x10000 else value
    }

    /**
     * Copies a selected region to a pixel clipboard. A separate mask preserves
     * selected transparent pixels without making the unselected crop opaque.
     */
    fun captureSelection(source: Bitmap, selection: ImageEditSelection): ImageEditClipboard {
        require(!source.isRecycled) { "La imagen original ya no está disponible." }
        val mask = createImageSelectionMask(
            selection,
            source.width,
            source.height,
            MAX_SELECTION_PIXELS
        )
        val bounds = mask.bounds
        val pixels = IntArray(bounds.width * bounds.height)
        source.getPixels(
            pixels, 0, bounds.width,
            bounds.left, bounds.top, bounds.width, bounds.height
        )
        for (index in pixels.indices) {
            if (!mask.selected[index]) pixels[index] = 0
        }
        val localSelection = selection.copy(
            points = selection.points.map {
                ImageEditPoint(it.x - bounds.left, it.y - bounds.top)
            }
        )
        return ImageEditClipboard(
            left = bounds.left,
            top = bounds.top,
            width = bounds.width,
            height = bounds.height,
            pixels = pixels,
            mask = mask.selected,
            selection = localSelection
        )
    }

    /**
     * Applies a single editor operation to a mutable ARGB bitmap.
     * Selection operations replay from their stored pixel clipboard so they
     * participate in the same undo/redo history as drawing and flood fill.
     */
    fun applyStroke(target: Bitmap, stroke: ImageEditStroke): Int {
        require(!target.isRecycled && target.isMutable) {
            "La imagen de trabajo no está disponible para editar."
        }

        when (stroke.tool) {
            ImageEditTool.CUT_SELECTION,
            ImageEditTool.DELETE_SELECTION -> {
                val selection = requireNotNull(stroke.selection) {
                    "No hay una selección activa."
                }
                return clearSelection(target, selection)
            }
            ImageEditTool.MOVE_SELECTION -> {
                val selection = requireNotNull(stroke.selection) {
                    "No hay una selección activa."
                }
                val clipboard = requireNotNull(stroke.clipboard) {
                    "No hay contenido seleccionado para mover."
                }
                clearSelection(target, selection)
                return pasteClipboard(
                    target,
                    clipboard,
                    clipboard.left + stroke.offsetX,
                    clipboard.top + stroke.offsetY
                )
            }
            ImageEditTool.PASTE_SELECTION -> {
                val clipboard = requireNotNull(stroke.clipboard) {
                    "El portapapeles está vacío."
                }
                return pasteClipboard(target, clipboard, stroke.offsetX, stroke.offsetY)
            }
            ImageEditTool.FLIP_HORIZONTAL_SELECTION,
            ImageEditTool.FLIP_VERTICAL_SELECTION,
            ImageEditTool.ROTATE_SELECTION_CLOCKWISE,
            ImageEditTool.ROTATE_SELECTION_COUNTERCLOCKWISE -> {
                val selection = requireNotNull(stroke.selection) {
                    "No hay una selección activa."
                }
                val clipboard = requireNotNull(stroke.clipboard) {
                    "No hay contenido seleccionado para transformar."
                }
                clearSelection(target, selection)
                return pasteClipboard(target, clipboard, stroke.offsetX, stroke.offsetY)
            }
            else -> Unit
        }

        if (stroke.points.isEmpty()) return 0

        if (stroke.tool == ImageEditTool.FILL) {
            require(target.width.toLong() * target.height.toLong() <= MAX_FLOOD_FILL_PIXELS) {
                "El bote de pintura está limitado a imágenes de 8 megapíxeles para proteger la memoria."
            }
            val seed = stroke.points.first()
            val x = seed.x.toInt().coerceIn(0, target.width - 1)
            val y = seed.y.toInt().coerceIn(0, target.height - 1)
            val pixels = IntArray(target.width * target.height)
            target.getPixels(pixels, 0, target.width, 0, 0, target.width, target.height)
            val changed = floodFillPixels(
                pixels = pixels,
                width = target.width,
                height = target.height,
                startX = x,
                startY = y,
                fillColor = stroke.color,
                tolerance = stroke.tolerance
            )
            if (changed > 0) {
                target.setPixels(pixels, 0, target.width, 0, 0, target.width, target.height)
            }
            return changed
        }

        val canvas = Canvas(target)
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
            ImageEditTool.EYEDROPPER,
            ImageEditTool.FILL,
            ImageEditTool.SELECT_RECTANGLE,
            ImageEditTool.SELECT_FREE,
            ImageEditTool.MOVE_SELECTION,
            ImageEditTool.CUT_SELECTION,
            ImageEditTool.DELETE_SELECTION,
            ImageEditTool.PASTE_SELECTION,
            ImageEditTool.FLIP_HORIZONTAL_SELECTION,
            ImageEditTool.FLIP_VERTICAL_SELECTION,
            ImageEditTool.ROTATE_SELECTION_CLOCKWISE,
            ImageEditTool.ROTATE_SELECTION_COUNTERCLOCKWISE -> Unit
        }
        return 0
    }

    private fun clearSelection(target: Bitmap, selection: ImageEditSelection): Int {
        val mask = createImageSelectionMask(
            selection,
            target.width,
            target.height,
            MAX_SELECTION_PIXELS
        )
        val bounds = mask.bounds
        val pixels = IntArray(bounds.width * bounds.height)
        target.getPixels(
            pixels, 0, bounds.width,
            bounds.left, bounds.top, bounds.width, bounds.height
        )
        var changed = 0
        for (index in pixels.indices) {
            if (mask.selected[index] && pixels[index] != 0) {
                pixels[index] = 0
                changed++
            }
        }
        target.setPixels(
            pixels, 0, bounds.width,
            bounds.left, bounds.top, bounds.width, bounds.height
        )
        return changed
    }

    private fun pasteClipboard(
        target: Bitmap,
        clipboard: ImageEditClipboard,
        destinationLeft: Int,
        destinationTop: Int
    ): Int {
        require(
            clipboard.width > 0 && clipboard.height > 0 &&
                clipboard.width.toLong() * clipboard.height.toLong() == clipboard.pixels.size.toLong() &&
                clipboard.pixels.size == clipboard.mask.size
        ) { "El contenido del portapapeles no es válido." }

        val sourceLeft = maxOf(0, -destinationLeft)
        val sourceTop = maxOf(0, -destinationTop)
        val sourceRight = minOf(clipboard.width, target.width - destinationLeft)
        val sourceBottom = minOf(clipboard.height, target.height - destinationTop)
        if (sourceLeft >= sourceRight || sourceTop >= sourceBottom) return 0

        val rowWidth = sourceRight - sourceLeft
        val row = IntArray(rowWidth)
        var changed = 0
        for (sourceY in sourceTop until sourceBottom) {
            val destinationY = destinationTop + sourceY
            target.getPixels(
                row, 0, rowWidth,
                destinationLeft + sourceLeft, destinationY, rowWidth, 1
            )
            var rowChanged = false
            for (sourceX in sourceLeft until sourceRight) {
                val sourceIndex = sourceY * clipboard.width + sourceX
                if (!clipboard.mask[sourceIndex]) continue
                val destinationIndex = sourceX - sourceLeft
                val value = clipboard.pixels[sourceIndex]
                if (row[destinationIndex] != value) {
                    row[destinationIndex] = value
                    changed++
                    rowChanged = true
                }
            }
            if (rowChanged) {
                target.setPixels(
                    row, 0, rowWidth,
                    destinationLeft + sourceLeft, destinationY, rowWidth, 1
                )
            }
        }
        return changed
    }

    fun renderPreview(original: Bitmap, strokes: List<ImageEditStroke>): Bitmap {
        require(!original.isRecycled && original.width > 0 && original.height > 0) {
            "La imagen original ya no está disponible."
        }
        val output = original.copy(Bitmap.Config.ARGB_8888, true)
            ?: throw IllegalStateException("No hay memoria suficiente para actualizar la vista previa.")
        try {
            strokes.forEach { applyStroke(output, it) }
            return output
        } catch (error: Exception) {
            output.recycle()
            throw error
        }
    }

    fun encodeDoomPatch(
        bitmap: Bitmap,
        palette: ByteArray,
        leftOffset: Int = 0,
        topOffset: Int = 0
    ): ByteArray {
        require(!bitmap.isRecycled && bitmap.width in 1..2048 && bitmap.height in 1..2048) {
            "El Doom Patch debe medir entre 1 y 2048 píxeles por lado."
        }
        require(bitmap.width.toLong() * bitmap.height.toLong() <= MAX_IMAGE_PIXELS) {
            "El Doom Patch supera el límite seguro de píxeles."
        }
        require(palette.size >= 768) { "La paleta PLAYPAL no contiene 256 colores RGB." }
        require(leftOffset in Short.MIN_VALUE..Short.MAX_VALUE &&
            topOffset in Short.MIN_VALUE..Short.MAX_VALUE) {
            "Los offsets del Doom Patch deben estar entre -32768 y 32767."
        }

        val nearestPalette = IntArray(32 * 32 * 32)
        var bucket = 0
        for (red5 in 0 until 32) {
            for (green5 in 0 until 32) {
                for (blue5 in 0 until 32) {
                    val red = red5 * 8 + 4
                    val green = green5 * 8 + 4
                    val blue = blue5 * 8 + 4
                    var bestIndex = 0
                    var bestDistance = Int.MAX_VALUE
                    for (index in 0 until 256) {
                        val p = index * 3
                        val dr = red - (palette[p].toInt() and 0xFF)
                        val dg = green - (palette[p + 1].toInt() and 0xFF)
                        val db = blue - (palette[p + 2].toInt() and 0xFF)
                        val distance = dr * dr + dg * dg + db * db
                        if (distance < bestDistance) {
                            bestDistance = distance
                            bestIndex = index
                            if (distance == 0) break
                        }
                    }
                    nearestPalette[bucket++] = bestIndex
                }
            }
        }

        val column = IntArray(bitmap.height)
        val columns = ArrayList<ByteArray>(bitmap.width)
        var totalColumnBytes = 0L
        for (x in 0 until bitmap.width) {
            bitmap.getPixels(column, 0, 1, x, 0, 1, bitmap.height)
            val posts = ByteArrayOutputStream()
            var y = 0
            var previousTop = -1
            while (y < bitmap.height) {
                while (y < bitmap.height && (column[y] ushr 24 and 0xFF) < 128) y++
                if (y >= bitmap.height) break

                val postTop = y
                val topDeltaState = encodePatchTopDelta(posts, postTop, previousTop)
                previousTop = topDeltaState
                val runLength = run {
                    var count = 0
                    while (
                        y + count < bitmap.height &&
                        count < 255 &&
                        (column[y + count] ushr 24 and 0xFF) >= 128
                    ) count++
                    count
                }
                posts.write(runLength)
                posts.write(0)
                for (offset in 0 until runLength) {
                    val pixel = column[y + offset]
                    val red = pixel ushr 16 and 0xFF
                    val green = pixel ushr 8 and 0xFF
                    val blue = pixel and 0xFF
                    val index = ((red ushr 3) * 32 + (green ushr 3)) * 32 + (blue ushr 3)
                    posts.write(nearestPalette[index])
                }
                posts.write(0)
                y += runLength
            }
            posts.write(0xFF)
            val bytes = posts.toByteArray()
            totalColumnBytes += bytes.size.toLong()
            require(totalColumnBytes <= MAX_IMAGE_BYTES) {
                "El Doom Patch codificado supera el límite de 64 MB."
            }
            columns += bytes
        }
        require(columns.any { it.size > 1 }) {
            "No se puede guardar un Doom Patch completamente transparente."
        }

        val directorySize = 8L + bitmap.width.toLong() * 4L
        require(directorySize + totalColumnBytes <= MAX_IMAGE_BYTES) {
            "El Doom Patch codificado supera el límite de 64 MB."
        }
        val output = ByteArrayOutputStream((directorySize + totalColumnBytes).toInt())
        writeU16(output, bitmap.width)
        writeU16(output, bitmap.height)
        writeU16(output, leftOffset and 0xFFFF)
        writeU16(output, topOffset and 0xFFFF)
        var nextOffset = directorySize
        columns.forEach { columnBytes ->
            require(nextOffset <= 0x7FFF_FFFFL) { "El offset del Doom Patch supera el límite del formato." }
            writeU32(output, nextOffset.toInt())
            nextOffset += columnBytes.size.toLong()
        }
        columns.forEach(output::write)
        return output.toByteArray()
    }

    private fun encodePatchTopDelta(
        output: ByteArrayOutputStream,
        targetTop: Int,
        initialPreviousTop: Int
    ): Int {
        var previousTop = initialPreviousTop
        while (true) {
            val delta = when {
                targetTop <= 254 && targetTop > previousTop -> targetTop
                targetTop - previousTop in 1..254 -> targetTop - previousTop
                else -> null
            }
            if (delta != null && delta != 255) {
                output.write(delta)
                return targetTop
            }

            // A zero-length post advances the tall-patch relative origin without
            // drawing any pixels. 254 is never confused with the 255 terminator.
            output.write(254)
            output.write(0)
            output.write(0)
            output.write(0)
            previousTop = if (previousTop < 254) 254 else previousTop + 254
            require(previousTop < targetTop) {
                "No se pudo representar la posición vertical del Doom Patch."
            }
        }
    }

    private fun writeU16(output: ByteArrayOutputStream, value: Int) {
        output.write(value and 0xFF)
        output.write((value ushr 8) and 0xFF)
    }

    private fun writeU32(output: ByteArrayOutputStream, value: Int) {
        output.write(value and 0xFF)
        output.write((value ushr 8) and 0xFF)
        output.write((value ushr 16) and 0xFF)
        output.write((value ushr 24) and 0xFF)
    }

    fun encodePng(bitmap: Bitmap): ByteArray {
        require(!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
            "La imagen editada ya no está disponible."
        }
        val output = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
            "Android no pudo codificar la imagen editada como PNG."
        }
        return output.toByteArray()
    }

    fun encodePng(original: Bitmap, strokes: List<ImageEditStroke>): ByteArray {
        val edited = renderPreview(original, strokes)
        try {
            return encodePng(edited)
        } finally {
            edited.recycle()
        }
    }
}

/**
 * Iterative scanline flood fill. It compares every candidate with the original
 * seed color, changes pixels in a private buffer, and stores only pending span
 * seeds. The bounded stack prevents pathological checkerboard images from
 * exhausting application memory.
 */
internal fun floodFillPixels(
    pixels: IntArray,
    width: Int,
    height: Int,
    startX: Int,
    startY: Int,
    fillColor: Int,
    tolerance: Int = 0
): Int {
    require(width > 0 && height > 0 && width.toLong() * height == pixels.size.toLong()) {
        "Las dimensiones de la imagen no coinciden con sus píxeles."
    }
    require(startX in 0 until width && startY in 0 until height) {
        "El punto de relleno está fuera de la imagen."
    }

    val targetColor = pixels[startY * width + startX]
    if (targetColor == fillColor) return 0
    val allowedDifference = tolerance.coerceIn(0, 255)
    val targetAlpha = targetColor ushr 24 and 0xFF
    fun matches(candidate: Int): Boolean {
        val candidateAlpha = candidate ushr 24 and 0xFF
        if (targetAlpha == 0) return candidateAlpha == 0
        if (kotlin.math.abs(candidateAlpha - targetAlpha) > allowedDifference) return false
        if (kotlin.math.abs((candidate ushr 16 and 0xFF) - (targetColor ushr 16 and 0xFF)) > allowedDifference) return false
        if (kotlin.math.abs((candidate ushr 8 and 0xFF) - (targetColor ushr 8 and 0xFF)) > allowedDifference) return false
        return kotlin.math.abs((candidate and 0xFF) - (targetColor and 0xFF)) <= allowedDifference
    }

    val maxPendingSeeds = minOf(pixels.size, MAX_FLOOD_FILL_PENDING_SEEDS)
    val visited = BitSet(pixels.size)
    var pending = IntArray(minOf(1024, maxPendingSeeds).coerceAtLeast(1))
    var pendingCount = 0

    fun push(index: Int) {
        if (pendingCount >= maxPendingSeeds) {
            throw IllegalStateException(
                "El área es demasiado compleja para rellenarla de forma segura."
            )
        }
        if (pendingCount == pending.size) {
            val nextSize = minOf(pending.size * 2, maxPendingSeeds)
            pending = pending.copyOf(nextSize)
        }
        pending[pendingCount++] = index
    }

    push(startY * width + startX)
    var changed = 0
    while (pendingCount > 0) {
        val seedIndex = pending[--pendingCount]
        val seedY = seedIndex / width
        val seedX = seedIndex % width
        if (visited.get(seedIndex) || !matches(pixels[seedIndex])) continue

        val rowStart = seedY * width
        var left = seedX
        while (left > 0 &&
            !visited.get(rowStart + left - 1) &&
            matches(pixels[rowStart + left - 1])
        ) left--

        var x = left
        var spanAbove = false
        var spanBelow = false
        while (x < width &&
            !visited.get(rowStart + x) &&
            matches(pixels[rowStart + x])
        ) {
            val index = rowStart + x
            visited.set(index)
            pixels[index] = fillColor
            changed++

            if (seedY > 0) {
                val above = index - width
                val aboveMatches = !visited.get(above) && matches(pixels[above])
                if (aboveMatches && !spanAbove) push(above)
                spanAbove = aboveMatches
            }
            if (seedY < height - 1) {
                val below = index + width
                val belowMatches = !visited.get(below) && matches(pixels[below])
                if (belowMatches && !spanBelow) push(below)
                spanBelow = belowMatches
            }
            x++
        }
    }
    return changed
}

private const val MAX_FLOOD_FILL_PENDING_SEEDS = 2_000_000
