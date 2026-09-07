package com.hinnka.mycamera.fossin

import android.app.Application
import android.net.Uri
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StackProjectStoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val context get() = RuntimeEnvironment.getApplication()

    private suspend fun saveProject(): String {
        val original = temporary.newFile("original.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val id = StackProjectStore.newId()
        val operations = listOf(StackOperation(
            tool = StackTool.Tune,
            state = EditorState(exposure = 0.8f, rotation = 90),
            mask = StackMask(byteArrayOf(0, 85, 170.toByte(), 255.toByte()), 2, 2, inverted = true, feather = 0.15f),
        ))
        assertTrue(StackProjectStore.save(context, id, Uri.fromFile(original), operations, RawDevelopState(exposure = 1.5f)))
        return id
    }

    private fun manifestFile(id: String) = File(context.filesDir, "fossin-stack-projects/$id/${StackArchiveFiles.MANIFEST}")

    private suspend fun portableArchive(id: String): File {
        val zip = temporary.newFile("project.zip")
        assertTrue(StackProjectStore.exportArchive(context, id, Uri.fromFile(zip)))
        return zip
    }

    private fun corruptArchive(source: File, modify: (JsonObject) -> Unit): File {
        val target = temporary.newFile("modified.zip")
        ZipInputStream(source.inputStream()).use { input ->
            ZipOutputStream(target.outputStream()).use { output ->
                var entry = input.nextEntry
                while (entry != null) {
                    output.putNextEntry(ZipEntry(entry.name))
                    if (entry.name == StackArchiveFiles.MANIFEST) {
                        val manifest = JsonParser.parseString(input.readBytes().decodeToString()).asJsonObject
                        modify(manifest)
                        output.write(manifest.toString().toByteArray())
                    } else input.copyTo(output)
                    output.closeEntry()
                    input.closeEntry()
                    entry = input.nextEntry
                }
            }
        }
        return target
    }

    @Test fun savedAndPortableProjectsKeepEditsMasksAndRawControls() = runBlocking {
        val id = saveProject()
        val saved = requireNotNull(StackProjectStore.load(context, id))
        val imported = requireNotNull(StackProjectStore.importArchive(context, Uri.fromFile(portableArchive(id))))
        assertNotEquals(id, imported.id)
        listOf(saved, imported).forEach { project ->
            assertEquals(0.8f, project.operations.single().state.exposure, 0f)
            assertEquals(90, project.operations.single().state.rotation)
            assertEquals(1.5f, requireNotNull(project.rawDevelop).exposure, 0f)
            val mask = requireNotNull(project.operations.single().mask)
            assertTrue(mask.inverted)
            assertEquals(0.15f, mask.feather, 0f)
            assertArrayEquals(byteArrayOf(0, 85, 170.toByte(), 255.toByte()), mask.alpha)
            assertArrayEquals(byteArrayOf(1, 2, 3), File(requireNotNull(project.uri.path)).readBytes())
        }
        // An imported original lives under original/; it must also survive another autosave.
        assertTrue(StackProjectStore.save(context, imported.id, imported.uri, imported.operations, imported.rawDevelop))
        assertEquals(1, requireNotNull(StackProjectStore.load(context, imported.id)).operations.size)
    }

    @Test fun corruptedOperationDoesNotReopenAsAnEmptyStack() = runBlocking {
        val id = saveProject()
        val file = manifestFile(id)
        val manifest = JsonParser.parseString(file.readText()).asJsonObject
        manifest.getAsJsonArray("operations")[0].asJsonObject.addProperty("state", "invalid")
        file.writeText(manifest.toString())
        val prior = file.readText()
        assertNull(StackProjectStore.load(context, id))
        assertEquals(prior, file.readText())
    }

    @Test fun importRejectsOperationIdThatWouldEscapeOnNextSave() = runBlocking {
        val id = saveProject()
        val zip = corruptArchive(portableArchive(id)) { manifest ->
            manifest.getAsJsonArray("operations")[0].asJsonObject.addProperty("id", "../../outside")
        }
        assertNull(StackProjectStore.importArchive(context, Uri.fromFile(zip)))
        assertEquals(listOf(id), StackProjectStore.list(context).map { it.id })
    }

    @Test fun importRejectsMaskReferenceOutsideProjectEvenWhenZipPathsAreSafe() = runBlocking {
        val id = saveProject()
        val zip = corruptArchive(portableArchive(id)) { manifest ->
            manifest.getAsJsonArray("operations")[0].asJsonObject.getAsJsonObject("mask")
                .addProperty("file", "masks/../../outside.png")
        }
        assertNull(StackProjectStore.importArchive(context, Uri.fromFile(zip)))
    }

    @Test fun malformedProjectDoesNotCrashLibraryListing() = runBlocking {
        val id = saveProject()
        val file = manifestFile(id)
        val manifest = JsonParser.parseString(file.readText()).asJsonObject
        manifest.add("source", com.google.gson.JsonArray())
        file.writeText(manifest.toString())
        assertTrue(StackProjectStore.list(context).isEmpty())
    }
}
