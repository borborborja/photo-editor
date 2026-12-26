package com.hinnka.mycamera.fossin

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withRotation
import com.hinnka.mycamera.lut.LutImageProcessor
import com.hinnka.mycamera.model.ColorRecipeParams
import kotlin.math.roundToInt

internal fun applySnapEffectRecipe(base: ColorRecipeParams, effects: Map<SnapEffect, Float>): ColorRecipeParams {
    val hdr = (effects[SnapEffect.HdrScape] ?: 0f).coerceIn(0f, 1f)
    val glow = (effects[SnapEffect.GlamourGlow] ?: 0f).coerceIn(0f, 1f)
    val drama = (effects[SnapEffect.Drama] ?: 0f).coerceIn(0f, 1f)
    val vintage = (effects[SnapEffect.Vintage] ?: 0f).coerceIn(0f, 1f)
    val film = (effects[SnapEffect.GrainyFilm] ?: 0f).coerceIn(0f, 1f)
    val retrolux = (effects[SnapEffect.Retrolux] ?: 0f).coerceIn(0f, 1f)
    val grunge = (effects[SnapEffect.Grunge] ?: 0f).coerceIn(0f, 1f)
    val blackWhite = (effects[SnapEffect.BlackWhite] ?: 0f).coerceIn(0f, 1f)
    val noir = (effects[SnapEffect.Noir] ?: 0f).coerceIn(0f, 1f)
    val portrait = (effects[SnapEffect.Portrait] ?: 0f).coerceIn(0f, 1f)
    return base.copy(
        contrast = (base.contrast * (1f + hdr * 0.32f + drama * 0.28f + grunge * 0.34f + noir * 0.38f)).coerceIn(0.2f, 3f),
        saturation =
            (base.saturation *
                    (1f + hdr * 0.16f + drama * 0.18f + grunge * 0.08f + retrolux * 0.15f) *
                    (1f - blackWhite - noir * 0.88f))
                .coerceIn(0f, 2f),
        temperature = (base.temperature + vintage * 0.22f + retrolux * 0.15f).coerceIn(-1f, 1f),
        fade = (base.fade + vintage * 0.2f + film * 0.1f + retrolux * 0.16f).coerceIn(0f, 1f),
        highlights = (base.highlights - hdr * 0.18f - portrait * 0.05f).coerceIn(-1f, 1f),
        shadows = (base.shadows + hdr * 0.2f + portrait * 0.12f).coerceIn(-1f, 1f),
        toneToe = (base.toneToe - noir * 0.12f).coerceIn(-1f, 1f),
        toneShoulder = (base.toneShoulder + hdr * 0.08f).coerceIn(-1f, 1f),
        clarity =
            (base.clarity + hdr * 0.42f + drama * 0.2f + grunge * 0.24f - glow * 0.22f - portrait * 0.16f).coerceIn(
                -1f,
                1f,
            ),
        vignette = (base.vignette - vintage * 0.16f - grunge * 0.18f - noir * 0.24f).coerceIn(-1f, 1f),
        filmGrain = (base.filmGrain + film * 0.5f + retrolux * 0.22f + grunge * 0.3f).coerceIn(0f, 1f),
        bloom = (base.bloom + glow * 0.18f + retrolux * 0.1f).coerceIn(0f, 1f),
        softLight = (base.softLight + glow * 0.45f).coerceIn(0f, 1f),
        chromaticAberration = (base.chromaticAberration + retrolux * 0.18f).coerceIn(0f, 1f),
        noise = (base.noise + retrolux * 0.12f + grunge * 0.12f).coerceIn(0f, 1f),
    )
}

