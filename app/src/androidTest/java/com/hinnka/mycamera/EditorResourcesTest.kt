package com.hinnka.mycamera

import android.content.res.Configuration
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorResourcesTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun localizedQuantitiesAndLegacyIndonesianQualifierResolveInTheInstalledApp() {
        fun locale(tag: String) =
            context
                .createConfigurationContext(
                    Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
                )
                .resources
        val spanish = locale("es-ES")
        assertEquals("¿Eliminar 1 elemento?", spanish.getQuantityString(R.plurals.delete_multiple_confirm, 1, 1))
        assertEquals("¿Eliminar 2 elementos?", spanish.getQuantityString(R.plurals.delete_multiple_confirm, 2, 2))
        assertEquals(
            "Eliminar también 1 foto exportada",
            spanish.getQuantityString(R.plurals.delete_exported_photos_count, 1, 1),
        )
        assertEquals(
            "Eliminar también 3 archivos exportados",
            spanish.getQuantityString(R.plurals.delete_exported_items_count, 3, 3),
        )
        assertEquals("Foto beruntun", locale("id-ID").getString(R.string.editor_burst))
        assertEquals(
            "写真 2 枚に Noir を適用しました",
            locale("ja-JP").getQuantityString(R.plurals.apply_lut_success_multiple, 2, 2, "Noir"),
        )
    }

    @Test
    fun widgetCanBeReappliedWithoutLeavingTheOldPhotoActionLabel() {
        instrumentation.runOnMainSync {
            val parent = FrameLayout(context)
            val views = RemoteViews(context.packageName, R.layout.phantom_widget)
            views.setContentDescription(R.id.photo_1, context.getString(R.string.editor_latest_photo))
            val widget = views.apply(context, parent)
            for (id in listOf(R.id.btn_app, R.id.btn_filters, R.id.btn_frames, R.id.btn_phantom, R.id.photo_1)) {
                assertFalse(widget.findViewById<View>(id).contentDescription.isNullOrEmpty())
            }
            views.setImageViewResource(R.id.photo_1, 0)
            views.setContentDescription(R.id.photo_1, null)
            views.setOnClickPendingIntent(R.id.photo_1, null)
            views.reapply(context, widget)
            assertNull(widget.findViewById<View>(R.id.photo_1).contentDescription)
        }
    }
}
