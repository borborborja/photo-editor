package com.hinnka.mycamera.fossin

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hinnka.mycamera.lut.LutConfig
import com.hinnka.mycamera.lut.LutImageProcessor
import com.hinnka.mycamera.model.ColorRecipeParams
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StackColorRenderTest {
    @Test
    fun exposureAffectsTheWholeImageWithoutChangingTheInput() = runBlocking {
        val processor = LutImageProcessor(InstrumentationRegistry.getInstrumentation().targetContext)
        val input = Bitmap.createBitmap(43, 31, Bitmap.Config.ARGB_8888)
        val gray = Color.rgb(80, 80, 80)
        input.eraseColor(gray)
        try {
            val result =
                processor.applyLut(
                    bitmap = input,
                    lutConfig = null,
                    colorRecipeParams = ColorRecipeParams(exposure = 1f),
                )
            for ((x, y) in listOf(0 to 0, 21 to 15, 42 to 30)) {
                assertEquals(gray, input.getPixel(x, y))
                val pixel = result.getPixel(x, y)
                assertEquals(255, Color.alpha(pixel))
                assertTrue("Exposure did not brighten ($x, $y): ${Color.red(pixel)}", Color.red(pixel) > 85)
                assertTrue("Exposure clipped ($x, $y)", Color.red(pixel) < 255)
            }
            result.recycle()
        } finally {
            processor.release()
            input.recycle()
        }
    }

    @Test
    fun translucentPngPixelsKeepTheirOpacityAndReceiveTheSameColourTreatment() = runBlocking {
        val processor =
            LutImageProcessor(
                InstrumentationRegistry.getInstrumentation().targetContext,
                LutImageProcessor.Usage.StackEditor,
            )
        val input = Bitmap.createBitmap(44, 32, Bitmap.Config.ARGB_8888)
        input.eraseColor(Color.rgb(104, 78, 58))
        input.setPixel(11, 12, Color.argb(128, 104, 78, 58))
        input.setPixel(27, 24, Color.TRANSPARENT)
        try {
            val result = renderEditorBitmap(processor, input, EditorState(contrast = 1.3f, warmth = 0.6f))
            try {
                val opaque = result.getPixel(7, 12)
                val translucent = result.getPixel(11, 12)
                assertEquals(128, Color.alpha(translucent))
                assertEquals(0, Color.alpha(result.getPixel(27, 24)))
                for (channel in listOf<(Int) -> Int>(Color::red, Color::green, Color::blue)) {
                    assertEquals(channel(opaque).toDouble(), channel(translucent).toDouble(), 3.0)
                }
            } finally {
                result.recycle()
            }
            val bloom = renderEditorBitmap(processor, input, EditorState(bloom = 0.6f, grain = 0.3f, detail = 0.3f))
            try {
                assertEquals(128, Color.alpha(bloom.getPixel(11, 12)))
                assertEquals(Color.TRANSPARENT, bloom.getPixel(27, 24))
            } finally {
                bloom.recycle()
            }
        } finally {
            processor.release()
            input.recycle()
        }
    }

    @Test
    fun neutralMixerMatchesTheFullColourPassAndRestoresAfterHueChanges() = runBlocking {
        val processor =
            LutImageProcessor(
                InstrumentationRegistry.getInstrumentation().targetContext,
                LutImageProcessor.Usage.StackEditor,
            )
        val input = Bitmap.createBitmap(256, 8, Bitmap.Config.ARGB_8888)
        for (x in 0 until 256) for (y in 0 until 8) {
            input.setPixel(x, y, Color.argb(255 - y * 24, x, (x * 53) % 256, 255 - x))
        }
        try {
            val tone =
                ColorRecipeParams(
                    exposure = .45f,
                    contrast = 1.24f,
                    saturation = .8f,
                    temperature = -.3f,
                    tint = .45f,
                    fade = .2f,
                )
            // Activates the mixer, below its per-pixel threshold for a visible colour change.
            val reference =
                processor.applyLut(bitmap = input, lutConfig = null, colorRecipeParams = tone.copy(redHue = 1e-8f))
            val mixed =
                processor.applyLut(
                    bitmap = input,
                    lutConfig = null,
                    colorRecipeParams = tone.copy(redHue = .8f, blueChroma = -.6f),
                )
            val basic = processor.applyLut(bitmap = input, lutConfig = null, colorRecipeParams = tone)
            assertFalse("A real mixer adjustment was skipped", basic.sameAs(mixed))
            for (x in 0 until 256) for (y in 0 until 8) {
                val actual = basic.getPixel(x, y)
                val expected = reference.getPixel(x, y)
                assertEquals(Color.alpha(expected), Color.alpha(actual))
                for (shift in intArrayOf(0, 8, 16)) {
                    val delta = kotlin.math.abs(((actual ushr shift) and 255) - ((expected ushr shift) and 255))
                    assertTrue("Unexpected channel change at ($x,$y): $delta", delta <= 3)
                }
            }
        } finally {
            processor.release()
            input.recycle()
        }
    }

    @Test
    fun identicalNoiseLayersAreRepeatableAcrossReplays() = runBlocking {
        val processor =
            LutImageProcessor(
                InstrumentationRegistry.getInstrumentation().targetContext,
                LutImageProcessor.Usage.StackEditor,
            )
        val input = Bitmap.createBitmap(79, 45, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        try {
            val state = EditorState(noise = .8f)
            val first = renderEditorBitmap(processor, input, state)
            assertFalse(first.sameAs(input))
            processor.releaseEditorImages()
            val second = renderEditorBitmap(processor, input, state)
            assertTrue("Unchanged edits should render the same noise pattern", first.sameAs(second))
        } finally {
            processor.release()
            input.recycle()
        }
    }

    @Test
    fun previewEvictionRebuildsTheRightPrefixAndNeverRecyclesDisplayedBitmaps() = runBlocking {
        val processor = LutImageProcessor()
        val renderer = StackPreviewRenderer(InstrumentationRegistry.getInstrumentation().targetContext, processor)
        val input = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        try {
            assertSame(input, renderEditorBitmap(processor, input, EditorState()))
            val operations =
                List(12) {
                    StackOperation(
                        tool = StackTool.Frame,
                        state = EditorState(frameWidth = 0.01f, frameStyle = FrameStyle.White),
                    )
                }
            val first = renderer.render(input, operations.take(1))
            val last = renderer.render(input, operations)
            assertTrue(renderer.cachedBytes <= StackPreviewRenderer.CACHE_BYTES)
            assertTrue(last.width > first.width)
            val restored = renderer.render(input, operations.take(1))
            assertTrue(first.sameAs(restored))
            assertEquals(Color.BLUE, input.getPixel(0, 0))
            assertEquals(Color.WHITE, first.getPixel(0, 0))
            renderer.close()
            assertFalse(last.isRecycled)
            assertEquals(0L, renderer.cachedBytes)
        } finally {
            processor.release()
        }
    }

    @Test
    fun everyRasterToolChangesPixelsWithoutMutatingTheSource() = runBlocking {
        val processor =
            LutImageProcessor(
                InstrumentationRegistry.getInstrumentation().targetContext,
                usage = LutImageProcessor.Usage.StackEditor,
            )
        val input = Bitmap.createBitmap(256, 160, Bitmap.Config.ARGB_8888)
        val pixels =
            IntArray(input.width * input.height) { index ->
                val x = index % input.width
                val y = index / input.width
                // Dark and bright patches, edges and textures for blur, detail and light effects.
                if (x in 80..110 && y in 40..92) Color.WHITE
                else Color.rgb(x, y * 255 / 160, if ((x / 8 + y / 12) % 2 == 0) 183 else 23)
            }
        input.setPixels(pixels, 0, input.width, 0, 0, input.width, input.height)
        val copy = input.copy(input.config!!, false)
        val overlay = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        try {
            val unchanged = mutableListOf<StackTool>()
            for (tool in StackTool.entries) {
                val state =
                    when (tool) {
                        StackTool.RawDevelop -> continue // Only available on RAW sources, before raster operations.
                        StackTool.Looks -> EditorState(style = StylePreset.Noir)
                        StackTool.Text -> EditorState(text = "Árbol", textSize = 0.16f)
                        StackTool.Curves ->
                            EditorState(
                                curves =
                                    defaultCurves +
                                        (CurveChannel.Master to
                                            listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.2f), CurvePoint(1f, 1f)))
                            )
                        StackTool.Color -> EditorState(hsl = mapOf(HslChannel.Red to HslValue(hue = 0.7f)))
                        StackTool.Crop -> EditorState(cropMode = CropMode.Square)
                        StackTool.Healing -> EditorState(healingStrength = 1f, healingRadius = 0.15f)
                        else -> {
                            val neutral = EditorState()
                            val slider = stackParameters(tool, neutral).first()
                            slider.update(neutral, slider.range.endInclusive * 0.8f)
                        }
                    }
                val result = renderEditorBitmap(processor, input, state, overlay)
                if (result.sameAs(input)) unchanged += tool
                assertTrue("Source was changed by $tool", copy.sameAs(input))
                if (result !== input) result.recycle()
            }
            assertTrue("Tools that made no visible change: $unchanged", unchanged.isEmpty())
        } finally {
            processor.release()
            input.recycle()
            copy.recycle()
            overlay.recycle()
        }
    }

    @Test
    fun changingAnImmutableLookOrItsStrengthCannotReuseStalePixels() = runBlocking {
        val processor =
            LutImageProcessor(
                InstrumentationRegistry.getInstrumentation().targetContext,
                usage = LutImageProcessor.Usage.StackEditor,
            )
        val input = Bitmap.createBitmap(51, 37, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(85, 85, 85)) }
        fun solid(channel: Int) = LutChoice("solid", LutConfig(3, FloatArray(81) { if (it % 3 == channel) 1f else 0f }))
        val red = solid(0)
        val blue = solid(2)
        suspend fun sample(look: LutChoice, intensity: Float): Int {
            val result = renderEditorBitmap(processor, input, EditorState(lut = look, intensity = intensity))
            val pixel = result.getPixel(7, 17)
            if (result !== input) result.recycle()
            return pixel
        }
        try {
            val strong = sample(red, 1f)
            assertTrue(Color.red(strong) > 220 && Color.blue(strong) < 30)
            val weaker = sample(red, 0.5f)
            assertTrue(Color.red(weaker) in 86 until Color.red(strong))
            assertEquals(input.getPixel(7, 17), sample(red, 0f))
            val switched = sample(blue, 1f)
            assertTrue(Color.blue(switched) > 220 && Color.red(switched) < 30)
            assertEquals(strong, sample(red, 1f))
            processor.releaseEditorImages()
            assertEquals(strong, sample(red, 1f))
        } finally {
            processor.release()
            input.recycle()
        }
    }
}
