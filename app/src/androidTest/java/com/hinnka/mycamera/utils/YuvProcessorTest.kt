package com.hinnka.mycamera.utils

import android.graphics.Color
import android.graphics.ImageFormat
import android.media.ImageReader
import android.media.ImageWriter
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class YuvProcessorTest {
    @Test
    fun cameraFrameUsesPlaneStridesAndRotatesBeforeDisplay() {
        // Use the same hardware-backed plane layout and native path as the shutter,
        // without camera hardware, a permission dialog or a stored photo.
        ImageReader.newInstance(96, 64, ImageFormat.YUV_420_888, 2).use { reader ->
            ImageWriter.newInstance(reader.surface, 2).use { writer ->
                writer.dequeueInputImage().use { image ->
                    image.planes.forEachIndexed { index, plane ->
                        val divisor = if (index == 0) 1 else 2
                        val buffer = plane.buffer
                        for (y in 0 until image.height / divisor) {
                            for (x in 0 until image.width / divisor) {
                                val value =
                                    when {
                                        index != 0 -> 128
                                        x < image.width / 2 -> 32
                                        else -> 208
                                    }
                                buffer.put(y * plane.rowStride + x * plane.pixelStride, value.toByte())
                            }
                        }
                    }
                    val result = YuvProcessor.processAndToBitmap(image, null, 90)
                    try {
                        assertEquals(64, result.width)
                        assertEquals(96, result.height)
                        for (x in listOf(0, 31, 63)) {
                            assertTrue(Color.red(result.getPixel(x, 0)) in 31..33)
                            assertTrue(Color.blue(result.getPixel(x, 95)) in 207..209)
                        }
                    } finally {
                        result.recycle()
                    }
                }
            }
        }
    }
}
