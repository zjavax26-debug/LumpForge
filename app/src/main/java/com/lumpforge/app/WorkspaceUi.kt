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
            .height(56.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Home remains outside the horizontally scrollable tab viewport.
        Surface(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onHome),
            color = if (activeTabId == "home") {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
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
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(tab.id) },
                color = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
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
                            style = MaterialTheme.typography.labelLarge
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
