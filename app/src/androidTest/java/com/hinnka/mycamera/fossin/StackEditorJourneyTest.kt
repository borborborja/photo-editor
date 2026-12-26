package com.hinnka.mycamera.fossin

import android.content.ClipData
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hinnka.mycamera.R
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real launcher, content provider and project files. Each run owns a unique disposable photo. */
@RunWith(AndroidJUnit4::class)
class StackEditorJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var resources: Resources

    private fun find(matcher: SemanticsMatcher) = compose.run {
        waitUntil(timeoutMillis = 30_000) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        onNode(matcher)
    }

    private fun applyCurrentPreview() =
        find(hasContentDescription(resources.getString(R.string.fossin_apply)) and isEnabled()).performClick()

    private fun control(id: Int) = find(hasContentDescription(resources.getString(id)))

    private fun label(id: Int) = find(hasText(resources.getString(id)) and !hasSetTextAction())

    @Test
    fun sharedProjectWithOnlyClipDataOpensOnceAndKeepsItsLayersOnRecreation() {
        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
        val archive = File.createTempFile("shared-project-", ".zip", folder)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", archive)
        val id = StackProjectStore.newId()
        val operation = StackOperation(tool = StackTool.Tune, state = EditorState(contrast = 1.15f))
        try {
            ZipOutputStream(archive.outputStream()).use {
                it.putNextEntry(ZipEntry("filter.cube"))
                it.closeEntry()
            }
            assertEquals(EditorInput.Lut, resolveEditorInput(context, uri, "application/zip"))
            runBlocking {
                assertTrue(
                    StackProjectStore.save(context, id, samplePhotoUri(context), listOf(operation), title = archive.name)
                )
                assertTrue(StackProjectStore.exportArchive(context, id, uri))
                assertTrue(StackProjectStore.delete(context, id))
            }
            assertEquals(EditorInput.Project, resolveEditorInput(context, uri, "application/octet-stream"))
            val intent =
                Intent(context, FossinEditorActivity::class.java).apply {
                    action = Intent.ACTION_SEND
                    type = "application/zip"
                    clipData = ClipData.newRawUri("project", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            ActivityScenario.launch<FossinEditorActivity>(intent).use { scenario ->
                scenario.onActivity { resources = it.resources }
                control(R.string.fossin_layers).assertIsEnabled()
                scenario.recreate()
                scenario.onActivity { resources = it.resources }
                control(R.string.fossin_layers).performClick()
                control(R.string.fossin_disable).assertIsEnabled()
                control(R.string.close).performClick()
                control(R.string.back).performClick()
                compose.waitUntil(30_000) { scenario.state == Lifecycle.State.DESTROYED }
            }
            runBlocking {
                val imported = StackProjectStore.list(context).single { it.title == archive.name }
                val layer = requireNotNull(StackProjectStore.load(context, imported.id)).operations.single()
                assertEquals(operation.id, layer.id)
                assertEquals(1.15f, layer.state.contrast, 0f)
            }
        } finally {
            archive.delete()
            runBlocking {
                StackProjectStore.delete(context, id)
                StackProjectStore.list(context)
                    .filter { it.title == archive.name }
                    .forEach { StackProjectStore.delete(context, it.id) }
            }
        }
    }

    @Test
    fun sliderDraftSurvivesRecreationAndHistoryAndBrushPersistInOrder() {
        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
        val source = File.createTempFile("journey-", ".jpg", folder)
        val image = Bitmap.createBitmap(320, 420, Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.rgb(85, 117, 189))
        source.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.JPEG, 98, it)) }
        image.recycle()
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", source)
        val intent =
            Intent(context, FossinEditorActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                setDataAndType(uri, "image/jpeg")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        try {
            ActivityScenario.launch<FossinEditorActivity>(intent).use { scenario ->
                scenario.onActivity { resources = it.resources }
                val toolTab = resources.getString(R.string.fossin_tools)
                find(hasText(toolTab) or hasContentDescription(toolTab)).performClick()
                label(R.string.fossin_tune).performClick()
                label(R.string.fossin_contrast).performClick()
                control(R.string.fossin_contrast).performSemanticsAction(SemanticsActions.SetProgress) { it(1.25f) }
                scenario.recreate()
                scenario.onActivity { resources = it.resources }
                applyCurrentPreview()
                control(R.string.fossin_undo).assertIsEnabled().performClick()
                control(R.string.fossin_undo).assertIsNotEnabled()
                control(R.string.fossin_redo).assertIsEnabled().performClick()
                control(R.string.fossin_layers).performClick()
                control(R.string.fossin_disable).performClick()
                control(R.string.fossin_enable).performClick()
                control(R.string.close).performClick()
                control(R.string.editor_search).performClick()
                find(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))
                    .performTextInput(resources.getString(R.string.fossin_brush))
                label(R.string.fossin_brush).performClick()
                control(R.string.fossin_preview).performTouchInput {
                    swipe(Offset(center.x, center.y * 0.6f), Offset(center.x, center.y * 1.4f), durationMillis = 300)
                }
                applyCurrentPreview()
                control(R.string.fossin_undo).assertIsEnabled()
                control(R.string.back).performClick()
                compose.waitUntil(30_000) { scenario.state == Lifecycle.State.DESTROYED }
                val project = runBlocking {
                    val summary = StackProjectStore.list(context).single { it.title == source.name }
                    requireNotNull(StackProjectStore.load(context, summary.id))
                }
                assertEquals(listOf(StackTool.Tune, StackTool.Brush), project.operations.map { it.tool })
                assertEquals(1.25f, project.operations.first().state.contrast, 0.001f)
                assertTrue(project.operations.first().enabled)
                assertTrue(project.operations.last().state.brushStrokes.single().points.size >= 2)
            }
        } finally {
            source.delete()
            runBlocking {
                StackProjectStore.list(context)
                    .filter { it.title == source.name }
                    .forEach { StackProjectStore.delete(context, it.id) }
            }
        }
    }
}
