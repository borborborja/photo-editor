package com.hinnka.mycamera.fossin

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import com.hinnka.mycamera.model.ColorRecipeParams
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StackRenderingTest {
    private fun image(w: Int, h: Int, color: Int) =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test
    fun exportDecodeRetainsEnoughPixelsWithoutAnExtraResampleForExactCrops() {
        val crop =
            StackOperation(
                tool = StackTool.Crop,
                state =
                    EditorState(
                        cropMode = CropMode.Free,
                        cropLeft = .25f,
                        cropRight = .75f,
                        cropTop = .25f,
                        cropBottom = .75f,
                    ),
            )
        val square = StackOperation(tool = StackTool.Crop, state = EditorState(cropMode = CropMode.Square))
        assertEquals(1440, listOf(crop).exportDecodeEdge(1200, 1600, 720))
        assertEquals(1600, listOf(crop, square).exportDecodeEdge(1200, 1600, 720))
        assertEquals(720, listOf(crop.copy(enabled = false)).exportDecodeEdge(1200, 1600, 720))
        assertEquals(0, listOf(crop).exportDecodeEdge(1200, 1600, 0))
        assertEquals(4096, listOf(crop, crop).exportDecodeEdge(6000, 4000, 1024))
    }

    @Test
    fun automaticExposureIgnoresTransparentBordersAndDoesNothingOnAnEmptyLayer() {
        val state = EditorState(contrast = 1.33f)
        val empty = image(24, 24, Color.TRANSPARENT)
        assertEquals(state, stackAutoTune(empty, state))
        val color = Color.rgb(80, 80, 80)
        empty.setPixel(11, 12, color)
        assertEquals(stackAutoTune(image(24, 24, color), state), stackAutoTune(empty, state))
    }

    @Test
    fun strokeCoversSparseSamplesContinuouslyWithoutChangingTheSource() = runBlocking {
        val gray = Color.rgb(80, 80, 80)
        val input = image(401, 501, gray)
        val stroke =
            BrushStroke(
                points = listOf(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.9f, 0.9f)),
                radius = 0.04f,
                exposure = 1f,
                saturation = 1f,
                warmth = 0f,
            )
        val output = applyRetouchStrokes(input, listOf(stroke), emptyList())
        for (i in 1..9) assertEquals(160, Color.red(output.getPixel(40 * i, 50 * i)))
        assertEquals(gray, input.getPixel(200, 250))
        assertEquals(gray, output.getPixel(200, 20))
        input.setPixel(200, 250, Color.RED)
        val repair = HealingStroke(listOf(NormalizedPoint(0.5f, 0.5f)), 0.03f, 1f)
        val healed = applyRetouchStrokes(input, emptyList(), listOf(repair))
        assertEquals(gray, healed.getPixel(200, 250))
        assertEquals(Color.RED, input.getPixel(200, 250))
    }

    @Test
    fun maskStrokesJoinAndInversionSwapsTheEditedPixelsAcrossStrips() {
        val original = image(513, 255, Color.BLACK)
        val effect = image(513, 255, Color.WHITE)
        val painted =
            paintStackMask(
                emptyStackMask(original).copy(feather = 0f),
                NormalizedPoint(0.5f, 1f),
                add = true,
                radiusFraction = 0.05f,
                from = NormalizedPoint(0.5f, 0f),
            )
        val blended = blendStackMask(original, effect, painted)
        val inverted = blendStackMask(original, effect, painted.copy(inverted = true))
        for (y in 0 until original.height) {
            assertEquals(Color.WHITE, blended.getPixel(256, y))
            assertEquals(Color.BLACK, blended.getPixel(1, y))
            assertEquals(Color.BLACK, inverted.getPixel(256, y))
            assertEquals(Color.WHITE, inverted.getPixel(1, y))
        }
        assertEquals(Color.BLACK, original.getPixel(256, 150))
        assertEquals(Color.WHITE, effect.getPixel(1, 150))
    }

    @Test
    fun featheredMasksWithMatchingContentHashesStayIndependent() {
        val a = StackMask(byteArrayOf(0, 31, 0, 0, 0, 0, 0, 0, 0), 3, 3, feather = 0.4f)
        val b = a.copy(alpha = byteArrayOf(1, 0, 0, 0, 0, 0, 0, 0, 0))
        assertEquals(a.alpha.contentHashCode(), b.alpha.contentHashCode())
        val cache = StackMaskSofteningCache()
        val first = requireNotNull(cache.softened(a))
        assertSame(first, cache.softened(a.copy(inverted = true)))
        assertNotEquals(first[0], requireNotNull(cache.softened(b))[0])
    }

    @Test
    fun presetsRespectZeroHalfAndFullIntensityAndHalationTriggersColorPass() {
        val neutral = ColorRecipeParams()
        assertTrue(StylePreset.Noir.applyTo(neutral, 0f).isDefault())
        assertEquals(0.5f, StylePreset.Noir.applyTo(neutral, 0.5f).saturation, 0f)
        assertEquals(0f, StylePreset.Noir.applyTo(neutral, 1f).saturation, 0f)
        assertFalse(ColorRecipeParams(halation = 0.4f).isDefault())
    }

    @Test
    fun rotatedCropsKeepTheRequestedPixelsAndTranslationIsNotCancelled() {
        val input = image(100, 50, Color.BLUE)
        input.setPixel(10, 5, Color.RED)
        val rotated = prepareBitmap(input, EditorState(rotation = 90))
        assertEquals(50, rotated.width)
        assertEquals(100, rotated.height)
        assertEquals(Color.RED, rotated.getPixel(44, 10))
        val moved = prepareBitmap(input, EditorState(headPoseHorizontal = 1f, headPoseVertical = 1f))
        assertEquals(Color.RED, moved.getPixel(18, 9))
        assertEquals(Color.BLUE, moved.getPixel(10, 5))
        val crop =
            prepareBitmap(
                input,
                EditorState(
                    cropMode = CropMode.Free,
                    cropLeft = 0.1f,
                    cropRight = 0.11f,
                    cropTop = 0.1f,
                    cropBottom = 0.12f,
                ),
            )
        assertEquals(1, crop.width)
        assertEquals(1, crop.height)
        assertEquals(Color.RED, crop.getPixel(0, 0))
        assertEquals(Color.RED, input.getPixel(10, 5))
        assertSame(input, prepareBitmap(input, EditorState()))
    }

    @Test
    fun straighteningFillsTheCornersAndPerspectiveKeepsTheResolution() {
        val input = image(247, 107, Color.WHITE)
        for (state in
            listOf(
                EditorState(rotationFine = 0.72f),
                EditorState(perspectiveRotate = -0.5f, perspectiveHorizontal = 0.4f, perspectiveScale = 0.53f),
            )) {
            val result = prepareBitmap(input, state)
            assertEquals(247, result.width)
            assertEquals(107, result.height)
            for (x in listOf(0, 246)) for (y in listOf(0, 106)) {
                assertEquals(Color.WHITE, result.getPixel(x, y))
            }
        }
        val stripe = prepareBitmap(image(1, 10, Color.BLUE), EditorState(cropMode = CropMode.SixteenNine))
        assertEquals(1, stripe.height)
    }

    @Test
    fun overlayIsCentreCroppedRatherThanSqueezed() {
        val base = image(100, 100, Color.BLACK)
        val overlay = image(200, 100, Color.RED)
        for (x in 50 until 150) for (y in 0 until 100) overlay.setPixel(x, y, Color.BLUE)
        val output = applyDoubleExposure(base, overlay, 1f, OverlayBlendMode.Normal)
        assertEquals(Color.BLUE, output.getPixel(3, 50))
        assertEquals(Color.BLUE, output.getPixel(96, 50))
        assertEquals(Color.BLACK, base.getPixel(50, 50))
        assertEquals(Color.RED, overlay.getPixel(3, 50))
    }

    @Test
    fun signedVignetteAndSelectiveCirclesMatchOnWideImagesAcrossStripBoundaries() = runBlocking {
        val gray = Color.rgb(100, 100, 100)
        val input = image(801, 401, gray)
        val vignette = applyVignette(input, EditorState(vignetteInner = -1f, vignetteRadius = 0.25f))
        assertEquals(65, Color.red(vignette.getPixel(400, 200)))
        assertEquals(vignette.getPixel(450, 200), vignette.getPixel(400, 250))
        assertEquals(gray, vignette.getPixel(550, 200))
        val selection = applySelective(input, EditorState(selectiveExposure = 1f, selectiveRadius = 0.25f))
        assertEquals(200, Color.red(selection.getPixel(400, 200)))
        assertEquals(selection.getPixel(450, 200), selection.getPixel(400, 250))
        assertEquals(gray, selection.getPixel(550, 200))
        assertEquals(gray, input.getPixel(400, 200))
    }

    @Test
    fun ellipticalFocusRotatesWithTheGuide() = runBlocking {
        val input = image(201, 201, Color.BLACK)
        input.setPixel(130, 100, Color.WHITE)
        input.setPixel(100, 130, Color.WHITE)
        val state =
            EditorState(
                lensBlurShape = LensBlurShape.Elliptical,
                lensBlurAspect = 2f,
                lensBlurStrength = 1f,
                lensBlurRadius = 0.2f,
                lensBlurTransition = 0.03f,
            )
        val vertical = applyLensBlur(input, state)
        val horizontal = applyLensBlur(input, state.copy(lensBlurAngle = 0.5f))
        assertEquals(Color.WHITE, vertical.getPixel(100, 130))
        assertEquals(Color.WHITE, horizontal.getPixel(130, 100))
        assertTrue(Color.red(vertical.getPixel(130, 100)) < 128)
        assertTrue(Color.red(horizontal.getPixel(100, 130)) < 128)
    }

    @Test
    fun luminanceCurveCanLiftBlackWithoutChangingAlphaOrTheInput() = runBlocking {
        val input = image(513, 333, Color.argb(128, 0, 0, 0))
        val output = applyLuminanceCurve(input, listOf(CurvePoint(0f, 0.3f), CurvePoint(1f, 1f)))
        for (y in listOf(0, 126, 127, 128, 332)) {
            val color = output.getPixel(500, y)
            assertEquals(128, Color.alpha(color))
            assertTrue(Color.red(color) in 75..79)
            assertEquals(Color.red(color), Color.blue(color))
            assertEquals(0, Color.red(input.getPixel(500, y)))
        }
    }
}
