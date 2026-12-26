package com.hinnka.mycamera.gallery

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hinnka.mycamera.fossin.FossinEditorActivity
import com.hinnka.mycamera.viewmodel.GalleryViewModel
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BurstPreviewTest {
    @Test
    fun swipingAcrossOneBurstNeverReusesThePreviousFramesPixels() {
        val group =
            MediaData(
                UUID.randomUUID().toString(),
                Uri.EMPTY,
                Uri.EMPTY,
                "Burst",
                0,
                0,
                width = 64,
                height = 48,
                isBurstPhoto = true,
                metadata = MediaMetadata(),
            )
        ActivityScenario.launch(FossinEditorActivity::class.java).use { scenario ->
            lateinit var model: GalleryViewModel
            scenario.onActivity { model = ViewModelProvider(it)[GalleryViewModel::class.java] }
            runBlocking {
                val image = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
                for (color in listOf(Color.RED, Color.BLUE, Color.GREEN)) {
                    image.eraseColor(color)
                    val input = image.copy(Bitmap.Config.ARGB_8888, false)
                    val original = requireNotNull(model.getPreviewBitmap(group, showOrigin = true, bitmap = input))
                    assertEquals(color, original.getPixel(8, 8))
                    val processed = requireNotNull(model.getPreviewBitmap(group, bitmap = input))
                    assertEquals(color, processed.getPixel(8, 8))
                }
            }
        }
    }

    @Test
    fun replacingCoverAndExportingAnotherFrameUseDifferentPixels() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val id = UUID.randomUUID().toString()
        val cover = GalleryManager.getPhotoFile(context, id)
        val directory = requireNotNull(cover.parentFile)
        check(directory.mkdirs())
        val resolver = context.contentResolver
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val suffix = kotlin.random.Random.nextInt(10_000_000, 900_000_000)
        fun exports(): List<Uri> = buildList {
            resolver
                .query(
                    collection,
                    arrayOf(MediaStore.Images.Media._ID),
                    "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?",
                    arrayOf("%_burst${suffix}.%", context.packageName),
                    null,
                )
                ?.use { cursor ->
                    while (cursor.moveToNext()) add(ContentUris.withAppendedId(collection, cursor.getLong(0)))
                }
        }
        check(exports().isEmpty())
        fun frame(name: String, color: Int): File {
            val bitmap = Bitmap.createBitmap(96, 64, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(color)
            val file = File(directory, name)
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 98, it)) }
            bitmap.recycle()
            return file
        }
        try {
            val red = frame("red.jpg", Color.RED)
            val blue = frame("blue.jpg", Color.BLUE)
            val broken = File(directory, "broken.jpg").apply { writeText("broken") }
            val group =
                MediaData(
                    id,
                    Uri.fromFile(cover),
                    Uri.EMPTY,
                    "Burst",
                    0,
                    0,
                    width = 96,
                    height = 64,
                    isBurstPhoto = true,
                    metadata = MediaMetadata(hasAiDenoisedBase = true, manualHdrEffectEnabled = true),
                )
            ActivityScenario.launch(FossinEditorActivity::class.java).use { scenario ->
                lateinit var model: GalleryViewModel
                scenario.onActivity { model = ViewModelProvider(it)[GalleryViewModel::class.java] }
                runBlocking {
                    assertTrue(GalleryManager.setMainBurstPhoto(context, id, red))
                    assertFalse(GalleryManager.setMainBurstPhoto(context, id, broken))
                    assertEquals(red, findBurstCover(cover, listOf(blue, red)))
                    val thumbnail =
                        requireNotNull(
                            GalleryManager.loadBitmap(context, Uri.fromFile(GalleryManager.getThumbnailFile(context, id)))
                        )
                    assertTrue(Color.red(thumbnail.getPixel(8, 8)) > 240)
                    assertFalse(model.exportBurstFrames(group, listOf(IndexedValue(suffix - 1, broken))))
                    assertTrue(exports().isEmpty())
                    assertTrue(model.exportBurstFrames(group, listOf(IndexedValue(suffix - 1, blue))))
                    val exported = requireNotNull(GalleryManager.loadBitmap(context, exports().single()))
                    val pixel = exported.getPixel(8, 8)
                    assertTrue("Wrong frame: $pixel", Color.blue(pixel) > 240 && Color.red(pixel) < 16)
                }
            }
        } finally {
            exports().forEach { resolver.delete(it, null, null) }
            directory.deleteRecursively()
        }
    }
}
