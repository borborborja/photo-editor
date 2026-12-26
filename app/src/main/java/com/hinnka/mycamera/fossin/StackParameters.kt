package com.hinnka.mycamera.fossin

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.hinnka.mycamera.R
import kotlin.math.roundToInt

internal enum class SnapseedParameterDirection {
    Previous,
    Next,
}

/** Pure gesture math kept separate from Compose so the touch behaviour stays testable. */
internal fun snapseedParameterIndex(
    currentIndex: Int,
    parameterCount: Int,
    direction: SnapseedParameterDirection,
): Int {
    if (parameterCount <= 0) return 0
    val current = currentIndex.coerceIn(0, parameterCount - 1)
    return when (direction) {
        SnapseedParameterDirection.Previous -> (current - 1).coerceAtLeast(0)
        SnapseedParameterDirection.Next -> (current + 1).coerceAtMost(parameterCount - 1)
    }
}

/** Maps a continuous vertical drag to an item in the visible parameter list. */
internal fun snapseedParameterIndexForDrag(
    startIndex: Int,
    parameterCount: Int,
    verticalDistancePx: Float,
    stepDistancePx: Float,
): Int {
    if (parameterCount <= 0) return 0
    val steps = (verticalDistancePx / stepDistancePx.coerceAtLeast(1f)).roundToInt()
    return (startIndex - steps).coerceIn(0, parameterCount - 1)
}

internal fun snapseedAdjustedValue(
    startValue: Float,
    range: ClosedFloatingPointRange<Float>,
    horizontalDistancePx: Float,
    fullRangeDistancePx: Float,
): Float {
    val safeDistance = fullRangeDistancePx.coerceAtLeast(1f)
    val rangeSize = range.endInclusive - range.start
    return (startValue + horizontalDistancePx / safeDistance * rangeSize).coerceIn(range.start, range.endInclusive)
}

internal fun snapseedValuePercent(value: Float, range: ClosedFloatingPointRange<Float>): Int {
    val rangeSize = (range.endInclusive - range.start).coerceAtLeast(0.0001f)
    return (((value - range.start) / rangeSize) * 100f).roundToInt().coerceIn(0, 100)
}

internal enum class SnapseedGesturePhase {
    Pending,
    Selecting,
    Adjusting,
}

/** Chooses the first gesture phase once the user has moved past touch slop. */
internal fun snapseedInitialGesturePhase(
    horizontalDistancePx: Float,
    verticalDistancePx: Float,
    touchSlopPx: Float,
): SnapseedGesturePhase {
    if (maxOf(kotlin.math.abs(horizontalDistancePx), kotlin.math.abs(verticalDistancePx)) < touchSlopPx) {
        return SnapseedGesturePhase.Pending
    }
    return if (kotlin.math.abs(verticalDistancePx) > kotlin.math.abs(horizontalDistancePx)) {
        SnapseedGesturePhase.Selecting
    } else {
        SnapseedGesturePhase.Adjusting
    }
}

/** Detects an intentional turn from a vertical parameter browse into horizontal adjustment. */
internal fun snapseedShouldBeginHorizontalAdjustment(
    horizontalSinceSelectionPx: Float,
    latestHorizontalDeltaPx: Float,
    latestVerticalDeltaPx: Float,
    turnSlopPx: Float,
): Boolean =
    kotlin.math.abs(horizontalSinceSelectionPx) >= turnSlopPx &&
        kotlin.math.abs(latestHorizontalDeltaPx) > kotlin.math.abs(latestVerticalDeltaPx)

internal data class EditorParameter<T>(
    val key: String,
    @param:StringRes val labelRes: Int,
    val value: Float,
    val range: ClosedFloatingPointRange<Float>,
    val update: (T, Float) -> T,
) {
    fun step(direction: Int): Float =
        (value + direction * (range.endInclusive - range.start) / 100f).coerceIn(range.start, range.endInclusive)
}

internal typealias StackGestureParameter = EditorParameter<EditorState>

internal typealias RawGestureParameter = EditorParameter<RawDevelopState>

