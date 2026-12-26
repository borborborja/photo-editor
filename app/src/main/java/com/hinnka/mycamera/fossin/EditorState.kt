package com.hinnka.mycamera.fossin

import androidx.compose.ui.graphics.Color
import com.hinnka.mycamera.R
import com.hinnka.mycamera.lut.LutConfig
import com.hinnka.mycamera.model.ColorRecipeParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class SnapEffect {
    HdrScape,
    GlamourGlow,
    Drama,
    Vintage,
    GrainyFilm,
    Retrolux,
    Grunge,
    BlackWhite,
    Noir,
    Portrait,
}

internal val defaultSnapEffects: Map<SnapEffect, Float> = SnapEffect.values().associateWith { 0f }

internal enum class HslChannel {
    Red,
    Orange,
    Yellow,
    Green,
    Cyan,
    Blue,
    Purple,
    Magenta,
}

internal enum class CurveChannel {
    Master,
    Red,
    Green,
    Blue,
    Luminance,
}

internal data class CurvePoint(val x: Float, val y: Float)

internal val defaultCurvePoints =
    listOf(
        CurvePoint(0f, 0f),
        CurvePoint(0.25f, 0.25f),
        CurvePoint(0.5f, 0.5f),
        CurvePoint(0.75f, 0.75f),
        CurvePoint(1f, 1f),
    )
internal val defaultCurves: Map<CurveChannel, List<CurvePoint>> = CurveChannel.values().associateWith { defaultCurvePoints }

internal data class HslValue(val hue: Float = 0f, val chroma: Float = 0f, val lightness: Float = 0f)

internal data class NormalizedPoint(val x: Float, val y: Float)

internal data class BrushStroke(
    val points: List<NormalizedPoint>,
    val radius: Float,
    val exposure: Float,
    val saturation: Float,
    val warmth: Float,
)

internal data class HealingStroke(
    val points: List<NormalizedPoint>,
    val radius: Float,
    val strength: Float,
)

internal data class SelectivePoint(
    val x: Float,
    val y: Float,
    val radius: Float,
    val exposure: Float,
    val contrast: Float,
    val saturation: Float,
    val structure: Float,
)

internal enum class FrameStyle(val color: Int) {
    White(android.graphics.Color.WHITE),
    Black(android.graphics.Color.BLACK),
    Warm(android.graphics.Color.rgb(197, 154, 106)),
    Gray(android.graphics.Color.rgb(190, 190, 190)),
    Cream(android.graphics.Color.rgb(255, 243, 214)),
}

internal enum class ExpandStyle {
    Black,
    White,
    Warm,
    Stretch,
}

internal enum class LensBlurShape {
    Radial,
    Elliptical,
    Linear,
}

internal enum class OverlayBlendMode {
    Normal,
    Lighten,
    Darken,
    Multiply,
    Screen,
    Overlay,
}

internal enum class TextColor(val argb: Int) {
    White(android.graphics.Color.WHITE),
    Black(android.graphics.Color.BLACK),
    Warm(android.graphics.Color.rgb(255, 190, 120)),
    Accent(android.graphics.Color.rgb(255, 107, 53)),
}

internal enum class TextStyle {
    Plain,
    Bold,
    Outline,
    Neon,
    Stamp,
    Typewriter,
}

internal enum class CropMode(val ratio: Float?) {
    Original(null),
    Free(null),
    Square(1f),
    ThreeTwo(3f / 2f),
    FourThree(4f / 3f),
    FiveFour(5f / 4f),
    SevenFive(7f / 5f),
    SixteenNine(16f / 9f),
}

/**
 * Retain only the catalogue entry until a tile or a layer actually needs its pixels. Identity equality also keeps direct
 * LUT buffers out of UI equality and hash operations.
 */
internal class LutChoice(
    val name: String,
    private val source: Lazy<LutConfig>,
    val id: String? = null,
    val aliases: Collection<String> = emptyList(),
) {
    constructor(
        name: String,
        config: LutConfig,
        id: String? = null,
        aliases: Collection<String> = emptyList(),
    ) : this(name, lazyOf(config), id, aliases)

    suspend fun configuration(): LutConfig =
        if (source.isInitialized()) source.value else withContext(Dispatchers.IO) { source.value }
}

