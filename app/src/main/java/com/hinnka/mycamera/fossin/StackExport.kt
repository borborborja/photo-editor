package com.hinnka.mycamera.fossin

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import com.hinnka.mycamera.lut.LutImageProcessor
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/** A single immutable snapshot is used to save, render and write a photo. */
internal data class StackExport(
    val projectId: String,
    val source: Uri,
    val edits: StackSnapshot,
    val preferences: PhotoEditorPreferences,
    val maxEdge: Int,
) {
    suspend fun save(context: Context): Boolean =
        StackProjectStore.save(context, projectId, source, edits.operations, edits.raw, edits.panorama)

    suspend fun write(
        context: Context,
        processor: LutImageProcessor,
        mutex: Mutex,
        target: Uri,
        format: StackExportImageFormat,
    ) {
        withStackExportBitmap(context, processor, mutex, source, edits.raw, maxEdge, edits.operations) { image ->
            // Delay opening the output until the full render succeeded.
            withContext(Dispatchers.IO) {
                val stream = requireNotNull(context.contentResolver.openOutputStream(target, "wt"))
                stream.use {
                    when (format) {
                        StackExportImageFormat.Jpeg -> writeJpeg(context, image, it)
                        StackExportImageFormat.Png -> check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                }
            }
        }
        FossinLibraryStore.record(context, target, FossinLibraryKind.Edited)
    }

    suspend fun shareIntent(context: Context, processor: LutImageProcessor, mutex: Mutex): Intent {
        val file =
            withStackExportBitmap(context, processor, mutex, source, edits.raw, maxEdge, edits.operations) { image ->
                withContext(Dispatchers.IO) {
                    val directory = File(context.cacheDir, "shared").apply { mkdirs() }
                    val expiry = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
                    directory
                        .listFiles()
                        ?.filter { it.name.startsWith(SHARE_PREFIX) && it.lastModified() < expiry }
                        ?.forEach { it.delete() }
                    val target = File.createTempFile(SHARE_PREFIX, ".jpg", directory)
                    try {
                        target.outputStream().use { writeJpeg(context, image, it) }
                        target
                    } catch (error: Throwable) {
                        target.delete()
                        throw error
                    }
                }
            }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = StackExportImageFormat.Jpeg.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
            null,
        )
    }

    private suspend fun writeJpeg(context: Context, image: Bitmap, output: OutputStream) {
        val projection =
            edits.panorama
                ?.takeIf {
                    it.matchesRaster(image.width, image.height) &&
                        edits.operations.none { op -> op.enabled && op.tool.isGlobalGeometry }
                }
                ?.forExport(image.width, image.height)
        check(
            Panorama360.writeJpeg(
                context,
                image,
                output,
                preferences.jpegQuality,
                projection,
                sourceUri = source,
                metadataPolicy = preferences.metadata,
            )
        )
    }

    private companion object {
        const val SHARE_PREFIX = "photo-editor-"
    }
}
