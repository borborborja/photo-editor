package com.hinnka.mycamera.fossin

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
class PanoramaExportTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun jpegExportPreservesSouthernWesternAndBelowSeaLevelGps() = runBlocking {
        val bitmap = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
        try {
            val source = temporary.newFile("source.jpg")
            source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            ExifInterface(source).apply {
                setLatLong(-41.25, -2.75)
                setAltitude(-25.0)
                saveAttributes()
            }
            for (policy in PhotoEditorExportMetadata.values()) {
                val output = ByteArrayOutputStream()
                assertTrue(Panorama360.writeJpeg(
                    RuntimeEnvironment.getApplication(), bitmap, output, 95, Panorama360Metadata(80, 40),
                    Uri.fromFile(source), policy,
                ))
                val exif = ExifInterface(ByteArrayInputStream(output.toByteArray()))
                if (policy == PhotoEditorExportMetadata.Preserve) {
                    val location = requireNotNull(exif.latLong)
                    assertEquals(-41.25, location[0], 1e-5)
                    assertEquals(-2.75, location[1], 1e-5)
                    assertEquals(-25.0, exif.getAltitude(0.0), 1e-5)
                } else {
                    assertNull(exif.latLong)
                    assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF))
                    assertNull(exif.getAttribute(ExifInterface.TAG_GPS_ALTITUDE_REF))
                }
                assertTrue(output.toString("UTF-8").contains("GPano:ProjectionType=\"equirectangular\""))
            }
        } finally {
            bitmap.recycle()
        }
    }
}
