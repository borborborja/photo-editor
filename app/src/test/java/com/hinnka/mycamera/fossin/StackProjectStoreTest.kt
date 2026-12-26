package com.hinnka.mycamera.fossin

import android.app.Application
import android.net.Uri
import android.util.Base64
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private fun rewriteArchive(source: File, modify: (JsonObject) -> Unit): File {
        val target = temporary.newFile()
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

    @Test fun oldProjectsMigrateToPortableJsonWithoutLosingTheirMasks() = runBlocking {
        val id = saveProject()
        val portable = portableArchive(id)
        for ((api, exposure) in listOf(30 to 0.27f, 36 to 0.48290586f)) {
            val fixture = File("src/androidTest/assets/legacy-tune-api$api.bin").readBytes()
            val old = rewriteArchive(portable) { manifest ->
                manifest.addProperty("schemaVersion", 5)
                manifest.getAsJsonArray("operations")[0].asJsonObject.addProperty(
                    "state", Base64.encodeToString(fixture, Base64.NO_WRAP),
                )
            }
            val migrated = requireNotNull(StackProjectStore.importArchive(context, Uri.fromFile(old)))
            val layer = migrated.operations.single()
            assertEquals(EditorState(exposure = exposure), layer.state)
            assertTrue(requireNotNull(layer.mask).inverted)
            val manifest = JsonParser.parseString(manifestFile(migrated.id).readText()).asJsonObject
            assertEquals(6, manifest.get("schemaVersion").asInt)
            val state = manifest.getAsJsonArray("operations")[0].asJsonObject.getAsJsonObject("state")
            assertEquals(exposure, state.get("exposure").asFloat, 0f)
            assertEquals(3, state.size())
            val truncated = rewriteArchive(portable) { broken ->
                broken.addProperty("schemaVersion", 5)
                broken.getAsJsonArray("operations")[0].asJsonObject.addProperty(
                    "state", Base64.encodeToString(fixture.copyOf(fixture.size / 2), Base64.NO_WRAP),
                )
            }
            assertNull(StackProjectStore.importArchive(context, Uri.fromFile(truncated)))
        }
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
        val zip = rewriteArchive(portableArchive(id)) { manifest ->
            manifest.getAsJsonArray("operations")[0].asJsonObject.addProperty("id", "../../outside")
        }
        assertNull(StackProjectStore.importArchive(context, Uri.fromFile(zip)))
        assertEquals(listOf(id), StackProjectStore.list(context).map { it.id })
    }

    @Test fun importRejectsMaskReferenceOutsideProjectEvenWhenZipPathsAreSafe() = runBlocking {
        val id = saveProject()
        val zip = rewriteArchive(portableArchive(id)) { manifest ->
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

    @Test fun unequalCurvesSurviveAutosaveExportAndLegacyFlatArrays() = runBlocking {
        val original = temporary.newFile("original.jpg").apply { writeText("original") }
        val curves = defaultCurves + mapOf(
            CurveChannel.Master to (defaultCurvePoints + CurvePoint(0.1f, 0.12f)).sortedBy { it.x },
            CurveChannel.Blue to listOf(CurvePoint(0f, 0.2f), CurvePoint(0.4f, 0.8f), CurvePoint(1f, 1f)),
        )
        val state = EditorState(curves = curves, textX = 0.25f, textY = 0.42f)
        val operations = listOf(StackOperation(tool = StackTool.Curves, state = state))
        val id = StackProjectStore.newId()
        assertTrue(StackProjectStore.save(context, id, Uri.fromFile(original), operations))
        val project = requireNotNull(StackProjectStore.importArchive(context, Uri.fromFile(portableArchive(id))))
        assertEquals(state, project.operations.single().state)
        val old = requireNotNull(with(editorStateSaver) { FossinProjectSaverScope.save(state) })
        old.remove("curvePointCounts")
        assertEquals(curves, editorStateSaver.restore(old)?.curves)
        old.putIntArray("curvePointCounts", intArrayOf(5, 5, Int.MAX_VALUE, 5, 5))
        assertNull(editorStateSaver.restore(old))
    }

    @Test fun rejectedAssetRemovesOnlyTheUnusableCopy() = runBlocking {
        val id = saveProject()
        val source = temporary.newFile("existing.jpg").apply { writeText("original") }
        val prior = StackProjectStore.importAsset(context, id, Uri.fromFile(source), "jpg") { it }
        val retained = File(requireNotNull(prior.path))
        val failed = runCatching {
            StackProjectStore.importAsset<String>(context, id, prior, "cube") { candidate ->
                val copy = File(requireNotNull(candidate.path))
                assertNotEquals(retained, copy)
                assertEquals("original", copy.readText())
                throw IllegalArgumentException("Invalid LUT")
            }
        }
        assertTrue(failed.exceptionOrNull() is IllegalArgumentException)
        assertEquals("original", source.readText())
        assertEquals("original", retained.readText())
        assertEquals(listOf(retained), retained.parentFile!!.listFiles()!!.toList())
    }

    @Test fun archiveOnlyContainsReferencedAssetsAndUndoCanRestoreEarlierOverlay() = runBlocking {
        val id = saveProject()
        val project = requireNotNull(StackProjectStore.load(context, id))
        val source = temporary.newFile("overlay.jpg").apply { writeText("first choice") }
        val pinned = StackProjectStore.importAsset(context, id, Uri.fromFile(source), "jpg") { it }
        source.writeText("replacement")
        val layer = StackOperation(tool = StackTool.DoubleExposure, state = EditorState(overlayUri = pinned.toString()))
        assertTrue(StackProjectStore.save(context, id, project.uri, listOf(layer)))
        val replacement = StackProjectStore.importAsset(context, id, Uri.fromFile(source), "jpg") { it }
        val edited = layer.copy(state = layer.state.copy(overlayUri = replacement.toString()))
        assertTrue(StackProjectStore.save(context, id, project.uri, listOf(edited)))
        val zip = portableArchive(id)
        ZipFile(zip).use { archive ->
            val names = archive.entries().asSequence().map { it.name }.toList()
            assertFalse(names.any { it.startsWith("masks/") })
            val entry = archive.getEntry(names.single { it.startsWith("assets/") })
            assertEquals("replacement", archive.getInputStream(entry).bufferedReader().use { it.readText() })
        }
        assertTrue(StackProjectStore.save(context, id, project.uri, listOf(layer)))
        val prior = requireNotNull(StackProjectStore.load(context, id)).operations.single().state.overlayUri
        assertEquals("first choice", File(requireNotNull(Uri.parse(prior).path)).readText())
        val imported = requireNotNull(StackProjectStore.importArchive(context, Uri.fromFile(zip)))
        val uri = Uri.parse(imported.operations.single().state.overlayUri)
        assertEquals("replacement", File(requireNotNull(uri.path)).readText())
    }

    @Test fun missingOverlayDoesNotSilentlyProduceAnIncompletePackage() = runBlocking {
        val id = saveProject()
        val project = requireNotNull(StackProjectStore.load(context, id))
        val source = temporary.newFile("overlay.jpg").apply { writeText("asset") }
        val pinned = StackProjectStore.importAsset(context, id, Uri.fromFile(source), "jpg") { it }
        val layer = StackOperation(tool = StackTool.DoubleExposure, state = EditorState(overlayUri = pinned.toString()))
        assertTrue(StackProjectStore.save(context, id, project.uri, listOf(layer)))
        assertTrue(File(requireNotNull(pinned.path)).delete())
        val target = temporary.newFile("target.zip").apply { writeText("existing") }
        assertFalse(StackProjectStore.exportArchive(context, id, Uri.fromFile(target)))
        assertEquals("existing", target.readText())
        assertNull(StackProjectStore.load(context, id))
    }

    @Test fun aManifestIsNotAnOriginalPhoto() = runBlocking {
        val id = saveProject()
        val zip = rewriteArchive(portableArchive(id)) { manifest ->
            manifest.addProperty("originalFile", StackArchiveFiles.MANIFEST)
        }
        assertNull(StackProjectStore.importArchive(context, Uri.fromFile(zip)))
    }
}
