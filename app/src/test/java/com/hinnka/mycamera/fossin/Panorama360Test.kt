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
