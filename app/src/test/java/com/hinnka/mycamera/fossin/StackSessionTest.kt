package com.hinnka.mycamera.fossin

import android.app.Application
import androidx.compose.ui.geometry.Offset
import com.google.gson.JsonParser
import com.hinnka.mycamera.lut.LutConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class StackSessionTest {
    private fun payload(state: EditorState) = requireNotNull(with(editorStateSaver) { FossinProjectSaverScope.save(state) })

    @Test
    fun restoringAndSavingLookNamesNeverLoadsTheColourTableUntilRender() = runBlocking {
        var loads = 0
        val entry =
            LutChoice(
                "Neutral",
                lazy {
                    loads++
                    LutConfig(2)
                },
                id = "standard",
            )
        val state = EditorState(lutId = entry.id).resolveBuiltIn(listOf(entry))
        assertEquals("standard", payload(state).getString("lutId"))
        assertEquals(0, loads)
        val loaded = requireNotNull(state.lut).configuration()
        assertSame(loaded, entry.configuration())
        assertEquals(1, loads)
    }

    @Test
    fun namesCannotOverrideStableLutIdsOrAccidentallySelectAnUnrelatedLook() {
        val oldName = "Luz"
        val first = LutChoice("Luz", LutConfig(2))
        val match = LutChoice("Light", LutConfig(2), id = "daylight", aliases = listOf("Jour"))
        val choices = listOf(first, match)
        val state = EditorState(lutName = oldName, lutId = "daylight")
        assertSame(match, state.resolveBuiltIn(choices).lut)
        assertSame(match, EditorState(lutName = "Jour").resolveBuiltIn(choices).lut)
        assertNull(state.copy(lutId = "removed").resolveBuiltIn(choices).lut)
        assertNull(EditorState(lutName = "Missing").resolveBuiltIn(choices).lut)
        assertNull(state.copy(lutUri = "file:///local.cube").resolveBuiltIn(choices).lut)
    }

    @Test
    fun zoomCannotPanALetterboxedPhotoOutOfView() {
        val wide = DisplayedImageRect(left = 0f, top = 300f, width = 400f, height = 100f)
        assertEquals(Offset.Zero, wide.clampPan(Offset(20f, 60f), 1f))
        assertEquals(Offset(300f, 0f), wide.clampPan(Offset(500f, 450f), 2.5f))
        val tall = DisplayedImageRect(left = 220f, top = 0f, width = 160f, height = 500f)
        assertEquals(Offset(0f, -250f), tall.clampPan(Offset(-400f, -600f), 2f))
        assertEquals(Offset(20f, -500f), tall.clampPan(Offset(50f, -500f), 4f))
    }

    @Test
    fun allToolParametersCanBeRestoredFromSparseAndFullPayloads() {
        for (tool in StackTool.entries) {
            val initial = initialToolState(tool)
            val parameters = stackParameters(tool, initial)
            assertEquals(tool.name, parameters.size, parameters.distinctBy { it.key }.size)
            val variants =
                listOf(initial) +
                    parameters.map { parameter ->
                        val minimum = parameter.range.start
                        val maximum = parameter.range.endInclusive
                        val target = if (parameter.value == maximum) minimum else maximum
                        val updated = parameter.update(initial, target)
                        val restored = stackParameters(tool, updated).single { it.key == parameter.key }
                        assertEquals(tool.name + parameter.key, target, restored.value, 0.0001f)
                        updated
                    }
            variants.forEach { state ->
                val bundle = payload(state)
                assertEquals(tool.name, state, editorStateSaver.restore(bundle))
                val decoded = requireNotNull(decodeBundle(encodeBundle(bundle)))
                assertEquals(tool.name, state, editorStateSaver.restore(decoded))
            }
        }
        val raw = RawDevelopState()
        for (parameter in rawDevelopParameters(raw)) {
            val adjusted = parameter.update(raw, parameter.range.endInclusive)
            assertEquals(
                parameter.range.endInclusive,
                rawDevelopParameters(adjusted).single { it.key == parameter.key }.value,
                0f,
            )
        }
    }

    @Test
    fun olderGradingLuminanceIsScaledOnceAndNewSlidersWorkWithoutTint() {
        val state = EditorState(gradingShadowLuminance = 0.8f, gradingShadowAmount = 0.5f, gradingMidtoneLuminance = -1f)
        val old = payload(state).apply { remove("gradingVersion") }
        val restored = requireNotNull(editorStateSaver.restore(old))
        assertEquals(0.4f, restored.gradingShadowLuminance, 0f)
        assertEquals(0f, restored.gradingMidtoneLuminance, 0f)
        for (recipe in listOf(restored, state)) {
            val encoded = encodeBundle(payload(recipe))
            assertEquals(recipe, editorStateSaver.restore(requireNotNull(decodeBundle(encoded))))
        }
        assertFalse(StackOperation(tool = StackTool.ColorGrading, state = EditorState(gradingBlending = 0f)).hasContent())
    }

    @Test
    fun portableLayersKeepTypesAndRejectMissingOrMalformedValues() {
        val state = EditorState(contrast = 1.25f, text = "Prueba de color 🎞️\n東京")
        val compact = encodeBundle(payload(state))
        assertEquals(setOf("contrast", "text", "style", "gradingVersion"), compact.keySet())
        val restored = JsonParser.parseString(compact.toString())
        assertEquals(state, editorStateSaver.restore(requireNotNull(decodeBundle(restored))))
        for (bad in
            listOf(
                """{}""",
                """{"style":1}""",
                """{"style":"None","exposure":"0"}""",
                """{"style":"None","unknown":1}""",
                """{"style":"None","hsl":[0]}""",
                """{"style":"None","rotation":23.7}""",
                """{"style":"None","curves":[0,0,1,1]}""",
            )) {
            assertNull(bad, decodeBundle(JsonParser.parseString(bad)))
        }
    }

    @Test
    fun corruptCoordinatesAndNonFiniteValuesFailInsteadOfSilentlyDroppingEdits() {
        val state = EditorState()
        assertNull(editorStateSaver.restore(payload(state).apply { putFloat("exposure", Float.NaN) }))
        assertNull(editorStateSaver.restore(payload(state).apply { putFloat("cropLeft", 1f) }))
        assertNull(editorStateSaver.restore(payload(state).apply { putString("brushStrokes", "0.2;1;1;0;0.5:NaN") }))
        assertNull(editorStateSaver.restore(payload(state).apply { putString("healingStrokes", "0.2;1;0.5:0.2,bad") }))
        assertNull(editorStateSaver.restore(payload(state).apply { putString("selectivePoints", "0.4:0.1:0.2:NaN:1:1:0") }))
    }

    @Test
    fun undoAndRedoRestoreRawAndPanoramaAndNewChangesReplaceTheRedoBranch() {
        val session = StackEditorSession()
        val panorama = Panorama360Metadata(2000, 1000)
        val raw = RawDevelopState()
        session.rawDevelop.value = raw
        session.panorama.value = panorama
        val shifted = raw.copy(exposure = 0.75f)
        session.applyEdits(emptyList(), shifted)
        val crop = StackOperation(tool = StackTool.Crop, state = EditorState(cropMode = CropMode.Square))
        session.applyEdits(listOf(crop))
        assertNull(session.panorama.value)
        session.undo()
        assertEquals(panorama, session.panorama.value)
        assertEquals(shifted, session.rawDevelop.value)
        session.undo()
        assertEquals(raw, session.rawDevelop.value)
        session.redo()
        assertEquals(shifted, session.rawDevelop.value)
        session.redo()
        assertNull(session.panorama.value)
        session.undo()
        session.applyEdits(listOf(crop.copy(enabled = false)))
        assertEquals(panorama, session.panorama.value)
        assertTrue(session.redoStack.value.isEmpty())
    }

    @Test
    fun cancellingOrClearingBrushDoesNotPaintAnInvisibleCentreDab() {
        val blank = StackOperation(tool = StackTool.Brush, state = initialToolState(StackTool.Brush))
        val operations = emptyList<StackOperation>()
        assertSame(operations, operations.committing(blank, null))
        assertEquals(0f, blank.previewDraft().state.brushExposure, 0f)
        val legacy = blank.copy(state = blank.state.copy(brushX = 0.1f, brushY = 0.8f))
        val edit = legacy.editableDraft()
        assertEquals(NormalizedPoint(0.1f, 0.8f), edit.state.brushStrokes.single().points.single())
        assertTrue(listOf(legacy).committing(blank, legacy.id).isEmpty())
        val painted = edit.state.addStroke(StackTool.Brush, listOf(NormalizedPoint(0.4f, 0.5f)))
        assertEquals(2, painted.brushStrokes.size)
        assertFalse(legacy.hasContent())
    }

    @Test
    fun freeCropCannotInvertOrLeaveThePhotoAndDoesNotShiftItsPreview() {
        val state =
            EditorState(cropMode = CropMode.Free, cropLeft = 0.2f, cropRight = 0.7f, cropTop = 0.1f, cropBottom = 0.9f)
        val corner = FreeCropDrag(state, NormalizedPoint(0.2f, 0.1f), 0.08f, 0.08f).move(NormalizedPoint(1f, 1f))
        assertTrue(corner.cropLeft < corner.cropRight && corner.cropTop < corner.cropBottom)
        val moved = FreeCropDrag(state, NormalizedPoint(0.5f, 0.5f), 0.07f, 0.07f).move(NormalizedPoint(0f, 1f))
        assertEquals(0f, moved.cropLeft, 0.0001f)
        assertEquals(1f, moved.cropBottom, 0.0001f)
        assertEquals(0.5f, moved.cropRight - moved.cropLeft, 0.0001f)
        val draft = StackOperation(tool = StackTool.Crop, state = moved)
        assertEquals(CropMode.Original, draft.previewDraft().state.cropMode)
        assertNotEquals(draft, draft.previewDraft())
    }
}
