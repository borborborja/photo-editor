package com.hinnka.mycamera.gallery

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hinnka.mycamera.gallery.db.GalleryMediaStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GalleryRecoveryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun delayedScanCannotReplaceANewImportOrResurrectADeletedPhoto() = runBlocking {
        val id = UUID.randomUUID().toString()
        val file = GalleryManager.getPhotoFile(context, id)
        val pending = GalleryManager.getPhotoFile(context, UUID.randomUUID().toString()).parentFile!!
        val inferred = MediaMetadata(width = 15, height = 18)
        try {
            check(file.parentFile!!.mkdirs())
            val image = Bitmap.createBitmap(15, 18, Bitmap.Config.ARGB_8888)
            try {
                file.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
            } finally {
                image.recycle()
            }
            assertTrue(GalleryManager.restoreMissingPhotoMetadata(context, id, inferred))
            val imported = inferred.copy(sourceUri = Uri.fromFile(file).toString(), isImported = true)
            assertTrue(GalleryManager.saveMetadata(context, id, imported))
            assertFalse(GalleryManager.restoreMissingPhotoMetadata(context, id, inferred))
            val current = requireNotNull(GalleryManager.loadMetadata(context, id))
            assertEquals(imported.sourceUri, current.sourceUri)
            assertTrue(current.isImported)
            check(pending.mkdirs())
            assertTrue(GalleryManager.deletePhotoOnly(context, id))
            assertTrue("Another import already created its directory", pending.isDirectory)
            assertFalse(GalleryManager.restoreMissingPhotoMetadata(context, id, inferred))
            assertNull(GalleryManager.loadMetadata(context, id))
            assertFalse(file.parentFile!!.exists())
        } finally {
            pending.delete()
            GalleryManager.deletePhotoOnly(context, id)
        }
        Unit
    }

    @Test
    fun missingPrivateCopyIsNotShownAsAnExpiredShare() = runBlocking {
        val id = UUID.randomUUID().toString()
        val file = GalleryManager.getPhotoFile(context, id)
        val source = File.createTempFile("shared", ".jpg", context.cacheDir)
        val earlierId = UUID.randomUUID().toString()
        val earlier = GalleryManager.getPhotoFile(context, earlierId)
        try {
            check(file.parentFile!!.mkdirs())
            val image = Bitmap.createBitmap(32, 24, Bitmap.Config.ARGB_8888)
            try {
                source.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
            } finally {
                image.recycle()
            }
            check(earlier.parentFile!!.mkdirs())
            source.copyTo(earlier)
            val now = System.currentTimeMillis()
            check(earlier.setLastModified(now + 1000))
            assertTrue(GalleryManager.saveMetadata(context, earlierId, MediaMetadata()))
            source.copyTo(file)
            check(file.setLastModified(now + 2000))
            val metadata = MediaMetadata(sourceUri = Uri.fromFile(source).toString(), isImported = true)
            assertTrue(GalleryManager.saveMetadata(context, id, metadata))
            assertEquals(id, GalleryMediaStore.getPhotoData(context, id)?.id)
            check(file.parentFile!!.deleteRecursively())
            check(source.delete())
            assertNull(GalleryMediaStore.getPhotoData(context, id))
            // The previous image is usable even if no thumbnail has been generated.
            assertEquals(earlierId, GalleryMediaStore.queryLatestPhoto(context)?.id)
            // Listing is read-only. Recovery can still find the record if storage returns.
            assertEquals(metadata.sourceUri, GalleryManager.loadMetadata(context, id)?.sourceUri)
        } finally {
            source.delete()
            GalleryManager.deletePhotoOnly(context, earlierId)
            GalleryManager.deletePhotoOnly(context, id)
        }
        Unit
    }
}
