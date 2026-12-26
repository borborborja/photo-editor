package com.hinnka.mycamera

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hinnka.mycamera.fossin.FossinEditorActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorLauncherTest {
    @Test
    fun installedVariantLaunchesThePhotoEditor() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(BuildConfig.APPLICATION_ID, context.packageName)
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        assertEquals(FossinEditorActivity::class.java.name, launchIntent?.component?.className)
    }

    @Test
    fun aSinglePhotoHasOneEntryPointAndBatchesStillUseTheGallery() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fun handlers(action: String, data: Uri? = null, mime: String = "image/jpeg"): List<String> {
            val request = Intent(action).setDataAndType(data, mime).setPackage(context.packageName)
            @Suppress("DEPRECATION")
            return context.packageManager.queryIntentActivities(request, PackageManager.MATCH_DEFAULT_ONLY).map {
                it.activityInfo.name
            }
        }
        val editor = listOf(FossinEditorActivity::class.java.name)
        assertEquals(editor, handlers(Intent.ACTION_SEND))
        assertEquals(editor, handlers(Intent.ACTION_VIEW, Uri.parse("content://media/external/images/media/5")))
        val camera = listOf(MainActivity::class.java.name)
        assertEquals(camera, handlers(Intent.ACTION_SEND_MULTIPLE))
        for (mime in listOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) {
            assertEquals(editor, handlers(Intent.ACTION_VIEW, Uri.parse("content://documents/123"), mime))
            assertEquals(editor, handlers(Intent.ACTION_SEND, mime = mime))
            assertEquals(camera, handlers(Intent.ACTION_SEND_MULTIPLE, mime = mime))
        }
    }
}
