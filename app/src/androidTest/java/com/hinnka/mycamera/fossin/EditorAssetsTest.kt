package com.hinnka.mycamera.fossin

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hinnka.mycamera.frame.FrameTemplateParser
import com.hinnka.mycamera.lut.LutParser
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorAssetsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun paletteCanLoadEveryBundledLutByItsStableId() = runBlocking {
        val entries = LutParser.listAvailableLuts(context)
        val packaged = context.assets.list("luts").orEmpty().filter { it.endsWith(".plut") }.map { "luts/$it" }
        assertTrue(packaged.isNotEmpty())
        assertEquals(entries.size, entries.map { it.id }.distinct().size)
        assertEquals("none", entries.single { it.fileName.isEmpty() }.id)
        assertEquals(packaged.sorted(), entries.map { it.fileName }.filter { it.isNotEmpty() }.sorted())
        val initial = entries.single { it.isDefault }
        assertEquals("standard", initial.id)
        assertEquals("Estándar", initial.getName(Locale.forLanguageTag("es-ES")))
        val palette = bundledLooks(context)
        assertEquals(packaged.size, palette.size)
        for (entry in entries.filter { it.fileName.isNotEmpty() }) {
            val choice = palette.single { it.id == entry.id }
            val lut = choice.configuration()
            assertTrue(entry.fileName, lut.isValid())
            assertSame(lut, choice.configuration())
        }
    }

    @Test
    fun allFrameTemplatesAreDiscoverableAndRenderable() {
        val entries = FrameTemplateParser.listAvailableFrames(context)
        val packaged = context.assets.list("frames").orEmpty().filter { it.endsWith(".json") }.map { "frames/$it" }
        assertTrue(packaged.isNotEmpty())
        assertEquals(packaged.sorted(), entries.map { it.path }.sorted())
        assertEquals(entries.size, entries.map { it.id }.distinct().size)
        for (entry in entries) {
            val template = requireNotNull(FrameTemplateParser.parseFromAssets(context, entry.path)) { entry.path }
            assertTrue(entry.id.isNotBlank())
            assertEquals(entry.path, emptyList<String>(), FrameTemplateParser.validateTemplate(template))
        }
    }
}
