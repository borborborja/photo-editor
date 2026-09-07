package com.hinnka.mycamera.fossin

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
class FossinBitmapDecodeTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun storedOriginalHonorsExifAndSupportsPixelReads() = runBlocking {
        val file = temporary.newFile("portrait.jpg")
        val original = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
        file.outputStream().use { original.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        original.recycle()
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }

        val decoded = requireNotNull(loadBitmap(RuntimeEnvironment.getApplication(), Uri.fromFile(file), 40))
        try {
            assertEquals(20, decoded.width)
            assertEquals(40, decoded.height)
            assertNotEquals(Bitmap.Config.HARDWARE, decoded.config)
            decoded.getPixels(IntArray(800), 0, 20, 0, 0, 20, 40)
        } finally {
            decoded.recycle()
        }
    }

    @Test fun veryThinImagesNeverDecodeToZeroPixels() = runBlocking {
        val file = temporary.newFile("thin.png")
        val original = Bitmap.createBitmap(2000, 1, Bitmap.Config.ARGB_8888)
        file.outputStream().use { original.compress(Bitmap.CompressFormat.PNG, 100, it) }
        original.recycle()
        val decoded = requireNotNull(loadBitmap(RuntimeEnvironment.getApplication(), Uri.fromFile(file), 32))
        try {
            assertEquals(32, decoded.width)
            assertEquals(1, decoded.height)
        } finally {
            decoded.recycle()
        }
    }
}
