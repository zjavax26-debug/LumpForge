package com.lumpforge.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

internal data class WorkspaceTab(
    val id: String,
    val title: String,
    val format: String,
    val entry: BrowserEntry
)

@Composable
internal fun WorkspaceGlyph(
    name: String,
    modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    androidx.compose.foundation.Canvas(modifier = modifier.size(24.dp)) {
        val stroke = size.minDimension * 0.105f
        val inset = size.minDimension * 0.17f
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        when (name) {
            "menu" -> {
                repeat(3) { index ->
                    val y = inset + index * (size.height - 2f * inset) / 2f
                    drawLine(
                        tint,
                        Offset(inset, y),
                        Offset(size.width - inset, y),
                        stroke,
                        cap = StrokeCap.Square
                    )
                }
            }
            "more" -> {
                repeat(3) { index ->
                    drawCircle(
                        tint,
                        radius = stroke * 0.72f,
                        center = Offset(centerX, inset + index * (size.height - 2f * inset) / 2f)
                    )
                }
            }
            "home" -> {
                val roof = Path().apply {
                    moveTo(inset * 0.55f, centerY)
                    lineTo(centerX, inset * 0.55f)
                    lineTo(size.width - inset * 0.55f, centerY)
                    close()
                }
                drawPath(roof, tint)
                drawRect(
                    tint,
                    topLeft = Offset(inset * 1.2f, centerY * 0.92f),
                    size = Size(size.width - inset * 2.4f, size.height - centerY * 0.92f)
                )
                drawRect(
                    surfaceColor,
                    topLeft = Offset(centerX - stroke * 0.75f, size.height - inset * 1.2f),
                    size = Size(stroke * 1.5f, inset * 1.45f)
                )
            }
            "close" -> {
                drawLine(
                    tint,
                    Offset(inset, inset),
                    Offset(size.width - inset, size.height - inset),
                    stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    tint,
                    Offset(size.width - inset, inset),
                    Offset(inset, size.height - inset),
                    stroke,
                    cap = StrokeCap.Round
                )
            }
            "folder" -> {
                val folder = Path().apply {
                    moveTo(inset * 0.65f, centerY * 0.72f)
                    lineTo(inset * 1.55f, centerY * 0.72f)
                    lineTo(inset * 2.05f, centerY * 0.35f)
                    lineTo(size.width - inset * 0.55f, centerY * 0.35f)
                    lineTo(size.width - inset * 0.55f, size.height - inset * 0.72f)
                    lineTo(inset * 0.65f, size.height - inset * 0.72f)
                    close()
                }
                drawPath(folder, tint)
            }
            "archive" -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(inset * 0.65f, inset * 0.75f),
                    size = Size(size.width - inset * 1.3f, size.height - inset * 1.5f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(stroke, stroke),
                    style = Stroke(stroke)
                )
                drawLine(
                    tint,
                    Offset(inset * 0.75f, centerY * 0.9f),
                    Offset(size.width - inset * 0.75f, centerY * 0.9f),
                    stroke
                )
                drawLine(
                    tint,
                    Offset(centerX, centerY * 0.95f),
                    Offset(centerX, size.height - inset * 0.75f),
                    stroke,
                    cap = StrokeCap.Round
                )
            }
            "image" -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(inset * 0.65f, inset * 0.65f),
                    size = Size(size.width - inset * 1.3f, size.height - inset * 1.3f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(stroke, stroke),
                    style = Stroke(stroke)
                )
                drawCircle(tint, radius = stroke * 1.35f, center = Offset(size.width * 0.68f, size.height * 0.34f))
                val mountain = Path().apply {
                    moveTo(inset, size.height - inset)
                    lineTo(size.width * 0.42f, centerY * 0.82f)
                    lineTo(size.width * 0.58f, centerY * 1.18f)
                    lineTo(size.width * 0.72f, centerY * 0.93f)
                    lineTo(size.width - inset, size.height - inset)
                    close()
                }
                drawPath(mountain, tint)
            }
            "text" -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(inset * 0.85f, inset * 0.45f),
                    size = Size(size.width - inset * 1.7f, size.height - inset * 0.9f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(stroke, stroke),
                    style = Stroke(stroke)
                )
                repeat(3) { index ->
                    val y = centerY * 0.72f + index * stroke * 3.3f
                    drawLine(tint, Offset(inset * 1.4f, y), Offset(size.width - inset * 1.4f, y), stroke)
                }
            }
            "audio" -> {
                val noteX = size.width * 0.58f
                drawLine(tint, Offset(noteX, inset), Offset(noteX, size.height * 0.7f), stroke * 1.5f, cap = StrokeCap.Round)
                drawLine(tint, Offset(noteX, inset), Offset(size.width * 0.82f, inset * 1.4f), stroke * 1.5f, cap = StrokeCap.Round)
                drawLine(tint, Offset(size.width * 0.82f, inset * 1.4f), Offset(size.width * 0.82f, size.height * 0.6f), stroke * 1.5f, cap = StrokeCap.Round)
                drawOval(tint, topLeft = Offset(size.width * 0.22f, size.height * 0.64f), size = Size(stroke * 3.6f, stroke * 2.4f))
                drawOval(tint, topLeft = Offset(size.width * 0.52f, size.height * 0.53f), size = Size(stroke * 3.6f, stroke * 2.4f))
            }
            "warning" -> {
                val triangle = Path().apply {
                    moveTo(centerX, inset * 0.4f)
                    lineTo(size.width - inset * 0.45f, size.height - inset * 0.45f)
                    lineTo(inset * 0.45f, size.height - inset * 0.45f)
                    close()
                }
                drawPath(triangle, tint)
                drawLine(
                    surfaceColor,
                    Offset(centerX, size.height * 0.36f),
                    Offset(centerX, size.height * 0.62f),
                    stroke * 1.2f,
                    cap = StrokeCap.Round
                )
                drawCircle(surfaceColor, stroke * 0.6f, Offset(centerX, size.height * 0.77f))
            }            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WorkspaceTabStrip(
    tabs: List<WorkspaceTab>,
    activeTabId: String,
    onHome: () -> Unit,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Home remains outside the horizontally scrollable tab viewport.
        Surface(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .clickable(onClick = onHome),
            color = if (activeTabId == "home") {
                MaterialTheme.colorScheme.surfaceContainerLowest
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.42f)
            },
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Box(contentAlignment = Alignment.Center) {
                WorkspaceGlyph("home")
            }
        }
        if (tabs.isNotEmpty()) {
            Spacer(
                Modifier
                    .size(width = 1.dp, height = 28.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
        tabs.forEach { tab ->
            val selected = activeTabId == tab.id
            val tabRequester = remember(tab.id) { androidx.compose.foundation.relocation.BringIntoViewRequester() }
            LaunchedEffect(selected) {
                if (selected) tabRequester.bringIntoView()
            }
            Surface(
                modifier = Modifier
                    .bringIntoViewRequester(tabRequester)
                    .height(34.dp)
                    .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                    .clickable { onSelect(tab.id) },
                color = if (selected) {
                    MaterialTheme.colorScheme.surfaceContainerLowest
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.42f)
                },
                contentColor = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(verticalArrangement = Arrangement.Center) {
                        Text(
                            tab.title,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            tab.format,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { onClose(tab.id) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        WorkspaceGlyph(
                            "close",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        }
    }
}