internal fun curveArray(points: List<CurvePoint>?): FloatArray? {
    if (points == null || points == defaultCurvePoints) return null
    return points.flatMap { listOf(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }.toFloatArray()
}

internal suspend fun renderEditorBitmap(
    processor: LutImageProcessor,
    bitmap: Bitmap,
    state: EditorState,
    overlay: Bitmap? = null,
): Bitmap {
    val prepared = prepareBitmap(bitmap, state)
    var current = prepared
    fun replaceWith(next: Bitmap) {
        if (current !== next && current !== bitmap) current.recycle()
        current = next
    }
    val red = state.hsl[HslChannel.Red] ?: HslValue()
    val orange = state.hsl[HslChannel.Orange] ?: HslValue()
    val yellow = state.hsl[HslChannel.Yellow] ?: HslValue()
    val green = state.hsl[HslChannel.Green] ?: HslValue()
    val cyan = state.hsl[HslChannel.Cyan] ?: HslValue()
    val blue = state.hsl[HslChannel.Blue] ?: HslValue()
    val purple = state.hsl[HslChannel.Purple] ?: HslValue()
    val magenta = state.hsl[HslChannel.Magenta] ?: HslValue()
    return try {
        val recipe =
            ColorRecipeParams(
                    exposure = state.exposure,
                    contrast = state.contrast,
                    saturation = state.saturation,
                    temperature = state.warmth,
                    tint = state.tint,
                    fade = state.fade,
                    color = state.vibrance,
                    highlights = (state.highlights - state.ambiance * 0.16f).coerceIn(-1f, 1f),
                    shadows = (state.shadows + state.ambiance * 0.25f).coerceIn(-1f, 1f),
                    toneToe = state.toneToe,
                    toneShoulder = state.toneShoulder,
                    tonePivot = state.tonePivot,
                    clarity = (state.detail + state.ambiance * 0.18f).coerceIn(-1f, 1f),
                    vignette = 0f,
                    filmGrain = state.grain,
                    bloom = state.bloom,
                    flash = state.flash,
                    bleachBypass = state.bleachBypass,
                    softLight = state.softLight,
                    halation = state.halation,
                    chromaticAberration = state.chromaticAberration,
                    noise = state.noise,
                    lowRes = state.lowRes,
                    gradingShadowHue = state.gradingShadowHue,
                    gradingShadowAmount = state.gradingShadowAmount,
                    gradingShadowLuminance = state.gradingShadowLuminance,
                    gradingMidtoneHue = state.gradingMidtoneHue,
                    gradingMidtoneAmount = state.gradingMidtoneAmount,
                    gradingMidtoneLuminance = state.gradingMidtoneLuminance,
                    gradingHighlightHue = state.gradingHighlightHue,
                    gradingHighlightAmount = state.gradingHighlightAmount,
                    gradingHighlightLuminance = state.gradingHighlightLuminance,
                    gradingBlending = state.gradingBlending,
                    redHue = red.hue,
                    redChroma = red.chroma,
                    redLightness = red.lightness,
                    orangeHue = orange.hue,
                    orangeChroma = orange.chroma,
                    orangeLightness = orange.lightness,
                    yellowHue = yellow.hue,
                    yellowChroma = yellow.chroma,
                    yellowLightness = yellow.lightness,
                    greenHue = green.hue,
                    greenChroma = green.chroma,
                    greenLightness = green.lightness,
                    cyanHue = cyan.hue,
                    cyanChroma = cyan.chroma,
                    cyanLightness = cyan.lightness,
                    blueHue = blue.hue,
                    blueChroma = blue.chroma,
                    blueLightness = blue.lightness,
                    purpleHue = purple.hue,
                    purpleChroma = purple.chroma,
                    purpleLightness = purple.lightness,
                    magentaHue = magenta.hue,
                    magentaChroma = magenta.chroma,
                    magentaLightness = magenta.lightness,
                    lutIntensity = state.intensity,
                    masterCurvePoints = curveArray(state.curves[CurveChannel.Master]),
                    redCurvePoints = curveArray(state.curves[CurveChannel.Red]),
                    greenCurvePoints = curveArray(state.curves[CurveChannel.Green]),
                    blueCurvePoints = curveArray(state.curves[CurveChannel.Blue]),
                )
                .let { state.style.applyTo(it, state.intensity) }
                .let { applySnapEffectRecipe(it, state.snapEffects) }
        val lut = if (state.intensity > 0f) state.lut?.configuration() else null
        if (lut != null || !recipe.isDefault()) {
            val processed = processor.applyLut(prepared, lutConfig = lut, colorRecipeParams = recipe)
            check(processed !== prepared) { "Could not render colour adjustments" }
            replaceWith(processed)
        }
        val luminanceCurve = state.curves[CurveChannel.Luminance]
        if (!luminanceCurve.isNullOrEmpty()) {
            replaceWith(applyLuminanceCurve(current, luminanceCurve))
        }
        if (state.tonalContrastShadows != 0f || state.tonalContrastMidtones != 0f || state.tonalContrastHighlights != 0f) {
            replaceWith(applyTonalContrast(current, state))
        }
        if (state.vignette != 0f || state.vignetteInner != 0f) {
            replaceWith(applyVignette(current, state))
        }
        if (state.sharpening > 0.001f) {
            replaceWith(applySharpen(current, state.sharpening))
        }
        val portraitStrength = (state.snapEffects[SnapEffect.Portrait] ?: 0f).coerceIn(0f, 1f)
        val portraitSpotlight = maxOf(state.portraitSpotlight.coerceIn(0f, 1f), portraitStrength * 0.35f)
        val portraitSmoothing = maxOf(state.portraitSmoothing.coerceIn(0f, 1f), portraitStrength)
        val portraitEyeClarity = maxOf(state.portraitEyeClarity.coerceIn(0f, 1f), portraitStrength * 0.45f)
        if (portraitSpotlight > 0.001f || portraitSmoothing > 0.001f || portraitEyeClarity > 0.001f) {
            replaceWith(applyPortrait(current, portraitSpotlight, portraitSmoothing, portraitEyeClarity))
        }
        if (state.expandAmount > 0.001f) {
            replaceWith(applyExpand(current, state.expandAmount, state.expandStyle))
        }
        if (
            state.selectivePoints.isNotEmpty() ||
                state.selectiveExposure != 0f ||
                state.selectiveContrast != 1f ||
                state.selectiveSaturation != 1f ||
                state.selectiveStructure != 0f
        ) {
            replaceWith(applySelective(current, state))
        }
        val brushes = state.brushStrokes.ifEmpty { state.legacyBrush() }
        val healing = state.healingStrokes.ifEmpty { state.legacyHealing() }
        if (brushes.isNotEmpty() || healing.isNotEmpty()) {
            replaceWith(applyRetouchStrokes(current, brushes, healing))
        }
        if (state.lensBlurStrength > 0.001f) {
            replaceWith(applyLensBlur(current, state))
        }
        if (overlay != null && state.overlayAlpha > 0.001f) {
            replaceWith(applyDoubleExposure(current, overlay, state.overlayAlpha, state.overlayBlendMode))
        }
        if (state.text.isNotBlank()) {
            replaceWith(
                applyText(
                    current,
                    state.text,
                    state.textSize,
                    state.textOpacity,
                    state.textRotation,
                    state.textColor,
                    state.textStyle,
                    state.textX,
                    state.textY,
                )
            )
        }
        if (state.frameWidth > 0.001f) replaceWith(applyFrame(current, state.frameWidth, state.frameStyle))
        current
    } catch (error: Throwable) {
        if (current !== bitmap) current.recycle()
        throw error
    }
}

private fun createPaddedBitmap(bitmap: Bitmap, border: Int): Bitmap {
    val width = bitmap.width + border * 2
    val height = bitmap.height + border * 2
    if (width.toLong() * height > 128L * 1024 * 1024) {
        throw LutImageProcessor.ImageCapacityException("Canvas too large")
    }
    return createBitmap(width, height)
}

private fun applyFrame(bitmap: Bitmap, widthFraction: Float, style: FrameStyle): Bitmap {
    val border = frameBorder(bitmap.width, bitmap.height, widthFraction)
    val framed = createPaddedBitmap(bitmap, border)
    Canvas(framed).apply {
        drawColor(style.color)
        drawBitmap(bitmap, border.toFloat(), border.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true })
    }
    return framed
}

