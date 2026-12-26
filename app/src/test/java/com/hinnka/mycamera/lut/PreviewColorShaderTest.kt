package com.hinnka.mycamera.lut

import com.hinnka.mycamera.model.ColorRecipeParams
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewColorShaderTest {
    @Test
    fun editorTonePassRejectsEveryNonBasicStageEvenWhenMixedWithExposure() {
        val tone = ColorRecipeParams(
            exposure = 0.1f, contrast = 1.3f, saturation = 0.9f, temperature = 0.4f, tint = 0.4f, fade = 0.2f,
        )
        assertTrue(EditorTonePass.supports(tone))
        for (complex in listOf(
            tone.copy(masterCurvePoints = floatArrayOf(0f, 0f, .5f, .3f, 1f, 1f)),
            tone.copy(blueLightness = .1f),
            tone.copy(orangeHue = .001f),
            tone.copy(color = .3f),
            tone.copy(primaryRedHue = .4f),
            tone.copy(gradingShadowLuminance = -.8f),
            tone.copy(shadows = .1f),
            tone.copy(highlights = .2f),
            tone.copy(paletteX = .3f),
            tone.copy(clarity = .2f),
            tone.copy(halation = .6f),
            tone.copy(filmGrain = .6f),
            tone.copy(bloom = .6f),
            tone.copy(softLight = .5f),
        )) assertFalse(EditorTonePass.supports(complex))
    }

    @Test
    fun neutralVideoSkipsUnusedBranchesButKeepsIndependentCurvesAndLog() {
        fun shader(params: ColorRecipeParams, lut: Boolean = false, log: Boolean = false) =
            PreviewColorShader.source(
                PreviewColorShaderVariant.forPass(
                    textureSource = PreviewColorTextureSource.EXTERNAL_OES,
                    params = params,
                    lutConfig = null,
                    lutEnabled = lut,
                    videoLogEnabled = log,
                    hlgInput = false,
                )
            )

        val neutral = shader(ColorRecipeParams.DEFAULT)
        assertFalse(neutral.contains("if (uColorRecipeEnabled)"))
        assertFalse(neutral.contains("if (uChromaticAberration >"))
        assertFalse(neutral.contains("if (uLutEnabled &&"))
        assertTrue(neutral.contains("if (uCurveEnabled)"))
        assertFalse(neutral.contains("if (uVideoLogEnabled)"))
        assertTrue(shader(ColorRecipeParams.DEFAULT, log = true).contains("if (uVideoLogEnabled)"))
        assertTrue(shader(ColorRecipeParams.DEFAULT, lut = true).contains("if (uLutEnabled &&"))
        val adjusted = shader(ColorRecipeParams.DEFAULT.copy(chromaticAberration = 0.15f))
        assertTrue(adjusted.contains("if (uChromaticAberration >"))
        assertTrue(adjusted.contains("if (uColorRecipeEnabled)"))
    }

    @Test
    fun jpegInputToneCurveRunsBeforeRecipeAndPhotonLut() {
        val variant = PreviewColorShaderVariant(
            textureSource = PreviewColorTextureSource.TEXTURE_2D,
            includeHlgInput = false,
            includeExtendedLutCurves = true,
            includeOklchDensity = true,
            includeLchMixer = true,
            includePreLogFilmGrain = false,
            includeJpegInputToneCurve = true,
        )
        val source = PreviewColorShader.source(variant)

        val inputCurveIndex = source.indexOf("color.rgb = applyJpegInputToneCurve(color.rgb);")
        val recipeIndex = source.indexOf("if (uColorRecipeEnabled)")
        val lutIndex = source.indexOf("if (uLutEnabled && uLutIntensity > 0.0)")
        assertTrue(inputCurveIndex >= 0)
        assertTrue(recipeIndex > inputCurveIndex)
        assertTrue(lutIndex > recipeIndex)
    }

    @Test
    fun normalPreviewDoesNotContainJpegInputToneCurve() {
        val variant = PreviewColorShaderVariant(
            textureSource = PreviewColorTextureSource.EXTERNAL_OES,
            includeHlgInput = false,
            includeExtendedLutCurves = true,
            includeOklchDensity = true,
            includeLchMixer = true,
            includePreLogFilmGrain = false,
        )

        assertFalse(
            PreviewColorShader.source(variant).contains("uJpegInputToneCurveTexture"),
        )
    }

    @Test
    fun capturedSpatialEffectsMatchStaticImageOrder() {
        val variant = PreviewColorShaderVariant(
            textureSource = PreviewColorTextureSource.TEXTURE_2D,
            includeHlgInput = false,
            includeExtendedLutCurves = true,
            includeOklchDensity = true,
            includeLchMixer = true,
            includePreLogFilmGrain = false,
            includeJpegInputToneCurve = true,
            includeSpatialRecipeEffects = true,
        )
        val source = PreviewColorShader.source(variant)

        val curveIndex = source.indexOf("if (uCurveEnabled)")
        val halationIndex = source.indexOf("if (uRedHalation > 0.0)")
        val lutIndex = source.indexOf("if (uLutEnabled && uLutIntensity > 0.0)")
        val softLightIndex = source.indexOf("if (uSoftLight > 0.0)")
        assertTrue(curveIndex >= 0)
        assertTrue(halationIndex > curveIndex)
        assertTrue(lutIndex > halationIndex)
        assertTrue(softLightIndex > lutIndex)
    }

    @Test
    fun customLogFilmGrainRunsBeforeLogEncoding() {
        val variant = PreviewColorShaderVariant(
            textureSource = PreviewColorTextureSource.TEXTURE_2D,
            includeHlgInput = false,
            includeExtendedLutCurves = true,
            includeOklchDensity = false,
            includeLchMixer = false,
            includePreLogFilmGrain = true,
        )
        val source = PreviewColorShader.source(variant)

        val grainIndex = source.indexOf("color.rgb = applyDensityFilmGrain(")
        val logIndex = source.indexOf("if (uVideoLogEnabled)")
        val lutIndex = source.indexOf("if (uLutEnabled && uLutIntensity > 0.0)")
        assertTrue(grainIndex >= 0)
        assertTrue(logIndex > grainIndex)
        assertTrue(lutIndex > logIndex)
    }

    @Test
    fun displayPipelineDoesNotInlineFilmGrain() {
        val variant = PreviewColorShaderVariant(
            textureSource = PreviewColorTextureSource.TEXTURE_2D,
            includeHlgInput = false,
            includeExtendedLutCurves = false,
            includeOklchDensity = false,
            includeLchMixer = false,
            includePreLogFilmGrain = false,
        )

        val source = PreviewColorShader.source(variant)
        assertFalse(source.contains("uniform float uFilmGrain;"))
        assertFalse(source.contains("applyDensityFilmGrain("))
    }
}