internal fun rawDevelopParameters(state: RawDevelopState): List<RawGestureParameter> {
    fun parameter(
        key: String,
        @StringRes labelRes: Int,
        value: Float,
        range: ClosedFloatingPointRange<Float>,
        update: (RawDevelopState, Float) -> RawDevelopState,
    ) = RawGestureParameter(key, labelRes, value, range, update)
    return listOf(
        parameter("raw-temperature", R.string.fossin_temperature, state.temperature, -1f..1f) { raw, value ->
            raw.copy(whiteBalanceMode = RawWhiteBalanceMode.Manual, temperature = value)
        },
        parameter("raw-tint", R.string.fossin_tint, state.tint, -1f..1f) { raw, value ->
            raw.copy(whiteBalanceMode = RawWhiteBalanceMode.Manual, tint = value)
        },
        parameter("raw-exposure", R.string.recipe_param_exposure, state.exposure, -4f..4f) { raw, value ->
            raw.copy(exposure = value)
        },
        parameter("raw-highlights", R.string.fossin_highlights, state.highlights, -1f..1f) { raw, value ->
            raw.copy(highlights = value)
        },
        parameter("raw-shadows", R.string.fossin_tonal_shadows, state.shadows, -1f..1f) { raw, value ->
            raw.copy(shadows = value)
        },
        parameter("raw-black", R.string.fossin_raw_black_point, state.blackPoint, -1f..1f) { raw, value ->
            raw.copy(blackPoint = value)
        },
        parameter("raw-white", R.string.fossin_raw_white_point, state.whitePoint, -1f..1f) { raw, value ->
            raw.copy(whitePoint = value)
        },
        parameter("raw-denoise", R.string.fossin_raw_denoise, state.denoise, 0f..1f) { raw, value ->
            raw.copy(denoise = value)
        },
        parameter("raw-sharpen", R.string.fossin_sharpening, state.sharpening, 0f..1f) { raw, value ->
            raw.copy(sharpening = value)
        },
    )
}