internal enum class StylePreset(val labelRes: Int, val recipe: ColorRecipeParams?) {
    None(R.string.fossin_style_none, null),
    Drama(
        R.string.fossin_style_drama,
        ColorRecipeParams(contrast = 1.22f, saturation = 1.08f, clarity = 0.22f, vignette = -0.12f),
    ),
    Vintage(
        R.string.fossin_style_vintage,
        ColorRecipeParams(
            contrast = 1.05f,
            saturation = 0.82f,
            temperature = 0.18f,
            fade = 0.18f,
            filmGrain = 0.12f,
            vignette = -0.16f,
        ),
    ),
    Noir(
        R.string.fossin_style_noir,
        ColorRecipeParams(contrast = 1.28f, saturation = 0f, toneToe = -0.12f, toneShoulder = 0.1f, vignette = -0.2f),
    ),
    BlackWhite(
        R.string.fossin_style_bw,
        ColorRecipeParams(contrast = 1.16f, saturation = 0f, clarity = 0.12f, filmGrain = 0.08f),
    ),
    Grunge(
        R.string.fossin_style_grunge,
        ColorRecipeParams(contrast = 1.3f, saturation = 0.72f, clarity = 0.28f, filmGrain = 0.28f, vignette = -0.22f),
    ),
    Retrolux(
        R.string.fossin_style_retrolux,
        ColorRecipeParams(
            contrast = 1.08f,
            saturation = 1.12f,
            temperature = 0.12f,
            fade = 0.22f,
            filmGrain = 0.2f,
            bloom = 0.08f,
        ),
    ),
    Hdr(
        R.string.fossin_style_hdr,
        ColorRecipeParams(
            contrast = 1.3f,
            saturation = 1.12f,
            clarity = 0.36f,
            highlights = -0.12f,
            shadows = 0.18f,
            vignette = -0.08f,
        ),
    );

    fun applyTo(base: ColorRecipeParams, strength: Float = 1f): ColorRecipeParams {
        val preset = recipe ?: return base
        val mix = strength.coerceIn(0f, 1f)
        if (mix == 0f) return base
        return base.copy(
            exposure = base.exposure + preset.exposure * mix,
            contrast = base.contrast * (1f + (preset.contrast - 1f) * mix),
            saturation = (base.saturation * (1f + (preset.saturation - 1f) * mix)).coerceIn(0f, 2f),
            temperature = (base.temperature + preset.temperature * mix).coerceIn(-1f, 1f),
            tint = (base.tint + preset.tint * mix).coerceIn(-1f, 1f),
            fade = (base.fade + preset.fade * mix).coerceIn(0f, 1f),
            color = (base.color + preset.color * mix).coerceIn(-1f, 1f),
            highlights = (base.highlights + preset.highlights * mix).coerceIn(-1f, 1f),
            shadows = (base.shadows + preset.shadows * mix).coerceIn(-1f, 1f),
            toneToe = (base.toneToe + preset.toneToe * mix).coerceIn(-1f, 1f),
            toneShoulder = (base.toneShoulder + preset.toneShoulder * mix).coerceIn(-1f, 1f),
            clarity = (base.clarity + preset.clarity * mix).coerceIn(-1f, 1f),
            vignette = (base.vignette + preset.vignette * mix).coerceIn(-1f, 1f),
            filmGrain = (base.filmGrain + preset.filmGrain * mix).coerceIn(0f, 1f),
            bloom = (base.bloom + preset.bloom * mix).coerceIn(0f, 1f),
        )
    }
}

/**
 * All editable values live in one immutable recipe. This keeps previews non-destructive and makes undo/redo reliable: the
 * source bitmap is never overwritten.
 */
