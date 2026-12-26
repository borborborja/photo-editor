package com.hinnka.mycamera.fossin

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hinnka.mycamera.R
import com.hinnka.mycamera.lut.LutImageProcessor
import com.hinnka.mycamera.lut.LutParser
import java.io.FileNotFoundException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
internal fun FossinStackEditor(
    initialUri: Uri?,
    initialProject: Boolean,
    onOpenCamera: () -> Unit,
    onFinish: () -> Unit,
    preferences: PhotoEditorPreferences,
    preferencesRepository: PhotoEditorPreferencesRepository,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val session: StackEditorSession = viewModel(factory = viewModelFactory { initializer { StackEditorSession() } })
    var sessionInitialized by session.initialized
    var showingHall by rememberSaveable { mutableStateOf(initialUri == null) }
    var sourceUri by rememberSaveable { mutableStateOf(initialUri.takeUnless { initialProject }) }
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var rawOriginal by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var designs by remember { mutableStateOf<List<StackDesign>>(emptyList()) }
    var showSavedPreset by rememberSaveable { mutableStateOf(false) }
    var panorama by session.panorama
    var showPanoramaViewer by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var pendingGeometry by remember { mutableStateOf<List<StackOperation>?>(null) }
    var rawDevelop by session.rawDevelop
    var loadedSourceKey by remember { mutableStateOf<EditorSourceKey?>(null) }
    var projectId by rememberSaveable { mutableStateOf<String?>(null) }
    var importTitle by rememberSaveable { mutableStateOf<String?>(null) }
    var sizeOverride by rememberSaveable(projectId) { mutableStateOf<Int?>(null) }
    var qualityOverride by rememberSaveable(projectId) { mutableStateOf<Int?>(null) }
    var metadataOverride by rememberSaveable(projectId) { mutableStateOf<PhotoEditorExportMetadata?>(null) }
    val outputMaxEdge = sizeOverride ?: if (rawDevelop == null) preferences.exportMaxEdge else preferences.rawExportMaxEdge
    val outputPreferences =
        preferences.copy(
            jpegQuality = qualityOverride ?: preferences.jpegQuality,
            metadata = metadataOverride ?: preferences.metadata,
        )
    val panelStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var operations by session.operations
    var undoStack by session.undoStack
    var redoStack by session.redoStack
    var activeTool by session.activeTool
    var draft by session.draft
    var rawDraft by session.rawDraft
    var rawParameterKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showRawParameters by remember { mutableStateOf(false) }
    var editingOperationId by session.editingOperationId
    var activeParameterKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showParameters by remember { mutableStateOf(false) }
    var showOriginal by remember { mutableStateOf(false) }
    var showLayers by remember { mutableStateOf(false) }
    var showMask by remember { mutableStateOf(false) }
    var maskAddMode by remember { mutableStateOf(true) }
    var maskAdvancedMode by remember { mutableStateOf(false) }
    var maskOverlayVisible by remember { mutableStateOf(true) }
    var maskBrushSize by remember { mutableFloatStateOf(0.065f) }
    var maskBrushHardness by remember { mutableFloatStateOf(0.45f) }
    var pickingNeutralPoint by remember { mutableStateOf(false) }
    var mainTab by rememberSaveable { mutableStateOf(StackEditorTab.Styles) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportMode by rememberSaveable { mutableStateOf(StackExportMode.KeepProject) }
    var importing by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var isLeaving by remember { mutableStateOf(false) }
    var builtIns by remember { mutableStateOf<List<LutChoice>>(emptyList()) }
    var recentTools by remember { mutableStateOf(StackToolUsageStore.recent(context)) }
    var favoriteTools by remember { mutableStateOf(StackToolUsageStore.favorites(context)) }
    val processor = remember { LutImageProcessor(context.applicationContext, usage = LutImageProcessor.Usage.StackEditor) }
    val renderMutex = remember { Mutex() }
    val previewRenderer = remember { StackPreviewRenderer(context.applicationContext, processor) }

    // RAW source controls are part of the immutable source stage.  A draft is decoded at
    // preview resolution before it is committed, so horizontal gestures remain live without
    // flattening the original or adding a temporary stack operation.
    val sourceDevelop = rawDraft ?: rawDevelop
    val previewMaxEdge =
        FossinPreviewQuality.maxEdge(
            isRaw = sourceDevelop != null,
            enabledOperationCount = operations.count(StackOperation::enabled),
            expensiveOperationCount =
                operations.count { operation ->
                    operation.enabled && operation.tool.isExpensivePreviewOperation
                },
        )
    val requestedSource = sourceUri?.let { EditorSourceKey(it, sourceDevelop, previewMaxEdge) }
    var rawFailed by remember(requestedSource) { mutableStateOf(false) }
    val isLoadingSource = requestedSource != null && loadedSourceKey != requestedSource && !rawFailed
    val preview =
        rememberEditorPreview(
            sourceUri,
            source,
            operations,
            draft,
            editingOperationId,
            rawDraft != null,
            showMask,
            previewRenderer,
            renderMutex,
        )
    val canConfirm = !preview.failed && !preview.rendering && !rawFailed && !isLoadingSource && !importing
    var exitAfterGeometry by remember { mutableStateOf(false) }

    fun beginTool(
        tool: StackTool,
        existing: StackOperation? = null,
        initialState: EditorState = initialToolState(tool),
    ) {
        if (source == null || draft != null || rawDraft != null) return
        showPanoramaViewer = false
        showOriginal = false
        showMask = false
        maskAddMode = true
        maskOverlayVisible = true
        pickingNeutralPoint = false
        if (tool == StackTool.RawDevelop) {
            val sourceRaw = rawDevelop ?: return
            rawDraft = sourceRaw
            rawParameterKey = rawDevelopParameters(sourceRaw).firstOrNull()?.key
            showRawParameters = false
            StackToolUsageStore.record(context, tool)
            recentTools = StackToolUsageStore.recent(context)
            return
        }
        activeTool = tool
        draft = existing?.editableDraft() ?: StackOperation(tool = tool, state = initialState)
        editingOperationId = existing?.id
        activeParameterKey = stackParameters(tool, existing?.state ?: EditorState()).firstOrNull()?.key
        showParameters = false
        maskAdvancedMode = false
        StackToolUsageStore.record(context, tool)
        recentTools = StackToolUsageStore.recent(context)
    }
    fun updateDraft(transform: (EditorState) -> EditorState) {
        draft = draft?.let { operation ->
            val next = transform(operation.state)
            val state =
                when (operation.tool) {
                    StackTool.Selective -> next.withSyncedPrimarySelective()
                    StackTool.Brush ->
                        if (next.brushStrokes.isNotEmpty() && next.brushStrokes === operation.state.brushStrokes) {
                            val last = next.brushStrokes.last()
                            next.copy(
                                brushStrokes =
                                    next.brushStrokes.dropLast(1) +
                                        last.copy(
                                            radius = next.brushRadius,
                                            exposure = next.brushExposure,
                                            saturation = next.brushSaturation,
                                            warmth = next.brushWarmth,
                                        )
                            )
                        } else next
                    StackTool.Healing ->
                        if (next.healingStrokes.isNotEmpty() && next.healingStrokes === operation.state.healingStrokes) {
                            val last = next.healingStrokes.last()
                            next.copy(
                                healingStrokes =
                                    next.healingStrokes.dropLast(1) +
                                        last.copy(radius = next.healingRadius, strength = next.healingStrength)
                            )
                        } else next
                    else -> next
                }
            operation.copy(state = state)
        }
    }
    fun discardDraft() {
        activeTool = null
        showParameters = false
        pickingNeutralPoint = false
        draft = null
        editingOperationId = null
        showMask = false
    }
    fun mutateStack(next: List<StackOperation>, confirmed: Boolean = false) {
        if (!confirmed && panorama != null && next.any { it.enabled && it.tool.isGlobalGeometry }) {
            pendingGeometry = next
            return
        }
        session.applyEdits(next)
        if (panorama == null) showPanoramaViewer = false
        if (draft != null) {
            discardDraft()
            if (preferences.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    fun commitDraft() {
        val candidate = draft ?: return
        mutateStack(operations.committing(candidate, editingOperationId))
    }

    fun commitRawDraft() {
        rawDraft?.let { session.applyEdits(operations, raw = it) }
        rawDraft = null
        showRawParameters = false
        if (preferences.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    fun discardRawDraft() {
        rawDraft = null
        showRawParameters = false
    }
    fun openDocument(uri: Uri?, project: StackProject? = null, title: String? = null) {
        importTitle = title
        source = null
        sourceUri = uri
        projectId = project?.id
        rawDevelop = project?.rawDevelop
        panorama = project?.panorama
        pendingGeometry = null
        showPanoramaViewer = false
        showOriginal = false
        loadedSourceKey = null
        exitAfterGeometry = false
        operations = project?.operations.orEmpty()
        undoStack = emptyList()
        redoStack = emptyList()
        discardDraft()
        discardRawDraft()
        mainTab = StackEditorTab.Styles
        panelStates.removeState("tools")
        showingHall = uri == null
    }

    fun leaveEditor() {
        if (isLeaving || isExporting || importing) return
        if (showLayers) {
            showLayers = false
            return
        }
        if (showMask) {
            showMask = false
            return
        }
        if (pickingNeutralPoint) {
            pickingNeutralPoint = false
            return
        }
        if (showPanoramaViewer) {
            showPanoramaViewer = false
            return
        }
        if (draft != null || rawDraft != null) {
            showExitDialog = true
            return
        }
        val id = projectId
        val uri = sourceUri
        val savedOperations = operations
        val savedRaw = rawDevelop
        val savedPanorama = panorama
        val hasSource = source != null
        isLeaving = true
        scope.launch {
            try {
                if (
                    id != null &&
                        uri != null &&
                        hasSource &&
                        !StackProjectStore.save(context, id, uri, savedOperations, savedRaw, savedPanorama)
                ) {
                    Toast.makeText(context, R.string.fossin_project_save_failed, Toast.LENGTH_LONG).show()
                    return@launch
                }
                if (id != null && hasSource && preview.committed && canConfirm) {
                    preview.image?.let { preview ->
                        readEditorMedia { StackProjectStore.writePreview(context, id, preview) }
                    }
                }
                if (initialUri != null) onFinish() else openDocument(null)
            } finally {
                isLeaving = false
            }
        }
    }

    fun openProject(loader: suspend () -> StackProject?, imported: Boolean = false) {
        if (importing) return
        importing = true
        scope.launch {
            try {
                val project = readEditorMedia(loader)
                if (project == null) {
                    val message =
                        if (imported) R.string.fossin_import_package_failed else R.string.fossin_project_restore_failed
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    return@launch
                }
                openDocument(project.uri, project)
                if (imported) Toast.makeText(context, R.string.fossin_import_package_done, Toast.LENGTH_SHORT).show()
            } finally {
                importing = false
            }
        }
    }

    val imagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                openDocument(uri)
            }
        }
    val editablePackagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { openProject({ StackProjectStore.importArchive(context, it) }, imported = true) }
        }
    fun importAsset(uri: Uri, lut: Boolean) {
        val id = projectId ?: return
        val operationId = draft?.id ?: return
        if (importing) return
        importing = true
        scope.launch {
            try {
                val change = readEditorMedia {
                    StackProjectStore.importAsset(context, id, uri, if (lut) "cube" else "jpg") { pinned ->
                        if (lut) {
                            val name = lutDisplayName(context, uri)
                            val config =
                                openUriStream(context, pinned)?.use { LutParser.parse(it, name) }
                                    ?: throw FileNotFoundException()
                            val choice = LutChoice(name, config)
                            ({ state: EditorState ->
                                state.copy(
                                    lut = choice,
                                    lutName = choice.name,
                                    lutId = null,
                                    lutUri = pinned.toString(),
                                    style = StylePreset.None,
                                )
                            })
                        } else {
                            requireNotNull(loadBitmap(context, pinned, 256)).recycle()
                            ({ state: EditorState ->
                                state.copy(overlayUri = pinned.toString(), overlayAlpha = maxOf(0.45f, state.overlayAlpha))
                            })
                        }
                    }
                }
                if (change == null) {
                    val error = if (lut) R.string.fossin_lut_import_failed else R.string.fossin_source_open_failed
                    Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                } else if (projectId == id && draft?.id == operationId) updateDraft(change)
            } finally {
                importing = false
            }
        }
    }
    val lutPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { importAsset(it, lut = true) }
        }
    val overlayPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { importAsset(it, lut = false) }
        }
    fun exportSnapshot(error: Int, block: suspend (StackExport) -> Unit) {
        if (source == null || isExporting || isLeaving) return
        val snapshot =
            StackExport(
                projectId ?: return,
                sourceUri ?: return,
                StackSnapshot(operations, rawDevelop, panorama),
                outputPreferences,
                outputMaxEdge,
            )
        fun notify(label: Int) = Toast.makeText(context, label, Toast.LENGTH_LONG).show()
        isExporting = true
        scope.launch {
            try {
                if (!snapshot.save(context)) notify(R.string.fossin_project_save_failed) else block(snapshot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: LutImageProcessor.ImageCapacityException) {
                notify(R.string.editor_reduce_export_size)
            } catch (_: OutOfMemoryError) {
                notify(R.string.editor_reduce_export_size)
            } catch (_: Exception) {
                notify(error)
            } finally {
                isExporting = false
            }
        }
    }

    fun exportImage(uri: Uri, format: StackExportImageFormat) {
        val mode = exportMode
        exportSnapshot(R.string.fossin_export_failed) { snapshot ->
            snapshot.write(context, processor, renderMutex, uri, format)
            if (
                mode == StackExportMode.PhotoOnly &&
                    format == StackExportImageFormat.Jpeg &&
                    projectId == snapshot.projectId
            ) {
                if (StackProjectStore.delete(context, snapshot.projectId)) {
                    openDocument(null)
                } else Toast.makeText(context, R.string.editor_action_failed, Toast.LENGTH_LONG).show()
            }
            Toast.makeText(context, R.string.fossin_export_done, Toast.LENGTH_LONG).show()
        }
    }

    val exportPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(StackExportImageFormat.Jpeg.mimeType)) {
            target ->
            target?.let { exportImage(it, StackExportImageFormat.Jpeg) }
        }
    val pngExportPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(StackExportImageFormat.Png.mimeType)) {
            target ->
            target?.let { exportImage(it, StackExportImageFormat.Png) }
        }
    val archivePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { target ->
            if (target != null)
                exportSnapshot(R.string.fossin_export_package_failed) { snapshot ->
                    check(StackProjectStore.exportArchive(context, snapshot.projectId, target))
                    Toast.makeText(context, R.string.fossin_export_package_done, Toast.LENGTH_LONG).show()
                }
        }
    fun shareEditedImage() =
        exportSnapshot(R.string.fossin_share_failed) { snapshot ->
            context.startActivity(snapshot.shareIntent(context, processor, renderMutex))
        }

    DisposableEffect(processor, previewRenderer) {
        onDispose {
            CoroutineScope(Dispatchers.Default).launch {
                renderMutex.withLock {
                    previewRenderer.close()
                    processor.release()
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        if (!sessionInitialized) {
            val restoredId = projectId
            if (restoredId != null || (initialProject && initialUri != null && !showingHall)) {
                val project =
                    if (restoredId != null) StackProjectStore.load(context, restoredId)
                    else StackProjectStore.importArchive(context, requireNotNull(initialUri))
                if (project != null) {
                    projectId = project.id
                    sourceUri = project.uri
                    operations = project.operations
                    rawDevelop = project.rawDevelop
                    panorama = project.panorama
                } else {
                    // Do not overwrite an existing project with an empty stack if restore fails.
                    projectId = null
                    sourceUri = null
                    showingHall = true
                    val message =
                        if (restoredId == null) R.string.fossin_import_package_failed
                        else R.string.fossin_project_restore_failed
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
            }
            sessionInitialized = true
        }
    }
    val saveOnStop by
        rememberUpdatedState(
            newValue = {
                val id = projectId
                val uri = sourceUri
                if (sessionInitialized && source != null && id != null && uri != null && !isExporting && !isLeaving) {
                    val snapshot = operations
                    val snapshotRaw = rawDevelop
                    val snapshotPanorama = panorama
                    lifecycleOwner.lifecycleScope.launch(NonCancellable) {
                        StackProjectStore.save(context.applicationContext, id, uri, snapshot, snapshotRaw, snapshotPanorama)
                    }
                }
            }
        )
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) saveOnStop()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(showingHall) {
        if (showingHall) {
            builtIns = emptyList()
            renderMutex.withLock {
                previewRenderer.close()
                processor.releaseEditorImages()
            }
            return@LaunchedEffect
        }
        designs = withContext(Dispatchers.IO) { StackDesignStore.list(context) }
        builtIns = bundledLooks(context)
    }
    LaunchedEffect(sourceUri, sourceDevelop, previewMaxEdge, sessionInitialized) {
        if (!sessionInitialized) return@LaunchedEffect
        val uri = sourceUri ?: return@LaunchedEffect
        if (source != null && loadedSourceKey == requestedSource) {
            rawFailed = false
            return@LaunchedEffect
        }
        val freshId = if (projectId == null) StackProjectStore.newId() else null
        var committed = false
        var saveFailed = false
        rawFailed = false
        try {
            if (source != null) delay(FossinPreviewQuality.rawGestureDebounceMillis(sourceDevelop != null))
            val pinned = if (freshId != null) StackProjectStore.pinOriginal(context, freshId, uri) else uri
            val decoded =
                readEditorMedia {
                    renderMutex.withLock {
                        loadStackSource(context, processor, pinned, sourceDevelop, maxEdge = previewMaxEdge)
                    }
                } ?: throw FileNotFoundException("Cannot decode image")
            if (freshId != null) {
                val title = importTitle ?: withContext(Dispatchers.IO) { displayName(context, uri) }
                val projection =
                    if (decoded.rawDevelop == null)
                        readEditorMedia {
                            Panorama360.detect(context, pinned, decoded.bitmap.width, decoded.bitmap.height)
                        }
                    else null
                saveFailed =
                    !StackProjectStore.save(
                        context,
                        freshId,
                        pinned,
                        emptyList(),
                        decoded.rawDevelop,
                        projection,
                        title,
                    )
                check(!saveFailed)
                committed = true
                if (uri.scheme == "content") {
                    FossinLibraryStore.record(context, uri, FossinLibraryKind.Imported)
                }
                panorama = projection
                projectId = freshId
                sourceUri = pinned
            }
            source = decoded.bitmap
            if (decoded.rawDevelop != null && decoded.rawDevelop == RawDevelopState(engine = decoded.rawDevelop.engine)) {
                rawOriginal = decoded.bitmap
            }
            if (sourceDevelop?.engine != decoded.rawDevelop?.engine && decoded.rawDevelop != null) {
                if (rawDraft != null) rawDraft = decoded.rawDevelop else rawDevelop = decoded.rawDevelop
            }
            loadedSourceKey = EditorSourceKey(pinned, decoded.rawDevelop, previewMaxEdge)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            val message = if (saveFailed) R.string.fossin_project_save_failed else R.string.fossin_source_open_failed
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            if (source == null) {
                openDocument(null)
            } else {
                rawFailed = true
            }
        } finally {
            if (!committed && freshId != null) {
                withContext(NonCancellable) { StackProjectStore.delete(context.applicationContext, freshId) }
            }
        }
    }
    // A project may reopen with non-default source adjustments. Defer the extra RAW
    // decode until the user actually requests comparison with the unmodified sensor data.
    LaunchedEffect(sourceUri, showOriginal, sourceDevelop?.engine) {
        val uri = sourceUri ?: return@LaunchedEffect
        val engine = sourceDevelop?.engine ?: return@LaunchedEffect
        if (!showOriginal || rawOriginal != null) return@LaunchedEffect
        rawOriginal = readEditorMedia {
            renderMutex.withLock {
                loadStackSource(
                        context,
                        processor,
                        uri,
                        RawDevelopState(engine = engine),
                        FossinPreviewQuality.HEAVY_MAX_EDGE,
                    )
                    ?.bitmap
            }
        }
    }
    LaunchedEffect(builtIns, operations) {
        if (builtIns.isEmpty()) return@LaunchedEffect
        val restored = operations.map { operation ->
            val state = operation.state.resolveBuiltIn(builtIns)
            if (state === operation.state) operation else operation.copy(state = state)
        }
        if (restored != operations) operations = restored
    }
    LaunchedEffect(operations) {
        val unresolved = operations.filter { operation ->
            operation.state.lut == null && operation.state.lutUri != null
        }
        if (unresolved.isEmpty()) return@LaunchedEffect
        val resolved = unresolved.associate { operation ->
            operation.id to
                readEditorMedia {
                    val uri = requireNotNull(operation.state.lutUri).toUri()
                    val name = operation.state.lutName ?: withContext(Dispatchers.IO) { lutDisplayName(context, uri) }
                    val config =
                        withContext(Dispatchers.IO) {
                            openUriStream(context, uri)?.use { LutParser.parse(it, name) }
                                ?: throw FileNotFoundException(uri.toString())
                        }
                    LutChoice(name, config)
                }
        }
        if (resolved.values.any { it != null }) {
            operations = operations.map { operation ->
                resolved[operation.id]?.let { choice ->
                    operation.copy(state = operation.state.copy(lut = choice, lutName = choice.name))
                } ?: operation
            }
        }
    }
    LaunchedEffect(
        projectId,
        sourceUri,
        source,
        operations,
        rawDevelop,
        panorama,
        sessionInitialized,
        isExporting,
        isLeaving,
    ) {
        if (!sessionInitialized || isExporting || isLeaving) return@LaunchedEffect
        val id = projectId ?: return@LaunchedEffect
        val uri = sourceUri ?: return@LaunchedEffect
        if (source == null) return@LaunchedEffect
        delay(350)
        if (!StackProjectStore.save(context, id, uri, operations, rawDevelop, panorama)) {
            Toast.makeText(context, R.string.fossin_project_save_failed, Toast.LENGTH_LONG).show()
        }
    }

    if (showingHall) {
        BackHandler { if (showSettings) showSettings = false else onFinish() }
        val dark =
            when (preferences.theme) {
                PhotoEditorThemeMode.System -> isSystemInDarkTheme()
                PhotoEditorThemeMode.Light -> false
                PhotoEditorThemeMode.Dark -> true
            }
        EditorTheme(dark) {
            if (importing) {
                EditorLoading()
            } else if (showSettings) {
                PhotoEditorSettingsScreen(
                    preferences = preferences,
                    preferencesRepository = preferencesRepository,
                    onBack = { showSettings = false },
                )
            } else
                StackEditorHall(
                    onImport = { imagePicker.launch(arrayOf("image/*", "application/octet-stream", "*/*")) },
                    onImportPackage = {
                        editablePackagePicker.launch(
                            arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
                        )
                    },
                    onOpenCamera = onOpenCamera,
                    onOpenSettings = { showSettings = true },
                    onOpenProject = { summary -> openProject({ StackProjectStore.load(context, summary.id) }) },
                    onOpenLibraryPhoto = { uri, title -> openDocument(uri, title = title) },
                )
        }
        return
    }

    BackHandler { leaveEditor() }
    if (source == null) {
        EditorTheme(dark = true) { EditorLoading() }
        return
    }
    val image = if (showOriginal) rawOriginal ?: source else preview.image ?: source
    val styleImage = preview.styleInput ?: source ?: return
    val stylePreviews = remember(styleImage) { StylePreviews(processor, renderMutex) }
    val active = activeTool
    val layerDraft = draft
    val developDraft = rawDraft
    val parameters =
        remember(layerDraft?.tool, layerDraft?.state) {
            layerDraft?.let { operation -> stackParameters(operation.tool, operation.state) }.orEmpty()
        }
    val activeParameter = parameters.firstOrNull { it.key == activeParameterKey } ?: parameters.firstOrNull()
    val rawParameters = remember(developDraft) { developDraft?.let(::rawDevelopParameters).orEmpty() }
    val activeRawParameter = rawParameters.firstOrNull { it.key == rawParameterKey } ?: rawParameters.firstOrNull()
    val gestureParameters: List<EditorParameter<*>> = if (rawDraft != null) rawParameters else parameters
    val currentKey = activeRawParameter?.key ?: activeParameter?.key
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val searchingWithKeyboard = keyboardOpen && mainTab == StackEditorTab.Tools && active == null && developDraft == null

    EditorTheme(dark = true) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF090B0C), contentColor = MaterialTheme.colorScheme.onSurface) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                Column(Modifier.fillMaxSize()) {
                    if (active != null || rawDraft != null) {
                        EditTopBar(
                            tool = active ?: StackTool.RawDevelop,
                            original = showOriginal,
                            mask = showMask,
                            canConfirm = canConfirm,
                            onCompare = { showOriginal = it },
                            onCancel = {
                                if (rawDraft != null) discardRawDraft() else discardDraft()
                                showOriginal = false
                            },
                            onConfirm = {
                                showOriginal = false
                                if (rawDraft != null) commitRawDraft() else commitDraft()
                            },
                            onMask = {
                                showMask = !showMask
                                pickingNeutralPoint = false
                            },
                        )
                    } else
                        StackTopBar(
                            original = showOriginal,
                            canUndo = undoStack.isNotEmpty(),
                            canRedo = redoStack.isNotEmpty(),
                            panoramaAvailable =
                                panorama != null ||
                                    (operations.none { it.enabled && it.tool.isGlobalGeometry } &&
                                        image?.let { Panorama360.manual(it.width, it.height) } != null),
                            panoramaEnabled = showPanoramaViewer,
                            onBack = ::leaveEditor,
                            onUndo = { session.undo() },
                            onRedo = {
                                session.redo()
                                if (panorama == null) showPanoramaViewer = false
                            },
                            onHoldOriginal = { showOriginal = it },
                            onLayers = { showLayers = true },
                            onTogglePanorama = {
                                if (panorama == null) image?.let { panorama = Panorama360.manual(it.width, it.height) }
                                if (panorama != null) showPanoramaViewer = !showPanoramaViewer
                            },
                        )
                    val panoramaViewport =
                        if (showPanoramaViewer) panorama?.let { rememberPanoramaViewport(projectId, it) } else null
                    var showHint by rememberSaveable(projectId, showPanoramaViewer) { mutableStateOf(true) }
                    EditorWorkspace(
                        searchingWithKeyboard = searchingWithKeyboard,
                        photo = {
                            if (image == null) {
                                EditorLoading()
                            } else if (panoramaViewport != null && active == null && rawDraft == null) {
                                Panorama360Viewer(
                                    image,
                                    panoramaViewport,
                                    onFailure = {
                                        showPanoramaViewer = false
                                        Toast.makeText(context, R.string.editor_render_failed, Toast.LENGTH_LONG).show()
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (showHint)
                                    LaunchedEffect(Unit) {
                                        delay(4000)
                                        showHint = false
                                    }
                                if (showHint)
                                    Surface(
                                        modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                                        color = Color(0xC9000000),
                                        shape = RoundedCornerShape(16.dp),
                                    ) {
                                        Text(
                                            stringResource(R.string.editor_panorama_hint),
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        )
                                    }
                            } else {
                                EditorPhoto(
                                    image = image,
                                    input = styleImage,
                                    operation = draft,
                                    raw = rawDraft != null,
                                    original = showOriginal,
                                    gestures = preferences.gesturesEnabled,
                                    indicatorEnabled = preferences.touchIndicatorEnabled,
                                    parameters = gestureParameters,
                                    selected = currentKey,
                                    onSelect = { key ->
                                        if (rawDraft == null) activeParameterKey = key else rawParameterKey = key
                                    },
                                    onValue = { key, value ->
                                        if (rawDraft != null) {
                                            rawParameters
                                                .firstOrNull { it.key == key }
                                                ?.let { parameter ->
                                                    rawDraft = rawDraft?.let { parameter.update(it, value) }
                                                }
                                        } else {
                                            parameters
                                                .firstOrNull { it.key == key }
                                                ?.let { parameter ->
                                                    updateDraft { parameter.update(it, value) }
                                                }
                                        }
                                    },
                                    onDrag = { dragging ->
                                        showParameters = dragging && draft != null
                                        showRawParameters = dragging && rawDraft != null
                                    },
                                    maskMode = showMask,
                                    maskAdd = maskAddMode,
                                    maskRadius = maskBrushSize,
                                    onMask = { stroke ->
                                        val layer = draft
                                        if (layer != null && !importing) {
                                            importing = true
                                            scope.launch {
                                                try {
                                                    val next =
                                                        withContext(Dispatchers.Default) {
                                                            applyMaskStroke(
                                                                image,
                                                                layer.mask,
                                                                stroke,
                                                                !maskAdvancedMode,
                                                                maskAddMode,
                                                                maskBrushSize,
                                                                maskBrushHardness,
                                                            )
                                                        }
                                                    if (draft?.id == layer.id) draft = draft?.copy(mask = next)
                                                } finally {
                                                    importing = false
                                                }
                                            }
                                        }
                                    },
                                    pickingNeutral = pickingNeutralPoint,
                                    onNeutralPicked = { pickingNeutralPoint = false },
                                    update = ::updateDraft,
                                )
                                if (showMask && !showOriginal && maskOverlayVisible) {
                                    layerDraft?.mask?.let { StackMaskOverlay(it, image) }
                                }
                                if (showParameters || showRawParameters || showOriginal || pickingNeutralPoint) {
                                    Box(Modifier.align(Alignment.TopCenter).padding(10.dp)) {
                                        when {
                                            showOriginal ->
                                                Text(
                                                    stringResource(R.string.fossin_original),
                                                    color = Color.White,
                                                    modifier =
                                                        Modifier.background(
                                                                Color.Black.copy(alpha = 0.75f),
                                                                RoundedCornerShape(14.dp),
                                                            )
                                                            .padding(8.dp),
                                                )
                                            pickingNeutralPoint ->
                                                Text(
                                                    stringResource(R.string.fossin_pick_neutral),
                                                    color = Color.White,
                                                    modifier =
                                                        Modifier.background(
                                                                Color.Black.copy(alpha = 0.75f),
                                                                RoundedCornerShape(14.dp),
                                                            )
                                                            .padding(8.dp),
                                                )
                                            activeRawParameter != null -> ParameterIndicator(activeRawParameter)
                                            activeParameter != null -> ParameterIndicator(activeParameter)
                                        }
                                    }
                                }
                                if (!showMask && !showOriginal)
                                    draft?.let { operation ->
                                        when (active) {
                                            StackTool.LensBlur -> StackLensGuide(operation.state, image)
                                            StackTool.Vignette -> StackVignetteGuide(operation.state, image)
                                            StackTool.Crop -> StackCropGuide(operation.state, image)
                                            StackTool.Selective -> StackSelectiveGuide(operation.state, image)
                                            else -> Unit
                                        }
                                    }
                            }
                            if (preview.failed || rawFailed) {
                                Surface(
                                    Modifier.align(Alignment.TopCenter).padding(10.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.editor_render_failed),
                                        Modifier.padding(12.dp),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                            if (preview.rendering || isLoadingSource || isExporting || importing)
                                LinearProgressIndicator(Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.6f))
                        },
                        controls = { expanded ->
                            if (developDraft != null && activeRawParameter != null) {
                                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                                    AdjustmentControls(
                                        parameters = rawParameters,
                                        active = activeRawParameter,
                                        onSelect = { rawParameterKey = it },
                                        onValue = { value ->
                                            rawDraft = rawDraft?.let { activeRawParameter.update(it, value) }
                                        },
                                        onReset = {
                                            val neutral =
                                                rawDevelopParameters(RawDevelopState()).first {
                                                    it.key == activeRawParameter.key
                                                }
                                            rawDraft = rawDraft?.let { activeRawParameter.update(it, neutral.value) }
                                        },
                                    )
                                    RawWhiteBalanceSelector(developDraft) { mode ->
                                        rawDraft = rawDraft?.copy(whiteBalanceMode = mode)
                                    }
                                }
                            } else if (active != null && layerDraft != null) {
                                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                                    if (
                                        !showMask && activeParameter != null && !(keyboardOpen && active == StackTool.Text)
                                    ) {
                                        AdjustmentControls(
                                            parameters = parameters,
                                            active = activeParameter,
                                            onSelect = { activeParameterKey = it },
                                            onValue = { value -> updateDraft { activeParameter.update(it, value) } },
                                            onReset = {
                                                val neutral =
                                                    stackParameters(
                                                            active,
                                                            EditorState(lensBlurShape = layerDraft.state.lensBlurShape),
                                                        )
                                                        .first { it.key == activeParameter.key }
                                                updateDraft { activeParameter.update(it, neutral.value) }
                                            },
                                            onAuto =
                                                if (active == StackTool.Tune) {
                                                    { updateDraft { stackAutoTune(styleImage, it) } }
                                                } else null,
                                        )
                                    }
                                    if (showMask) {
                                        StackMaskControls(
                                            advanced = layerDraft.mask != null || maskAdvancedMode,
                                            hasMask = layerDraft.mask != null,
                                            onClear = {
                                                draft = draft?.copy(mask = null)
                                                maskAdvancedMode = false
                                                maskAddMode = true
                                            },
                                            onDone = { showMask = false },
                                            addMode = maskAddMode,
                                            overlayVisible = maskOverlayVisible,
                                            feather = layerDraft.mask?.feather ?: 0.08f,
                                            brushSize = maskBrushSize,
                                            brushHardness = maskBrushHardness,
                                            onAdd = { maskAddMode = true },
                                            onSubtract = { maskAddMode = false },
                                            onAdvanced = { maskAdvancedMode = true },
                                            onInvert = {
                                                draft = draft?.let {
                                                    it.copy(mask = it.mask?.copy(inverted = !it.mask.inverted))
                                                }
                                            },
                                            onOverlay = { maskOverlayVisible = !maskOverlayVisible },
                                            onFeather = { value ->
                                                draft = draft?.let { it.copy(mask = it.mask?.copy(feather = value)) }
                                            },
                                            onBrushSize = { maskBrushSize = it },
                                            onBrushHardness = { maskBrushHardness = it },
                                        )
                                    } else if (active == StackTool.Looks) {
                                        StackStylesPanel(
                                            image = styleImage,
                                            previews = stylePreviews,
                                            builtIns = builtIns,
                                            designs = emptyList(),
                                            current = draft?.state,
                                            onImport = { lutPicker.launch(arrayOf("*/*")) },
                                            onSelect = { style, lut ->
                                                updateDraft {
                                                    it.copy(
                                                        style = style,
                                                        lut = lut,
                                                        lutUri = null,
                                                        lutName = lut?.name,
                                                        lutId = lut?.id,
                                                    )
                                                }
                                            },
                                            onApplyDesign = {},
                                        )
                                    } else {
                                        StackToolContext(
                                            tool = active,
                                            operation = layerDraft,
                                            previewBitmap = styleImage,
                                            onState = ::updateDraft,
                                            onImportOverlay = { overlayPicker.launch(arrayOf("image/*")) },
                                            onPickNeutral = { pickingNeutralPoint = true },
                                        )
                                    }
                                }
                            } else {
                                when (mainTab) {
                                    StackEditorTab.Styles ->
                                        StackStylesPanel(
                                            image = styleImage,
                                            previews = stylePreviews,
                                            builtIns = builtIns,
                                            designs = designs,
                                            current = null,
                                            showSaved = showSavedPreset,
                                            onSavedShown = { showSavedPreset = false },
                                            onDeleteDesign = { id ->
                                                scope.launch {
                                                    val next = readEditorMedia {
                                                        withContext(Dispatchers.IO) {
                                                            StackDesignStore.remove(context, id)
                                                        }
                                                    }
                                                    if (next != null) designs = next
                                                    else
                                                        Toast.makeText(
                                                                context,
                                                                R.string.editor_action_failed,
                                                                Toast.LENGTH_SHORT,
                                                            )
                                                            .show()
                                                }
                                            },
                                            onImport = {
                                                beginTool(StackTool.Looks)
                                                lutPicker.launch(arrayOf("*/*"))
                                            },
                                            onSelect = { style, lut ->
                                                beginTool(
                                                    StackTool.Looks,
                                                    initialState =
                                                        EditorState(
                                                            style = style,
                                                            lut = lut,
                                                            lutName = lut?.name,
                                                            lutId = lut?.id,
                                                        ),
                                                )
                                            },
                                            onApplyDesign = { design ->
                                                mutateStack(
                                                    operations +
                                                        design.map {
                                                            it.copy(id = UUID.randomUUID().toString(), mask = null)
                                                        }
                                                )
                                            },
                                        )
                                    StackEditorTab.Tools ->
                                        panelStates.SaveableStateProvider("tools") {
                                            StackToolGrid(
                                                expanded = expanded,
                                                rawAvailable = rawDevelop != null,
                                                recent = recentTools,
                                                favorites = favoriteTools,
                                                onTool = { beginTool(it) },
                                                onToggleFavorite = { tool ->
                                                    StackToolUsageStore.toggleFavorite(context, tool)
                                                    favoriteTools = StackToolUsageStore.favorites(context)
                                                },
                                            )
                                        }
                                    StackEditorTab.Export ->
                                        StackExportPanel(
                                            rawSource = rawDevelop != null,
                                            maxEdge = outputMaxEdge,
                                            preferences = outputPreferences,
                                            onSize = { sizeOverride = it },
                                            onQuality = { qualityOverride = it },
                                            onMetadata = { metadataOverride = it },
                                            onExport = {
                                                exportMode = StackExportMode.KeepProject
                                                exportPicker.launch("photo-editor-edit.jpg")
                                            },
                                            onExportAndDelete = { showExportDialog = true },
                                            onExportPng = {
                                                exportMode = StackExportMode.KeepProject
                                                pngExportPicker.launch("photo-editor-edit.png")
                                            },
                                            onShare = ::shareEditedImage,
                                            onEditablePackage = { archivePicker.launch("photo-editor-editable.zip") },
                                        )
                                }
                            }
                        },
                        navigation = {
                            if (active == null && developDraft == null && !searchingWithKeyboard) {
                                StackMainNavigation(mainTab) { mainTab = it }
                            }
                        },
                    )
                }
                if (showLayers) {
                    StackLayersSheet(
                        operations = operations,
                        designCount = designs.size,
                        rawDevelop = rawDevelop,
                        onDismiss = { showLayers = false },
                        onEditRaw = {
                            showLayers = false
                            beginTool(StackTool.RawDevelop)
                        },
                        onEdit = { operation ->
                            showLayers = false
                            beginTool(operation.tool, operation)
                        },
                        onMask = { operation ->
                            showLayers = false
                            beginTool(operation.tool, operation)
                            showMask = true
                        },
                        onToggle = { id ->
                            mutateStack(
                                operations.map { operation ->
                                    if (operation.id == id) operation.copy(enabled = !operation.enabled) else operation
                                }
                            )
                        },
                        onDuplicate = { id -> mutateStack(operations.duplicateStackOperation(id)) },
                        onMove = { id, offset -> mutateStack(operations.moveStackOperation(id, offset)) },
                        onDelete = { id -> mutateStack(operations.filterNot { it.id == id }) },
                        onSaveDesign = { name ->
                            val snapshot = operations
                            scope.launch {
                                val saved = readEditorMedia {
                                    withContext(Dispatchers.IO) { StackDesignStore.save(context, name, snapshot) }
                                }
                                if (saved != null) {
                                    designs = saved
                                    showSavedPreset = true
                                    showLayers = false
                                    mainTab = StackEditorTab.Styles
                                }
                                Toast.makeText(
                                        context,
                                        if (saved != null) R.string.fossin_design_saved else R.string.editor_action_failed,
                                        Toast.LENGTH_SHORT,
                                    )
                                    .show()
                            }
                        },
                    )
                }
                if (showExitDialog) {
                    AlertDialog(
                        onDismissRequest = { showExitDialog = false },
                        title = { Text(stringResource(R.string.fossin_pending_title)) },
                        text = { Text(stringResource(R.string.fossin_pending_message)) },
                        confirmButton = {
                            TextButton(
                                enabled = canConfirm,
                                onClick = {
                                    showExitDialog = false
                                    if (rawDraft != null) commitRawDraft() else commitDraft()
                                    if (pendingGeometry != null) exitAfterGeometry = true else leaveEditor()
                                },
                            ) {
                                Text(stringResource(R.string.fossin_apply_all))
                            }
                        },
                        dismissButton = {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { showExitDialog = false }) {
                                    Text(stringResource(R.string.fossin_continue_editing))
                                }
                                TextButton(
                                    onClick = {
                                        showExitDialog = false
                                        if (rawDraft != null) discardRawDraft() else discardDraft()
                                        leaveEditor()
                                    }
                                ) {
                                    Text(stringResource(R.string.fossin_discard_exit))
                                }
                            }
                        },
                    )
                }
                if (showExportDialog) {
                    ConfirmExportAndDelete(
                        onPhotoOnly = {
                            exportMode = StackExportMode.PhotoOnly
                            showExportDialog = false
                            exportPicker.launch("photo-editor-export.jpg")
                        },
                        onDismiss = { showExportDialog = false },
                    )
                }
                pendingGeometry?.let { next ->
                    val tool = next.first { it.enabled && it.tool.isGlobalGeometry }.tool
                    AlertDialog(
                        onDismissRequest = {
                            pendingGeometry = null
                            exitAfterGeometry = false
                        },
                        title = { Text(stringResource(R.string.editor_flatten)) },
                        text = { Text(stringResource(R.string.editor_flatten_body, stringResource(tool.labelRes))) },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    pendingGeometry = null
                                    mutateStack(next, confirmed = true)
                                    if (exitAfterGeometry) {
                                        exitAfterGeometry = false
                                        leaveEditor()
                                    }
                                }
                            ) {
                                Text(stringResource(R.string.fossin_apply))
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    pendingGeometry = null
                                    exitAfterGeometry = false
                                }
                            ) {
                                Text(stringResource(R.string.cancel))
                            }
                        },
                    )
                }
                if (isExporting || isLeaving || importing) {
                    // Keep the snapshot stable until saving/exporting finishes, including PhotoOnly.
                    Box(
                        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.15f)).pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun EditorLoading() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LinearProgressIndicator(Modifier.fillMaxWidth(0.65f))
            Text(stringResource(R.string.fossin_library_loading), Modifier.padding(top = 16.dp))
        }
    }
}
