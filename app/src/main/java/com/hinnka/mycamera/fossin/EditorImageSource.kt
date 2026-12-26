package com.hinnka.mycamera.fossin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.graphics.scale
import androidx.core.net.toUri
import com.hinnka.mycamera.R
import com.hinnka.mycamera.gallery.calculateBitmapDecodeTarget
import com.hinnka.mycamera.lut.LutImageProcessor
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun samplePhotoUri(context: Context): Uri =
    "android.resource://${context.packageName}/${R.drawable.photo_preview}".toUri()

internal fun extensionFor(context: Context, uri: Uri, fallback: String): String {
    val name = displayName(context, uri)
    return name.substringAfterLast('.', missingDelimiterValue = fallback).lowercase().takeIf {
        it.matches(Regex("[a-z0-9]{1,8}"))
    } ?: fallback
}

internal fun displayName(context: Context, uri: Uri): String {
    if (uri.scheme == "file") return File(uri.path.orEmpty()).name
    if (uri == samplePhotoUri(context)) return context.getString(R.string.editor_sample_title)
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.takeIf(String::isNotBlank) else null
        }
    }
        .getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "photo"
}

/** A deleted document or expired grant must not bring down the library. */
internal suspend fun <T> readEditorMedia(block: suspend () -> T): T? =
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        // A thumbnail, native decoder or GL readback may run out of pixel storage.
        null
    }

internal fun openUriStream(context: Context, uri: Uri) =
    when (uri.scheme) {
        "file" -> uri.path?.let(::FileInputStream)
        else -> context.contentResolver.openInputStream(uri)
    }

internal fun scaledPreviewBitmap(bitmap: Bitmap, maxEdge: Int): Bitmap {
    val largest = maxOf(bitmap.width, bitmap.height)
    if (largest <= maxEdge) return bitmap
    val scale = maxEdge.toFloat() / largest
    return bitmap.scale(
        (bitmap.width * scale).roundToInt().coerceAtLeast(1),
        (bitmap.height * scale).roundToInt().coerceAtLeast(1),
        true,
    )
}

internal suspend fun loadBitmap(
    context: Context,
    uri: Uri,
    maxEdge: Int,
    rasterOnly: Boolean = false,
    exportOperations: List<StackOperation> = emptyList(),
): Bitmap? =
    withContext(Dispatchers.IO) {
        // Use the same orientation-aware, downsampled decoder for imports and stored originals.
        val input =
            if (uri == samplePhotoUri(context)) {
                ImageDecoder.createSource(context.resources, R.drawable.photo_preview)
            } else if (uri.scheme == "file") {
                ImageDecoder.createSource(File(uri.path ?: return@withContext null))
            } else {
                ImageDecoder.createSource(context.contentResolver, uri)
            }
        ImageDecoder.decodeBitmap(input) { decoder, info, _ ->
            // Some providers label ordinary JPEGs as RAW. Accept those, but never silently turn a
            // real DNG into a raster project if the only decodable data is its embedded thumbnail.
            if (rasterOnly)
                require(
                    info.mimeType in
                        setOf("image/jpeg", "image/png", "image/webp", "image/heif", "image/avif", "image/gif", "image/bmp")
                )
            // Masks, histogram sampling and CPU effects need readable pixels and software Canvas.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val target =
                calculateBitmapDecodeTarget(
                    info.size.width,
                    info.size.height,
                    maxEdge =
                        exportOperations.exportDecodeEdge(info.size.width, info.size.height, maxEdge).takeIf { it > 0 },
                    assumedBytesPerPixel = 4,
                )
            decoder.setTargetSize(target.width, target.height)
        }
    }

internal data class EditorSourceKey(val uri: Uri, val develop: RawDevelopState?, val maxEdge: Int)

internal data class StackDecodedSource(val bitmap: Bitmap, val rawDevelop: RawDevelopState?)

/**
 * Raster decoding remains the fast path. If a document cannot be decoded as a bitmap, the bundled LibRaw reader is asked to
 * develop it instead. This intentionally avoids trusting extensions and MIME types supplied by Android document providers.
 */
internal suspend fun loadStackSource(
    context: android.content.Context,
    processor: LutImageProcessor,
    uri: Uri,
    rawDevelop: RawDevelopState?,
    maxEdge: Int,
    exportOperations: List<StackOperation> = emptyList(),
): StackDecodedSource? {
    val rawHint =
        withContext(Dispatchers.IO) {
            FossinRawImportSupport.inspect(
                displayName(context, uri),
                runCatching { context.contentResolver.getType(uri) }.getOrNull(),
            )
        }
    // A recognised RAW gets to LibRaw first. Several platform decoders otherwise expose only
    // the embedded JPEG, which looks successful but silently loses the editable sensor source.
    if (rawDevelop == null && !rawHint.isRawCandidate) {
        readEditorMedia { loadBitmap(context, uri, maxEdge, exportOperations = exportOperations) }
            ?.let { bitmap ->
                return StackDecodedSource(bitmap, null)
            }
    }
    val develop = rawDevelop ?: RawDevelopState()
    val raw = decodeRawStackSource(context, processor, uri, develop, maxEdge, exportOperations)
    if (raw != null) return raw
    // The fallback is intentionally only for an initial, failed RAW attempt. A project already
    // marked RAW must never be replaced by an embedded preview on a later reopen.
    if (rawDevelop == null && rawHint.isRawCandidate) {
        readEditorMedia { loadBitmap(context, uri, maxEdge, rasterOnly = true, exportOperations = exportOperations) }
            ?.let { bitmap ->
                return StackDecodedSource(bitmap, null)
            }
    }
    return null
}

private suspend fun decodeRawStackSource(
    context: android.content.Context,
    processor: LutImageProcessor,
    uri: Uri,
    develop: RawDevelopState,
    maxEdge: Int,
    exportOperations: List<StackOperation>,
): StackDecodedSource? {
    val directFile = uri.takeIf { it.scheme == "file" }?.path?.let(::File)?.takeIf(File::isFile)
    var temporary: File? = null
    return try {
        val staged =
            directFile
                ?: withContext(Dispatchers.IO) {
                    val directory = File(context.cacheDir, "fossin-raw-imports").apply { mkdirs() }
                    File.createTempFile("develop-", ".${extensionFor(context, uri, "raw")}", directory).also { target ->
                        temporary = target
                        openUriStream(context, uri)?.use { input -> FileOutputStream(target).use(input::copyTo) }
                            ?: throw FileNotFoundException(uri.toString())
                    }
                }
        EditorRawDecoder.develop(context, processor, staged, develop, maxEdge, exportOperations)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    } finally {
        temporary?.delete()
    }
}

internal fun lutDisplayName(context: Context, uri: Uri): String =
    displayName(context, uri).substringBeforeLast('.').ifBlank { context.getString(R.string.fossin_imported_lut) }
