package com.lumpforge.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaPlayer
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    var resumeSignal by mutableIntStateOf(0)
        private set

    override fun onResume() {
        super.onResume()
        resumeSignal++
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LumpForgeRoot()
        }
    }
}

@Composable
private fun LumpForgeRoot() {
    val context = LocalContext.current
    val preferences = remember {
        context.getSharedPreferences("lumpforge_workspace", Context.MODE_PRIVATE)
    }
    var themeMode by remember {
        mutableStateOf(preferences.getString("theme_mode", "dark") ?: "dark")
    }
    LumpForgeTheme(themeMode) {
        LumpForgeApp(
            themeMode = themeMode,
            onThemeModeChange = { mode ->
                themeMode = mode
                preferences.edit().putString("theme_mode", mode).apply()
            }
        )
    }
}

private const val AUDIO_ENGINE_BIND_ACTION = "com.lumpforge.audioengine.BIND"
private const val AUDIO_ENGINE_API_VERSION_KEY = "com.lumpforge.audioengine.API_VERSION"
private const val AUDIO_ENGINE_ID_KEY = "com.lumpforge.audioengine.ENGINE_ID"
private const val AUDIO_ENGINE_NAME_KEY = "com.lumpforge.audioengine.ENGINE_NAME"
private const val AUDIO_ENGINE_REQUIRES_SF2_KEY = "com.lumpforge.audioengine.REQUIRES_SF2"
private const val AUDIO_ENGINE_SUPPORTED_API = 1

private data class InstalledAudioEngine(
    val packageName: String,
    val serviceName: String,
    val engineId: String,
    val displayName: String,
    val versionName: String,
    val versionCode: Long,
    val serviceEnabled: Boolean,
    val serviceExported: Boolean,
    val servicePermission: String?,
    val apiVersion: Int,
    val requiresSoundFont: Boolean
)

private fun signingCertificateDigests(
    packageManager: PackageManager,
    packageName: String
): Set<String> {
    val packageInfo = packageManager.getPackageInfo(
        packageName,
        PackageManager.GET_SIGNING_CERTIFICATES
    )
    val signers = packageInfo.signingInfo?.apkContentsSigners
        ?: return emptySet()
    return signers.mapNotNull { signature ->
        runCatching {
            MessageDigest.getInstance("SHA-256")
                .digest(signature.toByteArray())
                .joinToString("") { byte -> "%02x".format(byte) }
        }.getOrNull()
    }.toSet()
}

private fun findInstalledAudioEngines(context: Context): List<InstalledAudioEngine> {
    val packageManager = context.packageManager
    val trustedSignatures = runCatching {
        signingCertificateDigests(packageManager, context.packageName)
    }.getOrDefault(emptySet())
    if (trustedSignatures.isEmpty()) return emptyList()

    return runCatching {
        packageManager.queryIntentServices(
            Intent(AUDIO_ENGINE_BIND_ACTION),
            PackageManager.GET_META_DATA
        ).mapNotNull { resolveInfo ->
            val service = resolveInfo.serviceInfo ?: return@mapNotNull null
            val metadata = service.metaData ?: return@mapNotNull null
            val apiVersion = metadata.getInt(AUDIO_ENGINE_API_VERSION_KEY, 0)
            if (apiVersion != AUDIO_ENGINE_SUPPORTED_API) return@mapNotNull null

            val pluginSignatures = runCatching {
                signingCertificateDigests(packageManager, service.packageName)
            }.getOrDefault(emptySet())
            if (pluginSignatures.isEmpty() || pluginSignatures != trustedSignatures) {
                return@mapNotNull null
            }

            val engineId = metadata.getString(AUDIO_ENGINE_ID_KEY)
                ?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val displayName = metadata.getString(AUDIO_ENGINE_NAME_KEY)
                ?.takeIf { it.isNotBlank() }
                ?: packageManager.getApplicationLabel(service.applicationInfo).toString()

            val addonPackageInfo = packageManager.getPackageInfo(service.packageName, 0)
            InstalledAudioEngine(
                packageName = service.packageName,
                serviceName = service.name,
                engineId = engineId,
                displayName = displayName,
                versionName = addonPackageInfo.versionName ?: "desconocida",
                versionCode = addonPackageInfo.longVersionCode,
                serviceEnabled = service.enabled && service.applicationInfo.enabled,
                serviceExported = service.exported,
                servicePermission = service.permission,
                apiVersion = apiVersion,
                requiresSoundFont = metadata.getBoolean(
                    AUDIO_ENGINE_REQUIRES_SF2_KEY,
                    false
                )
            )
        }.distinctBy { it.packageName to it.serviceName }
            .sortedBy { it.displayName.lowercase(Locale.ROOT) }
    }.getOrDefault(emptyList())
}

internal data class BrowserEntry(
    val document: DocumentFile,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val mimeType: String?,
    val directFile: File? = null
)

private data class PendingArchiveEdit(
    val entryIndex: Int,
    val entryName: String,
    val replacementBytes: ByteArray,
    val removeDuplicateSiblings: Boolean
)

private data class ArchiveEditSession(
    val tabId: String,
    val fileName: String,
    val isWad: Boolean,
    val sourceFile: File,
    val originalFile: File?,
    val originalDocument: DocumentFile,
    val pendingChanges: List<PendingArchiveEdit>
)

private data class CachedZipArchive(
    val sourceKey: String,
    val index: LumpArchiveIndex,
    val backingFile: File,
    val ownedCacheFile: File?
)

private data class WadLumpSource(val file: BrowserEntry, val lump: WadLump)