internal data class EditorState(
    val lut: LutChoice? = null,
    val lutName: String? = null,
    val lutId: String? = null,
    val lutUri: String? = null,
    val style: StylePreset = StylePreset.None,
    val intensity: Float = 1f,
    val exposure: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val ambiance: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    val fade: Float = 0f,
    val vibrance: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val toneToe: Float = 0f,
    val toneShoulder: Float = 0f,
    val tonePivot: Float = 0f,
    val detail: Float = 0f,
    val sharpening: Float = 0f,
    val tonalContrastShadows: Float = 0f,
    val tonalContrastMidtones: Float = 0f,
    val tonalContrastHighlights: Float = 0f,
    val vignette: Float = 0f,
    val vignetteX: Float = 0.5f,
    val vignetteY: Float = 0.5f,
    val vignetteRadius: Float = 0.7f,
    val vignetteInner: Float = 0f,
    val grain: Float = 0f,
    val bloom: Float = 0f,
    val flash: Float = 0f,
    val bleachBypass: Float = 0f,
    val softLight: Float = 0f,
    val halation: Float = 0f,
    val chromaticAberration: Float = 0f,
    val noise: Float = 0f,
    val lowRes: Float = 0f,
    val gradingShadowHue: Float = 0f,
    val gradingShadowAmount: Float = 0f,
    val gradingShadowLuminance: Float = 0f,
    val gradingMidtoneHue: Float = 0f,
    val gradingMidtoneAmount: Float = 0f,
    val gradingMidtoneLuminance: Float = 0f,
    val gradingHighlightHue: Float = 0f,
    val gradingHighlightAmount: Float = 0f,
    val gradingHighlightLuminance: Float = 0f,
    val gradingBlending: Float = 0.5f,
    val hsl: Map<HslChannel, HslValue> = HslChannel.values().associateWith { HslValue() },
    val colorHslChannel: HslChannel = HslChannel.Red,
    val curves: Map<CurveChannel, List<CurvePoint>> = defaultCurves,
    val snapEffects: Map<SnapEffect, Float> = defaultSnapEffects,
    val portraitSpotlight: Float = 0f,
    val portraitSmoothing: Float = 0f,
    val portraitEyeClarity: Float = 0f,
    val frameWidth: Float = 0f,
    val frameStyle: FrameStyle = FrameStyle.White,
    val expandAmount: Float = 0f,
    val expandStyle: ExpandStyle = ExpandStyle.Stretch,
    val selectiveX: Float = 0.5f,
    val selectiveY: Float = 0.5f,
    val selectiveRadius: Float = 0.3f,
    val selectiveExposure: Float = 0f,
    val selectiveContrast: Float = 1f,
    val selectiveSaturation: Float = 1f,
    val selectiveStructure: Float = 0f,
    val selectivePoints: List<SelectivePoint> = emptyList(),
    val brushX: Float = 0.5f,
    val brushY: Float = 0.5f,
    val brushRadius: Float = 0.25f,
    val brushExposure: Float = 0f,
    val brushSaturation: Float = 1f,
    val brushWarmth: Float = 0f,
    val healingX: Float = 0.5f,
    val healingY: Float = 0.5f,
    val healingRadius: Float = 0.08f,
    val healingStrength: Float = 0f,
    val brushStrokes: List<BrushStroke> = emptyList(),
    val healingStrokes: List<HealingStroke> = emptyList(),
    val lensBlurX: Float = 0.5f,
    val lensBlurY: Float = 0.5f,
    val lensBlurRadius: Float = 0.25f,
    val lensBlurStrength: Float = 0f,
    val lensBlurTransition: Float = 0.35f,
    val lensBlurAngle: Float = 0f,
    val lensBlurAspect: Float = 1.45f,
    val lensBlurShape: LensBlurShape = LensBlurShape.Radial,
    val overlayUri: String? = null,
    val overlayAlpha: Float = 0f,
    val overlayBlendMode: OverlayBlendMode = OverlayBlendMode.Normal,
    val text: String = "",
    val textX: Float = 0.5f,
    val textY: Float = 0.88f,
    val textSize: Float = 0.08f,
    val textOpacity: Float = 1f,
    val textRotation: Float = 0f,
    val textColor: TextColor = TextColor.White,
    val textStyle: TextStyle = TextStyle.Bold,
    val perspectiveHorizontal: Float = 0f,
    val perspectiveVertical: Float = 0f,
    val perspectiveRotate: Float = 0f,
    val perspectiveScale: Float = 0f,
    val headPoseHorizontal: Float = 0f,
    val headPoseVertical: Float = 0f,
    val headPoseTilt: Float = 0f,
    val rotation: Int = 0,
    val rotationFine: Float = 0f,
    val cropMode: CropMode = CropMode.Original,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
)

internal fun EditorState.withSyncedPrimarySelective(): EditorState {
    if (selectivePoints.isEmpty()) return this
    val points = selectivePoints.toMutableList()
    points[0] =
        SelectivePoint(
            selectiveX,
            selectiveY,
            selectiveRadius,
            selectiveExposure,
            selectiveContrast,
            selectiveSaturation,
            selectiveStructure,
        )
    return copy(selectivePoints = points)
}
