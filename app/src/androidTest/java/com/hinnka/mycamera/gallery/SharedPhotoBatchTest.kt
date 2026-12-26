package com.hinnka.mycamera.gallery

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hinnka.mycamera.MainActivity
import com.hinnka.mycamera.R
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharedPhotoBatchTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun sharedPngsReachTheGalleryAsPhotosWithoutTheCameraWizardOrDuplicateImports() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cameraPermission = context.checkSelfPermission(Manifest.permission.CAMERA)
        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
        val files =
            listOf(Color.BLUE, Color.GREEN).map { color ->
                val file = File.createTempFile("photo-batch-", ".png", folder)
                val image = Bitmap.createBitmap(105, 80, Bitmap.Config.ARGB_8888)
                image.eraseColor(color)
                file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                image.recycle()
                file
            }
        val uris = files.map { FileProvider.getUriForFile(context, context.packageName + ".fileprovider", it) }
        val intent =
            Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_SEND_MULTIPLE
                type = "image/png"
                clipData =
                    ClipData.newRawUri("photos", uris.first()).apply {
                        addItem(ClipData.Item(uris.last()))
                        addItem(ClipData.Item(uris.first()))
                    }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        val repository = GalleryRepository(context)
        suspend fun imported() = repository.getPhotosSync().filter { it.sourceUri in uris }
        try {
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                lateinit var tab: String
                scenario.onActivity { tab = it.getString(R.string.gallery_system) }
                fun waitForGallery() {
                    compose.waitUntil(30_000) { compose.onAllNodes(hasText(tab)).fetchSemanticsNodes().isNotEmpty() }
                }
                waitForGallery()
                runBlocking {
                    withTimeout(15_000) {
                        while (imported().size < uris.size) delay(100)
                    }
                }
                scenario.recreate()
                waitForGallery()
                assertEquals(cameraPermission, context.checkSelfPermission(Manifest.permission.CAMERA))
                val sources = runBlocking { imported().map { it.sourceUri } }
                assertEquals(uris.size, sources.size)
                assertEquals(uris.toSet(), sources.toSet())
            }
        } finally {
            runBlocking { imported().forEach { GalleryManager.deletePhotoOnly(context, it.id) } }
            files.forEach { it.delete() }
        }
    }
}
