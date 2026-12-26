package com.hinnka.mycamera.fossin

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.hinnka.mycamera.lut.LutImageProcessor
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StackFullResolutionTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** Exercise the file that a sharing app will read, including orientation, privacy and two raster passes. */
    @LargeTest
    @Test
    fun fullSizeMaskedExportUsesOrientedPixelsAndRemovesLocation() = runBlocking {
        val source = File.createTempFile("source-", ".jpg", context.cacheDir)
        val output = File.createTempFile("edited-", ".jpg", context.cacheDir)
        val processor = LutImageProcessor(context, LutImageProcessor.Usage.StackEditor)
        try {
            createJpeg(source, 4032, 3024)
            ExifInterface(source).apply {
                setAttribute(ExifInterface.TAG_MAKE, "Test Camera")
                setAttribute(ExifInterface.TAG_MODEL, "Test Sensor 12")
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                setLatLong(12.25, 34.75)
                saveAttributes()
            }
            val original = source.readBytes()
            val mask = StackMask(ByteArray(64) { if (it % 8 < 4) 255.toByte() else 0 }, 8, 8, feather = 0f)
            val operations =
                listOf(
                    StackOperation(tool = StackTool.Tune, state = EditorState(exposure = 1f), mask = mask),
                    StackOperation(tool = StackTool.Text, state = EditorState(text = "Studio")),
                )
            export(source, operations).write(context, processor, Mutex(), Uri.fromFile(output), StackExportImageFormat.Jpeg)
            val image = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
            try {
                assertEquals(3024, image.width)
                assertEquals(4032, image.height)
                val left = Color.red(image.getPixel(image.width / 4, image.height / 2))
                val right = Color.red(image.getPixel(3 * image.width / 4, image.height / 2))
                assertTrue("Unexpected exposure across mask: $left, $right", left > right + 15 && right in 75..85)
                val textPixels = IntArray(image.width * 4)
                image.getPixels(textPixels, 0, image.width, 0, (image.height * .88f).toInt(), image.width, 4)
                assertTrue("Missing text layer", textPixels.any { Color.red(it) > 225 })
            } finally {
                image.recycle()
            }
            val edited = ExifInterface(output)
            assertEquals(ExifInterface.ORIENTATION_NORMAL, edited.getAttributeInt(ExifInterface.TAG_ORIENTATION, -1))
            assertEquals("Test Camera", edited.getAttribute(ExifInterface.TAG_MAKE))
            assertEquals("Test Sensor 12", edited.getAttribute(ExifInterface.TAG_MODEL))
            assertNull(edited.latLong)
            assertNull(edited.getAttribute(ExifInterface.TAG_GPS_LONGITUDE))
            assertArrayEquals(original, source.readBytes())
            assertArrayEquals(doubleArrayOf(12.25, 34.75), requireNotNull(ExifInterface(source).latLong), 0.0001)
        } finally {
            processor.release()
            source.delete()
            output.delete()
        }
    }

    @Test
    fun sizeLimitAppliesToTheOrientedCropInsteadOfDownsamplingTheOriginalTwice() = runBlocking {
        val source = File.createTempFile("wide-", ".jpg", context.cacheDir)
        val output = File.createTempFile("cropped-", ".png", context.cacheDir)
        val processor = LutImageProcessor(context, LutImageProcessor.Usage.StackEditor)
        try {
            createJpeg(source, 1600, 1200)
            ExifInterface(source).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }
            val crop =
                StackOperation(
                    tool = StackTool.Crop,
                    state =
                        EditorState(
                            cropMode = CropMode.Free,
                            cropLeft = .25f,
                            cropRight = .75f,
                            cropTop = .25f,
                            cropBottom = .75f,
                        ),
                )
            val square = StackOperation(tool = StackTool.Crop, state = EditorState(cropMode = CropMode.Square))
            suspend fun verify(layers: List<StackOperation>, edge: Int, width: Int, height: Int) {
                export(source, layers)
                    .copy(maxEdge = edge)
                    .write(context, processor, Mutex(), Uri.fromFile(output), StackExportImageFormat.Png)
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(output.absolutePath, options)
                assertEquals(width, options.outWidth)
                assertEquals(height, options.outHeight)
            }
            verify(listOf(crop), 720, 540, 720)
            verify(listOf(crop, square), 500, 500, 500)
            verify(listOf(crop, square), 720, 600, 600)
            verify(listOf(crop.copy(enabled = false), square), 700, 700, 700)
        } finally {
            processor.release()
            source.delete()
            output.delete()
        }
    }

    @Test
    fun missingLutDoesNotOpenOrTruncateTheDestination() = runBlocking {
        val source = File.createTempFile("source-", ".jpg", context.cacheDir)
        val output = File.createTempFile("edited-", ".jpg", context.cacheDir)
        val processor = LutImageProcessor(context, LutImageProcessor.Usage.StackEditor)
        try {
            createJpeg(source, 32, 24)
            val sentinel = "Previous export".toByteArray()
            output.writeBytes(sentinel)
            val missing = StackOperation(tool = StackTool.Looks, state = EditorState(lutId = "unavailable"))
            val failure = runCatching {
                export(source, listOf(missing))
                    .write(context, processor, Mutex(), Uri.fromFile(output), StackExportImageFormat.Png)
            }
                .exceptionOrNull()
            assertTrue("Expected a missing look, got $failure", failure is IllegalArgumentException)
            assertArrayEquals(sentinel, output.readBytes())
        } finally {
            processor.release()
            source.delete()
            output.delete()
        }
    }

    private fun export(source: File, operations: List<StackOperation>) =
        StackExport(
            StackProjectStore.newId(),
            Uri.fromFile(source),
            StackSnapshot(operations, null, null),
            PhotoEditorPreferences(metadata = PhotoEditorExportMetadata.RemoveLocation),
            maxEdge = 0,
        )

    private fun createJpeg(file: File, width: Int, height: Int) {
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            image.eraseColor(Color.rgb(80, 80, 80))
            file.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 99, it)) }
        } finally {
            image.recycle()
        }
    }
}
