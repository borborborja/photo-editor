package com.hinnka.mycamera.fossin

import android.content.Context
import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** GPano description retained independently of the immutable source bitmap. */
internal data class Panorama360Metadata(
    val fullWidth: Int,
    val fullHeight: Int,
    val croppedWidth: Int = fullWidth,
    val croppedHeight: Int = fullHeight,
    val croppedLeft: Int = 0,
    val croppedTop: Int = 0,
    val initialHeadingDegrees: Float? = null,
) {
    val isEquirectangular: Boolean
        get() =
            fullHeight > 0 &&
                fullWidth.toDouble() / fullHeight in 1.95..2.05 &&
                croppedWidth > 0 &&
                croppedHeight > 0 &&
                croppedLeft >= 0 &&
                croppedTop >= 0 &&
                croppedLeft.toLong() + croppedWidth <= fullWidth &&
                croppedTop.toLong() + croppedHeight <= fullHeight &&
                initialHeadingDegrees?.isFinite() != false

    /** Decoded thumbnails may be rounded by one pixel. Reject tags from a different crop. */
    fun matchesRaster(width: Int, height: Int): Boolean {
        if (!isEquirectangular || width < 1 || height < 1) return false
        val expectedHeight = width.toDouble() * croppedHeight / croppedWidth
        val expectedWidth = height.toDouble() * croppedWidth / croppedHeight
        return abs(expectedHeight - height) <= 1.5 || abs(expectedWidth - width) <= 1.5
    }

    /** Scale the original sphere and offsets as well as the visible part on a reduced export. */
    fun forExport(width: Int, height: Int): Panorama360Metadata {
        require(matchesRaster(width, height))
        fun scaleX(pixels: Int) = (pixels.toDouble() * width / croppedWidth).roundToInt()
        fun scaleY(pixels: Int) = (pixels.toDouble() * height / croppedHeight).roundToInt()
        val outWidth = scaleX(fullWidth).coerceAtLeast(width)
        val outHeight = scaleY(fullHeight).coerceAtLeast(height)
        return copy(
            fullWidth = outWidth,
            fullHeight = outHeight,
            croppedWidth = width,
            croppedHeight = height,
            croppedLeft = scaleX(croppedLeft).coerceIn(0, outWidth - width),
            croppedTop = scaleY(croppedTop).coerceIn(0, outHeight - height),
        )
    }
}

internal object Panorama360 {
    private const val MAX_XMP_SCAN_BYTES = 512 * 1024
    private val attribute = Regex("""(?:\bGPano:|\s)([A-Za-z]{1,48})\s*=\s*["']([^"']{1,80})["']""")
    private val element = Regex("""<GPano:([A-Za-z]{1,48})\s*>([^<]{1,80})</GPano:\1\s*>""")

    suspend fun detect(context: Context, uri: android.net.Uri, width: Int, height: Int): Panorama360Metadata? =
        withContext(Dispatchers.IO) {
            try {
                val xmp = context.contentResolver.openInputStream(uri)?.use(::readXmpPrefix) ?: return@withContext null
                parseXmp(xmp)?.takeIf { it.matchesRaster(width, height) }
            } catch (_: java.io.IOException) {
                null
            } catch (_: SecurityException) {
                null
            }
        }

    /** A 2:1 raster is not automatically treated as 360: users opt in to avoid false positives. */
    fun manual(width: Int, height: Int): Panorama360Metadata? {
        if (width <= 0 || height <= 0 || width.toDouble() / height < 1.95) return null
        // A wide band covers 360° horizontally but need not extend all the way to the poles.
        val sphereHeight = max(height, (width / 2.0).roundToInt())
        return Panorama360Metadata(
            fullWidth = width,
            fullHeight = sphereHeight,
            croppedHeight = height,
            croppedTop = (sphereHeight - height) / 2,
        )
    }

    fun parseXmp(xmp: String): Panorama360Metadata? {
        if (!xmp.contains("ProjectionType")) return null
        // Both RDF attribute syntax and RDF child elements are common in GPano files.
        val values =
            (attribute.findAll(xmp) + element.findAll(xmp)).associate { match ->
                match.groupValues[1] to match.groupValues[2].trim()
            }
        if (!values["ProjectionType"].equals("equirectangular", ignoreCase = true)) return null
        fun number(name: String, fallback: Int = 0): Int? = if (name in values) values[name]?.toIntOrNull() else fallback
        val fullWidth = number("FullPanoWidthPixels") ?: return null
        val fullHeight = number("FullPanoHeightPixels") ?: return null
        return Panorama360Metadata(
                fullWidth = fullWidth,
                fullHeight = fullHeight,
                croppedWidth = number("CroppedAreaImageWidthPixels", fullWidth) ?: return null,
                croppedHeight = number("CroppedAreaImageHeightPixels", fullHeight) ?: return null,
                croppedLeft = number("CroppedAreaLeftPixels") ?: return null,
                croppedTop = number("CroppedAreaTopPixels") ?: return null,
                initialHeadingDegrees = values["InitialViewHeadingDegrees"]?.toFloatOrNull(),
            )
            .takeIf { it.isEquirectangular }
    }

