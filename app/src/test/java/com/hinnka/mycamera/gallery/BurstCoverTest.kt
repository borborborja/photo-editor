package com.hinnka.mycamera.gallery

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BurstCoverTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun onlyExactCopyIsMarkedEvenIfFrameSizesMatch() {
        val bytes = ByteArray(65_555) { it.toByte() }
        val cover = folder.newFile("cover").apply { writeBytes(bytes) }
        val first = folder.newFile("first").apply { writeBytes(bytes.clone().also { it[it.lastIndex] = 9 }) }
        val second = folder.newFile("second").apply { writeBytes(bytes.clone().also { it[1] = 9 }) }
        val third = folder.newFile("third").apply { writeBytes(bytes) }
        assertNull(findBurstCover(cover, listOf(first, second)))
        assertEquals(third, findBurstCover(cover, listOf(first, second, third)))
        assertNull(findBurstCover(folder.newFile("empty"), listOf(folder.newFile("empty-frame"))))
    }

    @Test
    fun failedThumbnailOrCopyNeverPublishesPartialCover() {
        val cover = folder.newFile("cover").apply { writeText("old") }
        val preview = folder.newFile("preview").apply { writeText("small-old") }
        val frame = folder.newFile("frame").apply { writeText("new") }
        assertFalse(replaceBurstCover(cover, preview, File(folder.root, "missing")) { _, _ -> true })
        assertFalse(replaceBurstCover(cover, preview, frame) { _, _ -> true })
        assertThrows(IOException::class.java) {
            replaceBurstCover(cover, preview, frame) { _, file ->
                file.writeText("incomplete")
                throw IOException("Storage full")
            }
        }
        assertEquals("old", cover.readText())
        assertEquals("small-old", preview.readText())
        assertEquals(3, folder.root.listFiles()!!.size)
        assertTrue(
            replaceBurstCover(cover, preview, frame) { file, small ->
                small.writeText("small-" + file.readText())
                true
            }
        )
        assertEquals("new", cover.readText())
        assertEquals("small-new", preview.readText())
        assertEquals("new", frame.readText())
        assertEquals(3, folder.root.listFiles()!!.size)
    }
}
