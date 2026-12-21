package com.lumpforge.app

import androidx.compose.foundation.Image
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.util.Locale

internal data class ArchiveBrowserRow(
    val key: String,
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val entry: LumpArchiveEntry?,
    val size: Long,
    val unsafePath: Boolean = false,
    val duplicateOrdinal: Int = 1,
    val duplicateCount: Int = 1
)

internal fun buildArchiveBrowserRows(
    archive: LumpArchiveIndex,
    prefix: String
): List<ArchiveBrowserRow> {
    val folders = LinkedHashMap<String, ArchiveBrowserRow>()
    val files = ArrayList<ArchiveBrowserRow>()
    val duplicateOrdinals = HashMap<String, Int>()
    val duplicateCounts = archive.duplicates.associate { it.key to it.entryIndices.size }

    archive.entries.forEach { entry ->
        val rawPath = entry.name.replace('\\', '/')
        if (entry.unsafePath) {
            if (prefix.isEmpty() && !entry.isDirectory) {
                files += ArchiveBrowserRow(
                    key = "entry-" + entry.index,
                    name = LumpArchiveReader.safeDisplayName(rawPath),
                    path = rawPath,
                    isDirectory = false,
                    entry = entry,
                    size = entry.size,
                    unsafePath = true
                )
            }
            return@forEach
        }

        if (entry.isDirectory) {
            val directoryPath = rawPath.trimEnd('/') + "/"
            if (!directoryPath.startsWith(prefix, ignoreCase = true)) return@forEach
            val remainder = directoryPath.substring(prefix.length)
            val segment = remainder.substringBefore('/')
            if (segment.isBlank()) return@forEach
            val virtualPath = prefix + segment + "/"
            folders.putIfAbsent(
                virtualPath.lowercase(Locale.ROOT),
                ArchiveBrowserRow(
                    key = "dir-" + virtualPath.lowercase(Locale.ROOT),
                    name = segment,
                    path = virtualPath,
                    isDirectory = true,
                    entry = entry,
                    size = 0L
                )
            )
            return@forEach
        }

        if (!rawPath.startsWith(prefix, ignoreCase = true)) return@forEach
        val remainder = rawPath.substring(prefix.length)
        if (remainder.isEmpty()) return@forEach
        val slash = remainder.indexOf('/')
        if (slash >= 0) {
            val segment = remainder.substring(0, slash)
            if (segment.isBlank() || segment == "." || segment == "..") return@forEach
            val virtualPath = prefix + segment + "/"
            folders.putIfAbsent(
                virtualPath.lowercase(Locale.ROOT),
                ArchiveBrowserRow(
                    key = "dir-" + virtualPath.lowercase(Locale.ROOT),
                    name = segment,
                    path = virtualPath,
                    isDirectory = true,
                    entry = null,
                    size = 0L
                )
            )
        } else {
            val normalized = LumpArchiveReader.normalizeZipPath(rawPath)
            val occurrence = (duplicateOrdinals[normalized] ?: 0) + 1
            duplicateOrdinals[normalized] = occurrence
            files += ArchiveBrowserRow(
                key = "entry-" + entry.index,
                name = remainder,
                path = rawPath,
                isDirectory = false,
                entry = entry,
                size = entry.size,
                duplicateOrdinal = occurrence,
                duplicateCount = duplicateCounts[normalized] ?: 1
            )
        }
    }

    return (folders.values + files).sortedWith(
        compareByDescending<ArchiveBrowserRow> { it.isDirectory }
            .thenBy { it.name.lowercase(Locale.ROOT) }
            .thenBy { it.entry?.index ?: -1 }
    )
}