internal fun tonalContrastValue(
    luminance: Float,
    shadows: Float,
    midtones: Float,
    highlights: Float,
): Float {
    val value = luminance.coerceIn(0f, 1f)
    val shadowWeight = (1f - value).let { it * it }
    val highlightWeight = value * value
    val midtoneWeight = (1f - kotlin.math.abs(value * 2f - 1f)).coerceIn(0f, 1f)
    val amount =
        shadows.coerceIn(-1f, 1f) * shadowWeight +
            midtones.coerceIn(-1f, 1f) * midtoneWeight +
            highlights.coerceIn(-1f, 1f) * highlightWeight
    return ((value - 0.5f) * (1f + amount * 1.35f) + 0.5f).coerceIn(0f, 1f)
}

private fun applyExpand(bitmap: Bitmap, amount: Float, style: ExpandStyle): Bitmap {
    val border = expandBorder(bitmap.width, bitmap.height, amount)
    if (border <= 0) return bitmap
    val expanded = createPaddedBitmap(bitmap, border)
    val canvas = Canvas(expanded)
    val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    if (style == ExpandStyle.Stretch) {
        imagePaint.shader =
            BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(android.graphics.Matrix().apply { setTranslate(border.toFloat(), border.toFloat()) })
            }
        canvas.drawRect(0f, 0f, expanded.width.toFloat(), expanded.height.toFloat(), imagePaint)
        imagePaint.shader = null
    } else {
        val color =
            when (style) {
                ExpandStyle.Black -> android.graphics.Color.BLACK
                ExpandStyle.White -> android.graphics.Color.WHITE
                ExpandStyle.Warm -> FrameStyle.Warm.color
                ExpandStyle.Stretch -> android.graphics.Color.TRANSPARENT
            }
        canvas.drawColor(color)
    }
    canvas.drawBitmap(bitmap, border.toFloat(), border.toFloat(), imagePaint)
    return expanded
}

