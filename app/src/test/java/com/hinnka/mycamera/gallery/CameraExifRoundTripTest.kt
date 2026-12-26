package com.hinnka.mycamera.gallery

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.hinnka.mycamera.camera.CaptureInfo
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
class CameraExifRoundTripTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun spanishCameraAndExistingLocalizedMetadataKeepTheirPhysicalValues() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("es-ES"))
            val camera =
                CaptureInfo(
                    exposureTime = 625_000_000L,
                    aperture = 1.85f,
                    focalLength = 6.67f,
                    make = "Test",
                    model = "Test Camera",
                )
            val values =
                MediaMetadata(
                    isImported = true,
                    brand = camera.make,
                    deviceModel = camera.model,
                    aperture = camera.formatAperture(),
                    focalLength = camera.formatFocalLength(),
                    shutterSpeed = camera.formatExposureTime(),
                )
            for (record in
                listOf(values, values.copy(aperture = "f/1,85", focalLength = "6,67mm", shutterSpeed = "0,625s"))) {
                val restored = record.toCaptureInfo()
                assertEquals(camera.aperture, restored.aperture)
                assertEquals(camera.focalLength, restored.focalLength)
                assertEquals(camera.exposureTime, restored.exposureTime)
            }
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun fileExifSurvivesFractionalApertureFocalLengthAndNonReciprocalShutterSpeeds() {
        val context = RuntimeEnvironment.getApplication()
        val file = temporary.newFile("photo.jpg")
        val bitmap = Bitmap.createBitmap(48, 36, Bitmap.Config.ARGB_8888)
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 98, it)) }
        bitmap.recycle()
        for (ns in listOf(625_000_000L, 1_500_000_000L, 125_000L, 16_666_667L)) {
            val camera =
                CaptureInfo(
                    exposureTime = ns,
                    iso = 160,
                    aperture = 1.85f,
                    focalLength = 6.67f,
                    make = "Test",
                    model = "Test Camera",
                    exposureBias = -2f / 3,
                )
            ExifWriter.writeExif(file, camera)
            val exif = ExifInterface(file)
            assertEquals(ns / 1e9, exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, -1.0), 0.00000001)
            val read = MediaMetadata.fromUri(context, Uri.fromFile(file)).toCaptureInfo()
            assertEquals(camera.aperture, read.aperture)
            assertEquals(camera.focalLength, read.focalLength)
            assertEquals(camera.iso, read.iso)
            assertEquals(ns.toDouble(), requireNotNull(read.exposureTime).toDouble(), 10.0)
            assertEquals(-2f / 3, requireNotNull(read.exposureBias), 0.00001f)
        }
    }

    @Test
    fun malformedLegacyNumbersCannotTurnIntoInfiniteLightValuesOrExposures() {
        val invalid =
            MediaMetadata(
                isImported = true,
                brand = "Test",
                deviceModel = "Test",
                iso = 0,
                aperture = "f/Infinity",
                shutterSpeed = "1/0s",
                focalLength = "NaNmm",
            )
        val info = invalid.toCaptureInfo()
        assertNull(info.aperture)
        assertNull(info.focalLength)
        assertNull(info.exposureTime)
        assertEquals(0f, invalid.lv, 0f)
    }
}