internal fun stackParameters(tool: StackTool, state: EditorState): List<StackGestureParameter> {
    fun parameter(
        key: String,
        @StringRes labelRes: Int,
        value: Float,
        range: ClosedFloatingPointRange<Float>,
        update: (EditorState, Float) -> EditorState,
    ) = StackGestureParameter(key, labelRes, value, range, update)
    fun effect(effect: SnapEffect, key: String, @StringRes labelRes: Int) =
        parameter(
            key,
            labelRes,
            state.snapEffects[effect] ?: 0f,
            0f..1f,
        ) { editor, value ->
            editor.copy(snapEffects = editor.snapEffects + (effect to value))
        }

    return when (tool) {
        StackTool.Looks ->
            listOf(
                parameter("look-strength", R.string.fossin_strength, state.intensity, 0f..1f) { editor, value ->
                    editor.copy(intensity = value)
                }
            )
        StackTool.RawDevelop -> emptyList()
        StackTool.Tune ->
            listOf(
                parameter("brightness", R.string.fossin_brightness, state.exposure, -2f..2f) { editor, value ->
                    editor.copy(exposure = value)
                },
                parameter("contrast", R.string.fossin_contrast, state.contrast, 0.5f..1.5f) { editor, value ->
                    editor.copy(contrast = value)
                },
                parameter("saturation", R.string.fossin_saturation, state.saturation, 0f..2f) { editor, value ->
                    editor.copy(saturation = value)
                },
                parameter("ambiance", R.string.fossin_ambiance, state.ambiance, -1f..1f) { editor, value ->
                    editor.copy(ambiance = value)
                },
                parameter("highlights", R.string.fossin_highlights, state.highlights, -1f..1f) { editor, value ->
                    editor.copy(highlights = value)
                },
                parameter("shadows", R.string.fossin_tonal_shadows, state.shadows, -1f..1f) { editor, value ->
                    editor.copy(shadows = value)
                },
                parameter("warmth", R.string.fossin_warmth, state.warmth, -1f..1f) { editor, value ->
                    editor.copy(warmth = value)
                },
            )
        StackTool.Details ->
            listOf(
                parameter("structure", R.string.fossin_structure, state.detail, -1f..1f) { editor, value ->
                    editor.copy(detail = value)
                },
                parameter("sharpen", R.string.fossin_sharpening, state.sharpening, 0f..1f) { editor, value ->
                    editor.copy(sharpening = value.coerceIn(0f, 1f))
                },
            )
        StackTool.Dehaze ->
            listOf(
                parameter("dehaze", R.string.fossin_dehaze, state.tonePivot, -1f..1f) { editor, value ->
                    editor.copy(tonePivot = value, detail = value * 0.35f)
                }
            )
        StackTool.TonalContrast ->
            listOf(
                parameter("high", R.string.fossin_tonal_highlights, state.tonalContrastHighlights, -1f..1f) { editor, value
                    ->
                    editor.copy(tonalContrastHighlights = value)
                },
                parameter("mid", R.string.fossin_tonal_midtones, state.tonalContrastMidtones, -1f..1f) { editor, value ->
                    editor.copy(tonalContrastMidtones = value)
                },
                parameter("low", R.string.fossin_tonal_shadows, state.tonalContrastShadows, -1f..1f) { editor, value ->
                    editor.copy(tonalContrastShadows = value)
                },
                parameter("protect-high", R.string.fossin_protect_highlights, state.toneShoulder, -1f..1f) { editor, value
                    ->
                    editor.copy(toneShoulder = value)
                },
                parameter("protect-low", R.string.fossin_protect_shadows, state.toneToe, -1f..1f) { editor, value ->
                    editor.copy(toneToe = value)
                },
            )
        StackTool.Curves ->
            listOf(
                parameter("curve-shadow", R.string.fossin_tonal_shadows, state.toneToe, -1f..1f) { editor, value ->
                    editor.copy(toneToe = value)
                },
                parameter("curve-high", R.string.fossin_tonal_highlights, state.toneShoulder, -1f..1f) { editor, value ->
                    editor.copy(toneShoulder = value)
                },
            )
        StackTool.WhiteBalance ->
            listOf(
                parameter("temperature", R.string.fossin_temperature, state.warmth, -1f..1f) { editor, value ->
                    editor.copy(warmth = value)
                },
                parameter("tint", R.string.fossin_tint, state.tint, -1f..1f) { editor, value -> editor.copy(tint = value) },
            )
        StackTool.Color -> {
            val channel = state.colorHslChannel
            val hsl = state.hsl[channel] ?: HslValue()
            fun updateHsl(editor: EditorState, transform: (HslValue) -> HslValue): EditorState {
                val current = editor.hsl[editor.colorHslChannel] ?: HslValue()
                return editor.copy(hsl = editor.hsl + (editor.colorHslChannel to transform(current)))
            }
            listOf(
                parameter("vibrance", R.string.fossin_vibrance, state.vibrance, -1f..1f) { editor, value ->
                    editor.copy(vibrance = value)
                },
                parameter("fade", R.string.fossin_fade, state.fade, 0f..1f) { editor, value -> editor.copy(fade = value) },
                parameter("saturation", R.string.fossin_saturation, state.saturation, 0f..2f) { editor, value ->
                    editor.copy(saturation = value)
                },
                parameter("hsl-hue", R.string.fossin_hue, hsl.hue, -1f..1f) { editor, value ->
                    updateHsl(editor) { it.copy(hue = value) }
                },
                parameter("hsl-chroma", R.string.fossin_chroma, hsl.chroma, -1f..1f) { editor, value ->
                    updateHsl(editor) { it.copy(chroma = value) }
                },
                parameter("hsl-lightness", R.string.fossin_lightness, hsl.lightness, -1f..1f) { editor, value ->
                    updateHsl(editor) { it.copy(lightness = value) }
                },
            )
        }
        StackTool.ColorGrading ->
            listOf(
                parameter("shadows", R.string.fossin_grading_shadows, state.gradingShadowLuminance, -1f..1f) { editor, value
                    ->
                    editor.copy(gradingShadowLuminance = value)
                },
                parameter("midtones", R.string.fossin_grading_midtones, state.gradingMidtoneLuminance, -1f..1f) {
                    editor,
                    value ->
                    editor.copy(gradingMidtoneLuminance = value)
                },
                parameter("highlights", R.string.fossin_grading_highlights, state.gradingHighlightLuminance, -1f..1f) {
                    editor,
                    value ->
                    editor.copy(gradingHighlightLuminance = value)
                },
                parameter("blend", R.string.fossin_grading_blending, state.gradingBlending, 0f..1f) { editor, value ->
                    editor.copy(gradingBlending = value)
                },
            )
        StackTool.LensBlur ->
            listOfNotNull(
                parameter("blur", R.string.fossin_blur_strength, state.lensBlurStrength, 0f..1f) { editor, value ->
                    editor.copy(lensBlurStrength = value)
                },
                parameter("transition", R.string.fossin_transition, state.lensBlurTransition, 0.02f..1f) { editor, value ->
                    editor.copy(lensBlurTransition = value)
                },
                parameter("size", R.string.fossin_radius, state.lensBlurRadius, 0.05f..1f) { editor, value ->
                    editor.copy(lensBlurRadius = value)
                },
                if (state.lensBlurShape == LensBlurShape.Radial) null
                else
                    parameter("angle", R.string.fossin_angle, state.lensBlurAngle, -1f..1f) { editor, value ->
                        editor.copy(lensBlurAngle = value)
                    },
                if (state.lensBlurShape != LensBlurShape.Elliptical) null
                else
                    parameter("aspect", R.string.aspect_ratio, state.lensBlurAspect, 0.45f..2.4f) { editor, value ->
                        editor.copy(lensBlurAspect = value)
                    },
            )
        StackTool.Vignette ->
            listOf(
                parameter("outer", R.string.fossin_outer_brightness, state.vignette, -1f..1f) { editor, value ->
                    editor.copy(vignette = value)
                },
                parameter("inner", R.string.fossin_inner_brightness, state.vignetteInner, -1f..1f) { editor, value ->
                    editor.copy(vignetteInner = value)
                },
                parameter("radius", R.string.fossin_radius, state.vignetteRadius, 0.05f..1.5f) { editor, value ->
                    editor.copy(vignetteRadius = value)
                },
            )
        StackTool.Selective ->
            listOf(
                parameter("brightness", R.string.fossin_brightness, state.selectiveExposure, -2f..2f) { editor, value ->
                    editor.copy(selectiveExposure = value)
                },
                parameter("contrast", R.string.fossin_contrast, state.selectiveContrast, 0f..2f) { editor, value ->
                    editor.copy(selectiveContrast = value)
                },
                parameter("saturation", R.string.fossin_saturation, state.selectiveSaturation, 0f..2f) { editor, value ->
                    editor.copy(selectiveSaturation = value)
                },
                parameter("radius", R.string.fossin_radius, state.selectiveRadius, 0.02f..1f) { editor, value ->
                    editor.copy(selectiveRadius = value)
                },
                parameter("structure", R.string.fossin_structure, state.selectiveStructure, -1f..1f) { editor, value ->
                    editor.copy(selectiveStructure = value)
                },
            )
        StackTool.Brush ->
            listOf(
                parameter("brightness", R.string.fossin_brightness, state.brushExposure, -2f..2f) { editor, value ->
                    editor.copy(brushExposure = value)
                },
                parameter("saturation", R.string.fossin_saturation, state.brushSaturation, 0f..2f) { editor, value ->
                    editor.copy(brushSaturation = value)
                },
                parameter("warmth", R.string.fossin_warmth, state.brushWarmth, -1f..1f) { editor, value ->
                    editor.copy(brushWarmth = value)
                },
                parameter("radius", R.string.fossin_radius, state.brushRadius, 0.01f..0.35f) { editor, value ->
                    editor.copy(brushRadius = value)
                },
            )
        StackTool.Healing ->
            listOf(
                parameter("radius", R.string.fossin_radius, state.healingRadius, 0.01f..0.3f) { editor, value ->
                    editor.copy(healingRadius = value)
                },
                parameter("strength", R.string.fossin_strength, state.healingStrength, 0f..1f) { editor, value ->
                    editor.copy(healingStrength = value)
                },
            )
        StackTool.Perspective ->
            listOf(
                parameter("horizontal", R.string.fossin_horizontal, state.perspectiveHorizontal, -1f..1f) { editor, value ->
                    editor.copy(perspectiveHorizontal = value)
                },
                parameter("vertical", R.string.fossin_vertical, state.perspectiveVertical, -1f..1f) { editor, value ->
                    editor.copy(perspectiveVertical = value)
                },
                parameter("rotate", R.string.fossin_rotate, state.perspectiveRotate, -1f..1f) { editor, value ->
                    editor.copy(perspectiveRotate = value)
                },
                parameter("scale", R.string.fossin_scale, state.perspectiveScale, -1f..1f) { editor, value ->
                    editor.copy(perspectiveScale = value)
                },
            )
        StackTool.Crop ->
            listOf(
                parameter("straighten", R.string.fossin_straighten, state.rotationFine, -1f..1f) { editor, value ->
                    editor.copy(rotationFine = value)
                }
            )
        StackTool.Expand ->
            listOf(
                parameter("size", R.string.fossin_expand_amount, state.expandAmount, 0f..1f) { editor, value ->
                    editor.copy(expandAmount = value)
                }
            )
        StackTool.HeadPose ->
            listOf(
                parameter("horizontal", R.string.fossin_horizontal, state.headPoseHorizontal, -1f..1f) { editor, value ->
                    editor.copy(headPoseHorizontal = value)
                },
                parameter("vertical", R.string.fossin_vertical, state.headPoseVertical, -1f..1f) { editor, value ->
                    editor.copy(headPoseVertical = value)
                },
                parameter("tilt", R.string.fossin_tilt, state.headPoseTilt, -1f..1f) { editor, value ->
                    editor.copy(headPoseTilt = value)
                },
            )
        StackTool.Grain ->
            listOf(
                parameter("grain", R.string.recipe_param_film_grain, state.grain, 0f..1f) { editor, value ->
                    editor.copy(grain = value)
                }
            )
        StackTool.Bloom ->
            listOf(
                parameter("bloom", R.string.recipe_param_bloom, state.bloom, 0f..1f) { editor, value ->
                    editor.copy(bloom = value)
                }
            )
        StackTool.Hdr -> listOf(effect(SnapEffect.HdrScape, "hdr", R.string.fossin_hdr_intensity))
        StackTool.ChromaticAberration ->
            listOf(
                parameter("aberration", R.string.fossin_chromatic_aberration, state.chromaticAberration, 0f..1f) {
                    editor,
                    value ->
                    editor.copy(chromaticAberration = value)
                }
            )
        StackTool.Halation ->
            listOf(
                parameter("halation", R.string.fossin_halation, state.halation, 0f..1f) { editor, value ->
                    editor.copy(halation = value)
                }
            )
        StackTool.Vintage -> listOf(effect(SnapEffect.Vintage, "vintage", R.string.fossin_strength))
        StackTool.BlackWhite -> listOf(effect(SnapEffect.BlackWhite, "bw", R.string.fossin_strength))
        StackTool.Drama -> listOf(effect(SnapEffect.Drama, "drama", R.string.fossin_strength))
        StackTool.Noir -> listOf(effect(SnapEffect.Noir, "noir", R.string.fossin_strength))
        StackTool.Grunge -> listOf(effect(SnapEffect.Grunge, "grunge", R.string.fossin_strength))
        StackTool.DoubleExposure ->
            listOf(
                parameter("opacity", R.string.fossin_opacity, state.overlayAlpha, 0f..1f) { editor, value ->
                    editor.copy(overlayAlpha = value)
                }
            )
        StackTool.Frame ->
            listOf(
                parameter("width", R.string.fossin_frame_width, state.frameWidth, 0f..1f) { editor, value ->
                    editor.copy(frameWidth = value)
                }
            )
        StackTool.Text ->
            listOf(
                parameter("size", R.string.fossin_text_size, state.textSize, 0.03f..0.2f) { editor, value ->
                    editor.copy(textSize = value)
                },
                parameter("opacity", R.string.fossin_opacity, state.textOpacity, 0f..1f) { editor, value ->
                    editor.copy(textOpacity = value)
                },
                parameter("text-rotation", R.string.fossin_rotate, state.textRotation, -1f..1f) { editor, value ->
                    editor.copy(textRotation = value)
                },
            )
    }
}
