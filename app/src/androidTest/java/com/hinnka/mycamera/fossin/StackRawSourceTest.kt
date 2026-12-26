package com.hinnka.mycamera.fossin

import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hinnka.mycamera.lut.LutImageProcessor
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StackRawSourceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    /** Synthetic 256x192 RGGB mosaic, 12-bit samples, colour ramps and no embedded preview. */
    @Test
    fun sensorExposureAndDecoderSurviveReopenAndExport() = runBlocking {
        val file = File.createTempFile("sensor-", ".dng", context.cacheDir)
        val processor = LutImageProcessor(context, LutImageProcessor.Usage.StackEditor)
        val id = StackProjectStore.newId()
        try {
            instrumentation.context.assets.open("sensor.dng").use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            val uri = StackProjectStore.pinOriginal(context, id, Uri.fromFile(file))
            val source = requireNotNull(loadStackSource(context, processor, uri, null, 1280))
            val raw = requireNotNull(source.rawDevelop)
            val glVersion = context.getSystemService(ActivityManager::class.java).deviceConfigurationInfo.reqGlEsVersion
            assertEquals(if (glVersion >= 0x30001) RawEngine.Gpu else RawEngine.LibRaw, raw.engine)
            val neutral = averageBrightness(source.bitmap)
            source.bitmap.recycle()
            val changes = raw.copy(exposure = -2f)
            assertTrue(StackProjectStore.save(context, id, uri, emptyList(), changes))
            val restored = requireNotNull(StackProjectStore.load(context, id))
            assertEquals(changes, restored.rawDevelop)
            withStackExportBitmap(context, processor, Mutex(), restored.uri, restored.rawDevelop, 0, restored.operations) {
                image ->
                assertEquals(256, image.width)
                assertEquals(192, image.height)
                val dark = averageBrightness(image)
                assertTrue("Unexpected RAW levels: $neutral -> $dark", dark in 1.0..(neutral - 5.0))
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
            withStackExportBitmap(context, processor, Mutex(), restored.uri, restored.rawDevelop, 120, listOf(crop)) { image
                ->
                assertEquals(120, image.width)
                assertEquals(90, image.height)
            }
            val expanded = StackOperation(tool = StackTool.Expand, state = EditorState(expandAmount = 0.8f))
            withStackExportBitmap(context, processor, Mutex(), restored.uri, restored.rawDevelop, 180, listOf(expanded)) {
                image ->
                assertEquals(180, maxOf(image.width, image.height))
            }
        } finally {
            processor.release()
            file.delete()
            StackProjectStore.delete(context, id)
        }
    }

    private fun averageBrightness(bitmap: Bitmap): Double {
        val samples = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(samples, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return samples.sumOf { Color.red(it) + Color.green(it) + Color.blue(it) } / (3.0 * samples.size)
    }
}
