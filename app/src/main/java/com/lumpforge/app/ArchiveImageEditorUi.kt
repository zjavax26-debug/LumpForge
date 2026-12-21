package com.lumpforge.app

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint as ComposePaint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ArchiveImageEditorDialog(
    entryName: String,
    bitmap: Bitmap,
    onDismiss: () -> Unit,
    onSave: (ByteArray) -> Unit,
    saveFormat: String = "PNG",
    doomPalette: ByteArray? = null,
    leftOffset: Int = 0,
    topOffset: Int = 0
) {
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    var renderedBitmap by remember(bitmap) {
        mutableStateOf(
            bitmap.copy(Bitmap.Config.ARGB_8888, true)
                ?: throw IllegalStateException("No hay memoria suficiente para preparar la vista previa.")
        )
    }
    var previewRevision by remember(bitmap) { mutableStateOf(0) }
    val imageBitmap = remember(renderedBitmap, previewRevision) { renderedBitmap.asImageBitmap() }
    val coroutineScope = rememberCoroutineScope()
    var operationInProgress by remember(bitmap) { mutableStateOf(false) }
    var strokes by remember(bitmap) { mutableStateOf(emptyList<ImageEditStroke>()) }
    var redoStrokes by remember(bitmap) { mutableStateOf(emptyList<ImageEditStroke>()) }
    var activePoints by remember(bitmap) { mutableStateOf(emptyList<ImageEditPoint>()) }
    var selectedColor by remember { mutableStateOf(Color.White) }
    var selectedTool by remember { mutableStateOf(ImageEditTool.BRUSH) }
    var brushSize by remember { mutableStateOf(6f) }
    var fillTolerance by remember { mutableStateOf(0f) }
    var selection by remember(bitmap) { mutableStateOf<ImageEditSelection?>(null) }
    var clipboard by remember(bitmap) { mutableStateOf<ImageEditClipboard?>(null) }
    var selectionDragOffset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    var viewportTransform by remember(bitmap) { mutableStateOf(ImageViewportTransform()) }
    var pixelGridVisible by remember(bitmap) { mutableStateOf(false) }
    var viewportSize by remember(bitmap) { mutableStateOf(IntSize.Zero) }
    var saveError by remember { mutableStateOf<String?>(null) }
    val latestColor by rememberUpdatedState(selectedColor)
    val latestTool by rememberUpdatedState(selectedTool)
    val latestBrushSize by rememberUpdatedState(brushSize)
    val latestFillTolerance by rememberUpdatedState(fillTolerance)
    val latestSelection by rememberUpdatedState(selection)
    val latestClipboard by rememberUpdatedState(clipboard)
    val latestViewportTransform by rememberUpdatedState(viewportTransform)
    val canvasBackground = MaterialTheme.colorScheme.surfaceVariant
    val palette = listOf(
        Color.White,
        Color.Black,
        Color(0xFFFF3B30),
        Color(0xFF16A34A),
        Color(0xFF2563EB),
        Color(0xFFFFD60A),
        Color(0xFFD946EF),
        Color(0xFF8B5CF6)
    )

    DisposableEffect(renderedBitmap) {
        val bitmapToDispose = renderedBitmap
        onDispose {
            if (bitmapToDispose !== bitmap && !bitmapToDispose.isRecycled) {
                bitmapToDispose.recycle()
            }
        }
    }

    fun commitOperation(operation: ImageEditStroke) {
        if (operationInProgress) return
        val source = renderedBitmap
        operationInProgress = true
        coroutineScope.launch {
            try {
                if (operation.tool == ImageEditTool.FILL ||
                    operation.tool == ImageEditTool.PASTE_SELECTION
                ) {
                    val changedPixels = withContext(Dispatchers.Default) {
                        // These operations mutate only the editor's private preview bitmap.
                        ArchiveImageEditor.applyStroke(source, operation)
                    }
                    if (changedPixels > 0) {
                        previewRevision++
                        strokes = strokes + operation
                        redoStrokes = emptyList()
                    }
                } else {
                    val nextBitmap = withContext(Dispatchers.Default) {
                        val copy = source.copy(Bitmap.Config.ARGB_8888, true)
                            ?: throw IllegalStateException("No hay memoria suficiente para aplicar el cambio.")
                        try {
                            ArchiveImageEditor.applyStroke(copy, operation)
                            copy
                        } catch (error: Exception) {
                            copy.recycle()
                            throw error
                        }
                    }
                    renderedBitmap = nextBitmap
                    strokes = strokes + operation
                    redoStrokes = emptyList()
                }
                saveError = null
            } catch (error: Exception) {
                saveError = error.localizedMessage ?: "No se pudo aplicar la herramienta."
            } finally {
                operationInProgress = false
            }
        }
    }

    fun rebuildHistory(
        nextStrokes: List<ImageEditStroke>,
        nextRedoStrokes: List<ImageEditStroke>,
        nextSelection: ImageEditSelection? = selection
    ) {
        if (operationInProgress) return
        operationInProgress = true
        coroutineScope.launch {
            try {
                val rebuilt = withContext(Dispatchers.Default) {
                    ArchiveImageEditor.renderPreview(bitmap, nextStrokes)
                }
                renderedBitmap = rebuilt
                strokes = nextStrokes
                redoStrokes = nextRedoStrokes
                selection = nextSelection
                activePoints = emptyList()
                selectionDragOffset = Offset.Zero
                saveError = null
            } catch (error: Exception) {
                saveError = error.localizedMessage ?: "No se pudo reconstruir el historial de edición."
            } finally {
                operationInProgress = false
            }
        }
    }

    fun copyActiveSelection() {
        val selected = selection ?: return
        if (operationInProgress) return
        val source = renderedBitmap
        operationInProgress = true
        coroutineScope.launch {
            try {
                val copied = withContext(Dispatchers.Default) {
                    ArchiveImageEditor.captureSelection(source, selected)
                }
                clipboard = copied
                saveError = null
            } catch (error: Exception) {
                saveError = error.localizedMessage ?: "No se pudo copiar la selección."
            } finally {
                operationInProgress = false
            }
        }
    }

    fun commitSelectionOperation(
        tool: ImageEditTool,
        offsetX: Int = 0,
        offsetY: Int = 0
    ) {
        val selected = selection ?: return
        if (operationInProgress) return
        val source = renderedBitmap
        operationInProgress = true
        coroutineScope.launch {
            try {
                val result = withContext(Dispatchers.Default) {
                    val isTransform = tool in setOf(
                        ImageEditTool.FLIP_HORIZONTAL_SELECTION,
                        ImageEditTool.FLIP_VERTICAL_SELECTION,
                        ImageEditTool.ROTATE_SELECTION_CLOCKWISE,
                        ImageEditTool.ROTATE_SELECTION_COUNTERCLOCKWISE
                    )
                    val sourceClipboard = if (
                        tool == ImageEditTool.CUT_SELECTION ||
                        tool == ImageEditTool.MOVE_SELECTION ||
                        isTransform
                    ) {
                        ArchiveImageEditor.captureSelection(source, selected)
                    } else {
                        null
                    }
                    val transformedClipboard = if (isTransform) {
                        val transform = when (tool) {
                            ImageEditTool.FLIP_HORIZONTAL_SELECTION -> ImageEditTransform.FLIP_HORIZONTAL
                            ImageEditTool.FLIP_VERTICAL_SELECTION -> ImageEditTransform.FLIP_VERTICAL
                            ImageEditTool.ROTATE_SELECTION_CLOCKWISE -> ImageEditTransform.ROTATE_CLOCKWISE
                            ImageEditTool.ROTATE_SELECTION_COUNTERCLOCKWISE -> ImageEditTransform.ROTATE_COUNTERCLOCKWISE
                            else -> error("Unsupported selection transform")
                        }
                        transformImageClipboard(
                            requireNotNull(sourceClipboard) {
                                "No hay contenido seleccionado para transformar."
                            },
                            transform
                        )
                    } else {
                        null
                    }
                    val preparedClipboard = transformedClipboard ?: sourceClipboard
                    val destination = if (transformedClipboard != null) {
                        require(
                            transformedClipboard.width <= source.width &&
                                transformedClipboard.height <= source.height
                        ) { "La transformación no cabe dentro de los límites de la imagen." }
                        val left = (
                            requireNotNull(sourceClipboard).left +
                                (sourceClipboard.width - transformedClipboard.width) / 2f
                            ).roundToInt().coerceIn(0, source.width - transformedClipboard.width)
                        val top = (
                            requireNotNull(sourceClipboard).top +
                                (sourceClipboard.height - transformedClipboard.height) / 2f
                            ).roundToInt().coerceIn(0, source.height - transformedClipboard.height)
                        left to top
                    } else {
                        offsetX to offsetY
                    }
                    val operation = ImageEditStroke(
                        points = emptyList(),
                        color = selectedColor.toArgb(),
                        width = brushSize,
                        tool = tool,
                        selection = selected,
                        clipboard = preparedClipboard,
                        offsetX = destination.first,
                        offsetY = destination.second,
                        selectionBefore = selected
                    )
                    ArchiveImageEditor.applyStroke(source, operation)
                    val clipboardToStore = if (
                        tool == ImageEditTool.CUT_SELECTION ||
                        tool == ImageEditTool.MOVE_SELECTION
                    ) sourceClipboard else null
                    Triple(operation, clipboardToStore, preparedClipboard)
                }
                previewRevision++
                strokes = strokes + result.first
                redoStrokes = emptyList()
                if (result.second != null) clipboard = result.second
                when (tool) {
                    ImageEditTool.MOVE_SELECTION -> {
                        selection = translateImageSelection(selected, offsetX, offsetY)
                    }
                    ImageEditTool.FLIP_HORIZONTAL_SELECTION,
                    ImageEditTool.FLIP_VERTICAL_SELECTION,
                    ImageEditTool.ROTATE_SELECTION_CLOCKWISE,
                    ImageEditTool.ROTATE_SELECTION_COUNTERCLOCKWISE -> {
                        selection = translateImageSelection(
                            requireNotNull(result.third).selection,
                            result.first.offsetX,
                            result.first.offsetY
                        )
                    }
                    ImageEditTool.CUT_SELECTION,
                    ImageEditTool.DELETE_SELECTION -> selection = null
                    else -> Unit
                }
                selectionDragOffset = Offset.Zero
                saveError = null
            } catch (error: Exception) {
                saveError = error.localizedMessage ?: "No se pudo aplicar la operación de selección."
            } finally {
                operationInProgress = false
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !operationInProgress,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.97f)
                .height(screenHeight * 0.92f),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    lfText("Editar imagen"),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    entryName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    "PNG · ${bitmap.width} × ${bitmap.height}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(bitmap, renderedBitmap, brushSize, selectedTool, selectedColor, fillTolerance, operationInProgress) {
                            if (operationInProgress) return@pointerInput
                            fun imagePoint(
                                position: Offset,
                                transform: ImageViewportTransform
                            ): ImageEditPoint? = transform.toImagePoint(
                                viewportX = position.x,
                                viewportY = position.y,
                                viewportWidth = size.width.toFloat(),
                                viewportHeight = size.height.toFloat(),
                                imageWidth = bitmap.width,
                                imageHeight = bitmap.height
                            )

                            fun centroid(
                                changes: List<PointerInputChange>,
                                useCurrent: Boolean
                            ): Offset {
                                val count = changes.size.coerceAtLeast(1).toFloat()
                                val x = changes.sumOf {
                                    (if (useCurrent) it.position.x else it.previousPosition.x).toDouble()
                                }.toFloat() / count
                                val y = changes.sumOf {
                                    (if (useCurrent) it.position.y else it.previousPosition.y).toDouble()
                                }.toFloat() / count
                                return Offset(x, y)
                            }

                            fun meanRadius(
                                changes: List<PointerInputChange>,
                                center: Offset,
                                useCurrent: Boolean
                            ): Float {
                                if (changes.isEmpty()) return 0f
                                return changes.sumOf {
                                    val position = if (useCurrent) it.position else it.previousPosition
                                    val dx = position.x - center.x
                                    val dy = position.y - center.y
                                    sqrt(dx * dx + dy * dy).toDouble()
                                }.toFloat() / changes.size
                            }

                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var workingTransform = latestViewportTransform
                                val points = ArrayList<ImageEditPoint>()
                                imagePoint(down.position, workingTransform)?.let(points::add)
                                activePoints = points.toList()
                                saveError = null
                                down.consume()
                                var transforming = false

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }

                                    if (pressed.size >= 2) {
                                        transforming = true
                                        activePoints = emptyList()
                                        selectionDragOffset = Offset.Zero
                                        val before = centroid(pressed, useCurrent = false)
                                        val after = centroid(pressed, useCurrent = true)
                                        val beforeRadius = meanRadius(pressed, before, useCurrent = false)
                                        val afterRadius = meanRadius(pressed, after, useCurrent = true)
                                        val scaleChange = if (beforeRadius > 0.5f) {
                                            afterRadius / beforeRadius
                                        } else {
                                            1f
                                        }
                                        workingTransform = workingTransform.zoomAround(
                                            zoomFactor = scaleChange,
                                            previousCentroidX = before.x,
                                            previousCentroidY = before.y,
                                            currentCentroidX = after.x,
                                            currentCentroidY = after.y,
                                            viewportWidth = size.width.toFloat(),
                                            viewportHeight = size.height.toFloat(),
                                            imageWidth = bitmap.width,
                                            imageHeight = bitmap.height
                                        )
                                        viewportTransform = workingTransform
                                        pressed.forEach { it.consume() }
                                    } else if (transforming) {
                                        if (pressed.isEmpty()) break
                                        val pointer = pressed.first()
                                        val delta = pointer.position - pointer.previousPosition
                                        workingTransform = workingTransform.panBy(
                                            deltaX = delta.x,
                                            deltaY = delta.y,
                                            viewportWidth = size.width.toFloat(),
                                            viewportHeight = size.height.toFloat(),
                                            imageWidth = bitmap.width,
                                            imageHeight = bitmap.height
                                        )
                                        viewportTransform = workingTransform
                                        pointer.consume()
                                    } else {
                                        val pointer = event.changes.firstOrNull { it.id == down.id }
                                            ?: break
                                        imagePoint(pointer.position, workingTransform)?.let { point ->
                                            when (latestTool) {
                                                ImageEditTool.LINE,
                                                ImageEditTool.RECTANGLE,
                                                ImageEditTool.ELLIPSE,
                                                ImageEditTool.SELECT_RECTANGLE,
                                                ImageEditTool.MOVE_SELECTION -> {
                                                    activePoints = listOfNotNull(points.firstOrNull(), point)
                                                    if (latestTool == ImageEditTool.MOVE_SELECTION) {
                                                        val start = points.firstOrNull()
                                                        if (start != null) {
                                                            selectionDragOffset = Offset(
                                                                point.x - start.x,
                                                                point.y - start.y
                                                            )
                                                        }
                                                    }
                                                }
                                                ImageEditTool.PASTE_SELECTION -> {
                                                    activePoints = emptyList()
                                                }
                                                else -> {
                                                    if (points.lastOrNull() != point) points.add(point)
                                                    activePoints = points.toList()
                                                }
                                            }
                                        }
                                        val stillPressed = pointer.pressed
                                        pointer.consume()
                                        if (!stillPressed) break
                                    }
                                }

                                if (!transforming && points.isNotEmpty()) {
                                    when (latestTool) {
                                        ImageEditTool.EYEDROPPER -> {
                                            val sample = points.last()
                                            val x = sample.x.toInt().coerceIn(0, renderedBitmap.width - 1)
                                            val y = sample.y.toInt().coerceIn(0, renderedBitmap.height - 1)
                                            selectedColor = Color(renderedBitmap.getPixel(x, y))
                                            selectedTool = ImageEditTool.BRUSH
                                        }
                                        ImageEditTool.SELECT_RECTANGLE -> {
                                            val draft = activePoints
                                            if (draft.isNotEmpty()) selection = rectangleImageSelection(draft.first(), draft.last())
                                            selectionDragOffset = Offset.Zero
                                            saveError = null
                                        }
                                        ImageEditTool.SELECT_FREE -> {
                                            if (points.size >= 3) {
                                                selection = ImageEditSelection(points.toList(), rectangular = false)
                                                saveError = null
                                            } else {
                                                saveError = "La selección libre necesita al menos tres puntos."
                                            }
                                        }
                                        ImageEditTool.MOVE_SELECTION -> {
                                            val selected = latestSelection
                                            if (selected != null) {
                                                val draft = activePoints.ifEmpty { points }
                                                val dx = (draft.last().x - draft.first().x).roundToInt()
                                                val dy = (draft.last().y - draft.first().y).roundToInt()
                                                val (safeX, safeY) = clampImageSelectionOffset(
                                                    selected, dx, dy, bitmap.width, bitmap.height
                                                )
                                                if (safeX != 0 || safeY != 0) {
                                                    commitSelectionOperation(
                                                        ImageEditTool.MOVE_SELECTION,
                                                        safeX,
                                                        safeY
                                                    )
                                                }
                                            } else {
                                                saveError = "Primero crea una selección."
                                            }
                                            selectionDragOffset = Offset.Zero
                                        }
                                        ImageEditTool.PASTE_SELECTION -> {
                                            val copied = latestClipboard
                                            if (copied != null) {
                                                val x = floor(points.first().x).toInt()
                                                val y = floor(points.first().y).toInt()
                                                commitOperation(
                                                    ImageEditStroke(
                                                        points = emptyList(),
                                                        color = latestColor.toArgb(),
                                                        width = latestBrushSize,
                                                        tool = ImageEditTool.PASTE_SELECTION,
                                                        clipboard = copied,
                                                        offsetX = x,
                                                        offsetY = y,
                                                        selectionBefore = latestSelection
                                                    )
                                                )
                                                selection = translateImageSelection(copied.selection, x, y)
                                            } else {
                                                saveError = "El portapapeles está vacío."
                                            }
                                            selectedTool = ImageEditTool.BRUSH
                                        }
                                        else -> {
                                            val shapeTool = latestTool in setOf(
                                                ImageEditTool.LINE,
                                                ImageEditTool.RECTANGLE,
                                                ImageEditTool.ELLIPSE
                                            )
                                            val finalPoints = if (shapeTool && activePoints.size == 2) {
                                                activePoints
                                            } else {
                                                points.toList()
                                            }
                                            commitOperation(
                                                ImageEditStroke(
                                                    points = finalPoints,
                                                    color = latestColor.toArgb(),
                                                    width = latestBrushSize,
                                                    tool = latestTool,
                                                    tolerance = latestFillTolerance.roundToInt()
                                                )
                                            )
                                        }
                                    }
                                }
                                activePoints = emptyList()
                            }
                        }
                ) {
                    // Checkerboard remains beneath the image and any transparent eraser strokes.
                    val tile = 16.dp.toPx()
                    val light = Color(0xFFF5F5F5)
                    val dark = Color(0xFFD8D8D8)
                    drawRect(canvasBackground)
                    var checkerY = 0f
                    var checkerRow = 0
                    while (checkerY < size.height) {
                        var checkerX = 0f
                        var checkerColumn = 0
                        while (checkerX < size.width) {
                            drawRect(
                                color = if ((checkerRow + checkerColumn) % 2 == 0) light else dark,
                                topLeft = Offset(checkerX, checkerY),
                                size = androidx.compose.ui.geometry.Size(
                                    min(tile, size.width - checkerX),
                                    min(tile, size.height - checkerY)
                                )
                            )
                            checkerX += tile
                            checkerColumn++
                        }
                        checkerY += tile
                        checkerRow++
                    }

                    val pixelScale = viewportTransform.pixelScale(
                        size.width,
                        size.height,
                        bitmap.width,
                        bitmap.height
                    )
                    val left = viewportTransform.imageLeft(
                        size.width,
                        size.height,
                        bitmap.width,
                        bitmap.height
                    )
                    val top = viewportTransform.imageTop(
                        size.width,
                        size.height,
                        bitmap.width,
                        bitmap.height
                    )
                    val imageRight = left + bitmap.width * pixelScale
                    val imageBottom = top + bitmap.height * pixelScale

                    drawContext.canvas.saveLayer(
                        Rect(left, top, imageRight, imageBottom),
                        ComposePaint()
                    )
                    withTransform({
                        translate(left, top)
                        scale(pixelScale, pixelScale, pivot = Offset.Zero)
                    }) {
                        drawImage(imageBitmap, dstSize = IntSize(renderedBitmap.width, renderedBitmap.height))
                        when (selectedTool) {
                            ImageEditTool.SELECT_RECTANGLE -> {
                                if (activePoints.size >= 2) {
                                    drawImageSelection(
                                        rectangleImageSelection(activePoints.first(), activePoints.last())
                                    )
                                }
                            }
                            ImageEditTool.SELECT_FREE -> {
                                if (activePoints.size >= 3) {
                                    drawImageSelection(
                                        ImageEditSelection(activePoints, rectangular = false)
                                    )
                                }
                            }
                            ImageEditTool.MOVE_SELECTION,
                            ImageEditTool.PASTE_SELECTION -> Unit
                            else -> activePoints.takeIf {
                                it.isNotEmpty() && selectedTool !in setOf(
                                    ImageEditTool.FILL,
                                    ImageEditTool.EYEDROPPER
                                )
                            }?.let {
                                drawImageStroke(
                                    ImageEditStroke(
                                        points = it,
                                        color = selectedColor.toArgb(),
                                        width = brushSize,
                                        tool = selectedTool
                                    )
                                )
                            }
                        }
                        selection?.let { currentSelection ->
                            drawImageSelection(
                                currentSelection,
                                if (selectedTool == ImageEditTool.MOVE_SELECTION) selectionDragOffset.x else 0f,
                                if (selectedTool == ImageEditTool.MOVE_SELECTION) selectionDragOffset.y else 0f
                            )
                        }

                        // Draw one grid line at each source-pixel boundary only when
                        // the zoom is high enough to distinguish individual pixels.
                        if (pixelGridVisible && pixelScale >= 2f) {
                            val minX = floor(maxOf(0f, -left / pixelScale)).toInt()
                            val maxX = ceil(minOf(bitmap.width.toFloat(), (size.width - left) / pixelScale)).toInt()
                            val minY = floor(maxOf(0f, -top / pixelScale)).toInt()
                            val maxY = ceil(minOf(bitmap.height.toFloat(), (size.height - top) / pixelScale)).toInt()
                            for (x in minX..maxX) {
                                drawLine(
                                    color = if (x % 2 == 0) {
                                        Color.White.copy(alpha = 0.55f)
                                    } else {
                                        Color.Black.copy(alpha = 0.55f)
                                    },
                                    start = Offset(x.toFloat(), minY.toFloat()),
                                    end = Offset(x.toFloat(), maxY.toFloat()),
                                    strokeWidth = 1f / pixelScale
                                )
                            }
                            for (y in minY..maxY) {
                                drawLine(
                                    color = if (y % 2 == 0) {
                                        Color.White.copy(alpha = 0.55f)
                                    } else {
                                        Color.Black.copy(alpha = 0.55f)
                                    },
                                    start = Offset(minX.toFloat(), y.toFloat()),
                                    end = Offset(maxX.toFloat(), y.toFloat()),
                                    strokeWidth = 1f / pixelScale
                                )
                            }
                        }
                    }
                    drawContext.canvas.restore()
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = { pixelGridVisible = !pixelGridVisible },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(lfText(if (pixelGridVisible) "Ocultar cuadrícula" else "Mostrar cuadrícula"))
                    }
                    OutlinedButton(
                        onClick = { viewportTransform = ImageViewportTransform() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(lfText("Restablecer vista"))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        enabled = viewportTransform.zoom > ImageViewportTransform.MIN_ZOOM,
                        onClick = {
                            val width = viewportSize.width.toFloat()
                            val height = viewportSize.height.toFloat()
                            viewportTransform = viewportTransform.zoomAround(
                                0.8f, width / 2f, height / 2f, width / 2f, height / 2f,
                                width, height, bitmap.width, bitmap.height
                            )
                        }
                    ) { Text("−") }
                    Text(
                        "Zoom: ${(viewportTransform.zoom * 100f).roundToInt()}%",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    OutlinedButton(
                        enabled = viewportTransform.zoom < ImageViewportTransform.MAX_ZOOM,
                        onClick = {
                            val width = viewportSize.width.toFloat()
                            val height = viewportSize.height.toFloat()
                            viewportTransform = viewportTransform.zoomAround(
                                1.25f, width / 2f, height / 2f, width / 2f, height / 2f,
                                width, height, bitmap.width, bitmap.height
                            )
                        }
                    ) { Text("+") }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val tools = listOf(
                        ImageEditTool.BRUSH to "Pincel",
                        ImageEditTool.LINE to "Línea",
                        ImageEditTool.RECTANGLE to "Rectángulo",
                        ImageEditTool.ELLIPSE to "Elipse",
                        ImageEditTool.ERASER to "Borrador",
                        ImageEditTool.FILL to "Bote de pintura",
                        ImageEditTool.EYEDROPPER to "Cuentagotas",
                        ImageEditTool.SELECT_RECTANGLE to "Selección rectangular",
                        ImageEditTool.SELECT_FREE to "Selección libre"
                    )
                    tools.forEach { (tool, label) ->
                        OutlinedButton(
                            enabled = !operationInProgress,
                            onClick = { selectedTool = tool },
                            modifier = Modifier
                                .height(38.dp)
                        ) {
                            Text(
                                lfText(label),
                                color = if (selectedTool == tool) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
                Text(
                    lfText(
                        when (selectedTool) {
                            ImageEditTool.BRUSH -> "Pincel activo"
                            ImageEditTool.ERASER -> "Borrador activo"
                            ImageEditTool.LINE -> "Línea activa"
                            ImageEditTool.RECTANGLE -> "Rectángulo activo"
                            ImageEditTool.ELLIPSE -> "Elipse activa"
                            ImageEditTool.FILL -> "Bote de pintura activo"
                            ImageEditTool.EYEDROPPER -> "Cuentagotas activo: toca un píxel de la imagen visible."
                            ImageEditTool.SELECT_RECTANGLE -> "Selección rectangular activa: arrastra sobre el área."
                            ImageEditTool.SELECT_FREE -> "Selección libre activa: rodea el área con el dedo."
                            ImageEditTool.MOVE_SELECTION -> "Mover selección activo: arrastra para desplazar los píxeles."
                            ImageEditTool.CUT_SELECTION -> "Cortar selección"
                            ImageEditTool.DELETE_SELECTION -> "Eliminar selección"
                            ImageEditTool.PASTE_SELECTION -> "Pegar activo: toca la posición de destino."
                            ImageEditTool.FLIP_HORIZONTAL_SELECTION -> "Voltear horizontalmente"
                            ImageEditTool.FLIP_VERTICAL_SELECTION -> "Voltear verticalmente"
                            ImageEditTool.ROTATE_SELECTION_CLOCKWISE -> "Rotar 90° a la derecha"
                            ImageEditTool.ROTATE_SELECTION_COUNTERCLOCKWISE -> "Rotar 90° a la izquierda"
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                if (selection != null || clipboard != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selection != null) {
                            OutlinedButton(
                                enabled = !operationInProgress,
                                onClick = { copyActiveSelection() },
                                modifier = Modifier.height(36.dp)
                            ) { Text(lfText("Copiar")) }
                            OutlinedButton(
                                enabled = !operationInProgress,
                                onClick = { commitSelectionOperation(ImageEditTool.CUT_SELECTION) },
                                modifier = Modifier.height(36.dp)
                            ) { Text(lfText("Cortar")) }
                            OutlinedButton(
                                enabled = !operationInProgress,
                                onClick = { commitSelectionOperation(ImageEditTool.DELETE_SELECTION) },
                                modifier = Modifier.height(36.dp)
                            ) { Text(lfText("Eliminar")) }
                            OutlinedButton(
                                enabled = !operationInProgress,
                                onClick = {
                                    selectedTool = ImageEditTool.MOVE_SELECTION
                                    selectionDragOffset = Offset.Zero
                                },
                                modifier = Modifier.height(36.dp)
                            ) { Text(lfText("Mover selección")) }
                            OutlinedButton(
                                enabled = !operationInProgress,
                                onClick = { commitSelectionOperation(ImageEditTool.FLIP_HORIZONTAL_SELECTION) },
                                modifier = Modifier.height(36.dp)
                            ) { Text(lfText("Voltear H")) }
                            OutlinedButton(
                                enabled = !operationInProgress,
                                onClick = { commitSelectionOperation(ImageEditTool.FLIP_VERTICAL_SELECTION) },
                                modifier = Modifier.height(36.dp)
                            ) { Text(lfText("Voltear V")) }
                            OutlinedButton(
                                enabled = !operationInProgress,
                                onClick = { commitSelectionOperation(ImageEditTool.ROTATE_SELECTION_CLOCKWISE) },
                                modifier = Modifier.height(36.dp)
                            ) { Text(lfText("Rotar ↻")) }
                            OutlinedButton(
                                enabled = !operationInProgress,
                                onClick = { commitSelectionOperation(ImageEditTool.ROTATE_SELECTION_COUNTERCLOCKWISE) },
                                modifier = Modifier.height(36.dp)
                            ) { Text(lfText("Rotar ↺")) }
                            OutlinedButton(
                                enabled = !operationInProgress,
                                onClick = {
                                    selection = null
                                    selectionDragOffset = Offset.Zero
                                    if (selectedTool == ImageEditTool.MOVE_SELECTION) {
                                        selectedTool = ImageEditTool.BRUSH
                                    }
                                },
                                modifier = Modifier.height(36.dp)
                            ) { Text(lfText("Deseleccionar")) }
                        }
                        OutlinedButton(
                            enabled = clipboard != null && !operationInProgress,
                            onClick = { selectedTool = ImageEditTool.PASTE_SELECTION },
                            modifier = Modifier.height(36.dp)
                        ) { Text(lfText("Pegar")) }
                    }
                }

                if (selectedTool == ImageEditTool.FILL) {
                    Text(
                        lfText("Tolerancia del relleno") + ": " + fillTolerance.roundToInt(),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Slider(
                        value = fillTolerance,
                        onValueChange = {
                            fillTolerance = it
                            saveError = null
                        },
                        valueRange = 0f..128f,
                        enabled = !operationInProgress
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    palette.forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (selectedColor == color) 3.dp else 1.dp,
                                    color = if (selectedColor == color) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                                .clickable(enabled = !operationInProgress) {
                                    selectedColor = color
                                    if (selectedTool == ImageEditTool.ERASER ||
                                        selectedTool == ImageEditTool.EYEDROPPER
                                    ) {
                                        selectedTool = ImageEditTool.BRUSH
                                    }
                                }
                        )
                    }
                }

                if (selectedTool !in setOf(
                        ImageEditTool.FILL,
                        ImageEditTool.SELECT_RECTANGLE,
                        ImageEditTool.SELECT_FREE,
                        ImageEditTool.MOVE_SELECTION,
                        ImageEditTool.PASTE_SELECTION
                    )) {
                    Text(
                        lfText("Tamaño del pincel") + ": " + brushSize.toInt() + " px",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Slider(
                        value = brushSize,
                        onValueChange = {
                            brushSize = it
                            saveError = null
                        },
                        valueRange = 1f..64f,
                        enabled = !operationInProgress
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        enabled = strokes.isNotEmpty() && !operationInProgress,
                        onClick = {
                            val undone = strokes.last()
                            val restoredSelection = when (undone.tool) {
                                ImageEditTool.MOVE_SELECTION,
                                ImageEditTool.CUT_SELECTION,
                                ImageEditTool.DELETE_SELECTION,
                                ImageEditTool.PASTE_SELECTION,
                                ImageEditTool.FLIP_HORIZONTAL_SELECTION,
                                ImageEditTool.FLIP_VERTICAL_SELECTION,
                                ImageEditTool.ROTATE_SELECTION_CLOCKWISE,
                                ImageEditTool.ROTATE_SELECTION_COUNTERCLOCKWISE -> undone.selectionBefore
                                else -> selection
                            }
                            rebuildHistory(
                                nextStrokes = strokes.dropLast(1),
                                nextRedoStrokes = redoStrokes + undone,
                                nextSelection = restoredSelection
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(lfText("Deshacer")) }
                    OutlinedButton(
                        enabled = redoStrokes.isNotEmpty() && !operationInProgress,
                        onClick = {
                            val redone = redoStrokes.last()
                            val restoredSelection = when (redone.tool) {
                                ImageEditTool.MOVE_SELECTION -> redone.selection?.let {
                                    translateImageSelection(it, redone.offsetX, redone.offsetY)
                                }
                                ImageEditTool.CUT_SELECTION,
                                ImageEditTool.DELETE_SELECTION -> null
                                ImageEditTool.PASTE_SELECTION,
                                ImageEditTool.FLIP_HORIZONTAL_SELECTION,
                                ImageEditTool.FLIP_VERTICAL_SELECTION,
                                ImageEditTool.ROTATE_SELECTION_CLOCKWISE,
                                ImageEditTool.ROTATE_SELECTION_COUNTERCLOCKWISE -> redone.clipboard?.selection?.let {
                                    translateImageSelection(it, redone.offsetX, redone.offsetY)
                                }
                                else -> selection
                            }
                            rebuildHistory(
                                nextStrokes = strokes + redone,
                                nextRedoStrokes = redoStrokes.dropLast(1),
                                nextSelection = restoredSelection
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(lfText("Rehacer")) }
                    OutlinedButton(
                        enabled = strokes.isNotEmpty() && !operationInProgress,
                        onClick = {
                            rebuildHistory(
                                nextStrokes = emptyList(),
                                nextRedoStrokes = redoStrokes + strokes,
                                nextSelection = null
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(lfText("Restablecer")) }
                }

                Text(
                    lfText("La transparencia y las dimensiones originales se conservan."),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (operationInProgress) {
                    Text(
                        lfText("Aplicando cambio…"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                saveError?.let {
                    Text(
                        lfText(it),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = !operationInProgress,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) { Text(lfText("Cancelar")) }
                    OutlinedButton(
                        enabled = strokes.isNotEmpty() && !operationInProgress,
                        onClick = {
                            val bitmapToSave = renderedBitmap
                            operationInProgress = true
                            coroutineScope.launch {
                                try {
                                    val encoded = withContext(Dispatchers.Default) {
                                        if (saveFormat == "DOOM_PATCH") {
                                            ArchiveImageEditor.encodeDoomPatch(
                                                bitmap = bitmapToSave,
                                                palette = requireNotNull(doomPalette) {
                                                    "El Doom Patch necesita una paleta PLAYPAL para guardarse."
                                                },
                                                leftOffset = leftOffset,
                                                topOffset = topOffset
                                            )
                                        } else {
                                            ArchiveImageEditor.encodePng(bitmapToSave)
                                        }
                                    }
                                    onSave(encoded)
                                } catch (error: Exception) {
                                    saveError = error.localizedMessage
                                        ?: "No se pudo guardar el PNG editado."
                                } finally {
                                    operationInProgress = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(lfText(if (operationInProgress) "Guardando imagen…" else if (saveFormat == "DOOM_PATCH") "Guardar Doom Patch" else "Guardar PNG"))
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawImageStroke(stroke: ImageEditStroke) {
    val isEraser = stroke.tool == ImageEditTool.ERASER
    val color = if (isEraser) Color.Transparent else Color(stroke.color)
    val blend = if (isEraser) BlendMode.Clear else BlendMode.SrcOver
    val width = stroke.width.coerceIn(1f, 128f)
    val first = stroke.points.firstOrNull() ?: return
    val last = stroke.points.last()

    if (stroke.points.size == 1) {
        drawCircle(
            color = color,
            radius = width / 2f,
            center = Offset(first.x, first.y),
            blendMode = blend
        )
        return
    }

    val start = Offset(first.x, first.y)
    val end = Offset(last.x, last.y)
    when (stroke.tool) {
        ImageEditTool.LINE -> drawLine(
            color = color,
            start = start,
            end = end,
            strokeWidth = width,
            cap = StrokeCap.Round,
            blendMode = blend
        )
        ImageEditTool.RECTANGLE -> imageEditBounds(stroke.points)?.let { bounds ->
            drawRect(
                color = color,
                topLeft = Offset(bounds.left, bounds.top),
                size = androidx.compose.ui.geometry.Size(
                    bounds.right - bounds.left,
                    bounds.bottom - bounds.top
                ),
                style = Stroke(width),
                blendMode = blend
            )
        }
        ImageEditTool.ELLIPSE -> imageEditBounds(stroke.points)?.let { bounds ->
            drawOval(
                color = color,
                topLeft = Offset(bounds.left, bounds.top),
                size = androidx.compose.ui.geometry.Size(
                    bounds.right - bounds.left,
                    bounds.bottom - bounds.top
                ),
                style = Stroke(width),
                blendMode = blend
            )
        }
        ImageEditTool.BRUSH, ImageEditTool.ERASER -> {
            val path = Path().apply {
                moveTo(first.x, first.y)
                stroke.points.drop(1).forEach { point -> lineTo(point.x, point.y) }
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                blendMode = blend
            )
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
}

private fun DrawScope.drawImageSelection(
    selection: ImageEditSelection,
    offsetX: Float = 0f,
    offsetY: Float = 0f
) {
    if (selection.points.isEmpty()) return
    val path = Path().apply {
        moveTo(selection.points.first().x + offsetX, selection.points.first().y + offsetY)
        selection.points.drop(1).forEach { point ->
            lineTo(point.x + offsetX, point.y + offsetY)
        }
        close()
    }
    drawPath(
        path = path,
        color = Color.Black.copy(alpha = 0.9f),
        style = Stroke(width = 2.5f)
    )
    drawPath(
        path = path,
        color = Color.White,
        style = Stroke(width = 1f)
    )
}
