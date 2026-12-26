package com.hinnka.mycamera.fossin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class Panorama360Test {
    @Test
    fun viewportRetainsDirectionAndZoomWithoutChangingTheExportedHeading() {
        val projection = Panorama360Metadata(4000, 2000, croppedHeight = 1000, initialHeadingDegrees = 90f)
        val viewport = PanoramaViewport(projection)
        viewport.zoomBy(2f)
        viewport.panBy(0.5f, -0.25f)
        val saver = PanoramaViewport.saver(projection)
        val scope = object : androidx.compose.runtime.saveable.SaverScope {
            override fun canBeSaved(value: Any) = value is FloatArray
        }
        val state = with(saver) { requireNotNull(scope.save(viewport)) }
        val restored = requireNotNull(saver.restore(state))
        assertEquals(PanoramaViewport.Position(107.5f, 53.75f, 35f), restored.position)
        assertEquals(90f, restored.projection.initialHeadingDegrees)
        restored.recenter()
        assertEquals(PanoramaViewport.Position(90f, 45f, 70f), restored.position)
        assertEquals(107.5f, viewport.position.yaw)
    }

    @Test
    fun xmpScanUsesApi30ReadsAndDoesNotConsumeBeyondItsBudget() {
        val input = object : ByteArrayInputStream(ByteArray(600 * 1024) { 'x'.code.toByte() }) {
            override fun readNBytes(len: Int): ByteArray = error("Unavailable on Android 11/12")
            override fun read(buffer: ByteArray, off: Int, len: Int): Int = super.read(buffer, off, minOf(len, 17))
        }
        assertEquals(512 * 1024, Panorama360.readXmpPrefix(input).length)
        assertEquals(88 * 1024, input.available())
        assertEquals("short", Panorama360.readXmpPrefix(ByteArrayInputStream("short".toByteArray())))
    }

    @Test
    fun insertsXmpAfterUnsignedJpegMarkerAndPreservesImageBytes() {
        val jpeg = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0xdb.toByte(), 1, 2, 3)
        val xmp = Panorama360.xmp(Panorama360Metadata(4000, 2000))
        val namespace = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray()
        val output = ByteArrayOutputStream()

        Panorama360.injectXmp(ByteArrayInputStream(jpeg), output, xmp)

        val bytes = output.toByteArray()
        assertArrayEquals(byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0xe1.toByte()), bytes.copyOfRange(0, 4))
        val segmentSize = ((bytes[4].toInt() and 0xff) shl 8) or (bytes[5].toInt() and 0xff)
        assertEquals(namespace.size + xmp.size + 2, segmentSize)
        assertArrayEquals(namespace + xmp, bytes.copyOfRange(6, 4 + segmentSize))
        assertArrayEquals(jpeg.copyOfRange(2, jpeg.size), bytes.copyOfRange(4 + segmentSize, bytes.size))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTruncatedJpegBeforeWriting() {
        Panorama360.injectXmp(ByteArrayInputStream(byteArrayOf(0xff.toByte())), ByteArrayOutputStream(), byteArrayOf())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedXmpSegment() {
        Panorama360.injectXmp(ByteArrayInputStream(byteArrayOf(0xff.toByte(), 0xd8.toByte())), ByteArrayOutputStream(), ByteArray(65535))
    }

    @Test
    fun parsesGpanoEquirectangularMetadata() {
        val panorama = Panorama360.parseXmp(
            """<rdf:Description GPano:ProjectionType="equirectangular" GPano:FullPanoWidthPixels="8192" GPano:FullPanoHeightPixels="4096" GPano:CroppedAreaImageWidthPixels="8192" GPano:CroppedAreaImageHeightPixels="4096" GPano:CroppedAreaLeftPixels="0" GPano:CroppedAreaTopPixels="0" GPano:InitialViewHeadingDegrees="23.5"/>""",
        )

        requireNotNull(panorama)
        assertEquals(8192, panorama.fullWidth)
        assertEquals(4096, panorama.fullHeight)
        assertEquals(23.5f, panorama.initialHeadingDegrees ?: 0f, 0.0001f)
        assertTrue(panorama.isEquirectangular)
    }

    @Test
    fun childElementTagsRetainPartialSphereOffsetsWhenResized() {
        val xmp = """<rdf:Description xmlns:GPano="http://ns.google.com/photos/1.0/panorama/">
            <GPano:ProjectionType>equirectangular</GPano:ProjectionType>
            <GPano:FullPanoWidthPixels>8000</GPano:FullPanoWidthPixels>
            <GPano:FullPanoHeightPixels>4000</GPano:FullPanoHeightPixels>
            <GPano:CroppedAreaLeftPixels>1500</GPano:CroppedAreaLeftPixels>
            <GPano:CroppedAreaTopPixels>600</GPano:CroppedAreaTopPixels>
            <GPano:CroppedAreaImageWidthPixels>4500</GPano:CroppedAreaImageWidthPixels>
            <GPano:CroppedAreaImageHeightPixels>2850</GPano:CroppedAreaImageHeightPixels>
        </rdf:Description>"""
        val metadata = requireNotNull(Panorama360.parseXmp(xmp))
        assertTrue(metadata.matchesRaster(1440, 912))
        assertTrue(!metadata.matchesRaster(1440, 720))
        val small = metadata.forExport(1500, 950)
        assertEquals(Panorama360Metadata(2667, 1333, 1500, 950, 500, 200), small)
        assertEquals(small, Panorama360.parseXmp(Panorama360.xmp(small).decodeToString()))
        assertEquals(Panorama360Metadata(6000, 3000, 6000, 1500, 0, 750), Panorama360.manual(6000, 1500))
    }

    @Test
    fun rejectsCorruptSphereDimensionsAndOutOfBoundsOffsets() {
        for (invalid in listOf(
            Panorama360Metadata(4000, 0), Panorama360Metadata(1000, 2000),
            Panorama360Metadata(4000, 2000, croppedWidth = 0),
            Panorama360Metadata(4000, 2000, croppedLeft = Int.MAX_VALUE),
            Panorama360Metadata(4000, 2000, croppedTop = -1),
            Panorama360Metadata(4000, 2000, initialHeadingDegrees = Float.NaN),
        )) {
            assertNull(Panorama360.parseXmp(Panorama360.xmp(invalid).decodeToString()))
        }
    }

    @Test
    fun rejectsNon360PanoramaMetadata() {
        assertNull(Panorama360.parseXmp("<rdf:Description GPano:ProjectionType=\"cylindrical\"/>"))
        assertNull(Panorama360.manual(3000, 2000))
    }

    @Test
    fun manualPanoramaAndExportMetadataKeepFullSphere() {
        val panorama = requireNotNull(Panorama360.manual(8000, 4000))
        val exported = panorama.forExport(4096, 2048)

        assertEquals(4096, exported.fullWidth)
        assertEquals(2048, exported.fullHeight)
        val xmp = Panorama360.xmp(exported).decodeToString()
        assertTrue(xmp.contains("GPano:ProjectionType=\"equirectangular\""))
        assertTrue(xmp.contains("GPano:FullPanoWidthPixels=\"4096\""))
    }
}
