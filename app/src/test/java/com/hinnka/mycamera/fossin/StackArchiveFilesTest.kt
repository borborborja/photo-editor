package com.hinnka.mycamera.fossin

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StackArchiveFilesTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun archive(vararg files: Pair<String, ByteArray>): ByteArrayInputStream {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            files.forEach { (path, contents) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(contents)
                zip.closeEntry()
            }
        }
        return ByteArrayInputStream(output.toByteArray())
    }

    @Test fun extractsPortableOriginalAndManifest() {
        val folder = temporary.newFolder()
        StackArchiveFiles.extract(archive(
            StackArchiveFiles.MANIFEST to "{}".toByteArray(),
            "original/photo.jpg" to byteArrayOf(1, 2, 3),
        ), folder)
        assertEquals("{}", folder.resolve(StackArchiveFiles.MANIFEST).readText())
        assertEquals(3L, folder.resolve("original/photo.jpg").length())
    }

    @Test fun rejectsPathsInManifestAsWellAsZipEntries() {
        listOf("../outside", "masks/../../outside", "assets/./look", "/original/photo",
            "assets\\..\\outside", "masks//a.png", "file:///private", "original/C:photo", "masks/\u0000.png"
        ).forEach { assertFalse(it, StackArchiveFiles.isSafePath(it)) }
        assertTrue(StackArchiveFiles.isSafePath("masks/layer.png"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTraversalInsteadOfSilentlySkippingIt() {
        StackArchiveFiles.extract(archive("original/../../outside" to byteArrayOf(1)), temporary.newFolder())
    }

    @Test(expected = IllegalArgumentException::class)
    fun boundsActualUncompressedBytesAcrossEntries() {
        StackArchiveFiles.extract(archive("assets/a" to ByteArray(6), "assets/b" to ByteArray(6)), temporary.newFolder(), maxBytes = 10)
    }

    @Test(expected = IllegalArgumentException::class)
    fun boundsEntryCountEvenForEmptyFiles() {
        StackArchiveFiles.extract(archive("assets/a" to byteArrayOf(), "assets/b" to byteArrayOf()), temporary.newFolder(), maxEntries = 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun directoryEntriesCannotBypassTheDecompressionBudget() {
        StackArchiveFiles.extract(archive("assets/" to ByteArray(100)), temporary.newFolder(), maxBytes = 10)
    }

    @Test fun operationIdsCannotBecomeFilePaths() {
        assertTrue(StackArchiveFiles.isProjectId("3e0a29d8-b838-4a64-b14d-dbd3b093536e"))
        listOf("../../preferences", "masks/layer", "1-1-1-1-1", "").forEach {
            assertFalse(StackArchiveFiles.isProjectId(it))
        }
    }
}