@Composable
internal fun LargeFileHome(
    entries: List<BrowserEntry>,
    currentFolder: File?,
    isLoading: Boolean,
    onNavigate: (File) -> Unit,
    onOpenArchive: (BrowserEntry) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WorkspaceGlyph(
                if (currentFolder == null) "archive" else "folder",
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp)
            ) {
                Text(
                    lfText(if (currentFolder == null) "Almacenamientos disponibles" else currentFolder.name),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    lfText(currentFolder?.absolutePath ?: "Almacenamientos"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        when {
            isLoading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            entries.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    lfText(if (currentFolder == null) "No hay almacenamientos disponibles." else "No hay archivos WAD, PK3 o ZIP en esta carpeta."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(
                    entries,
                    key = { it.directFile?.absolutePath ?: it.document.uri.toString() }
                ) { entry ->
                    val isFolder = entry.isDirectory
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val file = entry.directFile ?: return@clickable
                                if (isFolder) onNavigate(file) else onOpenArchive(entry)
                            },
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                modifier = Modifier.size(38.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    WorkspaceGlyph(
                                        if (isFolder) "folder" else "archive",
                                        modifier = Modifier.size(21.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    entry.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    lfText(
                                        if (isFolder) "Carpeta"
                                        else archiveResourceFormat(entry.name) + " · " + formatSize(entry.size)
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            WorkspaceGlyph(
                                if (isFolder) "folder" else "archive",
                                modifier = Modifier.size(17.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
            }
        }
    }
}

internal fun buildArchiveSearchRows(archive: LumpArchiveIndex): List<ArchiveBrowserRow> {
    val duplicateCounts = archive.duplicates.associate { it.key to it.entryIndices.size }
    val duplicateOrdinals = HashMap<String, Int>()
    return archive.entries.asSequence()
        .filterNot { it.isDirectory }
        .map { entry ->
            val normalizedPath = entry.name.replace('\\', '/')
            val key = LumpArchiveReader.normalizeZipPath(normalizedPath)
            val ordinal = (duplicateOrdinals[key] ?: 0) + 1
            duplicateOrdinals[key] = ordinal
            ArchiveBrowserRow(
                key = "entry-" + entry.index,
                name = normalizedPath,
                path = normalizedPath,
                isDirectory = false,
                entry = entry,
                size = entry.size,
                unsafePath = entry.unsafePath,
                duplicateOrdinal = ordinal,
                duplicateCount = duplicateCounts[key] ?: 1
            )
        }
        .toList()
}

internal fun archiveResourceCategory(name: String): String {
    val baseName = name.substringAfterLast('/').lowercase(Locale.ROOT)
    val extension = baseName.substringAfterLast('.', "")
    return when {
        extension in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "gfx", "lmp", "patch", "pic", "flat") ->
            "Imagen"
        extension in setOf("mus", "mid", "midi", "wav", "wave", "ogg", "oga", "mp3", "m4a", "aac", "flac", "amr", "3gp") ->
            if (extension in setOf("mus", "mid", "midi")) "Música" else "Audio"
        ArchivePreviewLoader.isTextFileName(name) -> "Texto"
        extension in setOf("wad", "pk3", "pk7", "zip", "7z") -> "Archivo"
        else -> "Datos"
    }
}

internal fun archiveResourceFormat(name: String): String {
    val baseName = name.substringAfterLast('/')
    val extension = baseName.substringAfterLast('.', "")
    if (extension.isNotBlank()) return extension.uppercase(Locale.ROOT)
    return when (baseName.uppercase(Locale.ROOT)) {
        "DECORATE", "MAPINFO", "UMAPINFO", "ZMAPINFO", "TEXTURES", "SNDINFO",
        "GLDEFS", "ANIMDEFS", "MODELDEF", "TERRAIN", "LOCKDEFS", "GAMEINFO",
        "KEYCONF", "LANGUAGE", "LOADACS", "CVARINFO", "MENUDEF", "FONTDEFS",
        "SBARINFO", "DEHACKED", "MUSINFO", "ZSCRIPT" -> "TEXT"
        else -> "DATA"
    }
}

private fun archiveRowMatchesFilter(row: ArchiveBrowserRow, filter: String): Boolean {
    val entry = row.entry
    return when (filter) {
        "folders" -> row.isDirectory
        "images" -> !row.isDirectory && ArchivePreviewLoader.isImageFileName(row.path)
        "text" -> !row.isDirectory && ArchivePreviewLoader.isTextFileName(row.path)
        "audio" -> !row.isDirectory && ArchivePreviewLoader.isAudioFileName(row.path)
        "unsafe" -> row.unsafePath
        "other" -> !row.isDirectory && entry != null &&
            !ArchivePreviewLoader.isImageFileName(row.path) &&
            !ArchivePreviewLoader.isTextFileName(row.path) &&
            !ArchivePreviewLoader.isAudioFileName(row.path)
        else -> true
    }
}

@Composable
private fun ArchiveFastScrollRail(
    listState: LazyListState,
    itemCount: Int,
    modifier: Modifier = Modifier
) {
    if (itemCount < 14) return
    val scope = rememberCoroutineScope()
    var heightPx by remember { mutableIntStateOf(0) }
    var dragProgress by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val layout = listState.layoutInfo
    val visibleCount = layout.visibleItemsInfo.size.coerceAtLeast(1)
    val maxFirstIndex = (itemCount - visibleCount).coerceAtLeast(1)
    val currentProgress = (listState.firstVisibleItemIndex.toFloat() / maxFirstIndex)
        .coerceIn(0f, 1f)
    LaunchedEffect(currentProgress, isDragging) {
        if (!isDragging) dragProgress = currentProgress
    }
    val railColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    val thumbColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
    androidx.compose.foundation.Canvas(
        modifier = modifier
            .width(24.dp)
            .onSizeChanged { heightPx = it.height }
            .draggable(
                orientation = Orientation.Vertical,
                onDragStarted = {
                    isDragging = true
                    dragProgress = currentProgress
                },
                onDragStopped = { isDragging = false },
                state = rememberDraggableState { delta ->
                    if (heightPx > 0) {
                        dragProgress = (dragProgress + delta / heightPx.toFloat()).coerceIn(0f, 1f)
                        val target = (dragProgress * maxFirstIndex).roundToInt()
                        scope.launch { listState.scrollToItem(target.coerceIn(0, maxFirstIndex)) }
                    }
                }
            )
    ) {
        val railX = size.width / 2f
        drawRoundRect(
            color = railColor,
            topLeft = Offset(railX - 2.dp.toPx(), 3.dp.toPx()),
            size = Size(4.dp.toPx(), (size.height - 6.dp.toPx()).coerceAtLeast(1f))
        )
        val trackHeight = (size.height - 6.dp.toPx()).coerceAtLeast(1f)
        val thumbHeight = (trackHeight * (visibleCount.toFloat() / itemCount).coerceIn(0.08f, 0.42f))
            .coerceAtLeast(24.dp.toPx())
            .coerceAtMost(trackHeight)
        val top = 3.dp.toPx() + (trackHeight - thumbHeight) * dragProgress
        drawRoundRect(
            color = thumbColor,
            topLeft = Offset(railX - 3.dp.toPx(), top),
            size = Size(6.dp.toPx(), thumbHeight)
        )
    }
}

@Composable
internal fun ZipArchiveBrowser(
    archive: LumpArchiveIndex,
    selectedEntry: LumpArchiveEntry?,
    currentPrefix: String,
    statusMessage: String?,
    preview: ArchivePreviewResult?,
    previewLoading: Boolean,
    audioPlaybackEntryIndex: Int,
    audioPlaybackState: String,
    audioPlaybackStatus: String?,
    selectedEntryIndices: Set<Int>,
    onToggleEntrySelection: (LumpArchiveEntry) -> Unit,
    onSelectVisibleEntries: (List<LumpArchiveEntry>) -> Unit,
    onClearEntrySelection: () -> Unit,
    onExportSelectedEntries: () -> Unit,
    onToggleAudioPlayback: (LumpArchiveEntry) -> Unit,
    onStopAudioPlayback: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onGoUp: () -> Unit,
    onSelectEntry: (LumpArchiveEntry) -> Unit,
    onExportEntry: (LumpArchiveEntry) -> Unit,
    onReplaceEntry: (LumpArchiveEntry) -> Unit,
    onEditEntry: (LumpArchiveEntry, ArchivePreviewResult) -> Unit,
    onEditImage: (LumpArchiveEntry) -> Unit,
    modifier: Modifier = Modifier,
    pendingEntryIndices: Set<Int> = emptySet()
) {
    var searchQuery by remember(archive, currentPrefix) { mutableStateOf("") }
    var searchWholeArchive by remember(archive, currentPrefix) { mutableStateOf(false) }
    var selectedFilter by remember(archive, currentPrefix) { mutableStateOf("all") }
    var selectedSort by remember(archive, currentPrefix) { mutableStateOf("name_asc") }
    var multiSelectMode by remember(archive, currentPrefix) { mutableStateOf(false) }
    var previewExpanded by remember(archive) { mutableStateOf(true) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val rows = remember(
        archive, currentPrefix, searchQuery, searchWholeArchive, selectedFilter, selectedSort
    ) {
        val sourceRows = if (searchWholeArchive && searchQuery.isNotBlank()) {
            buildArchiveSearchRows(archive)
        } else {
            buildArchiveBrowserRows(archive, currentPrefix)
        }
        val query = searchQuery.trim().lowercase(Locale.ROOT)
        val filtered = sourceRows.filter { row ->
            val matchesQuery = query.isEmpty() ||
                row.name.lowercase(Locale.ROOT).contains(query) ||
                row.path.lowercase(Locale.ROOT).contains(query) ||
                row.entry?.name?.lowercase(Locale.ROOT)?.contains(query) == true
            matchesQuery && archiveRowMatchesFilter(row, selectedFilter)
        }
        when (selectedSort) {
            "name_desc" -> filtered.sortedWith(
                compareByDescending<ArchiveBrowserRow> { it.isDirectory }
                    .thenByDescending { it.name.lowercase(Locale.ROOT) }
                    .thenBy { it.entry?.index ?: -1 }
            )
            "size_desc" -> filtered.sortedWith(
                compareByDescending<ArchiveBrowserRow> { it.isDirectory }
                    .thenByDescending { it.size }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
            )
            "archive" -> filtered.sortedBy { it.entry?.index ?: -1 }
            else -> filtered.sortedWith(
                compareByDescending<ArchiveBrowserRow> { it.isDirectory }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
                    .thenBy { it.entry?.index ?: -1 }
            )
        }
    }

    val visibleSelectableEntries = rows.mapNotNull { row ->
        row.entry?.takeIf {
            !row.isDirectory && !it.unsafePath &&
                it.size in 0L..LumpArchiveReader.MAX_SELECTED_ENTRY_BYTES
        }
    }
    val selectedCount = selectedEntryIndices.size

    LaunchedEffect(rows) {
        listState.scrollToItem(0)
    }
    LaunchedEffect(selectedEntry?.index) {
        previewExpanded = true
    }
    LaunchedEffect(multiSelectMode) {
        if (multiSelectMode) {
            // Keep the resource list visible while the user selects multiple entries.
            previewExpanded = false
            listState.scrollToItem(0)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        statusMessage?.let {
            Text(
                lfText(it),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "PK3 / ZIP · " + formatSize(archive.fileSize),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1
                )
                Text(
                    lfText("Archivos: ") + archive.entries.count { !it.isDirectory } +
                        " · " + formatSize(archive.expandedSize) + " " + lfText("descomprimido"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            if (archive.duplicates.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        WorkspaceGlyph(
                            "warning",
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            archive.duplicates.size.toString() + " " + lfText("grupos duplicados"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            singleLine = true,
            label = { Text(lfText("Buscar recursos")) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    TextButton(onClick = { searchQuery = "" }) { Text(lfText("Limpiar")) }
                }
            }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TextButton(onClick = { searchWholeArchive = !searchWholeArchive }) {
                Text(lfText(if (searchWholeArchive) "Buscar en todo el archivo" else "Buscar en esta carpeta"))
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                multiSelectMode = !multiSelectMode
                if (!multiSelectMode) onClearEntrySelection()
            }) {
                Text(lfText(if (multiSelectMode) "Terminar selección" else "Seleccionar"))
            }
            Box {
                TextButton(onClick = { sortMenuExpanded = true }) {
                    Text(lfText(when (selectedSort) {
                        "name_desc" -> "Nombre ↓"
                        "size_desc" -> "Tamaño ↓"
                        "archive" -> "Orden original"
                        else -> "Nombre ↑"
                    }))
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false }
                ) {
                    listOf(
                        "name_asc" to "Nombre A–Z",
                        "name_desc" to "Nombre Z–A",
                        "size_desc" to "Mayor tamaño",
                        "archive" to "Orden original"
                    ).forEach { (value, label) ->
                        DropdownMenuItem(
                            text = { Text(lfText(label)) },
                            onClick = {
                                selectedSort = value
                                sortMenuExpanded = false
                            }
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "all" to "Todo",
                "folders" to "Carpetas",
                "images" to "Imágenes",
                "text" to "Texto",
                "audio" to "Audio",
                "other" to "Otros",
                "unsafe" to "Rutas inseguras"
            ).forEach { (value, label) ->
                FilterChip(
                    selected = selectedFilter == value,
                    onClick = { selectedFilter = value },
                    label = { Text(lfText(label), maxLines = 1) }
                )
            }
        }

        if (multiSelectMode) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        selectedCount.toString() + " " + lfText("seleccionados"),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                    TextButton(onClick = onClearEntrySelection) {
                        Text(lfText("Limpiar"), maxLines = 1)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        enabled = visibleSelectableEntries.isNotEmpty(),
                        onClick = { onSelectVisibleEntries(visibleSelectableEntries) }
                    ) { Text(lfText("Seleccionar visibles"), maxLines = 1) }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        enabled = selectedCount > 0 &&
                            selectedCount <= ArchiveBatchExporter.MAX_SELECTED_ENTRIES,
                        onClick = onExportSelectedEntries
                    ) { Text(lfText("Exportar ZIP"), maxLines = 1) }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    lfText("Contenido") + if (currentPrefix.isEmpty()) "" else " / " + currentPrefix.trimEnd('/'),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1
                )
                if (searchWholeArchive && searchQuery.isNotBlank()) {
                    Text(lfText("Todo el archivo"), style = MaterialTheme.typography.labelSmall)
                } else if (currentPrefix.isNotEmpty()) {
                    TextButton(onClick = onGoUp) { Text(lfText("Subir nivel")) }
                }
            }
        }
        HorizontalDivider()

        Box(modifier = Modifier.weight(1f)) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = 22.dp),
                state = listState
            ) {
                if (rows.isEmpty()) {
                    item(key = "empty-results") {
                        Text(
                            lfText(if (searchQuery.isNotBlank()) "No hay resultados para esta búsqueda." else "No hay recursos que coincidan con el filtro."),
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(rows, key = { it.key }) { row ->
                    val entry = row.entry
                    val isActive = selectedEntry?.index == entry?.index && entry != null
                    val isMultiSelected = entry != null && entry.index in selectedEntryIndices
                    val canSelect = entry != null && !row.isDirectory && !entry.unsafePath &&
                        entry.size in 0L..LumpArchiveReader.MAX_SELECTED_ENTRY_BYTES
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                when {
                                    row.isDirectory -> onOpenFolder(row.path)
                                    entry != null && multiSelectMode && canSelect ->
                                        onToggleEntrySelection(entry)
                                    entry != null -> onSelectEntry(entry)
                                }
                            },
                        color = if (isMultiSelected) MaterialTheme.colorScheme.primaryContainer
                        else if (isActive) MaterialTheme.colorScheme.surfaceContainerHigh
                        else MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            if (multiSelectMode && !row.isDirectory) {
                                androidx.compose.material3.Checkbox(
                                    checked = isMultiSelected,
                                    enabled = canSelect,
                                    onCheckedChange = {
                                        if (entry != null && canSelect) onToggleEntrySelection(entry)
                                    }
                                )
                            } else {
                                Surface(
                                    modifier = Modifier.size(38.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (row.unsafePath) MaterialTheme.colorScheme.errorContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        WorkspaceGlyph(
                                            when {
                                                row.unsafePath -> "warning"
                                                row.isDirectory -> "folder"
                                                else -> when (archiveResourceCategory(row.path)) {
                                                    "Imagen" -> "image"
                                                    "Audio", "Música" -> "audio"
                                                    "Texto" -> "text"
                                                    "Archivo" -> "archive"
                                                    else -> "file"
                                                }
                                            },
                                            modifier = Modifier.size(21.dp),
                                            tint = if (row.unsafePath) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    row.name,
                                    maxLines = 1,
                                    style = MaterialTheme.typography.bodyLarge,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    if (row.isDirectory) lfText("Carpeta")
                                    else lfText(archiveResourceCategory(row.path)) + " · " +
                                        archiveResourceFormat(row.path) + " · " + formatSize(row.size) +
                                        if (row.unsafePath) " · " + lfText("Ruta no segura") else "",
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (row.unsafePath) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (entry != null && entry.index in pendingEntryIndices) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        lfText("Modificado"),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            if (!row.isDirectory && row.duplicateCount > 1) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                ) {
                                    Text(
                                        lfText("Duplicado") + " " + row.duplicateOrdinal + "/" + row.duplicateCount,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                            if (row.isDirectory) {
                                Text("›", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
            }
            ArchiveFastScrollRail(
                listState = listState,
                itemCount = rows.size,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(24.dp)
                    .fillMaxHeight()
            )
        }

        if (!multiSelectMode) selectedEntry?.let { entry ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(
                    modifier = Modifier
                        .padding(12.dp)
                        .heightIn(max = LocalConfiguration.current.screenHeightDp.dp * if (previewExpanded) 0.44f else 0.14f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            lfText("Recurso seleccionado"),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall
                        )
                        TextButton(onClick = { previewExpanded = !previewExpanded }) {
                            Text(lfText(if (previewExpanded) "Contraer" else "Expandir"))
                        }
                    }
                    Text(entry.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                    Text(
                        "#" + entry.index + " · " + formatSize(entry.size) +
                            if (entry.unsafePath) " · " + lfText("Ruta no segura") else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (entry.unsafePath) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = !entry.isDirectory && entry.size <= LumpArchiveReader.MAX_ZIP_ENTRY_BYTES,
                            onClick = { onExportEntry(entry) },
                            modifier = Modifier.weight(1f)
                        ) { Text(lfText("Exportar")) }
                        OutlinedButton(
                            enabled = !entry.isDirectory && !entry.unsafePath &&
                                entry.size <= LumpArchiveReader.MAX_SELECTED_ENTRY_BYTES,
                            onClick = { onReplaceEntry(entry) },
                            modifier = Modifier.weight(1f)
                        ) { Text(lfText("Reemplazar")) }
                    }
                    if (previewExpanded) {
                        if (preview?.bitmap != null &&
                            ArchiveImageEditor.isSupportedPngName(entry.name)
                        ) {
                            OutlinedButton(
                                enabled = !entry.unsafePath &&
                                    entry.size in 1L..ArchiveImageEditor.MAX_IMAGE_BYTES,
                                onClick = { onEditImage(entry) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(lfText("Editar imagen"))
                            }
                            if (entry.size > ArchiveImageEditor.MAX_IMAGE_BYTES) {
                                Text(
                                    lfText("El PNG supera el límite de 64 MB para edición."),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (preview?.text != null) {
                            OutlinedButton(
                                enabled = !preview.truncated &&
                                    entry.size <= MAX_EDITABLE_ARCHIVE_TEXT_BYTES &&
                                    !entry.unsafePath,
                                onClick = { onEditEntry(entry, preview) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(lfText("Editar texto"))
                            }
                            if (entry.size > MAX_EDITABLE_ARCHIVE_TEXT_BYTES || preview.truncated) {
                                Text(
                                    lfText("Solo se pueden editar textos completos de hasta 256 KB."),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        Text(lfText("Vista previa"), style = MaterialTheme.typography.titleSmall)
                        when {
                            previewLoading -> Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator()
                            }
                            preview?.bitmap != null -> Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    lfText(preview.message ?: "Vista previa de imagen."),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Image(
                                    bitmap = preview.bitmap.asImageBitmap(),
                                    contentDescription = entry.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
                                )
                            }
                            preview?.audio == true -> Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    lfText(preview.message ?: "Recurso de audio compatible."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val isCurrentAudio = audioPlaybackEntryIndex == entry.index
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        enabled = !entry.unsafePath &&
                                            entry.size in 1L..ArchivePreviewLoader.MAX_AUDIO_PREVIEW_BYTES &&
                                            !(isCurrentAudio && audioPlaybackState == "loading"),
                                        onClick = { onToggleAudioPlayback(entry) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            lfText(
                                                when {
                                                    isCurrentAudio && audioPlaybackState == "loading" -> "Cargando audio…"
                                                    isCurrentAudio && audioPlaybackState == "playing" -> "Pausar audio"
                                                    isCurrentAudio && audioPlaybackState == "paused" -> "Reanudar audio"
                                                    else -> "Reproducir audio"
                                                }
                                            )
                                        )
                                    }
                                    if (isCurrentAudio && audioPlaybackState in setOf("playing", "paused", "loading")) {
                                        TextButton(onClick = onStopAudioPlayback) {
                                            Text(lfText("Detener audio"))
                                        }
                                    }
                                }
                                if (isCurrentAudio && audioPlaybackStatus != null) {
                                    Text(
                                        lfText(audioPlaybackStatus),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            preview?.text != null -> Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (preview.truncated) {
                                    Text(
                                        lfText("La vista previa muestra solamente los primeros 512 KB."),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                SelectionContainer {
                                    Text(
                                        text = preview.text,
                                        modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                            else -> Text(
                                lfText(preview?.message ?: "Selecciona una imagen o un archivo de texto compatible."),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ArchiveTextEditorDialog(
    entryName: String,
    text: String,
    encodingName: String,
    editorError: String?,
    onTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .height(screenHeight * 0.88f),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    lfText("Editar texto"),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    entryName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
                Text(
                    lfText("Codificación conservada: ") + encodingName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                editorError?.let { error ->
                    Text(
                        lfText(error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace
                    ),
                    minLines = 10,
                    maxLines = Int.MAX_VALUE,
                    placeholder = { Text(lfText("Contenido del recurso")) }
                )
                Text(
                    text = text.length.toString() + " " + lfText("caracteres"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(lfText("Cancelar"))
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onSave
                    ) {
                        Text(lfText("Guardar cambios"))
                    }
                }
            }
        }
    }
}