internal fun applyDoubleExposure(base: Bitmap, overlay: Bitmap, alpha: Float, blendMode: OverlayBlendMode): Bitmap {
    val result = createBitmap(base.width, base.height)
    Canvas(result).apply {
        drawBitmap(base, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true })
        val overlayPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
                isFilterBitmap = true
                this.blendMode =
                    when (blendMode) {
                        OverlayBlendMode.Normal -> android.graphics.BlendMode.SRC_OVER
                        OverlayBlendMode.Lighten -> android.graphics.BlendMode.LIGHTEN
                        OverlayBlendMode.Darken -> android.graphics.BlendMode.DARKEN
                        OverlayBlendMode.Multiply -> android.graphics.BlendMode.MULTIPLY
                        OverlayBlendMode.Screen -> android.graphics.BlendMode.SCREEN
                        OverlayBlendMode.Overlay -> android.graphics.BlendMode.OVERLAY
                    }
            }
        // Fill the canvas without distorting an overlay with a different aspect ratio.
        val scale = maxOf(base.width.toFloat() / overlay.width, base.height.toFloat() / overlay.height)
        val dx = (base.width - overlay.width * scale) * 0.5f
        val dy = (base.height - overlay.height * scale) * 0.5f
        drawBitmap(overlay, null, android.graphics.RectF(dx, dy, base.width - dx, base.height - dy), overlayPaint)
    }
    return result
}

private fun applyText(
    bitmap: Bitmap,
    text: String,
    sizeFraction: Float,
    opacity: Float,
    rotation: Float,
    textColor: TextColor,
    textStyle: TextStyle,
    x: Float,
    y: Float,
): Bitmap {
    val result = bitmap.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = Canvas(result)
    val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor.argb
            alpha = (opacity.coerceIn(0f, 1f) * 255).roundToInt()
            textAlign = Paint.Align.CENTER
            textSize = minOf(result.width, result.height) * sizeFraction.coerceIn(0.02f, 0.3f)
            typeface =
                when (textStyle) {
                    TextStyle.Plain ->
                        android.graphics.Typeface.create(
                            android.graphics.Typeface.DEFAULT,
                            android.graphics.Typeface.NORMAL,
                        )
                    TextStyle.Bold,
                    TextStyle.Outline,
                    TextStyle.Neon,
                    TextStyle.Stamp ->
                        android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
                    TextStyle.Typewriter ->
                        android.graphics.Typeface.create(
                            android.graphics.Typeface.MONOSPACE,
                            android.graphics.Typeface.NORMAL,
                        )
                }
            when (textStyle) {
                TextStyle.Outline -> {
                    style = Paint.Style.STROKE
                    strokeWidth = textSize * 0.08f
                    setShadowLayer(textSize * 0.04f, 0f, textSize * 0.02f, android.graphics.Color.BLACK)
                }
                TextStyle.Neon -> setShadowLayer(textSize * 0.2f, 0f, 0f, textColor.argb)
                TextStyle.Stamp -> {
                    style = Paint.Style.FILL
                    setShadowLayer(textSize * 0.05f, textSize * 0.03f, textSize * 0.04f, android.graphics.Color.BLACK)
                }
                else -> setShadowLayer(textSize * 0.08f, 0f, textSize * 0.04f, android.graphics.Color.BLACK)
            }
        }
    val lines = text.lines()
    val maxWidth = lines.maxOf { paint.measureText(it) }
    if (maxWidth > result.width * 0.96f) paint.textSize *= result.width * 0.96f / maxWidth
    val metrics = paint.fontMetrics
    val centerX = result.width * x.coerceIn(0f, 1f)
    val centerY = result.height * y.coerceIn(0f, 1f)
    val baseline = centerY - (metrics.ascent + metrics.descent) / 2f - (lines.size - 1) * paint.fontSpacing / 2f
    canvas.withRotation(rotation.coerceIn(-1f, 1f) * 45f, centerX, centerY) {
        lines.forEachIndexed { index, line -> drawText(line, centerX, baseline + index * paint.fontSpacing, paint) }
    }
    return result
}

internal fun stackAutoTune(bitmap: Bitmap, state: EditorState): EditorState {
    val preview = scaledPreviewBitmap(bitmap, 256)
    val pixels = IntArray(preview.width * preview.height)
    preview.getPixels(pixels, 0, preview.width, 0, 0, preview.width, preview.height)
    if (preview !== bitmap) preview.recycle()
    var luminance = 0.0
    var opacity = 0.0
    for (pixel in pixels) {
        val alpha = android.graphics.Color.alpha(pixel)
        if (alpha == 0) continue
        opacity += alpha
        luminance +=
            alpha *
                (android.graphics.Color.red(pixel) * 0.2126 +
                    android.graphics.Color.green(pixel) * 0.7152 +
                    android.graphics.Color.blue(pixel) * 0.0722)
    }
    if (opacity == 0.0) return state
    val mean = (luminance / (opacity * 255)).toFloat()
    val exposure = ((0.5f - mean) * 1.4f).coerceIn(-0.7f, 0.7f)
    return state.copy(exposure = exposure, contrast = 1.08f, ambiance = 0.16f, shadows = 0.12f, highlights = -0.08f)
}
