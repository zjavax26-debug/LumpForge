package com.lumpforge.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    val duplicateOrdinal: Int = 1
)

internal fun buildArchiveBrowserRows(
    archive: LumpArchiveIndex,
    prefix: String
): List<ArchiveBrowserRow> {
    val folders = LinkedHashMap<String, ArchiveBrowserRow>()
    val files = ArrayList<ArchiveBrowserRow>()
    val duplicateOrdinals = HashMap<String, Int>()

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
                name = if (occurrence > 1) remainder + " (" + occurrence + ")" else remainder,
                path = rawPath,
                isDirectory = false,
                entry = entry,
                size = entry.size,
                duplicateOrdinal = occurrence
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
    onUp: () -> Unit,
    onOpenArchive: (BrowserEntry) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    lfText(if (currentFolder == null) "Almacenamientos disponibles" else currentFolder.name),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1
                )
                Text(
                    lfText(currentFolder?.absolutePath ?: "Almacenamientos"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            if (currentFolder != null) {
                OutlinedButton(onClick = onUp) {
                    Text(lfText("Subir nivel"))
                }
            }
        }
        HorizontalDivider()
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
                items(entries, key = { it.directFile?.absolutePath ?: it.document.uri.toString() }) { entry ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val file = entry.directFile ?: return@clickable
                                if (entry.isDirectory) onNavigate(file) else onOpenArchive(entry)
                            },
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                if (entry.isDirectory) "📁" else "🧩",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                                Text(
                                    lfText(if (entry.isDirectory) "Carpeta" else formatSize(entry.size)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                if (entry.isDirectory) "›" else lfText("Abrir"),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
            }
        }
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
    onToggleAudioPlayback: (LumpArchiveEntry) -> Unit,
    onStopAudioPlayback: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onGoUp: () -> Unit,
    onSelectEntry: (LumpArchiveEntry) -> Unit,
    onExportEntry: (LumpArchiveEntry) -> Unit,
    onReplaceEntry: (LumpArchiveEntry) -> Unit,
    onEditEntry: (LumpArchiveEntry, ArchivePreviewResult) -> Unit,
    onEditImage: (LumpArchiveEntry) -> Unit
) {
    val rows = remember(archive, currentPrefix) {
        buildArchiveBrowserRows(archive, currentPrefix)
    }
    Column(modifier = Modifier.fillMaxSize()) {
        statusMessage?.let {
            Text(
                lfText(it),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "PK3 / ZIP · " + formatSize(archive.fileSize),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    lfText("Archivos: ") + archive.entries.count { !it.isDirectory } +
                        " · " + lfText("Grupos duplicados: ") + archive.duplicates.size +
                        " · " + formatSize(archive.expandedSize) + " " + lfText("descomprimido"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (archive.duplicateEntryCount > 0) {
                    Text(
                        archive.duplicateEntryCount.toString() + " · " +
                            lfText("Las entradas repetidas se conservan como recursos separados."),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                lfText("Contenido") + if (currentPrefix.isEmpty()) "" else " / " + currentPrefix.trimEnd('/'),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1
            )
            if (currentPrefix.isNotEmpty()) {
                TextButton(onClick = onGoUp) { Text(lfText("Subir nivel")) }
            }
        }
        HorizontalDivider()
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(rows, key = { it.key }) { row ->
                val selected = selectedEntry?.index == row.entry?.index
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (row.isDirectory) onOpenFolder(row.path)
                            else row.entry?.let(onSelectEntry)
                        },
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(if (row.isDirectory) "📁" else if (row.unsafePath) "⚠️" else "📄")
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                row.name,
                                maxLines = 1,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                if (row.isDirectory) lfText("Carpeta")
                                else "#" + (row.entry?.index?.toString() ?: "-") + " · " + formatSize(row.size) +
                                    if (row.unsafePath) " · " + lfText("Ruta no segura") else "",
                                maxLines = 1,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (row.unsafePath) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (row.isDirectory) {
                            Text("›", color = MaterialTheme.colorScheme.primary)
                        } else if (row.duplicateOrdinal > 1) {
                            Text(
                                lfText("Duplicado"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
        selectedEntry?.let { entry ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(
                    modifier = Modifier
                        .padding(14.dp)
                        .heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.46f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(lfText("Recurso seleccionado"), style = MaterialTheme.typography.titleSmall)
                    Text(entry.name, style = MaterialTheme.typography.bodyMedium)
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