    fun xmp(metadata: Panorama360Metadata): ByteArray =
        """
        <x:xmpmeta xmlns:x="adobe:ns:meta/">
          <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
            <rdf:Description xmlns:GPano="http://ns.google.com/photos/1.0/panorama/"
              GPano:ProjectionType="equirectangular"
              GPano:UsePanoramaViewer="True"
              GPano:FullPanoWidthPixels="${metadata.fullWidth}"
              GPano:FullPanoHeightPixels="${metadata.fullHeight}"
              GPano:CroppedAreaImageWidthPixels="${metadata.croppedWidth}"
              GPano:CroppedAreaImageHeightPixels="${metadata.croppedHeight}"
              GPano:CroppedAreaLeftPixels="${metadata.croppedLeft}"
              GPano:CroppedAreaTopPixels="${metadata.croppedTop}"${metadata.initialHeadingDegrees?.let { "\n              GPano:InitialViewHeadingDegrees=\"$it\"" } ?: ""}/>
          </rdf:RDF>
        </x:xmpmeta>
    """
            .trimIndent()
            .toByteArray(StandardCharsets.UTF_8)

    /** JPEG compression does not preserve XMP; insert the GPano APP1 segment explicitly. */
    suspend fun writeJpeg(
        context: Context,
        bitmap: Bitmap,
        output: OutputStream,
        quality: Int,
        metadata: Panorama360Metadata?,
        sourceUri: android.net.Uri? = null,
        metadataPolicy: PhotoEditorExportMetadata = PhotoEditorExportMetadata.Preserve,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val directory = File(context.cacheDir, "fossin-export").apply { mkdirs() }
            val temporary = File(directory, "${System.nanoTime()}.jpg")
            try {
                if (
                    !FileOutputStream(temporary).use {
                        bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(80, 100), it)
                    }
                ) {
                    return@withContext false
                }
                copyExif(context, sourceUri, temporary, metadataPolicy)
                FileInputStream(temporary).use { input ->
                    if (metadata == null) input.copyTo(output) else injectXmp(input, output, xmp(metadata))
                }
                true
            } finally {
                temporary.delete()
            }
        }

    internal fun readXmpPrefix(input: InputStream): String {
        // InputStream.readNBytes requires API 33; the editor supports API 30 and later.
        val bytes = ByteArray(MAX_XMP_SCAN_BYTES)
        var length = 0
        while (length < bytes.size) {
            val count = input.read(bytes, length, bytes.size - length)
            if (count < 0) break
            if (count == 0) {
                val byte = input.read()
                if (byte < 0) break
                bytes[length++] = byte.toByte()
            } else length += count
        }
        return String(bytes, 0, length, StandardCharsets.UTF_8)
    }

    internal fun injectXmp(input: InputStream, output: OutputStream, xmp: ByteArray) {
        // InputStream.read returns unsigned bytes; Byte.toInt sign-extends JPEG markers.
        require(input.read() == 0xff && input.read() == 0xd8) { "Not a JPEG" }
        val namespace = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(StandardCharsets.UTF_8)
        val size = namespace.size + xmp.size + 2
        require(size <= 0xffff) { "GPano XMP is too large" }
        output.write(0xff)
        output.write(0xd8)
        output.write(0xff)
        output.write(0xe1)
        output.write(size shr 8)
        output.write(size and 0xff)
        output.write(namespace)
        output.write(xmp)
        input.copyTo(output)
    }

    /** Copies safe capture fields before GPano XMP is inserted; all output remains freshly encoded. */
    private fun copyExif(
        context: Context,
        sourceUri: android.net.Uri?,
        target: File,
        policy: PhotoEditorExportMetadata,
    ) {
        if (sourceUri == null || policy == PhotoEditorExportMetadata.Minimal) return
        runCatching {
            val source = context.contentResolver.openInputStream(sourceUri)?.use(::ExifInterface) ?: return
            val targetExif = ExifInterface(target.absolutePath)
            exifTags.forEach { tag ->
                if (policy == PhotoEditorExportMetadata.RemoveLocation && tag in locationTags) return@forEach
                source.getAttribute(tag)?.let { targetExif.setAttribute(tag, it) }
            }
            targetExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            targetExif.saveAttributes()
        }
    }

    private val exifTags =
        listOf(
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_SOFTWARE,
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_TIMESTAMP,
            ExifInterface.TAG_GPS_PROCESSING_METHOD,
        )
    private val locationTags = exifTags.filter { it.startsWith("GPS") }.toSet()
}
