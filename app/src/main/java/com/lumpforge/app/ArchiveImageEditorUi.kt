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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.min

@Composable
internal fun ArchiveImageEditorDialog(
    entryName: String,
    bitmap: Bitmap,
    onDismiss: () -> Unit,
    onSave: (ByteArray) -> Unit
) {
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    var strokes by remember(bitmap) { mutableStateOf(emptyList<ImageEditStroke>()) }
    var redoStrokes by remember(bitmap) { mutableStateOf(emptyList<ImageEditStroke>()) }
    var activePoints by remember(bitmap) { mutableStateOf(emptyList<ImageEditPoint>()) }
    var selectedColor by remember { mutableStateOf(Color.White) }
    var eraserMode by remember { mutableStateOf(false) }
    var brushSize by remember { mutableStateOf(6f) }
    var saveError by remember { mutableStateOf<String?>(null) }
    val latestColor by rememberUpdatedState(selectedColor)
    val latestEraser by rememberUpdatedState(eraserMode)
    val latestBrushSize by rememberUpdatedState(brushSize)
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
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
                        .pointerInput(bitmap, brushSize, eraserMode, selectedColor) {
                            fun imagePoint(position: Offset): ImageEditPoint? {
                                val scaleFactor = min(
                                    size.width / bitmap.width.toFloat(),
                                    size.height / bitmap.height.toFloat()
                                )
                                if (scaleFactor <= 0f) return null
                                val contentWidth = bitmap.width * scaleFactor
                                val contentHeight = bitmap.height * scaleFactor
                                val left = (size.width - contentWidth) / 2f
                                val top = (size.height - contentHeight) / 2f
                                val x = (position.x - left) / scaleFactor
                                val y = (position.y - top) / scaleFactor
                                if (x < 0f || y < 0f ||
                                    x >= bitmap.width.toFloat() ||
                                    y >= bitmap.height.toFloat()
                                ) return null
                                return ImageEditPoint(
                                    x.coerceIn(0f, bitmap.width - 1f),
                                    y.coerceIn(0f, bitmap.height - 1f)
                                )
                            }

                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val points = ArrayList<ImageEditPoint>()
                                imagePoint(down.position)?.let(points::add)
                                activePoints = points.toList()
                                saveError = null
                                down.consume()

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull {
                                        it.id == down.id
                                    } ?: break
                                    imagePoint(change.position)?.let { point ->
                                        if (points.lastOrNull() != point) points.add(point)
                                        activePoints = points.toList()
                                    }
                                    val pointerStillPressed = change.pressed
                                    change.consume()
                                    if (!pointerStillPressed) break
                                }

                                if (points.isNotEmpty()) {
                                    strokes = strokes + ImageEditStroke(
                                        points = points.toList(),
                                        color = latestColor.toArgb(),
                                        width = latestBrushSize,
                                        eraser = latestEraser
                                    )
                                    redoStrokes = emptyList()
                                }
                                activePoints = emptyList()
                            }
                        }
                ) {
                    // A checkerboard behind a clipped image layer makes transparent
                    // pixels visible and remains visible when the eraser clears pixels.
                    val tile = 16.dp.toPx()
                    val light = Color(0xFFF5F5F5)
                    val dark = Color(0xFFD8D8D8)
                    drawRect(canvasBackground)
                    var y = 0f
                    var row = 0
                    while (y < size.height) {
                        var x = 0f
                        var column = 0
                        while (x < size.width) {
                            if ((row + column) % 2 == 0) {
                                drawRect(
                                    color = light,
                                    topLeft = Offset(x, y),
                                    size = androidx.compose.ui.geometry.Size(
                                        min(tile, size.width - x),
                                        min(tile, size.height - y)
                                    )
                                )
                            } else {
                                drawRect(
                                    color = dark,
                                    topLeft = Offset(x, y),
                                    size = androidx.compose.ui.geometry.Size(
                                        min(tile, size.width - x),
                                        min(tile, size.height - y)
                                    )
                                )
                            }
                            x += tile
                            column++
                        }
                        y += tile
                        row++
                    }

                    val scaleFactor = min(
                        size.width / bitmap.width.toFloat(),
                        size.height / bitmap.height.toFloat()
                    )
                    val contentWidth = bitmap.width * scaleFactor
                    val contentHeight = bitmap.height * scaleFactor
                    val left = (size.width - contentWidth) / 2f
                    val top = (size.height - contentHeight) / 2f
                    drawContext.canvas.saveLayer(
                        Rect(left, top, left + contentWidth, top + contentHeight),
                        ComposePaint()
                    )
                    withTransform({
                        translate(left, top)
                        scale(scaleFactor, scaleFactor, pivot = Offset.Zero)
                    }) {
                        drawImage(imageBitmap, dstSize = IntSize(bitmap.width, bitmap.height))
                        (strokes + listOfNotNull(
                            activePoints.takeIf { it.isNotEmpty() }?.let {
                                ImageEditStroke(
                                    points = it,
                                    color = selectedColor.toArgb(),
                                    width = brushSize,
                                    eraser = eraserMode
                                )
                            }
                        )).forEach { stroke ->
                            drawImageStroke(stroke)
                        }
                    }
                    drawContext.canvas.restore()
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { eraserMode = false },
                        modifier = Modifier.weight(1f)
                    ) { Text(lfText("Pincel")) }
                    OutlinedButton(
                        onClick = { eraserMode = true },
                        modifier = Modifier.weight(1f)
                    ) { Text(lfText("Borrador")) }
                    Text(
                        lfText(if (eraserMode) "Borrador activo" else "Pincel activo"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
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
                                .clickable {
                                    selectedColor = color
                                    eraserMode = false
                                }
                        )
                    }
                }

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
                    valueRange = 1f..64f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        enabled = strokes.isNotEmpty(),
                        onClick = {
                            redoStrokes = redoStrokes + strokes.last()
                            strokes = strokes.dropLast(1)
                            saveError = null
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(lfText("Deshacer")) }
                    OutlinedButton(
                        enabled = redoStrokes.isNotEmpty(),
                        onClick = {
                            strokes = strokes + redoStrokes.last()
                            redoStrokes = redoStrokes.dropLast(1)
                            saveError = null
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(lfText("Rehacer")) }
                    OutlinedButton(
                        enabled = strokes.isNotEmpty(),
                        onClick = {
                            redoStrokes = redoStrokes + strokes
                            strokes = emptyList()
                            activePoints = emptyList()
                            saveError = null
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(lfText("Restablecer")) }
                }

                Text(
                    lfText("La transparencia y las dimensiones originales se conservan."),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) { Text(lfText("Cancelar")) }
                    OutlinedButton(
                        enabled = strokes.isNotEmpty(),
                        onClick = {
                            try {
                                onSave(ArchiveImageEditor.encodePng(bitmap, strokes))
                            } catch (error: Exception) {
                                saveError = error.localizedMessage
                                    ?: "No se pudo guardar el PNG editado."
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(lfText("Guardar PNG")) }
                }
            }
        }
    }
}

private fun DrawScope.drawImageStroke(stroke: ImageEditStroke) {
    val color = if (stroke.eraser) Color.Transparent else Color(stroke.color)
    val blend = if (stroke.eraser) BlendMode.Clear else BlendMode.SrcOver
    val width = stroke.width.coerceIn(1f, 128f)
    if (stroke.points.size == 1) {
        drawCircle(
            color = color,
            radius = width / 2f,
            center = Offset(stroke.points[0].x, stroke.points[0].y),
            blendMode = blend
        )
        return
    }

    val path = Path().apply {
        moveTo(stroke.points.first().x, stroke.points.first().y)
        stroke.points.drop(1).forEach { point -> lineTo(point.x, point.y) }
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = width,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        ),
        blendMode = blend
    )
}
