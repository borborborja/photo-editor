package com.hinnka.mycamera.fossin

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel

internal data class StackSnapshot(
    val operations: List<StackOperation>,
    val raw: RawDevelopState?,
    val panorama: Panorama360Metadata?,
)

/** History and uncommitted tools survive Activity recreation without putting masks in a Bundle. */
internal class StackEditorSession : ViewModel() {
    val initialized = mutableStateOf(false)
    val panorama = mutableStateOf<Panorama360Metadata?>(null)
    val rawDevelop = mutableStateOf<RawDevelopState?>(null)
    val operations = mutableStateOf<List<StackOperation>>(emptyList())
    val undoStack = mutableStateOf<List<StackSnapshot>>(emptyList())
    val redoStack = mutableStateOf<List<StackSnapshot>>(emptyList())
    val activeTool = mutableStateOf<StackTool?>(null)
    val draft = mutableStateOf<StackOperation?>(null)
    val rawDraft = mutableStateOf<RawDevelopState?>(null)
    val editingOperationId = mutableStateOf<String?>(null)

    private fun snapshot() = StackSnapshot(operations.value, rawDevelop.value, panorama.value)

    private fun show(next: StackSnapshot) {
        operations.value = next.operations
        rawDevelop.value = next.raw
        panorama.value = next.panorama
    }

    fun applyEdits(next: List<StackOperation>, raw: RawDevelopState? = rawDevelop.value) {
        val current = snapshot()
        val projection = current.panorama?.takeUnless { next.any { it.enabled && it.tool.isGlobalGeometry } }
        val updated = StackSnapshot(next, raw, projection)
        if (updated == current) return
        undoStack.value = (undoStack.value + current).takeLast(48)
        redoStack.value = emptyList()
        show(updated)
    }

    fun undo() {
        val prior = undoStack.value.lastOrNull() ?: return
        redoStack.value += snapshot()
        undoStack.value = undoStack.value.dropLast(1)
        show(prior)
    }

    fun redo() {
        val next = redoStack.value.lastOrNull() ?: return
        undoStack.value += snapshot()
        redoStack.value = redoStack.value.dropLast(1)
        show(next)
    }
}

internal fun initialToolState(tool: StackTool): EditorState =
    when (tool) {
        StackTool.Brush -> EditorState(brushRadius = 0.065f, brushExposure = 0.5f)
        StackTool.Healing -> EditorState(healingRadius = 0.04f, healingStrength = 1f)
        StackTool.Frame -> EditorState(frameWidth = 0.35f)
        StackTool.Expand -> EditorState(expandAmount = 0.25f)
        StackTool.LensBlur -> EditorState(lensBlurStrength = 0.45f)
        StackTool.Vignette -> EditorState(vignette = -0.35f)
        StackTool.Grain -> EditorState(grain = 0.25f)
        StackTool.Bloom -> EditorState(bloom = 0.25f)
        StackTool.Halation -> EditorState(halation = 0.25f)
        StackTool.ChromaticAberration -> EditorState(chromaticAberration = 0.25f)
        StackTool.Hdr,
        StackTool.Noir,
        StackTool.Grunge,
        StackTool.Vintage,
        StackTool.BlackWhite,
        StackTool.Drama ->
            stackParameters(tool, EditorState())
                .first()
                .update(EditorState(), if (tool == StackTool.BlackWhite) 1f else 0.5f)
        else -> EditorState()
    }

/** Radius, colour choice and other controls alone should not create blank layers. */
internal fun StackOperation.hasContent(): Boolean =
    when (tool) {
        StackTool.Brush -> state.brushStrokes.isNotEmpty()
        StackTool.Healing -> state.healingStrokes.isNotEmpty()
        StackTool.DoubleExposure -> state.overlayUri != null && state.overlayAlpha > 0f
        StackTool.Text -> state.text.isNotBlank() && state.textOpacity > 0f
        StackTool.Looks -> (state.lut != null || state.style != StylePreset.None) && state.intensity > 0f
        StackTool.ColorGrading ->
            state.gradingShadowAmount != 0f ||
                state.gradingShadowLuminance != 0f ||
                state.gradingMidtoneAmount != 0f ||
                state.gradingMidtoneLuminance != 0f ||
                state.gradingHighlightAmount != 0f ||
                state.gradingHighlightLuminance != 0f
        StackTool.Color -> state.copy(colorHslChannel = HslChannel.Red) != neutralState
        StackTool.Frame -> state.frameWidth > 0f
        StackTool.Expand -> state.expandAmount > 0f
        StackTool.LensBlur -> state.lensBlurStrength > 0f
        StackTool.Vignette -> state.vignette != 0f || state.vignetteInner != 0f
        StackTool.Selective ->
            state.selectivePoints
                .ifEmpty { listOf(state.primarySelective()) }
                .any {
                    it.exposure != 0f || it.saturation != 1f || it.contrast != 1f || it.structure != 0f
                }
        StackTool.Crop ->
            state.rotation % 360 != 0 ||
                state.rotationFine != 0f ||
                state.cropMode.ratio != null ||
                (state.cropMode == CropMode.Free &&
                    (state.cropLeft != 0f || state.cropTop != 0f || state.cropRight != 1f || state.cropBottom != 1f))
        else -> state != neutralState
    }

private val neutralState = EditorState()

/** Keep the image under free-crop handles stable and avoid a phantom stroke at the centre. */
internal fun StackOperation.previewDraft(): StackOperation =
    when (tool) {
        StackTool.Crop ->
            if (state.cropMode == CropMode.Free)
                copy(
                    state =
                        state.copy(
                            cropMode = CropMode.Original,
                            cropLeft = 0f,
                            cropTop = 0f,
                            cropRight = 1f,
                            cropBottom = 1f,
                        )
                )
            else this
        StackTool.Brush,
        StackTool.Healing -> if (hasContent()) this else copy(state = neutralState)
        else -> this
    }

internal fun EditorState.primarySelective() =
    SelectivePoint(
        selectiveX,
        selectiveY,
        selectiveRadius,
        selectiveExposure,
        selectiveContrast,
        selectiveSaturation,
        selectiveStructure,
    )

internal fun EditorState.selectPoint(index: Int): EditorState {
    val points = selectivePoints.toMutableList()
    if (index !in points.indices) return this
    val current = points.removeAt(index)
    points.add(0, current)
    return copy(
        selectiveX = current.x,
        selectiveY = current.y,
        selectiveRadius = current.radius,
        selectiveExposure = current.exposure,
        selectiveContrast = current.contrast,
        selectiveSaturation = current.saturation,
        selectiveStructure = current.structure,
        selectivePoints = points,
    )
}

/** Old projects may describe a single dab without an explicit path. Make it editable as a stroke. */
internal fun StackOperation.editableDraft(): StackOperation {
    val editable =
        when (tool) {
            StackTool.Brush -> state.copy(brushStrokes = state.brushStrokes.ifEmpty { state.legacyBrush() })
            StackTool.Healing -> state.copy(healingStrokes = state.healingStrokes.ifEmpty { state.legacyHealing() })
            else -> state
        }
    return copy(enabled = true, state = editable)
}

internal fun List<StackOperation>.committing(candidate: StackOperation, editingId: String?): List<StackOperation> =
    when {
        editingId == null -> if (candidate.hasContent()) this + candidate else this
        // Do not turn the last removed stroke into an implicit centre dab on save.
        (candidate.tool == StackTool.Brush || candidate.tool == StackTool.Healing) && !candidate.hasContent() ->
            filterNot { it.id == editingId }
        else -> map { if (it.id == editingId) candidate else it }
    }