private data class LoadedBaseWad(
    val file: BrowserEntry,
    val archive: WadArchive,
    val palette: ByteArray?
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LumpForgeApp(
    themeMode: String,
    onThemeModeChange: (String) -> Unit
) {
    val context = LocalContext.current
    val audioPreferences = remember {
        context.getSharedPreferences("lumpforge_audio", Context.MODE_PRIVATE)
    }
    val activityResumeSignal = (context as? MainActivity)?.resumeSignal ?: 0
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var topMenuExpanded by remember { mutableStateOf(false) }
    var showAppSettings by remember { mutableStateOf(false) }
    var showLargeAccessDialog by remember {
        mutableStateOf(!Environment.isExternalStorageManager())
    }
    var hasAllFilesAccess by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    var showExitConfirmation by remember { mutableStateOf(false) }
    var largeCurrentFolder by remember { mutableStateOf<File?>(null) }
    var largeEntries by remember { mutableStateOf<List<BrowserEntry>>(emptyList()) }
    var isLoadingLargeEntries by remember { mutableStateOf(false) }
    var openWorkspaceTabs by remember { mutableStateOf<List<WorkspaceTab>>(emptyList()) }
    var activeWorkspaceTabId by remember { mutableStateOf("home") }
    var openedZip by remember { mutableStateOf<BrowserEntry?>(null) }
    var zipArchive by remember { mutableStateOf<LumpArchiveIndex?>(null) }
    var zipBackingFile by remember { mutableStateOf<File?>(null) }
    var zipOwnedCacheFile by remember { mutableStateOf<File?>(null) }
    var zipArchivesByTab by remember { mutableStateOf<Map<String, CachedZipArchive>>(emptyMap()) }
    var zipLoadError by remember { mutableStateOf<String?>(null) }
    var isLoadingZip by remember { mutableStateOf(false) }
    var zipFolderPrefix by remember { mutableStateOf("") }
    var selectedArchiveEntry by remember { mutableStateOf<LumpArchiveEntry?>(null) }
    var selectedArchiveEntryIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var pendingZipBatchExportEntries by remember { mutableStateOf<List<LumpArchiveEntry>>(emptyList()) }
    var pendingZipBatchExportSource by remember { mutableStateOf<File?>(null) }
    var zipPreviewResult by remember { mutableStateOf<ArchivePreviewResult?>(null) }
    var isLoadingZipPreview by remember { mutableStateOf(false) }
    var archiveAudioPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var archiveAudioTempFile by remember { mutableStateOf<File?>(null) }
    var archiveAudioEntryIndex by remember { mutableIntStateOf(-1) }
    var archiveAudioPlaybackState by remember { mutableStateOf("stopped") }
    var archiveAudioStatus by remember { mutableStateOf<String?>(null) }
    var archiveAudioLoadJob by remember { mutableStateOf<Job?>(null) }
    var archiveAudioRequestToken by remember { mutableIntStateOf(0) }
    var showZipTextEditor by remember { mutableStateOf(false) }
    var showZipImageEditor by remember { mutableStateOf(false) }
    var isLoadingZipImageEditor by remember { mutableStateOf(false) }
    var zipImageEditorEntry by remember { mutableStateOf<LumpArchiveEntry?>(null) }
    var zipImageEditorBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var zipImageEditorSource by remember { mutableStateOf<File?>(null) }
    var zipImageEditorFormat by remember { mutableStateOf("PNG") }
    var zipImageEditorPalette by remember { mutableStateOf<ByteArray?>(null) }
    var zipImageEditorLeftOffset by remember { mutableIntStateOf(0) }
    var zipImageEditorTopOffset by remember { mutableIntStateOf(0) }
    var zipImageEditorOriginalFile by remember { mutableStateOf<File?>(null) }
    var zipImageEditorOriginalDocument by remember { mutableStateOf<DocumentFile?>(null) }
    var zipImageEditorHasDuplicates by remember { mutableStateOf(false) }
    var zipImageEditorLoadToken by remember { mutableIntStateOf(0) }
    var zipTextEditorEntry by remember { mutableStateOf<LumpArchiveEntry?>(null) }
    var zipTextEditorDraft by remember { mutableStateOf("") }
    var zipTextEditorEncoding by remember { mutableStateOf("UTF-8") }
    var zipTextEditorBom by remember { mutableStateOf(byteArrayOf()) }
    var zipTextEditorError by remember { mutableStateOf<String?>(null) }
    var pendingZipExportEntry by remember { mutableStateOf<LumpArchiveEntry?>(null) }
    var pendingZipExportSource by remember { mutableStateOf<File?>(null) }
    var pendingZipReplaceEntry by remember { mutableStateOf<LumpArchiveEntry?>(null) }
    var pendingZipReplaceSource by remember { mutableStateOf<File?>(null) }
    var pendingZipOriginalFile by remember { mutableStateOf<File?>(null) }
    var pendingZipOriginalDocument by remember { mutableStateOf<DocumentFile?>(null) }
    var pendingZipReplacementBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingZipSaveCopyFile by remember { mutableStateOf<File?>(null) }
    var pendingZipSaveCopyName by remember { mutableStateOf<String?>(null) }
    var pendingArchiveEditsByTab by remember {
        mutableStateOf<Map<String, ArchiveEditSession>>(emptyMap())
    }
    var isSavingArchiveChanges by remember { mutableStateOf(false) }
    var showPendingEditsDialog by remember { mutableStateOf(false) }
    var showDiscardPendingDialog by remember { mutableStateOf(false) }
    var zipStatusMessage by remember { mutableStateOf<String?>(null) }
    var showZipDuplicateDialog by remember { mutableStateOf(false) }
    var showZipSaveDialog by remember { mutableStateOf(false) }
    var showZipOverwriteDialog by remember { mutableStateOf(false) }
    var soundFontUriString by remember {
        mutableStateOf(audioPreferences.getString("soundfont_uri", null))
    }
    var soundFontDisplayName by remember {
        mutableStateOf(audioPreferences.getString("soundfont_name", null))
    }
    var installedAudioEngines by remember {
        mutableStateOf(findInstalledAudioEngines(context))
    }
    var selectedAudioEnginePackage by remember {
        mutableStateOf(audioPreferences.getString("selected_audio_engine_package", null))
    }
    var audioEngineClient by remember { mutableStateOf<AudioEngineClient?>(null) }
    var showAudioSettings by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var midiPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var activeMidiFile by remember { mutableStateOf<File?>(null) }
    var musicPlaybackMonitor by remember { mutableStateOf<Job?>(null) }
    var musicPlaybackState by remember { mutableStateOf("stopped") }
    var playingMusicIndex by remember { mutableStateOf<Int?>(null) }
    var playingMusicWadUri by remember { mutableStateOf<String?>(null) }
    var openedWad by remember { mutableStateOf<BrowserEntry?>(null) }
    var wadArchive by remember { mutableStateOf<WadArchive?>(null) }
    var wadArchiveIndex by remember { mutableStateOf<LumpArchiveIndex?>(null) }
    var wadBackingFile by remember { mutableStateOf<File?>(null) }
    var wadOwnedCacheFile by remember { mutableStateOf<File?>(null) }
    var wadIndexError by remember { mutableStateOf<String?>(null) }
    var selectedLump by remember { mutableStateOf<WadLump?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var wadTextPreview by remember { mutableStateOf<ArchivePreviewResult?>(null) }
    var mapPreviewData by remember { mutableStateOf<WadMapPreviewData?>(null) }
    var previewMessage by remember { mutableStateOf("Selecciona un recurso para intentar previsualizarlo.") }
    var loadedBaseWads by remember { mutableStateOf<List<LoadedBaseWad>>(emptyList()) }
    var wadTextures by remember { mutableStateOf<List<WadTextureDefinition>>(emptyList()) }
    var wadResourceFormats by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var selectedTexture by remember { mutableStateOf<WadTextureDefinition?>(null) }
    var soundPlaybackJob by remember { mutableStateOf<Job?>(null) }
    var playingSoundIndex by remember { mutableStateOf<Int?>(null) }
    var musicMidiBytes by remember { mutableStateOf<ByteArray?>(null) }
    var musicDetails by remember { mutableStateOf<String?>(null) }
    var pendingMidiBytes by remember { mutableStateOf<ByteArray?>(null) }
    val coroutineScope = rememberCoroutineScope()

    fun clearPendingReplacementSelection() {
        pendingZipReplaceEntry = null
        pendingZipReplaceSource = null
        pendingZipOriginalFile = null
        pendingZipOriginalDocument = null
        pendingZipReplacementBytes = null
    }

    fun commitPendingArchiveChange(removeDuplicateSiblings: Boolean) {
        val entry = pendingZipReplaceEntry
        val source = pendingZipReplaceSource
        val replacement = pendingZipReplacementBytes
        val document = pendingZipOriginalDocument
            ?: if (openedWad != null) openedWad?.document else openedZip?.document
        if (entry == null || source == null || replacement == null || document == null) {
            zipLoadError = "No se pudo registrar el cambio pendiente."
            clearPendingReplacementSelection()
            return
        }
        if (activeWorkspaceTabId == "home") {
            zipLoadError = "Abre un WAD o PK3 antes de registrar cambios."
            clearPendingReplacementSelection()
            return
        }

        val tabId = activeWorkspaceTabId
        val existing = pendingArchiveEditsByTab[tabId]
        val change = PendingArchiveEdit(
            entryIndex = entry.index,
            entryName = entry.name,
            replacementBytes = replacement,
            removeDuplicateSiblings = removeDuplicateSiblings,
        )
        val sourceFile = existing?.sourceFile ?: source
        val originalDocument = existing?.originalDocument ?: document
        val originalFile = existing?.originalFile ?: pendingZipOriginalFile
        val updatedChanges = existing?.pendingChanges.orEmpty()
            .filterNot { it.entryIndex == entry.index } + change
        val session = ArchiveEditSession(
            tabId = tabId,
            fileName = existing?.fileName ?: (if (openedWad != null) openedWad?.name else openedZip?.name)
                ?: document.name ?: sourceFile.name,
            isWad = existing?.isWad ?: (openedWad != null),
            sourceFile = sourceFile,
            originalFile = originalFile,
            originalDocument = originalDocument,
            pendingChanges = updatedChanges
        )
        pendingArchiveEditsByTab = pendingArchiveEditsByTab + (tabId to session)
        zipLoadError = null
        zipStatusMessage = "${updatedChanges.size} cambio(s) pendiente(s). Usa «Guardar cambios» en el menú lateral."
        clearPendingReplacementSelection()
    }

    fun cleanupUnreferencedSessionCache(session: ArchiveEditSession) {
        val source = session.sourceFile
        if (source.parentFile != context.cacheDir) return
        val isCurrentBacking = source == zipBackingFile || source == wadBackingFile ||
            source == zipOwnedCacheFile || source == wadOwnedCacheFile
        val isReferencedByAnotherSession = pendingArchiveEditsByTab.values.any {
            it.tabId != session.tabId && it.sourceFile == source
        }
        if (!isCurrentBacking && !isReferencedByAnotherSession) source.delete()
    }

    fun discardPendingArchiveEntry(entryIndex: Int) {
        val tabId = activeWorkspaceTabId
        val session = pendingArchiveEditsByTab[tabId] ?: return
        val remaining = session.pendingChanges.filterNot { it.entryIndex == entryIndex }
        pendingArchiveEditsByTab = if (remaining.isEmpty()) {
            pendingArchiveEditsByTab - tabId
        } else {
            pendingArchiveEditsByTab + (tabId to session.copy(pendingChanges = remaining))
        }
        if (remaining.isEmpty()) {
            cleanupUnreferencedSessionCache(session)
            showPendingEditsDialog = false
            zipLoadError = null
            zipStatusMessage = "Se descartaron todos los cambios pendientes."
        } else {
            zipStatusMessage = "Cambio descartado. Quedan ${remaining.size} cambio(s) pendiente(s)."
        }
    }

    fun discardAllActiveArchiveEdits() {
        val tabId = activeWorkspaceTabId
        val removed = pendingArchiveEditsByTab[tabId]
        pendingArchiveEditsByTab = pendingArchiveEditsByTab - tabId
        showDiscardPendingDialog = false
        showPendingEditsDialog = false
        if (removed != null) {
            cleanupUnreferencedSessionCache(removed)
            zipLoadError = null
            zipStatusMessage = "Se descartaron ${removed.pendingChanges.size} cambio(s) pendiente(s)."
        }
    }

    fun zipSourceKey(entry: BrowserEntry): String =
        entry.directFile?.let {
            it.absolutePath + "|" + it.length() + "|" + it.lastModified()
        } ?: (
            entry.document.uri.toString() + "|" +
                entry.document.length() + "|" + entry.document.lastModified()
            )

    fun restoreOrPrepareZipTab(tab: WorkspaceTab) {
        if (tab.format != "PK3/ZIP") {
            zipArchive = null
            zipBackingFile = null
            zipOwnedCacheFile = null
            isLoadingZip = false
            return
        }
        val sourceKey = zipSourceKey(tab.entry)
        val cached = zipArchivesByTab[tab.id]
        if (cached != null &&
            cached.sourceKey == sourceKey &&
            cached.backingFile.isFile &&
            cached.backingFile.canRead()
        ) {
            zipBackingFile = cached.backingFile
            zipOwnedCacheFile = cached.ownedCacheFile
            zipArchive = cached.index
            isLoadingZip = false
            zipLoadError = null
        } else {
            zipBackingFile = null
            zipOwnedCacheFile = null
            zipArchive = null
            isLoadingZip = true
            zipLoadError = null
        }
    }

    fun returnToHomeTab() {
        activeWorkspaceTabId = "home"
        openedWad = null
        openedZip = null
        selectedArchiveEntry = null
        zipFolderPrefix = ""
        largeCurrentFolder = null
    }

    fun returnToPreviousFolder() {
        val activeTab = openWorkspaceTabs.firstOrNull { it.id == activeWorkspaceTabId }
        val parent = activeTab?.entry?.directFile?.parentFile
        if (parent != null) largeCurrentFolder = parent
        activeWorkspaceTabId = "home"
        openedWad = null
        openedZip = null
        selectedArchiveEntry = null
        selectedArchiveEntryIndices = emptySet()
        zipFolderPrefix = ""
    }

    fun openArchiveTab(entry: BrowserEntry) {
        val extension = entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (extension !in setOf("wad", "pk3", "zip")) return
        val id = entry.directFile?.absolutePath ?: entry.document.uri.toString()
        val format = if (extension == "wad") "WAD" else "PK3/ZIP"
        val tab = WorkspaceTab(id, entry.name, format, entry)
        openWorkspaceTabs = openWorkspaceTabs.filterNot { it.id == id } + tab
        activeWorkspaceTabId = id
        zipLoadError = null
        zipStatusMessage = null
        restoreOrPrepareZipTab(tab)
        selectedArchiveEntry = null
        selectedArchiveEntryIndices = emptySet()
        zipFolderPrefix = ""
        if (extension == "wad") {
            openedZip = null
            openedWad = entry
        } else {
            openedWad = null
            openedZip = entry
        }
    }

    fun activateWorkspaceTab(tabId: String) {
        if (tabId == "home") {
            returnToHomeTab()
            return
        }
        val tab = openWorkspaceTabs.firstOrNull { it.id == tabId } ?: return
        activeWorkspaceTabId = tabId
        zipLoadError = null
        zipStatusMessage = null
        restoreOrPrepareZipTab(tab)
        selectedArchiveEntry = null
        selectedArchiveEntryIndices = emptySet()
        zipFolderPrefix = ""
        if (tab.format == "WAD") {
            openedZip = null
            openedWad = tab.entry
        } else {
            openedWad = null
            openedZip = tab.entry
        }
    }

    fun closeWorkspaceTab(tabId: String) {
        if (pendingArchiveEditsByTab.containsKey(tabId)) {
            activateWorkspaceTab(tabId)
            zipLoadError = "Esta pestaña tiene cambios pendientes. Guárdalos o descártalos desde el menú lateral antes de cerrarla."
            return
        }
        val cached = zipArchivesByTab[tabId]
        zipArchivesByTab = zipArchivesByTab - tabId
        if (cached?.ownedCacheFile != null &&
            zipArchivesByTab.values.none { it.ownedCacheFile == cached.ownedCacheFile }
        ) cached.ownedCacheFile.delete()
        openWorkspaceTabs = openWorkspaceTabs.filterNot { it.id == tabId }
        if (activeWorkspaceTabId == tabId) returnToHomeTab()
    }
    var isLoading by remember { mutableStateOf(false) }
    var isSavingMap by remember { mutableStateOf(false) }
    var pendingMapToSelect by remember { mutableStateOf<String?>(null) }

    suspend fun stopCurrentMusic() {
        musicPlaybackMonitor?.cancel()
        musicPlaybackMonitor = null
        val remoteEngine = audioEngineClient
        audioEngineClient = null
        // Release the bound-only companion when Stop is pressed.
        remoteEngine?.close()
        val player = midiPlayer
        midiPlayer = null
        val midiFile = activeMidiFile
        activeMidiFile = null
        musicPlaybackState = "stopped"
        playingMusicIndex = null
        playingMusicWadUri = null
        if (player != null) {
            withContext(Dispatchers.IO) {
                runCatching { player.stop() }
                runCatching { player.release() }
            }
        }
        midiFile?.delete()
    }

    fun watchMusicPlayback(player: MediaPlayer) {
        musicPlaybackMonitor?.cancel()
        musicPlaybackMonitor = coroutineScope.launch {
            delay(350)
            while (isActive && midiPlayer === player && musicPlaybackState == "playing") {
                val stillPlaying = runCatching {
                    withContext(Dispatchers.IO) { player.isPlaying }
                }.getOrDefault(false)

                if (!stillPlaying) {
                    val finishedFile = activeMidiFile
                    activeMidiFile = null
                    midiPlayer = null
                    playingMusicIndex = null
                    playingMusicWadUri = null
                    musicPlaybackState = "completed"
                    withContext(Dispatchers.IO) {
                        runCatching { player.release() }
                    }
                    finishedFile?.delete()
                    previewMessage = "Reproducción musical finalizada."
                    break
                }
                delay(180)
            }
        }
    }
    fun finishArchiveAudio(player: MediaPlayer, terminalState: String, message: String) {
        if (archiveAudioPlayer !== player) {
            runCatching { player.release() }
            return
        }
        archiveAudioPlayer = null
        runCatching { player.release() }
        archiveAudioTempFile?.delete()
        archiveAudioTempFile = null
        archiveAudioEntryIndex = -1
        archiveAudioPlaybackState = terminalState
        archiveAudioStatus = message
    }

    fun stopArchiveAudio(message: String? = null) {
        archiveAudioRequestToken++
        archiveAudioLoadJob?.cancel()
        archiveAudioLoadJob = null
        val player = archiveAudioPlayer
        archiveAudioPlayer = null
        if (player != null) {
            runCatching { if (player.isPlaying) player.stop() }
            runCatching { player.release() }
        }
        archiveAudioTempFile?.delete()
        archiveAudioTempFile = null
        archiveAudioEntryIndex = -1
        archiveAudioPlaybackState = "stopped"
        archiveAudioStatus = message
    }

    fun toggleArchiveAudioPlayback(entry: LumpArchiveEntry) {
        val currentPlayer = archiveAudioPlayer
        if (archiveAudioEntryIndex == entry.index && currentPlayer != null) {
            try {
                when (archiveAudioPlaybackState) {
                    "playing" -> {
                        currentPlayer.pause()
                        archiveAudioPlaybackState = "paused"
                        archiveAudioStatus = "Audio en pausa."
                    }
                    "paused" -> {
                        currentPlayer.start()
                        archiveAudioPlaybackState = "playing"
                        archiveAudioStatus = "Reproduciendo audio."
                    }
                    else -> return
                }
            } catch (error: Exception) {
                finishArchiveAudio(
                    currentPlayer,
                    "error",
                    error.localizedMessage ?: "No se pudo reproducir este audio."
                )
            }
            return
        }

        val source = zipBackingFile
        if (source == null || entry.unsafePath ||
            entry.size !in 1L..ArchivePreviewLoader.MAX_AUDIO_PREVIEW_BYTES ||
            !ArchivePreviewLoader.isAudioFileName(entry.name)
        ) {
            archiveAudioPlaybackState = "error"
            archiveAudioStatus = "El audio está vacío o supera el límite de 64 MB."
            return
        }

        stopArchiveAudio()
        val requestToken = archiveAudioRequestToken
        archiveAudioEntryIndex = entry.index
        archiveAudioPlaybackState = "loading"
        archiveAudioStatus = "Cargando audio…"

        lateinit var loadJob: Job
        loadJob = coroutineScope.launch(start = CoroutineStart.LAZY) {
            var stagedFile: File? = null
            try {
                stopCurrentMusic()
                soundPlaybackJob?.cancel()
                soundPlaybackJob = null
                playingSoundIndex = null

                val preparedFile = withContext(Dispatchers.IO) {
                    val suffix = entry.name.substringAfterLast('.', "audio")
                        .lowercase(Locale.ROOT)
                        .filter { it.isLetterOrDigit() }
                        .take(8)
                        .ifBlank { "audio" }
                    val temp = File.createTempFile(
                        "lumpforge-audio-", "." + suffix, context.cacheDir
                    )
                    try {
                        LumpArchiveReader.copyEntryToFile(source, entry, temp)
                        require(temp.length() == entry.size) {
                            "El audio cambió o no se pudo copiar completo desde el archivo."
                        }
                        currentCoroutineContext().ensureActive()
                        temp
                    } catch (error: Exception) {
                        temp.delete()
                        throw error
                    }
                }
                stagedFile = preparedFile
                if (requestToken != archiveAudioRequestToken) {
                    preparedFile.delete()
                    return@launch
                }

                val player = MediaPlayer()
                archiveAudioPlayer = player
                archiveAudioTempFile = preparedFile
                player.setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_GAME)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                player.setDataSource(preparedFile.absolutePath)
                player.setOnPreparedListener { readyPlayer ->
                    if (requestToken == archiveAudioRequestToken && archiveAudioPlayer === readyPlayer) {
                        try {
                            readyPlayer.start()
                            archiveAudioPlaybackState = "playing"
                            archiveAudioStatus = "Reproduciendo audio."
                        } catch (error: Exception) {
                            finishArchiveAudio(
                                readyPlayer,
                                "error",
                                error.localizedMessage ?: "No se pudo reproducir este audio."
                            )
                        }
                    } else {
                        runCatching { readyPlayer.release() }
                    }
                }
                player.setOnCompletionListener { completedPlayer ->
                    finishArchiveAudio(completedPlayer, "completed", "Audio finalizado.")
                }
                player.setOnErrorListener { failedPlayer, _, _ ->
                    finishArchiveAudio(failedPlayer, "error", "No se pudo reproducir este audio.")
                    true
                }
                player.prepareAsync()
            } catch (cancelled: CancellationException) {
                stagedFile?.delete()
                throw cancelled
            } catch (error: Exception) {
                stagedFile?.delete()
                if (requestToken == archiveAudioRequestToken) {
                    val player = archiveAudioPlayer
                    if (player != null) {
                        finishArchiveAudio(
                            player,
                            "error",
                            error.localizedMessage ?: "No se pudo reproducir este audio."
                        )
                    } else {
                        archiveAudioEntryIndex = -1
                        archiveAudioPlaybackState = "error"
                        archiveAudioStatus = error.localizedMessage
                            ?: "No se pudo reproducir este audio."
                    }
                }
            } finally {
                if (archiveAudioLoadJob === loadJob) archiveAudioLoadJob = null
            }
        }
        archiveAudioLoadJob = loadJob
        loadJob.start()
    }

    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activityResumeSignal) {
        val granted = Environment.isExternalStorageManager()
        hasAllFilesAccess = granted
        if (granted) {
            showLargeAccessDialog = false
        } else {
            showLargeAccessDialog = true
            largeCurrentFolder = null
            largeEntries = emptyList()
        }
    }

    LaunchedEffect(hasAllFilesAccess, largeCurrentFolder, activityResumeSignal) {
        if (!hasAllFilesAccess || !Environment.isExternalStorageManager()) {
            largeEntries = emptyList()
            isLoadingLargeEntries = false
            return@LaunchedEffect
        }
        isLoadingLargeEntries = true
        try {
            val files = withContext(Dispatchers.IO) {
                val candidates = if (largeCurrentFolder == null) {
                    getLargeStorageRoots(context)
                } else {
                    largeCurrentFolder?.listFiles()?.filter { file ->
                        file.isDirectory || isSupportedArchiveFile(file)
                    }?.toList().orEmpty()
                }
                candidates
                    .filter { it.isDirectory || isSupportedArchiveFile(it) }
                    .sortedWith(
                        compareByDescending<File> { it.isDirectory }
                            .thenBy { it.name.lowercase(Locale.ROOT) }
                    )
            }
            largeEntries = files.map { file ->
                BrowserEntry(
                    document = DocumentFile.fromFile(file),
                    name = file.name.ifBlank { file.absolutePath },
                    isDirectory = file.isDirectory,
                    size = if (file.isFile) file.length() else 0L,
                    mimeType = null,
                    directFile = file
                )
            }
        } catch (error: Exception) {
            largeEntries = emptyList()
            loadError = error.localizedMessage ?: "No se pudo leer el almacenamiento."
        } finally {
            isLoadingLargeEntries = false
        }
    }

    LaunchedEffect(
        openedZip?.document?.uri?.toString(),
        openedZip?.directFile?.absolutePath,
        activeWorkspaceTabId
    ) {
        val source = openedZip
        if (source == null) {
            isLoadingZip = false
            return@LaunchedEffect
        }

        val sourceKey = zipSourceKey(source)
        val cached = zipArchivesByTab[activeWorkspaceTabId]
        if (cached != null &&
            cached.sourceKey == sourceKey &&
            cached.backingFile.isFile &&
            cached.backingFile.canRead()
        ) {
            zipBackingFile = cached.backingFile
            zipOwnedCacheFile = cached.ownedCacheFile
            zipArchive = cached.index
            zipLoadError = null
            isLoadingZip = false
            return@LaunchedEffect
        }

        isLoadingZip = true
        zipLoadError = null
        zipStatusMessage = null
        selectedArchiveEntry = null
        zipFolderPrefix = ""
        var stagedFile: File? = null
        try {
            val resolved = withContext(Dispatchers.IO) {
                val direct = source.directFile
                if (direct != null) {
                    require(direct.isFile && direct.canRead()) {
                        "Android no puede leer el archivo desde el almacenamiento."
                    }
                    direct
                } else {
                    val availableCacheBytes = context.cacheDir.usableSpace
                    require(source.size <= availableCacheBytes) {
                        "No hay espacio suficiente en la caché para preparar este PK3/ZIP."
                    }
                    val temp = File.createTempFile("lumpforge-pk3-", ".zip", context.cacheDir)
                    stagedFile = temp
                    val input = context.contentResolver.openInputStream(source.document.uri)
                        ?: throw IllegalStateException("Android no pudo abrir el archivo.")
                    input.use { sourceStream ->
                        temp.outputStream().buffered().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                val count = sourceStream.read(buffer)
                                if (count < 0) break
                                if (count == 0) continue
                                total += count.toLong()
                                require(total <= availableCacheBytes) {
                                    "No hay espacio suficiente en la caché para completar la copia del PK3/ZIP."
                                }
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    temp
                }
            }
            val parsed = withContext(Dispatchers.IO) { LumpArchiveReader.read(resolved) }
            val ownedCache = if (source.directFile == null) resolved else null
            zipBackingFile = resolved
            zipOwnedCacheFile = ownedCache
            zipArchive = parsed
            zipArchivesByTab = zipArchivesByTab + (
                activeWorkspaceTabId to CachedZipArchive(
                    sourceKey = sourceKey,
                    index = parsed,
                    backingFile = resolved,
                    ownedCacheFile = ownedCache
                )
            )
        } catch (cancelled: CancellationException) {
            stagedFile?.delete()
            throw cancelled
        } catch (error: Exception) {
            stagedFile?.delete()
            zipLoadError = error.localizedMessage ?: "No se pudo leer el archivo PK3/ZIP."
        } finally {
            isLoadingZip = false
        }
    }

    LaunchedEffect(zipBackingFile?.absolutePath, zipArchive, selectedArchiveEntry?.index) {
        stopArchiveAudio()
        val source = zipBackingFile
        val entry = selectedArchiveEntry
        zipPreviewResult = null
        if (source == null || entry == null) {
            isLoadingZipPreview = false
            return@LaunchedEffect
        }

        isLoadingZipPreview = true
        try {
            zipPreviewResult = withContext(Dispatchers.IO) {
                ArchivePreviewLoader.load(source, entry, context.cacheDir)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            zipPreviewResult = ArchivePreviewResult(
                message = error.localizedMessage ?: "No se pudo generar la vista previa del recurso."
            )
        } finally {
            isLoadingZipPreview = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            soundPlaybackJob?.cancel()
            musicPlaybackMonitor?.cancel()
            midiPlayer?.let { player ->
                runCatching { player.stop() }
                runCatching { player.release() }
            }
            audioEngineClient?.close()
            audioEngineClient = null
            activeMidiFile?.delete()
            archiveAudioLoadJob?.cancel()
            archiveAudioPlayer?.let { player ->
                runCatching { if (player.isPlaying) player.stop() }
                runCatching { player.release() }
            }
            archiveAudioTempFile?.delete()
            (zipArchivesByTab.values.mapNotNull { it.ownedCacheFile } + listOfNotNull(zipOwnedCacheFile))
                .distinctBy { it.absolutePath }
                .forEach { it.delete() }
            zipImageEditorBitmap?.recycle()
        }
    }

    LaunchedEffect(openedWad?.document?.uri, selectedLump?.index) {
        if (playingSoundIndex != null && playingSoundIndex != selectedLump?.index) {
            soundPlaybackJob?.cancel()
            soundPlaybackJob = null
            playingSoundIndex = null
        }
        if (playingMusicIndex != null &&
            (playingMusicIndex != selectedLump?.index ||
                playingMusicWadUri != openedWad?.document?.uri?.toString())
        ) {
            stopCurrentMusic()
        }
    }

    val toggleSoundPlayback: (WadLump) -> Unit = { soundLump ->
        stopArchiveAudio()
        val activeWad = openedWad
        if (playingSoundIndex == soundLump.index && soundPlaybackJob != null) {
            soundPlaybackJob?.cancel()
            soundPlaybackJob = null
            playingSoundIndex = null
            previewMessage = "Reproducción detenida."
        } else if (activeWad != null) {
            soundPlaybackJob?.cancel()
            playingSoundIndex = soundLump.index
            previewMessage = "Cargando efecto de sonido…"

            lateinit var playback: Job
            playback = coroutineScope.launch(start = CoroutineStart.LAZY) {
                try {
                    val sound = withContext(Dispatchers.IO) {
                        require(soundLump.size in 8L..(16L * 1024L * 1024L)) {
                            "El sonido está vacío o supera el límite de lectura."
                        }
                        val bytes = readWadBytes(
                            context, activeWad, soundLump.offset, soundLump.size.toInt()
                        )
                        WadSoundReader.parse(bytes)
                    }
                    previewMessage = "Reproduciendo DMX · ${sound.sampleRate} Hz · " +
                        String.format(Locale.getDefault(), "%.1f s", sound.durationMillis / 1000.0)
                    WadSoundPlayer.play(sound)
                    previewMessage = "Reproducción finalizada."
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    previewMessage = error.localizedMessage
                        ?: "No se pudo reproducir este sonido."
                } finally {
                    if (soundPlaybackJob === playback) {
                        soundPlaybackJob = null
                        playingSoundIndex = null
                    }
                }
            }
            soundPlaybackJob = playback
            playback.start()
        }
    }

    val soundFontPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                val displayName = SoundFontFileManager.displayName(context, uri)
                require(displayName.endsWith(".sf2", ignoreCase = true)) {
                    "Selecciona un archivo SoundFont con extensión .sf2."
                }
                coroutineScope.launch {
                    stopCurrentMusic()
                    soundFontUriString = uri.toString()
                    soundFontDisplayName = displayName
                    audioPreferences.edit()
                        .putString("soundfont_uri", uri.toString())
                        .putString("soundfont_name", displayName)
                        .apply()
                    previewMessage = "SoundFont seleccionado: $displayName."
                }
            } catch (error: Exception) {
                previewMessage = error.localizedMessage
                    ?: "No se pudo seleccionar el SoundFont."
            }
        }
    }

    val toggleMusicPlayback: () -> Unit = toggle@{
        stopArchiveAudio()
        // Claim the transition synchronously so rapid taps cannot launch multiple
        // overlapping PLAY requests before the coroutine gets its first turn.
        val stateAtClick = musicPlaybackState
        val remoteEngine = audioEngineClient
        val currentPlayer = midiPlayer
        if (stateAtClick == "loading" ||
            stateAtClick == "pausing" ||
            stateAtClick == "resuming" ||
            stateAtClick == "reconnecting"
        ) {
            return@toggle
        }

        when {
            remoteEngine != null && stateAtClick == "playing" -> {
                musicPlaybackState = "pausing"
                previewMessage = "Solicitando pausa a FluidSynth…"
            }
            remoteEngine != null && stateAtClick == "paused" -> {
                musicPlaybackState = "resuming"
                previewMessage = "Solicitando reanudación a FluidSynth…"
            }
            currentPlayer != null && stateAtClick == "playing" -> musicPlaybackState = "pausing"
            currentPlayer != null && stateAtClick == "paused" -> musicPlaybackState = "resuming"
            remoteEngine == null && currentPlayer == null -> {
                musicPlaybackState = "loading"
                previewMessage = "Preparando música…"
            }
        }

        coroutineScope.launch {
            when {
                remoteEngine != null && stateAtClick == "playing" -> {
                    remoteEngine.pause()
                }

                remoteEngine != null && stateAtClick == "paused" -> {
                    remoteEngine.resume()
                }

                currentPlayer != null && stateAtClick == "playing" -> {
                    musicPlaybackMonitor?.cancel()
                    musicPlaybackMonitor = null
                    try {
                        currentPlayer.pause()
                        musicPlaybackState = "paused"
                        previewMessage = "Música en pausa."
                    } catch (error: Exception) {
                        stopCurrentMusic()
                        previewMessage = error.localizedMessage
                            ?: "No se pudo pausar la música."
                    }
                }

                currentPlayer != null && stateAtClick == "paused" -> {
                    try {
                        currentPlayer.start()
                        musicPlaybackState = "playing"
                        previewMessage = "Reanudando música con el reproductor MIDI de Android."
                        watchMusicPlayback(currentPlayer)
                    } catch (error: Exception) {
                        stopCurrentMusic()
                        previewMessage = error.localizedMessage
                            ?: "No se pudo reanudar la música."
                    }
                }

                else -> {
                    val midiBytes = musicMidiBytes
                    val musicName = selectedLump?.name ?: "DoomMusic"
                    val musicIndex = selectedLump?.index ?: -1
                    val wadUri = openedWad?.document?.uri?.toString()

                    if (midiBytes == null) {
                        musicPlaybackState = "stopped"
                        previewMessage = "La pista musical todavía no está preparada."
                        return@launch
                    }

                    val selectedEngine = selectedAudioEnginePackage?.let { packageName ->
                        installedAudioEngines.firstOrNull { it.packageName == packageName }
                    }
                    if (selectedAudioEnginePackage != null && selectedEngine == null) {
                        selectedAudioEnginePackage = null
                        audioPreferences.edit().remove("selected_audio_engine_package").apply()
                        previewMessage = "El motor seleccionado ya no está instalado. Se usará Android MIDI."
                    }

                    if (selectedEngine != null) {
                        val sf2UriText = soundFontUriString
                        if (selectedEngine.requiresSoundFont && sf2UriText.isNullOrBlank()) {
                            musicPlaybackState = "stopped"
                            previewMessage = selectedEngine.displayName + " necesita un SoundFont .sf2. Selecciónalo en Ajustes de audio."
                            return@launch
                        }

                        musicPlaybackState = "loading"
                        previewMessage = "Preparando ${selectedEngine.displayName}…"
                        try {
                            val midiFile = withContext(Dispatchers.IO) {
                                SoundFontFileManager.writeMidiToCache(
                                    context,
                                    musicName,
                                    musicIndex,
                                    midiBytes
                                )
                            }
                            activeMidiFile = midiFile
                            playingMusicIndex = musicIndex
                            playingMusicWadUri = wadUri

                            val client = AudioEngineClient(context) { event, detail ->
                                when (event) {
                                    101 -> {
                                        musicPlaybackState = "playing"
                                        previewMessage = "Reproduciendo MIDI con ${selectedEngine.displayName}."
                                    }
                                    102 -> {
                                        musicPlaybackState = "paused"
                                        previewMessage = "${selectedEngine.displayName}: música en pausa."
                                    }
                                    103 -> {
                                        musicPlaybackState = "stopped"
                                        previewMessage = "Reproducción detenida."
                                    }
                                    104 -> {
                                        musicPlaybackState = "completed"
                                        previewMessage = "Reproducción musical finalizada."
                                        activeMidiFile?.delete()
                                        activeMidiFile = null
                                        audioEngineClient?.finish()
                                        audioEngineClient = null
                                    }
                                    105 -> {
                                        musicPlaybackState = "reconnecting"
                                        previewMessage = detail
                                            ?: selectedEngine.displayName + " se desconectó. Android está intentando reiniciar el complemento."
                                    }
                                    106 -> {
                                        musicPlaybackState = "loading"
                                        previewMessage = detail
                                            ?: selectedEngine.displayName + " está preparando el motor de audio."
                                    }
                                    107 -> {
                                        musicPlaybackState = "loading"
                                        previewMessage = detail
                                            ?: "Canal Messenger confirmado. Enviando la pista."
                                    }
                                    199 -> {
                                        musicPlaybackState = "stopped"
                                        previewMessage = detail
                                            ?: "El complemento ${selectedEngine.displayName} informó un error."
                                        activeMidiFile?.delete()
                                        activeMidiFile = null
                                        audioEngineClient?.finish()
                                        audioEngineClient = null
                                    }
                                }
                            }
                            audioEngineClient = client
                            val started = client.start(
                                packageName = selectedEngine.packageName,
                                serviceName = selectedEngine.serviceName,
                                midiFile = midiFile,
                                soundFontUri = if (selectedEngine.requiresSoundFont) sf2UriText?.let { Uri.parse(it) } else null,
                                engineName = selectedEngine.displayName
                            )
                            if (!started) {
                                client.close()
                                audioEngineClient = null
                                activeMidiFile?.delete()
                                activeMidiFile = null
                                musicPlaybackState = "stopped"
                            }
                        } catch (error: Exception) {
                            stopCurrentMusic()
                            previewMessage = error.localizedMessage
                                ?: "No se pudo iniciar el complemento ${selectedEngine.displayName}."
                        }
                    } else {
                        musicPlaybackState = "loading"
                        previewMessage = "Preparando el reproductor MIDI de Android…"
                        try {
                            val prepared = withContext(Dispatchers.IO) {
                                val midiFile = SoundFontFileManager.writeMidiToCache(
                                    context,
                                    musicName,
                                    musicIndex,
                                    midiBytes
                                )
                                val player = MediaPlayer()
                                try {
                                    player.setDataSource(midiFile.absolutePath)
                                    player.prepare()
                                    player to midiFile
                                } catch (error: Exception) {
                                    runCatching { player.release() }
                                    midiFile.delete()
                                    throw error
                                }
                            }

                            midiPlayer = prepared.first
                            activeMidiFile = prepared.second
                            playingMusicIndex = musicIndex
                            playingMusicWadUri = wadUri
                            prepared.first.start()
                            musicPlaybackState = "playing"
                            previewMessage = "Reproduciendo MIDI con Android."
                            watchMusicPlayback(prepared.first)
                        } catch (error: Exception) {
                            stopCurrentMusic()
                            previewMessage = error.localizedMessage
                                ?: "Android no pudo reproducir esta pista MIDI."
                        }
                    }
                }
            }
        }
    }

    val stopMusicPlayback: () -> Unit = {
        coroutineScope.launch {
            stopCurrentMusic()
            previewMessage = "Reproducción musical detenida."
        }
    }

    LaunchedEffect(showAudioSettings) {
        if (showAudioSettings) {
            installedAudioEngines = findInstalledAudioEngines(context)
        }
    }

    val midiExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/midi")
    ) { uri ->
        val bytes = pendingMidiBytes
        if (uri != null && bytes != null) {
            try {
                val output = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Android no pudo crear el archivo MIDI.")
                output.use { it.write(bytes) }
                previewMessage = "Archivo MIDI exportado correctamente."
            } catch (error: Exception) {
                previewMessage = error.localizedMessage ?: "No se pudo guardar el MIDI."
            }
        }
        pendingMidiBytes = null
    }


    val zipEntryExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val source = pendingZipExportSource
        val entry = pendingZipExportEntry
        pendingZipExportSource = null
        pendingZipExportEntry = null
        if (uri != null && source != null && entry != null) {
            coroutineScope.launch {
                var temp: File? = null
                try {
                    withContext(Dispatchers.IO) {
                        temp = File.createTempFile("lumpforge-entry-", ".tmp", context.cacheDir)
                        LumpArchiveReader.copyEntryToFile(source, entry, requireNotNull(temp))
                        val output = context.contentResolver.openOutputStream(uri)
                            ?: throw IllegalStateException("Android could not create the exported file.")
                        output.use { sink ->
                            requireNotNull(temp).inputStream().buffered().use { it.copyTo(sink) }
                        }
                    }
                    zipStatusMessage = "Entrada exportada."
                } catch (error: Exception) {
                    zipLoadError = error.localizedMessage ?: "Could not export the selected entry."
                } finally {
                    temp?.delete()
                }
            }
        }
    }

    val zipReplacementPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) {
            clearPendingReplacementSelection()
        } else {
            val entry = pendingZipReplaceEntry
            val source = pendingZipReplaceSource
            if (entry != null && source != null) {
                coroutineScope.launch {
                    try {
                        val bytes = withContext(Dispatchers.IO) {
                            val input = context.contentResolver.openInputStream(uri)
                                ?: throw IllegalStateException("Android no pudo abrir el archivo de reemplazo.")
                            input.use { stream ->
                                val output = java.io.ByteArrayOutputStream()
                                val buffer = ByteArray(64 * 1024)
                                var total = 0L
                                while (true) {
                                    val count = stream.read(buffer)
                                    if (count < 0) break
                                    if (count == 0) continue
                                    total += count.toLong()
                                    require(total <= LumpArchiveReader.MAX_SELECTED_ENTRY_BYTES) {
                                        "Los archivos de reemplazo están limitados a 64 MB."
                                    }
                                    output.write(buffer, 0, count)
                                }
                                output.toByteArray()
                            }
                        }
                        require(bytes.isNotEmpty()) { "El archivo de reemplazo está vacío." }
                        pendingZipReplacementBytes = bytes
                                        val currentDuplicateIndex = if (openedWad != null) wadArchiveIndex else zipArchive
                        val hasDuplicates = currentDuplicateIndex?.duplicates?.any {
                            entry.index in it.entryIndices
                        } == true
                        if (hasDuplicates) {
                            showZipDuplicateDialog = true
                        } else {
                            commitPendingArchiveChange(removeDuplicateSiblings = false)
                        }
                    } catch (error: Exception) {
                        clearPendingReplacementSelection()
                        zipLoadError = error.localizedMessage ?: "No se pudo leer el archivo de reemplazo."
                    }
                }
            }
        }
    }

    val zipBatchExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val source = pendingZipBatchExportSource
        val batchEntries = pendingZipBatchExportEntries
        pendingZipBatchExportSource = null
        pendingZipBatchExportEntries = emptyList()
        if (uri != null && source != null && batchEntries.isNotEmpty()) {
            coroutineScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri)
                            ?: throw IllegalStateException("Android could not create the batch export ZIP.")
                        ArchiveBatchExporter.write(source, batchEntries, output)
                    }
                    zipStatusMessage = "Exportación múltiple completada."
                    selectedArchiveEntryIndices = emptySet()
                } catch (error: Exception) {
                    zipLoadError = error.localizedMessage ?: "No se pudieron exportar los recursos seleccionados."
                }
            }
        }
    }

    fun startZipBatchExport() {
        try {
            val source = zipBackingFile
                ?: throw IllegalStateException("The source archive is no longer open.")
            val archive = zipArchive
                ?: throw IllegalStateException("The archive index is not ready.")
            val selected = selectedArchiveEntryIndices.sorted().map { index ->
                archive.entries.getOrNull(index)
                    ?: throw IllegalStateException("The selection changed. Select the resources again.")
            }
            require(selected.isNotEmpty()) { "Selecciona al menos un recurso para exportar." }
            require(selected.size <= ArchiveBatchExporter.MAX_SELECTED_ENTRIES) {
                "Puedes exportar un máximo de 500 recursos a la vez."
            }
            var totalBytes = 0L
            selected.forEach { entry ->
                require(!entry.isDirectory && !entry.unsafePath) {
                    "No se pueden exportar carpetas ni rutas inseguras."
                }
                require(entry.size in 0L..LumpArchiveReader.MAX_SELECTED_ENTRY_BYTES) {
                    "Cada recurso debe tener un tamaño máximo de 64 MB."
                }
                totalBytes = Math.addExact(totalBytes, entry.size)
            }
            require(totalBytes <= ArchiveBatchExporter.MAX_TOTAL_BYTES) {
                "La selección supera el límite combinado de 256 MB."
            }
            pendingZipBatchExportSource = source
            pendingZipBatchExportEntries = selected
            val archiveName = openedZip?.name ?: "archive.zip"
            val baseName = archiveName.substringBeforeLast('.', archiveName)
            zipBatchExporter.launch(baseName + "_selected.zip")
        } catch (error: Exception) {
            zipLoadError = error.localizedMessage ?: "No se pudo preparar la exportación múltiple."
        }
    }

    val zipCopyDestination = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val prepared = pendingZipSaveCopyFile
        val suggestedName = pendingZipSaveCopyName
        pendingZipSaveCopyFile = null
        pendingZipSaveCopyName = null
        if (uri != null && prepared != null) {
            coroutineScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri)
                            ?: throw IllegalStateException("Android no pudo crear la copia del archivo.")
                        output.use { sink ->
                            prepared.inputStream().buffered().use { it.copyTo(sink) }
                        }
                    }
                    val document = DocumentFile.fromSingleUri(context, uri)
                        ?: throw IllegalStateException("Android no pudo abrir la copia guardada.")
                    val savedName = document.name ?: suggestedName ?: "archive_edited.zip"
                    val savedSize = document.length().takeIf { it > 0L } ?: prepared.length()
                    openArchiveTab(
                        BrowserEntry(
                            document = document,
                            name = savedName,
                            isDirectory = false,
                            size = savedSize,
                            mimeType = document.type
                        )
                    )
                    zipStatusMessage = "Copia editada guardada y abierta en una pestaña nueva."
                } catch (error: Exception) {
                    zipLoadError = error.localizedMessage ?: "No se pudo guardar la copia editada."
                } finally {
                    withContext(Dispatchers.IO) { prepared.delete() }
                }
            }
        } else {
            prepared?.delete()
        }
    }

    fun closeArchiveImageEditor() {
        zipImageEditorLoadToken++
        showZipImageEditor = false
        isLoadingZipImageEditor = false
        zipImageEditorBitmap?.recycle()
        zipImageEditorBitmap = null
        zipImageEditorEntry = null
        zipImageEditorSource = null
        zipImageEditorOriginalFile = null
        zipImageEditorOriginalDocument = null
        zipImageEditorHasDuplicates = false
        zipImageEditorFormat = "PNG"
        zipImageEditorPalette = null
        zipImageEditorLeftOffset = 0
        zipImageEditorTopOffset = 0
    }

    fun openArchiveImageEditor(
        entry: LumpArchiveEntry,
        isWadArchive: Boolean = openedWad != null
    ) {
        val source = if (isWadArchive) wadBackingFile else zipBackingFile
        if (source == null) {
            zipLoadError = if (isWadArchive) {
                "El WAD ya no está disponible."
            } else {
                "El archivo ya no está disponible."
            }
            return
        }
        if (entry.unsafePath || entry.isDirectory) {
            zipLoadError = "No se pueden editar carpetas ni rutas inseguras."
            return
        }
        if (!isWadArchive && !ArchiveImageEditor.isSupportedPngName(entry.name)) {
            zipLoadError = "La edición de imágenes en PK3 está disponible para archivos PNG."
            return
        }

        val activePalette = if (isWadArchive) {
            val ownPaletteEntry = wadArchiveIndex?.entries?.lastOrNull {
                it.name.equals("PLAYPAL", ignoreCase = true) && it.size >= 768L
            }
            if (ownPaletteEntry != null) {
                runCatching { LumpArchiveReader.readEntry(source, ownPaletteEntry).copyOf(768) }
                    .getOrNull()
            } else {
                loadedBaseWads.asReversed().firstNotNullOfOrNull { it.palette?.copyOf() }
            }
        } else {
            loadedBaseWads.asReversed().firstNotNullOfOrNull { it.palette?.copyOf() }
        }

        zipImageEditorBitmap?.recycle()
        zipImageEditorBitmap = null
        zipImageEditorEntry = entry
        zipImageEditorSource = source
        zipImageEditorOriginalFile = if (isWadArchive) openedWad?.directFile else openedZip?.directFile
        zipImageEditorOriginalDocument = if (isWadArchive) openedWad?.document else openedZip?.document
        val currentIndex = if (isWadArchive) wadArchiveIndex else zipArchive
        zipImageEditorHasDuplicates = currentIndex?.duplicates?.any {
            entry.index in it.entryIndices
        } == true
        zipImageEditorPalette = activePalette
        zipImageEditorFormat = "PNG"
        zipImageEditorLeftOffset = 0
        zipImageEditorTopOffset = 0
        zipImageEditorLoadToken++
        val requestToken = zipImageEditorLoadToken
        isLoadingZipImageEditor = true
        showZipImageEditor = true
        coroutineScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    ArchiveImageEditor.loadDocument(source, entry, activePalette)
                }
                if (zipImageEditorLoadToken == requestToken && showZipImageEditor) {
                    zipImageEditorBitmap = loaded.bitmap
                    zipImageEditorFormat = loaded.format
                    zipImageEditorLeftOffset = loaded.leftOffset
                    zipImageEditorTopOffset = loaded.topOffset
                } else {
                    loaded.bitmap.recycle()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (zipImageEditorLoadToken == requestToken) {
                    zipLoadError = error.localizedMessage
                        ?: "No se pudo abrir el gráfico en el editor."
                    closeArchiveImageEditor()
                }
            } finally {
                if (zipImageEditorLoadToken == requestToken) {
                    isLoadingZipImageEditor = false
                }
            }
        }
    }

    fun queueZipImageEdit(replacement: ByteArray) {
        val entry = zipImageEditorEntry ?: return
        val source = zipImageEditorSource
        if (source == null) {
            zipLoadError = "El archivo PK3/ZIP ya no está disponible."
            closeArchiveImageEditor()
            return
        }
        pendingZipReplaceEntry = entry
        pendingZipReplaceSource = source
        pendingZipOriginalFile = zipImageEditorOriginalFile
        pendingZipOriginalDocument = zipImageEditorOriginalDocument
        pendingZipReplacementBytes = replacement
        val hasDuplicates = zipImageEditorHasDuplicates
        closeArchiveImageEditor()
        if (hasDuplicates) {
            showZipDuplicateDialog = true
        } else {
            commitPendingArchiveChange(removeDuplicateSiblings = false)
        }
    }

    fun openArchiveTextEditor(entry: LumpArchiveEntry, preview: ArchivePreviewResult) {
        if (preview.text == null || preview.truncated ||
            entry.size > MAX_EDITABLE_ARCHIVE_TEXT_BYTES || entry.unsafePath
        ) {
            zipLoadError = "Solo se pueden editar textos completos de hasta 256 KB."
            return
        }
        zipTextEditorEntry = entry
        zipTextEditorDraft = preview.text
        zipTextEditorEncoding = preview.textEncodingName
        zipTextEditorBom = preview.textByteOrderMark.copyOf()
        zipTextEditorError = null
        showZipTextEditor = true
    }

    fun queueZipTextEdit() {
        val entry = zipTextEditorEntry ?: return
        val isWadArchive = openedWad != null
        val source = if (isWadArchive) wadBackingFile else zipBackingFile
        if (source == null) {
            zipLoadError = "El archivo de archivo ya no está disponible."
            showZipTextEditor = false
            return
        }
        try {
            val replacement = ArchiveTextCodec.encode(
                text = zipTextEditorDraft,
                encodingName = zipTextEditorEncoding,
                byteOrderMark = zipTextEditorBom
            )
            pendingZipReplaceEntry = entry
            pendingZipReplaceSource = source
            pendingZipOriginalFile = if (isWadArchive) openedWad?.directFile else openedZip?.directFile
            pendingZipOriginalDocument = if (isWadArchive) openedWad?.document else openedZip?.document
            pendingZipReplacementBytes = replacement
            showZipTextEditor = false

            val activeIndex = if (isWadArchive) wadArchiveIndex else zipArchive
            val hasDuplicates = activeIndex?.duplicates?.any {
                entry.index in it.entryIndices
            } == true
            if (hasDuplicates) {
                showZipDuplicateDialog = true
            } else {
                commitPendingArchiveChange(removeDuplicateSiblings = false)
            }
        } catch (error: Exception) {
            zipTextEditorError = error.localizedMessage ?: "No se pudo preparar el texto editado."
        }
    }

    suspend fun prepareArchiveSessionCopy(session: ArchiveEditSession): File {
        require(session.pendingChanges.isNotEmpty()) { "No hay cambios pendientes para guardar." }
        require(session.sourceFile.isFile && session.sourceFile.canRead()) {
            "El archivo original de la sesión ya no está disponible."
        }
        val suffix = if (session.isWad) ".wad" else ".zip"
        val output = File.createTempFile("lumpforge-edited-", suffix, context.cacheDir)
        try {
            withContext(Dispatchers.IO) {
                LumpArchiveFileWriter.rewriteToFile(
                    source = session.sourceFile,
                    output = output,
                    replacements = session.pendingChanges.map { change ->
                        LumpArchiveReplacement(
                            entryIndex = change.entryIndex,
                            entryName = change.entryName,
                            replacementBytes = change.replacementBytes,
                            removeDuplicateSiblings = change.removeDuplicateSiblings,
                        )
                    }
                )
                val verified = LumpArchiveReader.read(output)
                require(verified.entries.isNotEmpty()) {
                    "El archivo reconstruido no contiene recursos."
                }
            }
            return output
        } catch (error: Exception) {
            output.delete()
            throw error
        }
    }

    fun startZipSaveCopy() {
        val tabId = activeWorkspaceTabId
        val session = pendingArchiveEditsByTab[tabId]
        if (session == null || session.pendingChanges.isEmpty()) return
        zipLoadError = null
        showZipSaveDialog = false
        coroutineScope.launch {
            try {
                val prepared = prepareArchiveSessionCopy(session)
                pendingZipSaveCopyFile = prepared
                val extension = if (session.isWad) "wad" else {
                    session.fileName.substringAfterLast('.', "pk3")
                        .lowercase(Locale.ROOT)
                        .takeIf { it == "zip" || it == "pk3" } ?: "pk3"
                }
                val base = session.fileName.substringBeforeLast('.', session.fileName)
                pendingZipSaveCopyName = base + "_edited." + extension
                zipCopyDestination.launch(pendingZipSaveCopyName!!)
            } catch (error: Exception) {
                zipLoadError = error.localizedMessage ?: "No se pudo preparar la copia editada."
            }
        }
    }

    fun startZipOverwrite() {
        val tabId = activeWorkspaceTabId
        val session = pendingArchiveEditsByTab[tabId]
        if (session == null || session.pendingChanges.isEmpty()) return
        showZipOverwriteDialog = false
        showZipSaveDialog = false
        zipLoadError = null
        isSavingArchiveChanges = true
        coroutineScope.launch {
            var preparedSafCopy: File? = null
            var refreshedSafCopy: File? = null
            try {
                val replacements = session.pendingChanges.map { change ->
                    LumpArchiveReplacement(
                        entryIndex = change.entryIndex,
                        entryName = change.entryName,
                        replacementBytes = change.replacementBytes,
                        removeDuplicateSiblings = change.removeDuplicateSiblings,
                    )
                }

                val backupName: String
                val refreshedIndex: LumpArchiveIndex
                val refreshedFile: File
                if (session.originalFile != null) {
                    val original = session.originalFile
                    val backup = withContext(Dispatchers.IO) {
                        LumpArchiveFileWriter.overwriteSafely(
                            source = original,
                            replacements = replacements,
                            createBackup = true
                        )
                    }
                    backupName = backup?.name.orEmpty()
                    refreshedFile = original
                    refreshedIndex = withContext(Dispatchers.IO) {
                        LumpArchiveReader.read(original)
                    }
                } else {
                    val originalDocument = session.originalDocument
                    preparedSafCopy = prepareArchiveSessionCopy(session)
                    val backup = withContext(Dispatchers.IO) {
                        overwriteSafDocumentSafely(
                            context = context,
                            source = originalDocument,
                            preparedArchive = requireNotNull(preparedSafCopy)
                        )
                    }
                    backupName = backup.name.orEmpty()
                    refreshedSafCopy = withContext(Dispatchers.IO) {
                        val refreshed = File.createTempFile(
                            "lumpforge-refreshed-",
                            if (session.isWad) ".wad" else ".zip",
                            context.cacheDir
                        )
                        try {
                            val input = context.contentResolver.openInputStream(originalDocument.uri)
                                ?: throw IllegalStateException("Android no pudo volver a abrir el archivo guardado.")
                            input.use { sourceStream ->
                                refreshed.outputStream().buffered().use { output ->
                                    sourceStream.copyTo(output)
                                }
                            }
                            LumpArchiveReader.read(refreshed)
                            refreshed
                        } catch (error: Exception) {
                            refreshed.delete()
                            throw error
                        }
                    }
                    refreshedFile = refreshedSafCopy!!
                    refreshedIndex = withContext(Dispatchers.IO) {
                        LumpArchiveReader.read(refreshedFile)
                    }
                }

                if (session.isWad) {
                    val refreshedWad = withContext(Dispatchers.IO) {
                        refreshedFile.inputStream().use {
                            WadReader.read(it, refreshedFile.length())
                        }
                    }
                    val oldCache = wadOwnedCacheFile
                    wadBackingFile = refreshedFile
                    wadOwnedCacheFile = if (session.originalFile == null) refreshedFile else null
                    wadArchiveIndex = refreshedIndex
                    wadArchive = refreshedWad
                    selectedLump = selectedLump?.index?.let { refreshedWad.lumps.getOrNull(it) }
                    if (oldCache != null && oldCache != refreshedFile &&
                        pendingArchiveEditsByTab.filterKeys { it != tabId }.values.none { it.sourceFile == oldCache }
                    ) oldCache.delete()
                } else {
                    val oldCache = zipOwnedCacheFile
                    val refreshedOwnedCache = if (session.originalFile == null) refreshedFile else null
                    zipBackingFile = refreshedFile
                    zipOwnedCacheFile = refreshedOwnedCache
                    zipArchive = refreshedIndex
                    selectedArchiveEntry = selectedArchiveEntry?.index?.let {
                        refreshedIndex.entries.getOrNull(it)
                    }
                    val refreshedKey = if (session.originalFile != null) {
                        session.originalFile.absolutePath + "|" +
                            session.originalFile.length() + "|" + session.originalFile.lastModified()
                    } else {
                        session.originalDocument.uri.toString() + "|" +
                            session.originalDocument.length() + "|" +
                            session.originalDocument.lastModified()
                    }
                    zipArchivesByTab = zipArchivesByTab + (
                        tabId to CachedZipArchive(
                            sourceKey = refreshedKey,
                            index = refreshedIndex,
                            backingFile = refreshedFile,
                            ownedCacheFile = refreshedOwnedCache
                        )
                    )
                    if (oldCache != null && oldCache != refreshedFile &&
                        pendingArchiveEditsByTab.filterKeys { it != tabId }.values.none { it.sourceFile == oldCache } &&
                        zipArchivesByTab.values.none { it.ownedCacheFile == oldCache }
                    ) oldCache.delete()
                }

                if (session.originalFile == null && session.sourceFile != refreshedFile &&
                    session.sourceFile.parentFile == context.cacheDir &&
                    pendingArchiveEditsByTab.filterKeys { it != tabId }.values.none { it.sourceFile == session.sourceFile }
                ) {
                    session.sourceFile.delete()
                }
                pendingArchiveEditsByTab = pendingArchiveEditsByTab - tabId
                cleanupUnreferencedSessionCache(session.copy(sourceFile = if (session.originalFile == null) session.sourceFile else refreshedFile))
                showPendingEditsDialog = false
                zipLoadError = null
                zipStatusMessage = if (backupName.isNotBlank()) {
                    "Se guardaron ${session.pendingChanges.size} cambio(s). Respaldo: " + backupName
                } else {
                    "Se guardaron ${session.pendingChanges.size} cambio(s) en el archivo original."
                }
            } catch (error: Exception) {
                zipLoadError = error.localizedMessage ?: "No se pudieron guardar los cambios del archivo."
            } finally {
                preparedSafCopy?.delete()
                isSavingArchiveChanges = false
            }
        }
    }

    val saveSectorEdit: (Int, WadMapSector) -> Unit = { sectorIndex, editedSector ->
        coroutineScope.launch {
            if (isSavingMap) return@launch
            isSavingMap = true
            try {
                val sourceWad = openedWad
                    ?: throw IllegalStateException("No hay un WAD abierto.")
                val archive = wadArchive
                    ?: throw IllegalStateException("El directorio WAD todavía no está cargado.")
                val mapData = mapPreviewData
                    ?: throw IllegalStateException("No hay un mapa clásico seleccionado.")
                val mapMarker = selectedLump
                    ?: throw IllegalStateException("Selecciona primero un marcador de mapa.")
                require(
                    mapMarker.name.equals(mapData.mapName, ignoreCase = true) &&
                        WadMapReader.isMapMarker(mapMarker.name)
                ) { "El mapa seleccionado cambió. Vuelve a seleccionarlo antes de editar." }

                val markerPosition = archive.lumps.indexOfFirst { it.index == mapMarker.index }
                require(markerPosition >= 0) {
                    "No se pudo localizar el marcador " + mapData.mapName + " en el WAD."
                }
                val mapLumps = archive.lumps.drop(markerPosition + 1)
                    .takeWhile { !WadMapReader.isMapMarker(it.name) }
                val sectorsLump = mapLumps.lastOrNull {
                    it.name.equals("SECTORS", ignoreCase = true)
                } ?: throw IllegalStateException("El mapa no contiene el recurso SECTORS.")

                require(sectorsLump.size % WadSectorCodec.RECORD_SIZE == 0L) {
                    "El recurso SECTORS no usa registros Doom clásicos de 26 bytes."
                }
                val sectorCount = sectorsLump.size / WadSectorCodec.RECORD_SIZE
                require(sectorIndex >= 0 && sectorIndex.toLong() < sectorCount) {
                    "El sector seleccionado no existe en el recurso SECTORS."
                }

                val entry = wadArchiveIndex?.entries?.getOrNull(sectorsLump.index)
                    ?: throw IllegalStateException("No se encontró SECTORS en el índice del WAD.")
                val source = wadBackingFile
                    ?: throw IllegalStateException("El WAD original ya no está disponible.")
                require(sectorIndex in mapData.sectors.indices) {
                    "El sector editado no está disponible en la vista previa actual."
                }
                require(sectorsLump.size <= 32L * 1024L * 1024L) {
                    "El recurso SECTORS supera el límite seguro de edición."
                }
                val updatedSectors = mapData.sectors.toMutableList().apply {
                    this[sectorIndex] = editedSector
                }
                val replacement = ByteArray(sectorsLump.size.toInt())
                updatedSectors.forEachIndexed { index, sector ->
                    val record = WadSectorCodec.encode(sector)
                    System.arraycopy(
                        record,
                        0,
                        replacement,
                        index * WadSectorCodec.RECORD_SIZE,
                        record.size
                    )
                }

                pendingZipReplaceEntry = entry
                pendingZipReplaceSource = source
                pendingZipOriginalFile = sourceWad.directFile
                pendingZipOriginalDocument = sourceWad.document
                pendingZipReplacementBytes = replacement

                val hasDuplicates = wadArchiveIndex?.duplicates?.any {
                    entry.index in it.entryIndices
                } == true
                if (hasDuplicates) {
                    showZipDuplicateDialog = true
                } else {
                    commitPendingArchiveChange(removeDuplicateSiblings = false)
                }

                mapPreviewData = mapPreviewData?.copy(sectors = updatedSectors)
                previewMessage = "Sector #" + sectorIndex +
                    " modificado. El cambio quedó pendiente de guardar."
            } catch (error: Exception) {
                previewMessage = error.localizedMessage ?: "No se pudo registrar la edición del sector."
            } finally {
                isSavingMap = false
            }
        }
    }

    LaunchedEffect(openedWad?.document?.uri?.toString(), openedWad?.directFile?.absolutePath) {
        val wad = openedWad
        if (wad == null) {
            wadArchive = null
            selectedLump = null
            return@LaunchedEffect
        }

        isLoading = true
        loadError = null
        wadArchive = null
        selectedLump = null

        try {
            val parsed = withContext(Dispatchers.IO) {
                val input = wad.directFile?.inputStream()
                    ?: context.contentResolver.openInputStream(wad.document.uri)
                    ?: throw IllegalStateException("Android no pudo abrir este archivo.")
                input.use { WadReader.read(it, wad.size) }
            }
            wadArchive = parsed
            pendingMapToSelect?.let { mapName ->
                selectedLump = parsed.lumps.firstOrNull {
                    it.name.equals(mapName, ignoreCase = true) &&
                        WadMapReader.isMapMarker(it.name)
                }
                pendingMapToSelect = null
            }
            if (parsed.format == "IWAD") {
                val paletteLump = parsed.lumps.lastOrNull {
                    it.name.equals("PLAYPAL", ignoreCase = true)
                }
                val palette = if (paletteLump != null && paletteLump.size >= 768L) {
                    withContext(Dispatchers.IO) {
                        readWadBytes(context, wad, paletteLump.offset, 768)
                    }
                } else {
                    null
                }
                val updated = loadedBaseWads
                    .filterNot { it.file.document.uri == wad.document.uri } +
                    LoadedBaseWad(wad, parsed, palette)
                loadedBaseWads = updated
            }
        } catch (error: Exception) {
            loadError = error.localizedMessage ?: "No se pudo interpretar el WAD."
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(openedWad?.document?.uri?.toString(), openedWad?.directFile?.absolutePath) {
        val source = openedWad
        if (source == null) {
            val previousCache = wadOwnedCacheFile
            val retainedForPendingEdits = previousCache != null &&
                pendingArchiveEditsByTab.values.any { it.sourceFile == previousCache }
            if (!retainedForPendingEdits) previousCache?.delete()
            wadOwnedCacheFile = null
            wadBackingFile = null
            wadArchiveIndex = null
            wadIndexError = null
            return@LaunchedEffect
        }

        val previousCache = wadOwnedCacheFile
        wadOwnedCacheFile = null
        wadBackingFile = null
        wadArchiveIndex = null
        wadIndexError = null
        val retainedForPendingEdits = previousCache != null &&
            pendingArchiveEditsByTab.values.any { it.sourceFile == previousCache }
        if (!retainedForPendingEdits) previousCache?.delete()

        var staged: File? = null
        try {
            val backing = withContext(Dispatchers.IO) {
                source.directFile?.takeIf { it.isFile && it.canRead() } ?: run {
                    val availableCacheBytes = context.cacheDir.usableSpace
                    require(source.size <= availableCacheBytes) {
                        "No hay espacio suficiente en la caché para preparar este WAD."
                    }
                    val temp = File.createTempFile("lumpforge-wad-", ".wad", context.cacheDir)
                    staged = temp
                    val input = context.contentResolver.openInputStream(source.document.uri)
                        ?: throw IllegalStateException("Android no pudo abrir el WAD.")
                    input.use { sourceStream ->
                        temp.outputStream().buffered().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                val count = sourceStream.read(buffer)
                                if (count < 0) break
                                if (count == 0) continue
                                total += count.toLong()
                                require(total <= availableCacheBytes) {
                                    "No hay espacio suficiente en la caché para completar la copia del WAD."
                                }
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    temp
                }
            }
            val index = withContext(Dispatchers.IO) { LumpArchiveReader.read(backing) }
            val detectedFormats = withContext(Dispatchers.IO) {
                detectWadResourceFormats(backing, index.entries)
            }
            wadBackingFile = backing
            wadArchiveIndex = index
            wadResourceFormats = detectedFormats
            if (source.directFile == null) wadOwnedCacheFile = backing
        } catch (error: Exception) {
            staged?.delete()
            wadIndexError = error.localizedMessage ?: "No se pudo preparar el WAD para editar sus recursos."
        }
    }

    LaunchedEffect(
        openedWad?.document?.uri,
        selectedLump?.index,
        selectedTexture?.name,
        selectedTexture?.sourceLump,
        wadArchive?.lumps?.size,
        wadBackingFile?.absolutePath,
        wadArchiveIndex,
        loadedBaseWads.map { it.file.document.uri.toString() }
    ) {
        val wad = openedWad
        val lump = selectedLump
        val archive = wadArchive
        previewBitmap = null
        wadTextPreview = null
        mapPreviewData = null

        if (wad == null || lump == null || archive == null) {
            previewMessage = "Selecciona un recurso para intentar previsualizarlo."
            wadTextures = emptyList()
            selectedTexture = null
        } else {
            val category = lumpCategory(archive.lumps, lump.index)
            val isClassicTextureTable = lump.name.equals("TEXTURE1", true) ||
                lump.name.equals("TEXTURE2", true)
            val isTextTextureTable = lump.name.equals("TEXTURES", true)

            if (category == "Definición de textura" &&
                (isClassicTextureTable || isTextTextureTable)
            ) {
                if (selectedTexture == null) {
                    previewMessage = if (isTextTextureTable) {
                        "Leyendo definiciones de TEXTURES…"
                    } else {
                        "Leyendo PNAMES y definiciones de texturas…"
                    }
                    try {
                        val definitions = withContext(Dispatchers.IO) {
                            if (isTextTextureTable) {
                                require(lump.size in 1L..(8L * 1024L * 1024L)) {
                                    "TEXTURES está vacío o supera el límite de lectura."
                                }
                                val data = readWadBytes(
                                    context, wad, lump.offset, lump.size.toInt()
                                )
                                WadTextTextureReader.parse(data, "TEXTURES")
                            } else {
                                val pnamesSource = archive.lumps.lastOrNull {
                                    it.name.equals("PNAMES", true)
                                }?.let { WadLumpSource(wad, it) } ?: loadedBaseWads
                                    .asReversed()
                                    .firstNotNullOfOrNull { base ->
                                        base.archive.lumps.lastOrNull {
                                            it.name.equals("PNAMES", true)
                                        }?.let { WadLumpSource(base.file, it) }
                                    } ?: throw IllegalStateException(
                                        "No se encontró PNAMES en el WAD abierto ni en los IWAD cargados."
                                    )

                                require(pnamesSource.lump.size in 4L..(2L * 1024L * 1024L)) {
                                    "PNAMES está vacío o supera el límite de lectura."
                                }
                                val patchNames = WadTextureReader.parsePatchNames(
                                    readWadBytes(
                                        context, pnamesSource.file, pnamesSource.lump.offset,
                                        pnamesSource.lump.size.toInt()
                                    )
                                )
                                val textureLumps = archive.lumps.filter {
                                    it.name.equals("TEXTURE1", true) ||
                                        it.name.equals("TEXTURE2", true)
                                }
                                buildList {
                                    textureLumps.forEach { textureLump ->
                                        require(textureLump.size in 4L..(16L * 1024L * 1024L)) {
                                            "${textureLump.name} supera el límite de lectura."
                                        }
                                        val data = readWadBytes(
                                            context, wad, textureLump.offset,
                                            textureLump.size.toInt()
                                        )
                                        addAll(
                                            WadTextureReader.parseTextureLump(
                                                data, patchNames, textureLump.name
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        wadTextures = definitions
                        previewMessage = if (definitions.isEmpty()) {
                            "No se encontraron definiciones de texturas."
                        } else {
                            "Se encontraron ${definitions.size} texturas. Pulsa «Elegir textura» para explorarlas."
                        }
                    } catch (error: Exception) {
                        wadTextures = emptyList()
                        previewMessage = error.localizedMessage
                            ?: "No se pudieron leer las definiciones de texturas."
                    }
                } else {
                    previewMessage = "Reconstruyendo textura…"
                    try {
                        val result = withContext(Dispatchers.IO) {
                            val ownPalette = archive.lumps.lastOrNull {
                                it.name.equals("PLAYPAL", true)
                            }
                            val palette = if (ownPalette != null && ownPalette.size >= 768L) {
                                readWadBytes(context, wad, ownPalette.offset, 768)
                            } else {
                                loadedBaseWads.asReversed()
                                    .firstNotNullOfOrNull { it.palette }
                            }
                            val patchCache = HashMap<String, WadPatchResolution>()
                            val rendered = WadTextureReader.render(selectedTexture!!) { patchName ->
                                patchCache[patchName] ?: run {
                                    val own = archive.lumps.lastOrNull {
                                        it.name.equals(patchName, true)
                                    }?.let { WadLumpSource(wad, it) }
                                    val base = if (own == null) {
                                        loadedBaseWads.asReversed().firstNotNullOfOrNull { baseWad ->
                                            baseWad.archive.lumps.lastOrNull {
                                                it.name.equals(patchName, true)
                                            }?.let { WadLumpSource(baseWad.file, it) }
                                        }
                                    } else null
                                    val source = own ?: base
                                    val resolution = if (source == null) {
                                        WadPatchResolution(found = false)
                                    } else if (source.lump.size !in 8L..(8L * 1024L * 1024L)) {
                                        WadPatchResolution(found = true)
                                    } else {
                                        val bytes = readWadBytes(
                                            context, source.file, source.lump.offset,
                                            source.lump.size.toInt()
                                        )
                                        WadPatchResolution(
                                            bitmap = WadGraphicDecoder.decodeGraphic(bytes, palette),
                                            found = true
                                        )
                                    }
                                    patchCache[patchName] = resolution
                                    resolution
                                }
                            }
                            rendered
                        }
                        previewBitmap = result.bitmap
                        previewMessage = buildString {
                            append("Textura compuesta ${selectedTexture!!.width} × ${selectedTexture!!.height}.")
                            if (result.missingPatches.isEmpty() &&
                                result.unsupportedPatches.isEmpty()
                            ) {
                                append(" Todos los parches se encontraron y se decodificaron.")
                            } else {
                                if (result.missingPatches.isNotEmpty()) {
                                    append(" Parches inexistentes: ")
                                    append(result.missingPatches.joinToString(", "))
                                    append(".")
                                }
                                if (result.unsupportedPatches.isNotEmpty()) {
                                    append(" Formato gráfico no compatible: ")
                                    append(result.unsupportedPatches.joinToString(", "))
                                    append(".")
                                }
                            }
                        }
                    } catch (error: Exception) {
                        previewMessage = error.localizedMessage
                            ?: "No se pudo reconstruir la textura."
                    }
                }
            } else if (category == "Definición de textura") {
                wadTextures = emptyList()
                selectedTexture = null
                previewMessage = "Este recurso contiene datos de definición, no una imagen individual."
            } else if (category == "Sonido") {
                wadTextures = emptyList()
                selectedTexture = null
                musicMidiBytes = null
                musicDetails = null
                previewBitmap = null
                previewMessage = "Efecto de sonido Doom DMX. Pulsa «Reproducir sonido» para escucharlo."
            } else if (category == "Música") {
                wadTextures = emptyList()
                selectedTexture = null
                previewBitmap = null
                musicMidiBytes = null
                musicDetails = null
                previewMessage = "Analizando pista musical…"
                try {
                    val musicResult = withContext(Dispatchers.IO) {
                        require(lump.size in 4L..(8L * 1024L * 1024L)) {
                            "La pista musical está vacía o supera el límite de lectura."
                        }
                        val bytes = readWadBytes(
                            context, wad, lump.offset, lump.size.toInt()
                        )
                        when {
                            WadMusReader.isMus(bytes) -> {
                                val song = WadMusReader.convert(bytes)
                                val durationSeconds = song.durationMillis / 1000.0
                                Triple(
                                    song.midiBytes,
                                    "Formato MUS convertido a MIDI · " +
                                        "${song.primaryChannels} canales principales · " +
                                        "${song.secondaryChannels} secundarios · " +
                                        "${song.instrumentCount} instrumentos · " +
                                        String.format(
                                            Locale.getDefault(), "%.1f s", durationSeconds
                                        ),
                                    "MUS"
                                )
                            }
                            bytes.size >= 4 &&
                                bytes[0] == 'M'.code.toByte() &&
                                bytes[1] == 'T'.code.toByte() &&
                                bytes[2] == 'h'.code.toByte() &&
                                bytes[3] == 'd'.code.toByte() -> Triple(
                                    bytes,
                                    "La pista ya está en formato Standard MIDI.",
                                    "MIDI"
                                )
                            else -> throw IllegalArgumentException(
                                "El recurso no contiene una pista MUS ni Standard MIDI reconocible."
                            )
                        }
                    }
                    musicMidiBytes = musicResult.first
                    musicDetails = musicResult.second
                    previewMessage = if (soundFontDisplayName != null) {
                        "Pista lista. SoundFont seleccionado: ${soundFontDisplayName}."
                    } else {
                        "Pista lista para exportar. Selecciona un SoundFont .sf2 para reproducirla aquí."
                    }
                } catch (error: Exception) {
                    musicMidiBytes = null
                    musicDetails = null
                    previewMessage = error.localizedMessage
                        ?: "No se pudo interpretar la pista musical."
                }
            } else if (category == "Mapa" && WadMapReader.isMapMarker(lump.name)) {
                wadTextures = emptyList()
                selectedTexture = null
                musicMidiBytes = null
                musicDetails = null
                previewMessage = "Leyendo geometría del mapa…"
                try {
                    val mapData = withContext(Dispatchers.IO) {
                        val markerPosition = archive.lumps.indexOfFirst {
                            it.index == lump.index
                        }
                        require(markerPosition >= 0) {
                            "No se pudo localizar el marcador ${lump.name} en el directorio."
                        }

                        val followingLumps = archive.lumps.drop(markerPosition + 1)
                        val nextMapPosition = followingLumps.indexOfFirst {
                            WadMapReader.isMapMarker(it.name)
                        }
                        val mapLumps = if (nextMapPosition >= 0) {
                            followingLumps.take(nextMapPosition)
                        } else {
                            followingLumps
                        }

                        WadMapReader.parse(lump.name, mapLumps) { mapLump ->
                            readWadBytes(
                                context, wad, mapLump.offset, mapLump.size.toInt()
                            )
                        }
                    }
                    mapPreviewData = mapData
                    previewMessage = buildString {
                        append("${mapData.vertices.size} vértices · ")
                        append("${mapData.lines.size} líneas · ")
                        append("${mapData.things.size} objetos · ")
                        append("${mapData.sectorCount} sectores.")
                        if (mapData.invalidLineCount > 0) {
                            append(" Líneas ignoradas por referencias no válidas: ")
                            append(mapData.invalidLineCount)
                            append(".")
                        }
                    }
                } catch (error: Exception) {
                    mapPreviewData = null
                    previewMessage = error.localizedMessage
                        ?: "No se pudo interpretar la geometría de este mapa."
                }
            } else if (category == "Script") {
                wadTextures = emptyList()
                selectedTexture = null
                musicMidiBytes = null
                musicDetails = null
                previewMessage = "Leyendo recurso de texto…"
                try {
                    val result = withContext(Dispatchers.IO) {
                        val source = wadBackingFile
                            ?: throw IllegalStateException("El WAD todavía no está preparado para leer recursos.")
                        val entry = wadArchiveIndex?.entries?.getOrNull(lump.index)
                            ?: throw IllegalStateException("No se encontró el lump en el índice del WAD.")
                        ArchivePreviewLoader.load(source, entry, context.cacheDir)
                    }
                    wadTextPreview = result
                    previewMessage = result.message ?: if (result.text != null) {
                        "Vista previa de texto · ${result.textEncodingName}"
                    } else {
                        "Este recurso no contiene texto legible."
                    }
                } catch (error: Exception) {
                    wadTextPreview = null
                    previewMessage = error.localizedMessage
                        ?: "No se pudo leer el recurso de texto."
                }
            } else {
                wadTextures = emptyList()
                selectedTexture = null
                previewMessage = "Preparando vista previa…"
                try {
                    val result = withContext(Dispatchers.IO) {
                        if (lump.size !in 8L..(8L * 1024L * 1024L)) {
                            throw IllegalArgumentException(
                                "El recurso está vacío o supera el límite de vista previa."
                            )
                        }
                        val ownPalette = archive.lumps.lastOrNull {
                            it.name.equals("PLAYPAL", true)
                        }
                        val palette = if (ownPalette != null && ownPalette.size >= 768L) {
                            readWadBytes(context, wad, ownPalette.offset, 768)
                        } else {
                            loadedBaseWads.asReversed()
                                .firstNotNullOfOrNull { it.palette }
                        }
                        val bytes = readWadBytes(context, wad, lump.offset, lump.size.toInt())
                        WadGraphicDecoder.decodeGraphic(bytes, palette)
                            ?: throw IllegalArgumentException(
                                "El recurso existe, pero no se reconoce como PNG, imagen compatible ni Doom Patch."
                            )
                    }
                    previewBitmap = result
                    previewMessage = if (
                        archive.lumps.none { it.name.equals("PLAYPAL", true) }
                    ) {
                        "Vista previa con la paleta de ${loadedBaseWads.asReversed().firstOrNull { it.palette != null }?.file?.name ?: "IWAD"}."
                    } else {
                        "Vista previa de imagen Doom."
                    }
                } catch (error: Exception) {
                    previewMessage = error.localizedMessage
                        ?: "No se pudo generar la vista previa."
                }
            }
        }
    }

    val activePendingArchiveSession = pendingArchiveEditsByTab[activeWorkspaceTabId]
    BackHandler(
        enabled = hasAllFilesAccess &&
            !showLargeAccessDialog &&
            !showAppSettings &&
            !showAudioSettings &&
            !showLanguageDialog &&
            !showZipTextEditor &&
            !showZipImageEditor &&
            !showZipDuplicateDialog &&
            !showZipSaveDialog &&
            !showZipOverwriteDialog &&
            !showPendingEditsDialog &&
            !showDiscardPendingDialog &&
            !showExitConfirmation
    ) {
        when {
            drawerState.isOpen -> coroutineScope.launch { drawerState.close() }
            topMenuExpanded -> topMenuExpanded = false
            openedZip != null && zipFolderPrefix.isNotBlank() -> {
                zipFolderPrefix = zipFolderPrefix
                    .trimEnd('/')
                    .substringBeforeLast('/', "")
                    .let { if (it.isEmpty()) "" else "$it/" }
                selectedArchiveEntry = null
            }
            activeWorkspaceTabId != "home" -> returnToPreviousFolder()
            largeCurrentFolder != null -> largeCurrentFolder = parentLargeFolder(context, largeCurrentFolder)
            else -> showExitConfirmation = true
        }
    }
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(280.dp),
                drawerContainerColor = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("LumpForge", style = MaterialTheme.typography.titleLarge)
                    Text(
                        lfText(
                            activePendingArchiveSession?.fileName
                                ?: openedWad?.name
                                ?: openedZip?.name
                                ?: "Inicio"
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    HorizontalDivider()
                    if (activePendingArchiveSession != null) {
                        Text(
                            lfText("Cambios pendientes: ") +
                                activePendingArchiveSession.pendingChanges.size,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = activePendingArchiveSession.pendingChanges.isNotEmpty() &&
                                !isSavingArchiveChanges,
                            onClick = {
                                coroutineScope.launch { drawerState.close() }
                                showZipSaveDialog = true
                            }
                        ) {
                            Text(
                                if (isSavingArchiveChanges) lfText("Guardando…")
                                else lfText("Guardar cambios")
                            )
                        }
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                coroutineScope.launch { drawerState.close() }
                                showPendingEditsDialog = true
                            }
                        ) {
                            Text(lfText("Ver cambios pendientes"))
                        }
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isSavingArchiveChanges,
                            onClick = {
                                coroutineScope.launch { drawerState.close() }
                                showDiscardPendingDialog = true
                            }
                        ) {
                            Text(lfText("Descartar todos los cambios"))
                        }
                    } else {
                        Text(
                            lfText("La pestaña activa no tiene cambios pendientes."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    ) {
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                    title = {
                        Column(
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                "LumpForge",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1
                            )
                            Text(
                                lfText(
                                    openedWad?.name
                                        ?: openedZip?.name
                                        ?: largeCurrentFolder?.name
                                        ?: "Almacenamientos"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            modifier = Modifier.size(40.dp),
                            onClick = { coroutineScope.launch { drawerState.open() } }
                        ) {
                            WorkspaceGlyph("menu")
                        }
                    },
                    actions = {
                        Box {
                            IconButton(
                                modifier = Modifier.size(40.dp),
                                onClick = { topMenuExpanded = true }
                            ) {
                                WorkspaceGlyph("more")
                            }
                            DropdownMenu(
                                expanded = topMenuExpanded,
                                onDismissRequest = { topMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(lfText("Ajustes")) },
                                    onClick = {
                                        topMenuExpanded = false
                                        showAppSettings = true
                                    }
                                )
                            }
                        }
                    }
                )
                WorkspaceTabStrip(
                    tabs = openWorkspaceTabs,
                    activeTabId = activeWorkspaceTabId,
                    onHome = { returnToHomeTab() },
                    onSelect = { activateWorkspaceTab(it) },
                    onClose = { closeWorkspaceTab(it) }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (loadedBaseWads.isNotEmpty()) {
                Text(
                    text = lfText("IWAD base cargados (${loadedBaseWads.size}): " +
                        loadedBaseWads.joinToString(", ") { it.file.name }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (openedWad != null || openedZip != null) {
                Text(
                    lfText(
                        wadArchive?.let { "${it.format} · ${it.lumps.size} recursos" }
                            ?: zipArchive?.let { "PK3/ZIP · ${it.entries.size} recursos" }
                            ?: "Leyendo archivo…"
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                HorizontalDivider()
            }

            when {
                activeWorkspaceTabId == "home" -> LargeFileHome(
                    entries = largeEntries,
                    currentFolder = largeCurrentFolder,
                    isLoading = isLoadingLargeEntries,
                    onNavigate = { largeCurrentFolder = it },
                    onOpenArchive = { openArchiveTab(it) }
                )

                openedZip != null && isLoadingZip -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }

                openedZip != null && zipLoadError != null -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(lfText(zipLoadError ?: "Error"), color = MaterialTheme.colorScheme.error)
                }

                openedZip != null && zipArchive != null -> ZipArchiveBrowser(
                    modifier = Modifier.weight(1f),
                    pendingEntryIndices = pendingArchiveEditsByTab[activeWorkspaceTabId]
                        ?.takeIf { !it.isWad }
                        ?.pendingChanges
                        ?.map { it.entryIndex }
                        ?.toSet()
                        ?: emptySet(),
                    archive = zipArchive!!,
                    selectedEntry = selectedArchiveEntry,
                    currentPrefix = zipFolderPrefix,
                    statusMessage = zipStatusMessage,
                    preview = zipPreviewResult,
                    previewLoading = isLoadingZipPreview,
                    audioPlaybackEntryIndex = archiveAudioEntryIndex,
                    audioPlaybackState = archiveAudioPlaybackState,
                    audioPlaybackStatus = archiveAudioStatus,
                    selectedEntryIndices = selectedArchiveEntryIndices,
                    onToggleEntrySelection = { entry ->
                        selectedArchiveEntryIndices = if (entry.index in selectedArchiveEntryIndices) {
                            selectedArchiveEntryIndices - entry.index
                        } else {
                            selectedArchiveEntryIndices + entry.index
                        }
                    },
                    onSelectVisibleEntries = { visibleEntries ->
                        selectedArchiveEntryIndices = selectedArchiveEntryIndices + visibleEntries.map { it.index }
                    },
                    onClearEntrySelection = { selectedArchiveEntryIndices = emptySet() },
                    onExportSelectedEntries = { startZipBatchExport() },
                    onToggleAudioPlayback = { toggleArchiveAudioPlayback(it) },
                    onStopAudioPlayback = { stopArchiveAudio() },
                    onOpenFolder = {
                        zipFolderPrefix = it
                        selectedArchiveEntry = null
                    },
                    onGoUp = {
                        zipFolderPrefix = zipFolderPrefix
                            .trimEnd('/')
                            .substringBeforeLast('/', "")
                            .let { if (it.isEmpty()) "" else it + "/" }
                        selectedArchiveEntry = null
                    },
                    onSelectEntry = { selectedArchiveEntry = it },
                    onExportEntry = { entry ->
                        zipLoadError = null
                        val source = zipBackingFile
                        if (source != null) {
                            pendingZipExportEntry = entry
                            pendingZipExportSource = source
                            val displayName = LumpArchiveReader.safeDisplayName(
                                entry.name.substringAfterLast('/').ifBlank { entry.name }
                            )
                            zipEntryExporter.launch(displayName)
                        }
                    },
                    onReplaceEntry = { entry ->
                        zipLoadError = null
                        val source = zipBackingFile
                        if (source != null && !entry.unsafePath) {
                            pendingZipReplaceEntry = entry
                            pendingZipReplaceSource = source
                            pendingZipOriginalFile = openedZip?.directFile
                            pendingZipOriginalDocument = openedZip?.document
                            zipReplacementPicker.launch(arrayOf("*/*"))
                        }
                    },
                    onEditEntry = { entry, preview ->
                        openArchiveTextEditor(entry, preview)
                    },
                    onEditImage = { entry ->
                        zipLoadError = null
                        openArchiveImageEditor(entry)
                    }
                )

                isLoading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }

                loadError != null -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(lfText(loadError ?: "Error"), color = MaterialTheme.colorScheme.error)
                }

                openedWad != null && wadArchive != null -> {
                    WadContents(
                        pendingEntryIndices = pendingArchiveEditsByTab[activeWorkspaceTabId]
                            ?.takeIf { it.isWad }
                            ?.pendingChanges
                            ?.map { it.entryIndex }
                            ?.toSet()
                            ?: emptySet(),
                        lumps = wadArchive!!.lumps,
                        selectedLump = selectedLump,
                        resourceFormats = wadResourceFormats,
                        duplicateLabels = wadArchiveIndex?.duplicates
                            ?.flatMap { group ->
                                group.entryIndices.mapIndexed { ordinal, index ->
                                    index to "${ordinal + 1}/${group.entryIndices.size}"
                                }
                            }
                            ?.toMap()
                            ?: emptyMap(),
                        textPreview = wadTextPreview,
                        onEditText = { lump, preview ->
                            val entry = wadArchiveIndex?.entries?.getOrNull(lump.index)
                            if (entry != null) {
                                openArchiveTextEditor(entry, preview)
                            } else {
                                zipLoadError = "No se pudo localizar el recurso para editarlo."
                            }
                        },
                        canEditImage = selectedLump?.let { lump ->
                            wadResourceFormats[lump.index] in setOf("PNG", "GFX") &&
                                lump.size in 1L..ArchiveImageEditor.MAX_IMAGE_BYTES &&
                                wadBackingFile != null
                        } == true,
                        onEditImage = { lump ->
                            val entry = wadArchiveIndex?.entries?.getOrNull(lump.index)
                            if (entry != null) {
                                openArchiveImageEditor(entry, isWadArchive = true)
                            } else {
                                zipLoadError = "No se pudo localizar el gráfico para editarlo."
                            }
                        },
                        previewBitmap = previewBitmap,
                        mapPreviewData = mapPreviewData,
                        previewMessage = previewMessage,
                        textures = wadTextures,
                        selectedTexture = selectedTexture,
                        onSelect = {
                            selectedLump = it
                            selectedTexture = null
                            wadTextures = emptyList()
                        },
                        onSelectTexture = { selectedTexture = it },
                        playingSoundIndex = playingSoundIndex,
                        onToggleSoundPlayback = toggleSoundPlayback,
                        musicDetails = musicDetails,
                        canExportMusic = musicMidiBytes != null,
                        canPlayMusic = musicMidiBytes != null,
                        musicPlaybackState = musicPlaybackState,
                        audioEngineDisplayName = selectedAudioEnginePackage?.let { selectedPackage ->
                            installedAudioEngines.firstOrNull { it.packageName == selectedPackage }?.displayName
                        } ?: "Android integrado",
                        onToggleMusicPlayback = toggleMusicPlayback,
                        onStopMusicPlayback = stopMusicPlayback,
                        canExportArchiveEntry = selectedLump != null &&
                            wadBackingFile != null &&
                            selectedLump!!.size <= LumpArchiveReader.MAX_ZIP_ENTRY_BYTES,
                        canReplaceArchiveEntry = wadArchiveIndex
                            ?.entries
                            ?.getOrNull(selectedLump?.index ?: -1)
                            ?.let { entry ->
                                !LumpArchiveReader.isWadNamespaceMarker(entry.name) &&
                                    !LumpArchiveReader.isWadMapMarker(entry.name, entry.size)
                            } == true && wadBackingFile != null,
                        archiveActionStatus = zipLoadError ?: zipStatusMessage ?: wadIndexError,
                        onExportArchiveEntry = { lump ->
                            val source = wadBackingFile
                            val entry = wadArchiveIndex?.entries?.getOrNull(lump.index)
                            if (source != null && entry != null) {
                                zipLoadError = null
                                pendingZipExportEntry = entry
                                pendingZipExportSource = source
                                zipEntryExporter.launch(
                                    LumpArchiveReader.safeDisplayName(entry.name.ifBlank { "LUMP" })
                                )
                            }
                        },
                        onReplaceArchiveEntry = { lump ->
                            val source = wadBackingFile
                            val entry = wadArchiveIndex?.entries?.getOrNull(lump.index)
                            if (source != null && entry != null &&
                                !LumpArchiveReader.isWadNamespaceMarker(entry.name) &&
                                !LumpArchiveReader.isWadMapMarker(entry.name, entry.size)
                            ) {
                                zipLoadError = null
                                pendingZipReplaceEntry = entry
                                pendingZipReplaceSource = source
                                pendingZipOriginalFile = openedWad?.directFile
                                pendingZipOriginalDocument = openedWad?.document
                                zipReplacementPicker.launch(arrayOf("*/*"))
                            }
                        },
                        onExportMusic = {
                            musicMidiBytes?.let { bytes ->
                                pendingMidiBytes = bytes
                                midiExporter.launch(
                                    "${selectedLump?.name?.ifBlank { "DoomMusic" } ?: "DoomMusic"}.mid"
                                )
                            }
                        },
                        isSavingMap = isSavingMap,
                        onSaveSector = saveSectorEdit
                    )
                }

                openedWad != null -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(lfText("No se pudo cargar el directorio WAD."))
                }

        }
    }
        }
    }

    if (showAppSettings) {
        AlertDialog(
            onDismissRequest = { showAppSettings = false },
            title = { Text(lfText("Ajustes")) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 500.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(lfText("Tema"), fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { onThemeModeChange("system") }) {
                            Text(lfText("Sistema") + if (themeMode == "system") " ✓" else "")
                        }
                        TextButton(onClick = { onThemeModeChange("dark") }) {
                            Text(lfText("Oscuro") + if (themeMode == "dark") " ✓" else "")
                        }
                        TextButton(onClick = { onThemeModeChange("light") }) {
                            Text(lfText("Claro") + if (themeMode == "light") " ✓" else "")
                        }
                    }
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(lfText("Acceso a todos los archivos"), fontWeight = FontWeight.SemiBold)
                            Text(
                                lfText(if (hasAllFilesAccess) "Permiso concedido" else "Permiso necesario"),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (hasAllFilesAccess) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error
                            )
                        }
                        TextButton(
                            onClick = {
                                try {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                            Uri.parse("package:" + context.packageName)
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                } catch (_: Exception) {
                                    context.startActivity(
                                        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        ) {
                            Text(lfText("Administrar"))
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            showAppSettings = false
                            showAudioSettings = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(lfText("Ajustes de audio")) }
                    OutlinedButton(
                        onClick = {
                            showAppSettings = false
                            showLanguageDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(lfText("Idioma de la aplicación")) }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppSettings = false }) {
                    Text(lfText("Cerrar"))
                }
            }
        )
    }

    if (showZipTextEditor) {
        val editorEntry = zipTextEditorEntry
        if (editorEntry != null) {
            ArchiveTextEditorDialog(
                entryName = editorEntry.name,
                text = zipTextEditorDraft,
                encodingName = zipTextEditorEncoding,
                editorError = zipTextEditorError,
                onTextChange = {
                    zipTextEditorDraft = it
                    zipTextEditorError = null
                },
                onDismiss = {
                    showZipTextEditor = false
                    zipTextEditorEntry = null
                    zipTextEditorDraft = ""
                    zipTextEditorBom = byteArrayOf()
                    zipTextEditorError = null
                },
                onSave = { queueZipTextEdit() }
            )
        }
    }

    if (showZipImageEditor) {
        val editorEntry = zipImageEditorEntry
        val editorBitmap = zipImageEditorBitmap
        if (editorEntry != null && editorBitmap != null) {
            ArchiveImageEditorDialog(
                entryName = editorEntry.name,
                bitmap = editorBitmap,
                onDismiss = { closeArchiveImageEditor() },
                onSave = { bytes -> queueZipImageEdit(bytes) },
                saveFormat = zipImageEditorFormat,
                doomPalette = zipImageEditorPalette,
                leftOffset = zipImageEditorLeftOffset,
                topOffset = zipImageEditorTopOffset
            )
        } else if (isLoadingZipImageEditor) {
            Dialog(
                onDismissRequest = { closeArchiveImageEditor() },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(0.82f),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier.padding(24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(lfText("Preparando gráfico…"))
                    }
                }
            }
        }
    }

    if (showZipDuplicateDialog) {
        AlertDialog(
            onDismissRequest = {
                showZipDuplicateDialog = false
                clearPendingReplacementSelection()
            },
            title = { Text(lfText("Entradas duplicadas")) },
            text = {
                Text(
                    lfText("Esta entrada tiene duplicados. Puedes conservar todas las ocurrencias o eliminar las demás de la misma ruta. Las otras entradas que también hayas editado en esta sesión se conservarán.")
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    showZipDuplicateDialog = false
                    commitPendingArchiveChange(removeDuplicateSiblings = true)
                }) {
                    Text(lfText("Eliminar duplicados"))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showZipDuplicateDialog = false
                    commitPendingArchiveChange(removeDuplicateSiblings = false)
                }) {
                    Text(lfText("Mantener duplicados"))
                }
            }
        )
    }

    if (showZipSaveDialog) {
        val session = pendingArchiveEditsByTab[activeWorkspaceTabId]
        val canOverwrite = session?.let { current ->
            current.originalFile?.let { it.isFile && it.canWrite() } == true ||
                (current.originalFile == null &&
                    current.originalDocument.isFile &&
                    current.originalDocument.canWrite() &&
                    current.originalDocument.parentFile?.canWrite() == true)
        } == true
        AlertDialog(
            onDismissRequest = { showZipSaveDialog = false },
            title = { Text(lfText("Guardar cambios")) },
            text = {
                if (session == null) {
                    Text(lfText("La pestaña activa no tiene cambios pendientes."))
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(session.fileName, fontWeight = FontWeight.SemiBold)
                        Text(
                            lfText("Se aplicarán ") + session.pendingChanges.size +
                                lfText(" modificaciones en una sola reconstrucción del archivo.")
                        )
                        Text(
                            lfText("Sobrescribir el original crea un único respaldo .bk antes de reemplazarlo.")
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showZipSaveDialog = false }) {
                    Text(lfText("Cancelar"))
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        enabled = session?.pendingChanges?.isNotEmpty() == true && !isSavingArchiveChanges,
                        onClick = { startZipSaveCopy() }
                    ) {
                        Text(lfText("Guardar copia"))
                    }
                    if (canOverwrite) {
                        TextButton(
                            enabled = !isSavingArchiveChanges,
                            onClick = {
                                showZipSaveDialog = false
                                showZipOverwriteDialog = true
                            }
                        ) {
                            Text(lfText("Sobrescribir original"))
                        }
                    }
                }
            }
        )
    }

    if (showZipOverwriteDialog) {
        AlertDialog(
            onDismissRequest = { showZipOverwriteDialog = false },
            title = { Text(lfText("Confirmar sobrescritura")) },
            text = {
                Text(
                    lfText("Se aplicarán todos los cambios pendientes de esta pestaña en una sola reconstrucción. Se creará primero un respaldo .bk con un nombre libre. Esta acción no se puede deshacer desde LumpForge.")
                )
            },
            dismissButton = {
                TextButton(onClick = { showZipOverwriteDialog = false }) {
                    Text(lfText("Cancelar"))
                }
            },
            confirmButton = {
                TextButton(onClick = { startZipOverwrite() }) {
                    Text(lfText("Sobrescribir original"))
                }
            }
        )
    }

    if (showPendingEditsDialog) {
        val session = pendingArchiveEditsByTab[activeWorkspaceTabId]
        if (session != null) {
            AlertDialog(
                onDismissRequest = { showPendingEditsDialog = false },
                title = { Text(lfText("Cambios pendientes")) },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.62f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(session.fileName, fontWeight = FontWeight.SemiBold)
                        session.pendingChanges.forEach { change ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        change.entryName,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        lfText("Recurso #") + (change.entryIndex + 1) +
                                            if (change.removeDuplicateSiblings) {
                                                " · " + lfText("Eliminar duplicados")
                                            } else {
                                                " · " + lfText("Conservar duplicados")
                                            },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    enabled = !isSavingArchiveChanges,
                                    onClick = { discardPendingArchiveEntry(change.entryIndex) }
                                ) {
                                    Text(lfText("Descartar"))
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isSavingArchiveChanges,
                        onClick = { showDiscardPendingDialog = true }
                    ) {
                        Text(lfText("Descartar todos"))
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showPendingEditsDialog = false }) {
                        Text(lfText("Cerrar"))
                    }
                }
            )
        } else {
            showPendingEditsDialog = false
        }
    }

    if (showDiscardPendingDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardPendingDialog = false },
            title = { Text(lfText("Descartar cambios pendientes")) },
            text = {
                Text(lfText("Se eliminarán todos los cambios todavía no guardados de esta pestaña. El archivo original permanecerá intacto."))
            },
            dismissButton = {
                TextButton(onClick = { showDiscardPendingDialog = false }) {
                    Text(lfText("Cancelar"))
                }
            },
            confirmButton = {
                TextButton(onClick = { discardAllActiveArchiveEdits() }) {
                    Text(lfText("Descartar todos"))
                }
            }
        )
    }

    if (showLargeAccessDialog && !hasAllFilesAccess) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text(lfText("Permiso necesario")) },
            text = {
                Text(
                    lfText("LumpForge necesita acceso a todos los archivos para explorar y editar WAD, PK3, ZIP y sus recursos desde cualquier almacenamiento. Android mostrará una pantalla del sistema donde debes activar «Permitir administrar todos los archivos».")
                )
            },
            dismissButton = {
                TextButton(onClick = { context.findActivity()?.finish() }) {
                    Text(lfText("Salir"))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:" + context.packageName)
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Exception) {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                ) { Text(lfText("Conceder acceso")) }
            }
        )
    }

    if (showExitConfirmation) {
        AlertDialog(
            onDismissRequest = { showExitConfirmation = false },
            title = { Text(lfText("Salir de LumpForge")) },
            text = { Text(lfText("¿Quieres cerrar la aplicación?")) },
            dismissButton = {
                TextButton(onClick = { showExitConfirmation = false }) {
                    Text(lfText("Cancelar"))
                }
            },
            confirmButton = {
                TextButton(onClick = { (context as? MainActivity)?.finish() }) {
                    Text(lfText("Salir"))
                }
            }
        )
    }

    if (showAudioSettings) {
        val audioSettingsHeight = (LocalConfiguration.current.screenHeightDp * 0.82f).dp
        Dialog(
            onDismissRequest = { showAudioSettings = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .height(audioSettingsHeight),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                ) {
                    Text(
                        lfText("Ajustes de audio"),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(lfText("Idioma de la aplicación"), fontWeight = FontWeight.SemiBold)
                            Text(
                                lfText(AppLanguage.label(context)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { showLanguageDialog = true }) {
                            Text(lfText("Cambiar idioma"))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                    Text(
                        lfText("Reproductor MIDI predeterminado: Android integrado."),
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        lfText("Los motores externos se instalan como aplicaciones auxiliares. LumpForge no descarga ni ejecuta bibliotecas desde el almacenamiento."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(lfText("Motor MIDI seleccionado"), fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(lfText("Android integrado"))
                            Text(
                                lfText("Reproductor predeterminado; no necesita SoundFont."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = {
                                coroutineScope.launch { stopCurrentMusic() }
                                selectedAudioEnginePackage = null
                                audioPreferences.edit().remove("selected_audio_engine_package").apply()
                            }
                        ) {
                            Text(lfText(if (selectedAudioEnginePackage == null) "En uso" else "Usar"))
                        }
                    }
                    Text(lfText("Motores externos compatibles"), fontWeight = FontWeight.SemiBold)
                    if (installedAudioEngines.isEmpty()) {
                        Text(
                            lfText("No hay motores externos compatibles instalados. Cuando estén disponibles, podrás instalarlos desde un APK descargado manualmente."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        installedAudioEngines.forEach { engine ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(lfText(engine.displayName), fontWeight = FontWeight.Medium)
                                Text(
                                    lfText("${engine.engineId} · API ${engine.apiVersion} · " +
                                        (if (engine.requiresSoundFont) "requiere .sf2" else "no requiere .sf2")),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    lfText("${engine.packageName} · versión ${engine.versionName} (${engine.versionCode})"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    lfText("Servicio: ${if (engine.serviceEnabled) "habilitado" else "deshabilitado"} · " +
                                        "${if (engine.serviceExported) "exportado" else "no exportado"} · " +
                                        "permiso: ${engine.servicePermission ?: "ninguno"}"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = {
                                        coroutineScope.launch { stopCurrentMusic() }
                                        selectedAudioEnginePackage = engine.packageName
                                        audioPreferences.edit()
                                            .putString("selected_audio_engine_package", engine.packageName)
                                            .apply()
                                    }
                                ) {
                                    Text(
                                        lfText(if (selectedAudioEnginePackage == engine.packageName)
                                            "Seleccionado"
                                        else "Usar ${engine.displayName}")
                                    )
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            installedAudioEngines = findInstalledAudioEngines(context)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(lfText("Actualizar lista de complementos"))
                    }
                    Text(
                        lfText("Instala el APK y actualiza esta lista. LumpForge iniciará automáticamente el servicio del complemento al reproducir un MIDI."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        lfText("SoundFont: ${soundFontDisplayName ?: "Ninguno seleccionado"}")
                    )
                    OutlinedButton(
                        onClick = { soundFontPicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            lfText(if (soundFontDisplayName == null)
                                "Seleccionar SoundFont (.sf2)"
                            else "Cambiar SoundFont")
                        )
                    }
                    Text(
                        lfText("Los motores que requieren SoundFont utilizan el archivo .sf2 seleccionado. Otros motores pueden reproducir sin ese archivo."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showAudioSettings = false }) {
                            Text(lfText("Cerrar"))
                        }
                    }
                }
            }
        }
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(lfText("Idioma de la aplicación")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        AppLanguage.set(context, AppLanguage.SYSTEM)
                        showLanguageDialog = false
                        (context as? android.app.Activity)?.recreate()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(lfText("Seguir idioma del teléfono"))
                    }
                    TextButton(onClick = {
                        AppLanguage.set(context, AppLanguage.SPANISH)
                        showLanguageDialog = false
                        (context as? android.app.Activity)?.recreate()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(lfText("Español"))
                    }
                    TextButton(onClick = {
                        AppLanguage.set(context, AppLanguage.ENGLISH)
                        showLanguageDialog = false
                        (context as? android.app.Activity)?.recreate()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(lfText("English"))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) {
                    Text(lfText("Cerrar"))
                }
            }
        )
    }
}

@Composable
private fun WadContents(
    lumps: List<WadLump>,
    selectedLump: WadLump?,
    resourceFormats: Map<Int, String>,
    duplicateLabels: Map<Int, String>,
    textPreview: ArchivePreviewResult?,
    onEditText: (WadLump, ArchivePreviewResult) -> Unit,
    canEditImage: Boolean,
    onEditImage: (WadLump) -> Unit,
    canExportArchiveEntry: Boolean,
    canReplaceArchiveEntry: Boolean,
    archiveActionStatus: String?,
    onExportArchiveEntry: (WadLump) -> Unit,
    onReplaceArchiveEntry: (WadLump) -> Unit,
    previewBitmap: Bitmap?,
    mapPreviewData: WadMapPreviewData?,
    previewMessage: String,
    textures: List<WadTextureDefinition>,
    selectedTexture: WadTextureDefinition?,
    playingSoundIndex: Int?,
    musicDetails: String?,
    canExportMusic: Boolean,
    canPlayMusic: Boolean,
    musicPlaybackState: String,
    audioEngineDisplayName: String,
    onToggleMusicPlayback: () -> Unit,
    onStopMusicPlayback: () -> Unit,
    onSelect: (WadLump) -> Unit,
    onSelectTexture: (WadTextureDefinition) -> Unit,
    onToggleSoundPlayback: (WadLump) -> Unit,
    onExportMusic: () -> Unit,
    isSavingMap: Boolean,
    onSaveSector: (Int, WadMapSector) -> Unit,
    pendingEntryIndices: Set<Int> = emptySet()
) {
    var showTexturePicker by remember { mutableStateOf(false) }
    val lumpListState = remember(lumps) { LazyListState() }
    val detailMaxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.46f

    Column(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.weight(1f)) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                state = lumpListState
            ) {
                items(lumps, key = { it.index }) { lump ->
                val selected = selectedLump?.index == lump.index
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(lump) },
                    color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh
                    else MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        val category = lumpCategory(lumps, lump.index)
                        Surface(
                            modifier = Modifier.size(38.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                WorkspaceGlyph(
                                    when {
                                        category.contains("Gráfico") || category.contains("Textura") -> "image"
                                        category.contains("Sonido") || category.contains("Música") -> "audio"
                                        category.contains("Texto") || category.contains("Script") -> "text"
                                        else -> "file"
                                    },
                                    modifier = Modifier.size(21.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                lfText(lump.name.ifBlank { "(sin nombre)" }),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                lfText("${category} · ${resourceFormats[lump.index] ?: "DATA"} · ${formatSize(lump.size)}"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (lump.index in pendingEntryIndices) {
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
                        duplicateLabels[lump.index]?.let { ordinal ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    lfText("Duplicado") + " " + ordinal,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
            }
            FastScrollbar(lumpListState)
        }

        selectedLump?.let { lump ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(
                    modifier = Modifier
                        .padding(12.dp)
                        .heightIn(max = detailMaxHeight)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(lfText("Recurso seleccionado"), fontWeight = FontWeight.SemiBold)
                    Text(lfText(lump.name.ifBlank { "(sin nombre)" }))
                    Text(lfText("Índice: ${lump.index} · ${lumpCategory(lumps, lump.index)}"))
                    Text(lfText("Offset: ${lump.offset} bytes"))
                    Text(lfText("Tamaño: ${formatSize(lump.size)}"))
                    if (archiveActionStatus != null) {
                        Text(
                            lfText(archiveActionStatus),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = canExportArchiveEntry,
                            onClick = { onExportArchiveEntry(lump) },
                            modifier = Modifier.weight(1f)
                        ) { Text(lfText("Exportar lump")) }
                        OutlinedButton(
                            enabled = canReplaceArchiveEntry,
                            onClick = { onReplaceArchiveEntry(lump) },
                            modifier = Modifier.weight(1f)
                        ) { Text(lfText("Reemplazar lump")) }
                    }
                    if (canEditImage && lumpCategory(lumps, lump.index) in setOf(
                            "Gráfico / sprite", "Parche gráfico", "Textura PNG", "Textura de piso"
                        )
                    ) {
                        OutlinedButton(
                            onClick = { onEditImage(lump) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(lfText("Editar imagen / Doom Patch"))
                        }
                    }
                    if (textPreview?.text != null) {
                        OutlinedButton(
                            enabled = !textPreview.truncated &&
                                lump.size <= MAX_EDITABLE_ARCHIVE_TEXT_BYTES,
                            onClick = { onEditText(lump, textPreview) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(lfText("Editar texto"))
                        }
                        if (textPreview.truncated ||
                            lump.size > MAX_EDITABLE_ARCHIVE_TEXT_BYTES
                        ) {
                            Text(
                                lfText("Solo se pueden editar textos completos de hasta 256 KB."),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            lfText("Vista previa de texto · ${textPreview.textEncodingName}"),
                            fontWeight = FontWeight.SemiBold
                        )
                        SelectionContainer {
                            Text(
                                text = textPreview.text,
                                modifier = Modifier
                                    .heightIn(max = 180.dp)
                                    .verticalScroll(rememberScrollState()),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        if (textPreview.truncated) {
                            Text(
                                lfText("La vista previa muestra solamente los primeros 512 KB."),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (lumpCategory(lumps, lump.index) == "Sonido") {
                        OutlinedButton(
                            onClick = { onToggleSoundPlayback(lump) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                lfText(if (playingSoundIndex == lump.index) "Detener sonido"
                                else "Reproducir sonido")
                            )
                        }
                    }
                    if (lumpCategory(lumps, lump.index) == "Música") {
                        musicDetails?.let { details ->
                            Text(
                                lfText(details),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            lfText("Reproductor MIDI: $audioEngineDisplayName"),
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedButton(
                            onClick = onToggleMusicPlayback,
                            enabled = canPlayMusic &&
                                musicPlaybackState != "loading" &&
                                musicPlaybackState != "reconnecting" &&
                                musicPlaybackState != "pausing" &&
                                musicPlaybackState != "resuming",
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                lfText(when (musicPlaybackState) {
                                    "playing" -> "Pausar música"
                                    "paused" -> "Reanudar música"
                                    "loading" -> "Preparando MIDI…"
                                    "reconnecting" -> "Reconectando FluidSynth…"
                                    "pausing" -> "Pausando música…"
                                    "resuming" -> "Reanudando música…"
                                    else -> "Reproducir música"
                                })
                            )
                        }
                        OutlinedButton(
                            onClick = onStopMusicPlayback,
                            enabled = musicPlaybackState == "playing" ||
                                musicPlaybackState == "paused" ||
                                musicPlaybackState == "loading" ||
                                musicPlaybackState == "reconnecting" ||
                                musicPlaybackState == "pausing" ||
                                musicPlaybackState == "resuming",
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(lfText("Detener música"))
                        }
                        OutlinedButton(
                            onClick = onExportMusic,
                            enabled = canExportMusic,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(lfText("Exportar pista MIDI"))
                        }
                        Text(
                            lfText("La reproducción predeterminada utiliza el banco de instrumentos del sistema Android. Los complementos externos y sus SoundFonts se configuran desde Ajustes."),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (lump.name.equals("TEXTURE1", true) ||
                        lump.name.equals("TEXTURE2", true) ||
                        lump.name.equals("TEXTURES", true)
                    ) {
                        if (selectedTexture != null) {
                            Text(
                                lfText("Textura elegida: ${selectedTexture.name} · ${selectedTexture.width} × ${selectedTexture.height}"),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        OutlinedButton(
                            onClick = { showTexturePicker = true },
                            enabled = textures.isNotEmpty()
                        ) {
                            Text(
                                lfText(if (textures.isEmpty()) "No hay texturas para explorar"
                                else if (selectedTexture == null) "Elegir textura (${textures.size})"
                                else "Cambiar textura (${textures.size})")
                            )
                        }
                    }
                    Text(
                        lfText(previewMessage),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    previewBitmap?.let { bitmap ->
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Vista previa de ${lump.name}",
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                        )
                    }
                    mapPreviewData?.let { mapData ->
                        Text(
                            lfText("Vista previa 2D · ${mapData.mapName}"),
                            fontWeight = FontWeight.SemiBold
                        )
                        MapPreviewCanvas(
                            data = mapData,
                            isSavingMap = isSavingMap,
                            onSaveSector = onSaveSector
                        )
                        Text(
                            lfText("Líneas del mapa y posiciones de objetos. La vista texturizada y las alturas se incorporarán en otra etapa."),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showTexturePicker) {
        AlertDialog(
            onDismissRequest = { showTexturePicker = false },
            title = { Text(lfText("Texturas disponibles")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        lfText("${textures.size} definiciones encontradas en ${if (selectedTexture?.sourceLump == "TEXTURES") "TEXTURES" else "TEXTURE1/TEXTURE2"}."),
                        style = MaterialTheme.typography.bodySmall
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(textures) { texture ->
                            TextButton(
                                onClick = {
                                    onSelectTexture(texture)
                                    showTexturePicker = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        lfText(texture.name),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        lfText("${texture.width} × ${texture.height} · ${texture.patches.size} parches · ${texture.sourceLump}"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTexturePicker = false }) {
                    Text(lfText("Cerrar"))
                }
            }
        )
    }
}

@Composable
private fun MapPreviewCanvas(
    data: WadMapPreviewData,
    isSavingMap: Boolean,
    onSaveSector: (Int, WadMapSector) -> Unit
) {
    val lineColor = MaterialTheme.colorScheme.onSurface
    val selectedColor = MaterialTheme.colorScheme.primary
    val thingColor = MaterialTheme.colorScheme.tertiary
    val backgroundColor = MaterialTheme.colorScheme.surfaceVariant
    val density = androidx.compose.ui.platform.LocalDensity.current.density

    var showThings by remember(data.mapName) { mutableStateOf(true) }
    var userZoom by remember(data.mapName) { mutableStateOf(1f) }
    var userPan by remember(data.mapName) { mutableStateOf(Offset.Zero) }
    var selectedLineIndex by remember(data.mapName) { mutableStateOf<Int?>(null) }
    var selectedThingIndex by remember(data.mapName) { mutableStateOf<Int?>(null) }
    var selectedSectorIndex by remember(data.mapName) { mutableStateOf<Int?>(null) }
    var showElementDetails by remember(data.mapName) { mutableStateOf(false) }
    var showSectorPicker by remember(data.mapName) { mutableStateOf(false) }
    var showSectorDetails by remember(data.mapName) { mutableStateOf(false) }
    var showSectorEditor by remember(data.mapName) { mutableStateOf(false) }
    var sectorEditFloorHeight by remember(data.mapName) { mutableStateOf("") }
    var sectorEditCeilingHeight by remember(data.mapName) { mutableStateOf("") }
    var sectorEditFloorTexture by remember(data.mapName) { mutableStateOf("") }
    var sectorEditCeilingTexture by remember(data.mapName) { mutableStateOf("") }
    var sectorEditLightLevel by remember(data.mapName) { mutableStateOf("") }
    var sectorEditSpecial by remember(data.mapName) { mutableStateOf("") }
    var sectorEditTag by remember(data.mapName) { mutableStateOf("") }
    var sectorEditError by remember(data.mapName) { mutableStateOf<String?>(null) }

    val usedVertexIndices = remember(data) {
        data.lines.asSequence()
            .flatMap { sequenceOf(it.startVertex, it.endVertex) }
            .distinct()
            .toList()
    }
    val usedVertices = remember(data, usedVertexIndices) {
        usedVertexIndices.mapNotNull(data.vertices::getOrNull)
    }
    val geometryIndex = remember(data) {
        WadMapGeometryIndex.build(data)
    }
    val selectedSectorBoundaryLines = remember(geometryIndex, selectedSectorIndex) {
        selectedSectorIndex?.let {
            geometryIndex.sectorBoundaryLineIndices.getOrNull(it)
        }.orEmpty()
    }

    if (usedVertices.isEmpty()) {
        Text(
            lfText("El mapa no contiene vértices conectados a líneas."),
            color = MaterialTheme.colorScheme.error
        )
        return
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = { showThings = !showThings }) {
            Text(lfText(if (showThings) "Ocultar objetos" else "Mostrar objetos"))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                lfText("${(userZoom * 100).toInt()}%"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = {
                    userZoom = 1f
                    userPan = Offset.Zero
                    selectedLineIndex = null
                    selectedThingIndex = null
                    selectedSectorIndex = null
                    showElementDetails = false
                    showSectorPicker = false
                    showSectorDetails = false
                    showSectorEditor = false
                },
                enabled = userZoom != 1f || userPan != Offset.Zero ||
                    selectedLineIndex != null || selectedThingIndex != null ||
                    selectedSectorIndex != null
            ) {
                Text(lfText("Restablecer"))
            }
        }
    }

    if (data.sectors.isNotEmpty()) {
        TextButton(
            onClick = { showSectorPicker = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(lfText("Explorar sectores (${data.sectors.size})"))
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(320.dp)
            .clipToBounds()
            .pointerInput(data.mapName) {
                detectTransformGestures { _, pan, zoomChange, _ ->
                    userZoom = (userZoom * zoomChange).coerceIn(1f, 12f)
                    userPan = userPan + pan
                }
            }
            .pointerInput(data, geometryIndex, userZoom, userPan, showThings) {
                detectTapGestures { tap ->
                    val minX = usedVertices.minOf { it.x }.toFloat()
                    val maxX = usedVertices.maxOf { it.x }.toFloat()
                    val minY = usedVertices.minOf { it.y }.toFloat()
                    val maxY = usedVertices.maxOf { it.y }.toFloat()
                    val spanX = (maxX - minX).coerceAtLeast(1f)
                    val spanY = (maxY - minY).coerceAtLeast(1f)
                    val padding = 18f * density
                    val availableWidth = (size.width - padding * 2).coerceAtLeast(1f)
                    val availableHeight = (size.height - padding * 2).coerceAtLeast(1f)
                    val scale = minOf(availableWidth / spanX, availableHeight / spanY)
                    val contentWidth = spanX * scale
                    val contentHeight = spanY * scale
                    val left = (size.width - contentWidth) / 2f
                    val top = (size.height - contentHeight) / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)

                    fun project(x: Int, y: Int): Offset {
                        val fitted = Offset(
                            left + (x - minX) * scale,
                            top + (maxY - y) * scale
                        )
                        return center + (fitted - center) * userZoom + userPan
                    }

                    fun distanceToSegment(point: Offset, a: Offset, b: Offset): Float {
                        val dx = b.x - a.x
                        val dy = b.y - a.y
                        val lengthSquared = dx * dx + dy * dy
                        if (lengthSquared <= 0.001f) return (point - a).getDistance()
                        val t = (((point.x - a.x) * dx + (point.y - a.y) * dy) /
                            lengthSquared).coerceIn(0f, 1f)
                        val closest = Offset(a.x + t * dx, a.y + t * dy)
                        return (point - closest).getDistance()
                    }

                    val nearestThing = if (showThings) {
                        data.things.indices
                            .map { index -> index to (tap - project(data.things[index].x, data.things[index].y)).getDistance() }
                            .filter { it.second <= 22f * density }
                            .minByOrNull { it.second }
                    } else null

                    if (nearestThing != null) {
                        selectedThingIndex = nearestThing.first
                        selectedLineIndex = null
                        selectedSectorIndex = null
                        showSectorDetails = false
                        showElementDetails = true
                    } else {
                        val nearestLine = data.lines.indices
                            .mapNotNull { index ->
                                val line = data.lines[index]
                                val a = data.vertices.getOrNull(line.startVertex) ?: return@mapNotNull null
                                val b = data.vertices.getOrNull(line.endVertex) ?: return@mapNotNull null
                                index to distanceToSegment(tap, project(a.x, a.y), project(b.x, b.y))
                            }
                            .filter { it.second <= 18f * density }
                            .minByOrNull { it.second }

                        if (nearestLine != null) {
                            selectedLineIndex = nearestLine.first
                            selectedThingIndex = null
                            selectedSectorIndex = null
                            showSectorDetails = false
                            showElementDetails = true
                        } else {
                            // Undo fit + zoom + pan to convert this screen tap
                            // back into the original Doom map coordinate system.
                            val fittedTap = Offset(
                                center.x + (tap.x - center.x - userPan.x) / userZoom,
                                center.y + (tap.y - center.y - userPan.y) / userZoom
                            )
                            val insideMapBounds =
                                fittedTap.x >= left && fittedTap.x <= left + contentWidth &&
                                fittedTap.y >= top && fittedTap.y <= top + contentHeight

                            val hitSector = if (insideMapBounds) {
                                val mapX = minX + (fittedTap.x - left) / scale
                                val mapY = maxY - (fittedTap.y - top) / scale
                                geometryIndex.findSectorAtPoint(data, mapX, mapY)
                            } else {
                                null
                            }

                            if (hitSector != null) {
                                selectedSectorIndex = hitSector
                                selectedLineIndex = null
                                selectedThingIndex = null
                                showElementDetails = false
                                showSectorDetails = true
                            }
                        }
                    }
                }
            }
    ) {
        drawRect(color = backgroundColor)

        val minX = usedVertices.minOf { it.x }.toFloat()
        val maxX = usedVertices.maxOf { it.x }.toFloat()
        val minY = usedVertices.minOf { it.y }.toFloat()
        val maxY = usedVertices.maxOf { it.y }.toFloat()
        val spanX = (maxX - minX).coerceAtLeast(1f)
        val spanY = (maxY - minY).coerceAtLeast(1f)
        val padding = 18.dp.toPx()
        val availableWidth = (size.width - padding * 2).coerceAtLeast(1f)
        val availableHeight = (size.height - padding * 2).coerceAtLeast(1f)
        val scale = minOf(availableWidth / spanX, availableHeight / spanY)
        val contentWidth = spanX * scale
        val contentHeight = spanY * scale
        val left = (size.width - contentWidth) / 2f
        val top = (size.height - contentHeight) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)

        fun project(vertex: WadMapVertex): Offset {
            val fitted = Offset(
                x = left + (vertex.x - minX) * scale,
                y = top + (maxY - vertex.y) * scale
            )
            return center + (fitted - center) * userZoom + userPan
        }

        val lineStroke = 2.dp.toPx().coerceAtLeast(1.5f)
        data.lines.forEachIndexed { index, line ->
            val startVertex = data.vertices.getOrNull(line.startVertex) ?: return@forEachIndexed
            val endVertex = data.vertices.getOrNull(line.endVertex) ?: return@forEachIndexed
            val isSelected = selectedLineIndex == index
            val isSectorBoundary = index in selectedSectorBoundaryLines
            drawLine(
                color = when {
                    isSelected -> selectedColor
                    isSectorBoundary -> selectedColor.copy(alpha = 0.82f)
                    else -> lineColor
                },
                start = project(startVertex),
                end = project(endVertex),
                strokeWidth = when {
                    isSelected -> lineStroke * 2.5f
                    isSectorBoundary -> lineStroke * 1.9f
                    else -> lineStroke
                },
                cap = StrokeCap.Round
            )
        }

        if (showThings) {
            val thingRadius = 1.6.dp.toPx().coerceAtLeast(1f)
            data.things.forEachIndexed { index, thing ->
                val isSelected = selectedThingIndex == index
                drawCircle(
                    color = if (isSelected) selectedColor else thingColor.copy(alpha = 0.72f),
                    radius = if (isSelected) thingRadius * 3f else thingRadius,
                    center = project(WadMapVertex(thing.x, thing.y))
                )
            }
        }
    }

    val selectedThing = selectedThingIndex?.let(data.things::getOrNull)
    val selectedLine = selectedLineIndex?.let(data.lines::getOrNull)
    val selectedLineSectors = remember(selectedLine, data.sideDefs, data.sectors) {
        selectedLine?.let { line ->
            listOf(line.rightSide, line.leftSide)
                .filter { it != 0xffff }
                .mapNotNull { sideIndex -> data.sideDefs.getOrNull(sideIndex)?.sectorIndex }
                .distinct()
                .mapNotNull { sectorIndex ->
                    data.sectors.getOrNull(sectorIndex)?.let { sectorIndex to it }
                }
        }.orEmpty()
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            lfText("━ Geometría"),
            style = MaterialTheme.typography.labelSmall,
            color = lineColor
        )
        if (showThings) {
            Text(
                lfText("● Objetos"),
                style = MaterialTheme.typography.labelSmall,
                color = thingColor
            )
        }
        Text(
            lfText("Toca elementos · Pellizca para zoom · Arrastra para mover"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (showElementDetails && (selectedThing != null || selectedLine != null)) {
        AlertDialog(
            onDismissRequest = { showElementDetails = false },
            title = {
                Text(lfText(if (selectedThing != null) "Propiedades del objeto" else "Propiedades de la línea"))
            },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(lfText("Mapa: ${data.mapName}"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (selectedThing != null) {
                        val thingFlags = WadMapLabels.thingFlags(selectedThing.flags)
                        Text(
                            lfText(WadMapLabels.thingName(selectedThing.type)),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(lfText("DoomEd: #${selectedThing.type} · ${WadMapLabels.thingCategory(selectedThing.type)}"))
                        Text(lfText("Posición X: ${selectedThing.x}"))
                        Text(lfText("Posición Y: ${selectedThing.y}"))
                        Text(lfText("Orientación: ${selectedThing.angle}°"))
                        HorizontalDivider()
                        Text(lfText("Flags: ${selectedThing.flags} (0x${selectedThing.flags.toString(16).uppercase().padStart(4, '0')})"), fontWeight = FontWeight.SemiBold)
                        thingFlags.labels.forEach { label ->
                            Text(lfText("• $label"))
                        }
                        if (thingFlags.unknownMask != 0) {
                            Text(
                                lfText(WadMapLabels.unknownFlags(thingFlags.unknownMask)),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    } else if (selectedLine != null) {
                        val lineFlags = WadMapLabels.lineFlags(selectedLine.flags)
                        Text(lfText("Vértice inicial: ${selectedLine.startVertex}"))
                        Text(lfText("Vértice final: ${selectedLine.endVertex}"))
                        Text(
                            lfText("Flags: ${selectedLine.flags} (0x${selectedLine.flags.toString(16).uppercase().padStart(4, '0')})"),
                            fontWeight = FontWeight.SemiBold
                        )
                        lineFlags.labels.forEach { label ->
                            Text(lfText("• $label"))
                        }
                        if (lineFlags.labels.isEmpty()) {
                            Text(lfText("Sin flags de línea activados."))
                        }
                        if (lineFlags.unknownMask != 0) {
                            Text(
                                lfText(WadMapLabels.unknownFlags(lineFlags.unknownMask)),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Text(lfText("Especial: ${selectedLine.special}"))
                        Text(lfText("Tag: ${selectedLine.tag}"))
                        Text(lfText("Lado frontal: ${if (selectedLine.rightSide == 0xffff) "Ninguno" else selectedLine.rightSide}"))
                        Text(lfText("Lado posterior: ${if (selectedLine.leftSide == 0xffff) "Ninguno" else selectedLine.leftSide}"))
                        if (selectedLineSectors.isNotEmpty()) {
                            HorizontalDivider()
                            Text(lfText("Sectores adyacentes"), fontWeight = FontWeight.SemiBold)
                            selectedLineSectors.forEach { (sectorIndex, sector) ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(lfText("Sector #$sectorIndex"), fontWeight = FontWeight.SemiBold)
                                    Text(lfText("Suelo: ${sector.floorHeight} · ${sector.floorTexture}"))
                                    Text(lfText("Techo: ${sector.ceilingHeight} · ${sector.ceilingTexture}"))
                                    Text(lfText("Iluminación: ${sector.lightLevel}"))
                                    Text(lfText("Especial: ${WadMapLabels.sectorSpecialName(sector.special)} · Tag: ${sector.tag}"))
                                    TextButton(
                                        onClick = {
                                            selectedSectorIndex = sectorIndex
                                            showElementDetails = false
                                            showSectorDetails = true
                                        }
                                    ) {
                                        Text(lfText("Inspeccionar sector #$sectorIndex"))
                                    }
                                }
                            }
                        } else {
                            Text(lfText("No se pudieron resolver los sectores adyacentes."))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showElementDetails = false }) {
                    Text(lfText("Cerrar"))
                }
            }
        )
    }

    if (showSectorPicker) {
        AlertDialog(
            onDismissRequest = { showSectorPicker = false },
            title = { Text(lfText("Sectores de ${data.mapName}")) },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp)
                ) {
                    items(data.sectors.indices.toList()) { sectorIndex ->
                        val sector = data.sectors[sectorIndex]
                        TextButton(
                            onClick = {
                                selectedSectorIndex = sectorIndex
                                showSectorPicker = false
                                showSectorDetails = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(lfText("Sector #$sectorIndex"), fontWeight = FontWeight.SemiBold)
                                Text(
                                    lfText("Suelo ${sector.floorHeight} · Techo ${sector.ceilingHeight} · Luz ${sector.lightLevel}"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    lfText("${sector.floorTexture} / ${sector.ceilingTexture}"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSectorPicker = false }) {
                    Text(lfText("Cerrar"))
                }
            }
        )
    }

    val selectedSector = selectedSectorIndex?.let(data.sectors::getOrNull)
    if (showSectorEditor && selectedSector != null && selectedSectorIndex != null) {
        AlertDialog(
            onDismissRequest = {
                if (!isSavingMap) {
                    showSectorEditor = false
                    showSectorDetails = true
                }
            },
            title = { Text(lfText("Editar sector #$selectedSectorIndex")) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        lfText("Los cambios se guardarán en una copia nueva del WAD. El archivo original no se modificará."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = sectorEditFloorHeight,
                        onValueChange = { sectorEditFloorHeight = it; sectorEditError = null },
                        label = { Text(lfText("Altura del suelo")) },
                        singleLine = true,
                        enabled = !isSavingMap,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sectorEditCeilingHeight,
                        onValueChange = { sectorEditCeilingHeight = it; sectorEditError = null },
                        label = { Text(lfText("Altura del techo")) },
                        singleLine = true,
                        enabled = !isSavingMap,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sectorEditFloorTexture,
                        onValueChange = {
                            sectorEditFloorTexture = it.uppercase(Locale.ROOT)
                            sectorEditError = null
                        },
                        label = { Text(lfText("Textura del suelo (máximo 8 caracteres)")) },
                        singleLine = true,
                        enabled = !isSavingMap,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sectorEditCeilingTexture,
                        onValueChange = {
                            sectorEditCeilingTexture = it.uppercase(Locale.ROOT)
                            sectorEditError = null
                        },
                        label = { Text(lfText("Textura del techo (máximo 8 caracteres)")) },
                        singleLine = true,
                        enabled = !isSavingMap,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sectorEditLightLevel,
                        onValueChange = { sectorEditLightLevel = it; sectorEditError = null },
                        label = { Text(lfText("Iluminación (0–255)")) },
                        singleLine = true,
                        enabled = !isSavingMap,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sectorEditSpecial,
                        onValueChange = { sectorEditSpecial = it; sectorEditError = null },
                        label = { Text(lfText("Especial (0–65535)")) },
                        singleLine = true,
                        enabled = !isSavingMap,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sectorEditTag,
                        onValueChange = { sectorEditTag = it; sectorEditError = null },
                        label = { Text(lfText("Tag (0–65535)")) },
                        singleLine = true,
                        enabled = !isSavingMap,
                        modifier = Modifier.fillMaxWidth()
                    )
                    sectorEditError?.let { message ->
                        Text(
                            lfText(message),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (isSavingMap) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp))
                            Text(lfText("Creando y verificando la copia…"))
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            showSectorEditor = false
                            showSectorDetails = true
                        },
                        enabled = !isSavingMap
                    ) {
                        Text(lfText("Cancelar"))
                    }
                    Button(
                        enabled = !isSavingMap,
                        onClick = {
                            try {
                                val sectorIndex = selectedSectorIndex
                                    ?: throw IllegalStateException("No hay un sector seleccionado.")
                                val updated = selectedSector.copy(
                                    floorHeight = sectorEditFloorHeight.toIntOrNull()
                                        ?: throw IllegalArgumentException("La altura del suelo debe ser un número entero."),
                                    ceilingHeight = sectorEditCeilingHeight.toIntOrNull()
                                        ?: throw IllegalArgumentException("La altura del techo debe ser un número entero."),
                                    floorTexture = sectorEditFloorTexture.trim(),
                                    ceilingTexture = sectorEditCeilingTexture.trim(),
                                    lightLevel = sectorEditLightLevel.toIntOrNull()
                                        ?: throw IllegalArgumentException("La iluminación debe ser un número entero."),
                                    special = sectorEditSpecial.toIntOrNull()
                                        ?: throw IllegalArgumentException("El especial debe ser un número entero."),
                                    tag = sectorEditTag.toIntOrNull()
                                        ?: throw IllegalArgumentException("El tag debe ser un número entero.")
                                )
                                WadSectorCodec.encode(updated)
                                onSaveSector(sectorIndex, updated)
                                showSectorEditor = false
                                showSectorDetails = false
                            } catch (error: Exception) {
                                sectorEditError = error.localizedMessage
                                    ?: "Revisa los valores introducidos."
                            }
                        }
                    ) {
                        Text(lfText("Guardar copia"))
                    }
                }
            }
        )
    }

    if (showSectorDetails && selectedSector != null) {
        AlertDialog(
            onDismissRequest = { showSectorDetails = false },
            title = { Text(lfText("Propiedades del sector #$selectedSectorIndex")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(lfText("Mapa: ${data.mapName}"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(lfText("Altura del suelo: ${selectedSector.floorHeight}"))
                    Text(lfText("Textura del suelo: ${selectedSector.floorTexture}"))
                    Text(lfText("Altura del techo: ${selectedSector.ceilingHeight}"))
                    Text(lfText("Textura del techo: ${selectedSector.ceilingTexture}"))
                    Text(lfText("Iluminación: ${selectedSector.lightLevel} / 255"))
                    Text(lfText("Especial: ${WadMapLabels.sectorSpecialName(selectedSector.special)} (${selectedSector.special})"))
                    Text(lfText("Tag: ${selectedSector.tag}"))
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            sectorEditFloorHeight = selectedSector.floorHeight.toString()
                            sectorEditCeilingHeight = selectedSector.ceilingHeight.toString()
                            sectorEditFloorTexture = selectedSector.floorTexture
                            sectorEditCeilingTexture = selectedSector.ceilingTexture
                            sectorEditLightLevel = selectedSector.lightLevel.toString()
                            sectorEditSpecial = selectedSector.special.toString()
                            sectorEditTag = selectedSector.tag.toString()
                            sectorEditError = null
                            showSectorDetails = false
                            showSectorEditor = true
                        },
                        enabled = !isSavingMap
                    ) {
                        Text(lfText("Editar"))
                    }
                    TextButton(onClick = { showSectorDetails = false }) {
                        Text(lfText("Cerrar"))
                    }
                }
            }
        )
    }
}

@Composable
private fun FastScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val totalItems = listState.layoutInfo.totalItemsCount
    val visibleItems = listState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
    if (totalItems <= visibleItems) return

    val maxFirstVisible = (totalItems - visibleItems).coerceAtLeast(1)
    val progress = (listState.firstVisibleItemIndex.toFloat() / maxFirstVisible)
        .coerceIn(0f, 1f)
    val thumbFraction = (visibleItems.toFloat() / totalItems).coerceIn(0.06f, 1f)

    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val thumbColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.82f)

    Canvas(
        modifier = modifier
            .width(24.dp)
            .fillMaxHeight()
            .pointerInput(listState, totalItems, maxFirstVisible) {
                detectTapGestures { offset ->
                    val trackHeight = size.height.toFloat().coerceAtLeast(1f)
                    val target = (
                        offset.y / trackHeight * maxFirstVisible
                    ).roundToInt().coerceIn(0, maxFirstVisible)
                    scope.launch { listState.scrollToItem(target) }
                }
            }
            .pointerInput(listState, totalItems, maxFirstVisible) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val trackHeight = size.height.toFloat().coerceAtLeast(1f)
                    val target = (
                        change.position.y / trackHeight * maxFirstVisible
                    ).roundToInt().coerceIn(0, maxFirstVisible)
                    scope.launch { listState.scrollToItem(target) }
                }
            }
    ) {
        val trackWidth = 4.dp.toPx()
        val thumbWidth = 6.dp.toPx()
        val thumbHeight = (size.height * thumbFraction)
            .coerceAtLeast(30.dp.toPx())
            .coerceAtMost(size.height)
        val thumbTop = (size.height - thumbHeight) * progress

        drawRect(
            color = trackColor,
            topLeft = Offset((size.width - trackWidth) / 2f, 0f),
            size = Size(trackWidth, size.height)
        )
        drawRect(
            color = thumbColor,
            topLeft = Offset((size.width - thumbWidth) / 2f, thumbTop),
            size = Size(thumbWidth, thumbHeight)
        )
    }
}

private fun nextSafBackupName(parent: DocumentFile, originalName: String): String {
    val first = originalName + ".bk"
    if (parent.findFile(first) == null) return first
    val dot = originalName.lastIndexOf('.')
    val stem = if (dot > 0) originalName.substring(0, dot) else originalName
    val extension = if (dot > 0) originalName.substring(dot) else ""
    var suffix = 1
    var candidate: String
    do {
        candidate = stem + "-" + suffix + extension + ".bk"
        suffix++
    } while (parent.findFile(candidate) != null)
    return candidate
}

/**
 * Document-provider overwrite for archives created through Android's
 * destination picker. It creates a collision-safe sibling .bk backup,
 * writes the rebuilt archive, and validates the saved document. If writing
 * or validation fails, it attempts to restore the original from the backup.
 */
private fun overwriteSafDocumentSafely(
    context: Context,
    source: DocumentFile,
    preparedArchive: File
): DocumentFile {
    require(source.isFile && source.canWrite()) {
        "The selected document is not writable. Use Save archive copy instead."
    }
    require(preparedArchive.isFile && preparedArchive.canRead()) {
        "The rebuilt archive is unavailable."
    }
    LumpArchiveReader.read(preparedArchive)
    val parent = source.parentFile
        ?: throw IllegalArgumentException("The selected SAF archive has no writable parent folder.")
    require(parent.canWrite()) { "Android does not allow creating a backup in this folder." }
    val originalName = source.name
        ?: throw IllegalArgumentException("The selected SAF archive has no file name.")
    val backup = parent.createFile(
        source.type ?: "application/octet-stream",
        nextSafBackupName(parent, originalName)
    ) ?: throw IllegalStateException("Could not create a backup next to the original archive.")

    var backupComplete = false
    try {
        val originalInput = context.contentResolver.openInputStream(source.uri)
            ?: throw IllegalStateException("Android could not read the original archive.")
        val backupOutput = context.contentResolver.openOutputStream(backup.uri, "wt")
            ?: throw IllegalStateException("Android could not write the backup file.")
        originalInput.use { input -> backupOutput.use { output -> input.copyTo(output) } }
        backupComplete = true

        try {
            val output = context.contentResolver.openOutputStream(source.uri, "wt")
                ?: throw IllegalStateException("Android could not overwrite the selected archive.")
            preparedArchive.inputStream().buffered().use { input ->
                output.use { input.copyTo(it) }
            }

            val verification = File.createTempFile(
                "lumpforge-saf-verify-",
                ".zip",
                context.cacheDir
            )
            try {
                val savedInput = context.contentResolver.openInputStream(source.uri)
                    ?: throw IllegalStateException("Android could not verify the saved archive.")
                savedInput.use { input ->
                    verification.outputStream().buffered().use { output -> input.copyTo(output) }
                }
                LumpArchiveReader.read(verification)
            } finally {
                verification.delete()
            }
            return backup
        } catch (writeError: Exception) {
            try {
                val backupInput = context.contentResolver.openInputStream(backup.uri)
                    ?: throw IllegalStateException("The backup file cannot be read for recovery.")
                val restoreOutput = context.contentResolver.openOutputStream(source.uri, "wt")
                    ?: throw IllegalStateException("The original archive cannot be restored.")
                backupInput.use { input -> restoreOutput.use { output -> input.copyTo(output) } }
            } catch (restoreError: Exception) {
                throw IllegalStateException(
                    "The overwrite failed and automatic restoration was unsuccessful. The original remains in the backup file " + backup.name,
                    restoreError
                )
            }
            throw IllegalStateException(
                "The overwrite failed. The original archive was restored from its backup.",
                writeError
            )
        }
    } catch (error: Exception) {
        if (!backupComplete) backup.delete()
        throw error
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun isSupportedArchiveFile(file: File): Boolean =
    file.extension.lowercase(Locale.ROOT) in setOf("wad", "pk3", "zip")

@Suppress("DEPRECATION")
private fun parentLargeFolder(context: Context, current: File?): File? {
    if (current == null) return null
    val currentPath = runCatching { current.canonicalFile }.getOrElse { current.absoluteFile }
    val root = getLargeStorageRoots(context).firstOrNull { candidate ->
        val rootPath = runCatching { candidate.canonicalFile }.getOrElse { candidate.absoluteFile }
        currentPath.path == rootPath.path ||
            currentPath.path.startsWith(rootPath.path.trimEnd(File.separatorChar) + File.separator)
    } ?: return null
    val rootPath = runCatching { root.canonicalFile }.getOrElse { root.absoluteFile }
    if (currentPath.path == rootPath.path) return null
    val parent = currentPath.parentFile ?: return null
    val parentPath = runCatching { parent.canonicalFile }.getOrElse { parent.absoluteFile }
    return parent.takeIf {
        parentPath.path == rootPath.path ||
            parentPath.path.startsWith(rootPath.path.trimEnd(File.separatorChar) + File.separator)
    }
}

private fun getLargeStorageRoots(context: Context): List<File> {
    val roots = LinkedHashMap<String, File>()
    val primary = Environment.getExternalStorageDirectory()
    if (primary.isDirectory) {
        val key = runCatching { primary.canonicalPath }.getOrDefault(primary.absolutePath)
        roots[key] = primary
    }
    val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
    storageManager?.storageVolumes?.forEach { volume ->
        val directory = runCatching { volume.directory }.getOrNull()
        if (directory != null && directory.isDirectory) {
            val key = runCatching { directory.canonicalPath }.getOrDefault(directory.absolutePath)
            roots.putIfAbsent(key, directory)
        }
    }
    return roots.values.sortedBy { it.absolutePath.lowercase(Locale.ROOT) }
}

private fun detectWadResourceFormats(
    file: File,
    entries: List<LumpArchiveEntry>
): Map<Int, String> {
    val formats = LinkedHashMap<Int, String>(entries.size)
    java.io.RandomAccessFile(file, "r").use { input ->
        entries.forEach { entry ->
            if (entry.size <= 0L || entry.offset == null) {
                formats[entry.index] = "EMPTY"
                return@forEach
            }
            val headerLength = minOf(entry.size, 16L).toInt()
            val header = ByteArray(headerLength)
            input.seek(entry.offset)
            input.readFully(header)
            val format = when {
                header.size >= 8 &&
                    header.copyOfRange(0, 8).contentEquals(
                        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
                    ) -> "PNG"
                header.size >= 3 &&
                    header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte() -> "JPG"
                header.size >= 6 &&
                    String(header, 0, 3, Charsets.US_ASCII) == "GIF" -> "GIF"
                header.size >= 12 &&
                    String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                    String(header, 8, 4, Charsets.US_ASCII) == "WEBP" -> "WEBP"
                header.size >= 12 &&
                    String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                    String(header, 8, 4, Charsets.US_ASCII) == "WAVE" -> "WAV"
                header.size >= 12 &&
                    String(header, 4, 4, Charsets.US_ASCII) == "ftyp" -> "M4A"
                header.size >= 4 && String(header, 0, 4, Charsets.US_ASCII) == "fLaC" -> "FLAC"
                header.size >= 5 && String(header, 0, 5, Charsets.US_ASCII) == "#!AMR" -> "AMR"
                header.size >= 2 && header[0] == 0xFF.toByte() &&
                    (header[1].toInt() and 0xF6) == 0xF0 -> "AAC"
                header.size >= 2 && header[0] == 'B'.code.toByte() && header[1] == 'M'.code.toByte() -> "BMP"
                header.size >= 4 && String(header, 0, 3, Charsets.US_ASCII) == "MUS" &&
                    header[3] == 0x1A.toByte() -> "MUS"
                header.size >= 4 && String(header, 0, 4, Charsets.US_ASCII) == "MThd" -> "MIDI"
                header.size >= 4 && String(header, 0, 4, Charsets.US_ASCII) == "OggS" -> "OGG"
                header.size >= 3 && String(header, 0, 3, Charsets.US_ASCII) == "ID3" -> "MP3"
                looksLikeDoomPatchHeader(input, entry.offset, entry.size, header) -> "GFX"
                else -> {
                    val name = entry.name.uppercase(Locale.ROOT)
                    when {
                        name.startsWith("DS") -> "DMX"
                        name.startsWith("D_") -> "MUS"
                        name in setOf("DECORATE", "MAPINFO", "UMAPINFO", "ZMAPINFO", "TEXTURES", "SNDINFO",
                            "GLDEFS", "ANIMDEFS", "MODELDEF", "TERRAIN", "LOCKDEFS", "GAMEINFO",
                            "KEYCONF", "LANGUAGE", "LOADACS", "CVARINFO", "MENUDEF", "FONTDEFS",
                            "SBARINFO", "DEHACKED", "MUSINFO", "ZSCRIPT") -> "TEXT"
                        name in setOf("THINGS", "LINEDEFS", "SIDEDEFS", "VERTEXES", "SEGS",
                            "SSECTORS", "NODES", "SECTORS", "REJECT", "BLOCKMAP") -> "BINARY"
                        else -> "DATA"
                    }
                }
            }
            formats[entry.index] = format
        }
    }
    return formats
}

private fun looksLikeDoomPatchHeader(
    input: java.io.RandomAccessFile,
    offset: Long,
    size: Long,
    header: ByteArray
): Boolean = runCatching {
    if (header.size < 8) return@runCatching false
    fun u16(position: Int): Int =
        (header[position].toInt() and 0xFF) or
            ((header[position + 1].toInt() and 0xFF) shl 8)
    val width = u16(0)
    val height = u16(2)
    if (width !in 1..2048 || height !in 1..2048) return@runCatching false

    val tableEnd = 8L + width.toLong() * 4L
    if (tableEnd > size) return@runCatching false
    val maxPostsPerColumn = height + 1
    var totalPosts = 0

    repeat(width) { columnIndex ->
        input.seek(offset + 8L + columnIndex.toLong() * 4L)
        val columnBytes = ByteArray(4).also { input.readFully(it) }
        val columnOffset =
            (columnBytes[0].toLong() and 0xFFL) or
                ((columnBytes[1].toLong() and 0xFFL) shl 8) or
                ((columnBytes[2].toLong() and 0xFFL) shl 16) or
                ((columnBytes[3].toLong() and 0xFFL) shl 24)
        if (columnOffset < tableEnd || columnOffset >= size) return@runCatching false

        var cursor = columnOffset
        var previousTop = -1
        var posts = 0
        var terminated = false
        while (cursor < size) {
            input.seek(offset + cursor)
            val topDelta = input.readUnsignedByte()
            if (topDelta == 0xFF) {
                terminated = true
                break
            }
            if (cursor + 4L > size) return@runCatching false
            val postLength = input.readUnsignedByte()
            input.readUnsignedByte() // unused leading pad byte
            if (cursor + 4L + postLength.toLong() > size) return@runCatching false

            previousTop = if (topDelta <= previousTop) {
                previousTop + topDelta
            } else {
                topDelta
            }
            cursor += 4L + postLength.toLong()
            posts++
            totalPosts++
            if (posts > maxPostsPerColumn) return@runCatching false
        }
        if (!terminated) return@runCatching false
    }
    totalPosts > 0
}.getOrDefault(false)

private fun readWadBytes(
    context: android.content.Context,
    wad: BrowserEntry,
    offset: Long,
    length: Int
): ByteArray {
    require(offset >= 0 && length >= 0 && offset <= wad.size && length.toLong() <= wad.size - offset) {
        "El recurso está fuera de los límites del WAD."
    }
    wad.directFile?.let { direct ->
        java.io.RandomAccessFile(direct, "r").use { input ->
            require(offset <= input.length() && length.toLong() <= input.length() - offset) {
                "El recurso está fuera de los límites del WAD."
            }
            val bytes = ByteArray(length)
            input.seek(offset)
            input.readFully(bytes)
            return bytes
        }
    }

    // SAF providers that expose a seekable file descriptor can be read without
    // reopening the document and skipping through all preceding WAD bytes.
    val seekableRead = runCatching {
        val descriptor = context.contentResolver.openFileDescriptor(wad.document.uri, "r")
            ?: return@runCatching null
        descriptor.use { parcel ->
            android.system.Os.lseek(
                parcel.fileDescriptor,
                offset,
                android.system.OsConstants.SEEK_SET
            )
            val stream = java.io.FileInputStream(parcel.fileDescriptor)
            val bytes = ByteArray(length)
            var read = 0
            while (read < length) {
                val count = stream.read(bytes, read, length - read)
                if (count < 0) throw java.io.EOFException("Recurso WAD incompleto.")
                if (count == 0) continue
                read += count
            }
            bytes
        }
    }.getOrNull()
    if (seekableRead != null) return seekableRead

    // Fallback for document providers backed by pipes or non-seekable descriptors.
    val input = context.contentResolver.openInputStream(wad.document.uri)
        ?: throw IllegalStateException("Android no pudo abrir el WAD.")
    input.use { stream ->
        var remaining = offset
        while (remaining > 0) {
            val skipped = stream.skip(remaining)
            if (skipped > 0) remaining -= skipped
            else {
                if (stream.read() == -1) throw java.io.EOFException("Fin inesperado del WAD.")
                remaining--
            }
        }
        val bytes = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = stream.read(bytes, read, length - read)
            if (count < 0) throw java.io.EOFException("Recurso WAD incompleto.")
            read += count
        }
        return bytes
    }
}

internal fun lumpCategory(lumps: List<WadLump>, index: Int): String {
    val name = lumps.getOrNull(index)?.name.orEmpty().uppercase(Locale.ROOT)
    val markerNames = setOf(
        "F_START", "FF_START", "F_END", "FF_END",
        "S_START", "SS_START", "S_END", "SS_END",
        "P_START", "PP_START", "P_END", "PP_END",
        "T_START", "T_END", "TT_START", "TT_END"
    )
    if (name in markerNames || name.matches(Regex("[PFS][0-9]_(START|END)"))) {
        return "Marcador"
    }

    var section: String? = null
    for (i in 0 until index) {
        when (lumps[i].name.uppercase(Locale.ROOT)) {
            "S_START", "SS_START" -> section = "Gráfico / sprite"
            "S_END", "SS_END" -> if (section == "Gráfico / sprite") section = null
            "F_START", "FF_START" -> section = "Textura de piso"
            "F_END", "FF_END" -> if (section == "Textura de piso") section = null
            "P_START", "PP_START" -> section = "Parche gráfico"
            "P_END", "PP_END" -> if (section == "Parche gráfico") section = null
            "T_START", "TT_START" -> section = "Textura PNG"
            "T_END", "TT_END" -> if (section == "Textura PNG") section = null
        }
    }
    if (section != null) return section

    return when {
        name.matches(Regex("E[1-4]M[1-9][0-9]?")) ||
            name.matches(Regex("MAP[0-9]{2}")) -> "Mapa"
        name in setOf("THINGS", "LINEDEFS", "SIDEDEFS", "VERTEXES",
            "SEGS", "SSECTORS", "NODES", "SECTORS", "REJECT", "BLOCKMAP") -> "Datos de mapa"
        name in setOf("BEHAVIOR", "SCRIPTS", "SCRIPT") ||
            name.endsWith(".ACS") ||
            (name != "TEXTURES" && ArchivePreviewLoader.isTextFileName(name)) -> "Script"
        name.startsWith("DS") -> "Sonido"
        name.startsWith("D_") -> "Música"
        name.startsWith("PLAY") || name.startsWith("TROO") ||
            name.startsWith("SARG") || name.startsWith("POSS") -> "Gráfico / sprite"
        name == "PNAMES" || name.startsWith("TEXTURE") -> "Definición de textura"
        else -> "Recurso"
    }
}

private fun lumpGlyph(category: String): String {
    return when (category) {
        "Mapa", "Datos de mapa" -> "🗺️"
        "Gráfico / sprite", "Textura de piso", "Parche gráfico", "Textura PNG" -> "🖼️"
        "Sonido", "Música" -> "🔊"
        "Marcador" -> "📌"
        "Definición de textura" -> "🎨"
        else -> "📦"
    }
}

internal fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.getDefault(), "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.getDefault(), "%.1f MB", mb)
    return String.format(Locale.getDefault(), "%.2f GB", mb / 1024.0)
}
