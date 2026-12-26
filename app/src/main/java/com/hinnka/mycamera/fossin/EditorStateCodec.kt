package com.hinnka.mycamera.fossin

import android.os.Bundle
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject

internal val editorStateSaver =
    Saver<EditorState, Bundle>(
        save = { state ->
            Bundle().apply {
                putString("style", state.style.name)
                putString("lutName", state.lutName)
                putString("lutId", state.lutId)
                putString("lutUri", state.lutUri)
                putFloat("intensity", state.intensity)
                putFloat("exposure", state.exposure)
                putFloat("contrast", state.contrast)
                putFloat("saturation", state.saturation)
                putFloat("ambiance", state.ambiance)
                putFloat("warmth", state.warmth)
                putFloat("tint", state.tint)
                putFloat("fade", state.fade)
                putFloat("vibrance", state.vibrance)
                putFloat("highlights", state.highlights)
                putFloat("shadows", state.shadows)
                putFloat("toneToe", state.toneToe)
                putFloat("toneShoulder", state.toneShoulder)
                putFloat("tonePivot", state.tonePivot)
                putFloat("detail", state.detail)
                putFloat("sharpening", state.sharpening)
                putFloat("tonalContrastShadows", state.tonalContrastShadows)
                putFloat("tonalContrastMidtones", state.tonalContrastMidtones)
                putFloat("tonalContrastHighlights", state.tonalContrastHighlights)
                putFloat("vignette", state.vignette)
                putFloat("vignetteX", state.vignetteX)
                putFloat("vignetteY", state.vignetteY)
                putFloat("vignetteRadius", state.vignetteRadius)
                putFloat("vignetteInner", state.vignetteInner)
                putFloat("grain", state.grain)
                putFloat("bloom", state.bloom)
                putFloat("flash", state.flash)
                putFloat("bleachBypass", state.bleachBypass)
                putFloat("softLight", state.softLight)
                putFloat("halation", state.halation)
                putFloat("chromaticAberration", state.chromaticAberration)
                putFloat("noise", state.noise)
                putFloat("lowRes", state.lowRes)
                putInt("gradingVersion", 2)
                putFloat("gradingShadowHue", state.gradingShadowHue)
                putFloat("gradingShadowAmount", state.gradingShadowAmount)
                putFloat("gradingShadowLuminance", state.gradingShadowLuminance)
                putFloat("gradingMidtoneHue", state.gradingMidtoneHue)
                putFloat("gradingMidtoneAmount", state.gradingMidtoneAmount)
                putFloat("gradingMidtoneLuminance", state.gradingMidtoneLuminance)
                putFloat("gradingHighlightHue", state.gradingHighlightHue)
                putFloat("gradingHighlightAmount", state.gradingHighlightAmount)
                putFloat("gradingHighlightLuminance", state.gradingHighlightLuminance)
                putFloat("gradingBlending", state.gradingBlending)
                putFloatArray(
                    "hsl",
                    HslChannel.values()
                        .flatMap { channel ->
                            val value = state.hsl[channel] ?: HslValue()
                            listOf(value.hue, value.chroma, value.lightness)
                        }
                        .toFloatArray(),
                )
                putString("colorHslChannel", state.colorHslChannel.name)
                putIntArray(
                    "curvePointCounts",
                    CurveChannel.entries
                        .map { channel ->
                            (state.curves[channel] ?: defaultCurvePoints).size
                        }
                        .toIntArray(),
                )
                putFloatArray(
                    "curves",
                    CurveChannel.values()
                        .flatMap { channel ->
                            (state.curves[channel] ?: defaultCurvePoints).flatMap { point -> listOf(point.x, point.y) }
                        }
                        .toFloatArray(),
                )
                putFloatArray("snapEffects", SnapEffect.values().map { state.snapEffects[it] ?: 0f }.toFloatArray())
                putFloat("portraitSpotlight", state.portraitSpotlight)
                putFloat("portraitSmoothing", state.portraitSmoothing)
                putFloat("portraitEyeClarity", state.portraitEyeClarity)
                putFloat("frameWidth", state.frameWidth)
                putString("frameStyle", state.frameStyle.name)
                putFloat("expandAmount", state.expandAmount)
                putString("expandStyle", state.expandStyle.name)
                putFloat("selectiveX", state.selectiveX)
                putFloat("selectiveY", state.selectiveY)
                putFloat("selectiveRadius", state.selectiveRadius)
                putFloat("selectiveExposure", state.selectiveExposure)
                putFloat("selectiveContrast", state.selectiveContrast)
                putFloat("selectiveSaturation", state.selectiveSaturation)
                putFloat("selectiveStructure", state.selectiveStructure)
                putString("selectivePoints", encodeSelectivePoints(state.selectivePoints))
                putFloat("brushX", state.brushX)
                putFloat("brushY", state.brushY)
                putFloat("brushRadius", state.brushRadius)
                putFloat("brushExposure", state.brushExposure)
                putFloat("brushSaturation", state.brushSaturation)
                putFloat("brushWarmth", state.brushWarmth)
                putFloat("healingX", state.healingX)
                putFloat("healingY", state.healingY)
                putFloat("healingRadius", state.healingRadius)
                putFloat("healingStrength", state.healingStrength)
                putString("brushStrokes", encodeBrushStrokes(state.brushStrokes))
                putString("healingStrokes", encodeHealingStrokes(state.healingStrokes))
                putFloat("lensBlurX", state.lensBlurX)
                putFloat("lensBlurY", state.lensBlurY)
                putFloat("lensBlurRadius", state.lensBlurRadius)
                putFloat("lensBlurStrength", state.lensBlurStrength)
                putFloat("lensBlurTransition", state.lensBlurTransition)
                putFloat("lensBlurAngle", state.lensBlurAngle)
                putFloat("lensBlurAspect", state.lensBlurAspect)
                putString("lensBlurShape", state.lensBlurShape.name)
                putString("overlayUri", state.overlayUri)
                putFloat("overlayAlpha", state.overlayAlpha)
                putString("overlayBlendMode", state.overlayBlendMode.name)
                putString("text", state.text)
                putFloat("textX", state.textX)
                putFloat("textY", state.textY)
                putFloat("textSize", state.textSize)
                putFloat("textOpacity", state.textOpacity)
                putFloat("textRotation", state.textRotation)
                putString("textColor", state.textColor.name)
                putString("textStyle", state.textStyle.name)
                putFloat("perspectiveHorizontal", state.perspectiveHorizontal)
                putFloat("perspectiveVertical", state.perspectiveVertical)
                putFloat("perspectiveRotate", state.perspectiveRotate)
                putFloat("perspectiveScale", state.perspectiveScale)
                putFloat("headPoseHorizontal", state.headPoseHorizontal)
                putFloat("headPoseVertical", state.headPoseVertical)
                putFloat("headPoseTilt", state.headPoseTilt)
                putInt("rotation", state.rotation)
                putFloat("rotationFine", state.rotationFine)
                putString("cropMode", state.cropMode.name)
                putFloat("cropLeft", state.cropLeft)
                putFloat("cropTop", state.cropTop)
                putFloat("cropRight", state.cropRight)
                putFloat("cropBottom", state.cropBottom)
            }
        },
        restore = { bundle ->
            if (!bundle.isValidEditorPayload()) return@Saver null
            val hslValues = bundle.getFloatArray("hsl") ?: FloatArray(HslChannel.values().size * 3)
            val hsl =
                HslChannel.values()
                    .mapIndexed { index, channel ->
                        channel to
                            HslValue(
                                hslValues.getOrElse(index * 3) { 0f },
                                hslValues.getOrElse(index * 3 + 1) { 0f },
                                hslValues.getOrElse(index * 3 + 2) { 0f },
                            )
                    }
                    .toMap()
            val curves = restoreCurves(bundle) ?: return@Saver null
            val snapEffectValues = bundle.getFloatArray("snapEffects") ?: FloatArray(SnapEffect.values().size)
            val snapEffects =
                SnapEffect.values()
                    .mapIndexed { index, effect ->
                        effect to snapEffectValues.getOrElse(index) { 0f }
                    }
                    .toMap()
            // Old projects multiplied each luminosity slider by its wheel saturation.
            // Migrate to the effective value exactly once so reopening keeps the same pixels.
            fun gradingLuminance(range: String): Float {
                val value = bundle.getFloat("grading${range}Luminance", 0f)
                if (bundle.getInt("gradingVersion", 1) >= 2 || value == 0f) return value
                val amount = bundle.getFloat("grading${range}Amount", 0f).coerceIn(0f, 1f)
                return if (amount == 0f) 0f else value.coerceIn(-1f, 1f) * amount
            }
            EditorState(
                    lutName = bundle.getString("lutName"),
                    lutId = bundle.getString("lutId"),
                    lutUri = bundle.getString("lutUri"),
                    style = enumOrDefault(bundle.getString("style"), StylePreset.None),
                    intensity = bundle.getFloat("intensity", 1f),
                    exposure = bundle.getFloat("exposure", 0f),
                    contrast = bundle.getFloat("contrast", 1f),
                    saturation = bundle.getFloat("saturation", 1f),
                    ambiance = bundle.getFloat("ambiance", 0f),
                    warmth = bundle.getFloat("warmth", 0f),
                    tint = bundle.getFloat("tint", 0f),
                    fade = bundle.getFloat("fade", 0f),
                    vibrance = bundle.getFloat("vibrance", 0f),
                    highlights = bundle.getFloat("highlights", 0f),
                    shadows = bundle.getFloat("shadows", 0f),
                    toneToe = bundle.getFloat("toneToe", 0f),
                    toneShoulder = bundle.getFloat("toneShoulder", 0f),
                    tonePivot = bundle.getFloat("tonePivot", 0f),
                    detail = bundle.getFloat("detail", 0f),
                    sharpening = bundle.getFloat("sharpening", 0f),
                    tonalContrastShadows = bundle.getFloat("tonalContrastShadows", 0f),
                    tonalContrastMidtones = bundle.getFloat("tonalContrastMidtones", 0f),
                    tonalContrastHighlights = bundle.getFloat("tonalContrastHighlights", 0f),
                    vignette = bundle.getFloat("vignette", 0f),
                    vignetteX = bundle.getFloat("vignetteX", 0.5f),
                    vignetteY = bundle.getFloat("vignetteY", 0.5f),
                    vignetteRadius = bundle.getFloat("vignetteRadius", 0.7f),
                    vignetteInner = bundle.getFloat("vignetteInner", 0f),
                    grain = bundle.getFloat("grain", 0f),
                    bloom = bundle.getFloat("bloom", 0f),
                    flash = bundle.getFloat("flash", 0f),
                    bleachBypass = bundle.getFloat("bleachBypass", 0f),
                    softLight = bundle.getFloat("softLight", 0f),
                    halation = bundle.getFloat("halation", 0f),
                    chromaticAberration = bundle.getFloat("chromaticAberration", 0f),
                    noise = bundle.getFloat("noise", 0f),
                    lowRes = bundle.getFloat("lowRes", 0f),
                    gradingShadowHue = bundle.getFloat("gradingShadowHue", 0f),
                    gradingShadowAmount = bundle.getFloat("gradingShadowAmount", 0f),
                    gradingShadowLuminance = gradingLuminance("Shadow"),
                    gradingMidtoneHue = bundle.getFloat("gradingMidtoneHue", 0f),
                    gradingMidtoneAmount = bundle.getFloat("gradingMidtoneAmount", 0f),
                    gradingMidtoneLuminance = gradingLuminance("Midtone"),
                    gradingHighlightHue = bundle.getFloat("gradingHighlightHue", 0f),
                    gradingHighlightAmount = bundle.getFloat("gradingHighlightAmount", 0f),
                    gradingHighlightLuminance = gradingLuminance("Highlight"),
                    gradingBlending = bundle.getFloat("gradingBlending", 0.5f),
                    hsl = hsl,
                    colorHslChannel = enumOrDefault(bundle.getString("colorHslChannel"), HslChannel.Red),
                    curves = curves,
                    snapEffects = snapEffects,
                    portraitSpotlight = bundle.getFloat("portraitSpotlight", 0f),
                    portraitSmoothing = bundle.getFloat("portraitSmoothing", 0f),
                    portraitEyeClarity = bundle.getFloat("portraitEyeClarity", 0f),
                    frameWidth = bundle.getFloat("frameWidth", 0f),
                    frameStyle = enumOrDefault(bundle.getString("frameStyle"), FrameStyle.White),
                    expandAmount = bundle.getFloat("expandAmount", 0f),
                    expandStyle = enumOrDefault(bundle.getString("expandStyle"), ExpandStyle.Stretch),
                    selectiveX = bundle.getFloat("selectiveX", 0.5f),
                    selectiveY = bundle.getFloat("selectiveY", 0.5f),
                    selectiveRadius = bundle.getFloat("selectiveRadius", 0.3f),
                    selectiveExposure = bundle.getFloat("selectiveExposure", 0f),
                    selectiveContrast = bundle.getFloat("selectiveContrast", 1f),
                    selectiveSaturation = bundle.getFloat("selectiveSaturation", 1f),
                    selectiveStructure = bundle.getFloat("selectiveStructure", 0f),
                    selectivePoints = decodeSelectivePoints(bundle.getString("selectivePoints")),
                    brushX = bundle.getFloat("brushX", 0.5f),
                    brushY = bundle.getFloat("brushY", 0.5f),
                    brushRadius = bundle.getFloat("brushRadius", 0.25f),
                    brushExposure = bundle.getFloat("brushExposure", 0f),
                    brushSaturation = bundle.getFloat("brushSaturation", 1f),
                    brushWarmth = bundle.getFloat("brushWarmth", 0f),
                    healingX = bundle.getFloat("healingX", 0.5f),
                    healingY = bundle.getFloat("healingY", 0.5f),
                    healingRadius = bundle.getFloat("healingRadius", 0.08f),
                    healingStrength = bundle.getFloat("healingStrength", 0f),
                    brushStrokes = decodeBrushStrokes(bundle.getString("brushStrokes")),
                    healingStrokes = decodeHealingStrokes(bundle.getString("healingStrokes")),
                    lensBlurX = bundle.getFloat("lensBlurX", 0.5f),
                    lensBlurY = bundle.getFloat("lensBlurY", 0.5f),
                    lensBlurRadius = bundle.getFloat("lensBlurRadius", 0.25f),
                    lensBlurStrength = bundle.getFloat("lensBlurStrength", 0f),
                    lensBlurTransition = bundle.getFloat("lensBlurTransition", 0.35f),
                    lensBlurAngle = bundle.getFloat("lensBlurAngle", 0f),
                    lensBlurAspect = bundle.getFloat("lensBlurAspect", 1.45f),
                    lensBlurShape = enumOrDefault(bundle.getString("lensBlurShape"), LensBlurShape.Radial),
                    overlayUri = bundle.getString("overlayUri"),
                    overlayAlpha = bundle.getFloat("overlayAlpha", 0f),
                    overlayBlendMode = enumOrDefault(bundle.getString("overlayBlendMode"), OverlayBlendMode.Normal),
                    text = bundle.getString("text").orEmpty(),
                    textX = bundle.getFloat("textX", 0.5f),
                    textY = bundle.getFloat("textY", 0.88f),
                    textSize = bundle.getFloat("textSize", 0.08f),
                    textOpacity = bundle.getFloat("textOpacity", 1f),
                    textRotation = bundle.getFloat("textRotation", 0f),
                    textColor = enumOrDefault(bundle.getString("textColor"), TextColor.White),
                    textStyle = enumOrDefault(bundle.getString("textStyle"), TextStyle.Bold),
                    perspectiveHorizontal = bundle.getFloat("perspectiveHorizontal", 0f),
                    perspectiveVertical = bundle.getFloat("perspectiveVertical", 0f),
                    perspectiveRotate = bundle.getFloat("perspectiveRotate", 0f),
                    perspectiveScale = bundle.getFloat("perspectiveScale", 0f),
                    headPoseHorizontal = bundle.getFloat("headPoseHorizontal", 0f),
                    headPoseVertical = bundle.getFloat("headPoseVertical", 0f),
                    headPoseTilt = bundle.getFloat("headPoseTilt", 0f),
                    rotation = bundle.getInt("rotation", 0),
                    rotationFine = bundle.getFloat("rotationFine", 0f),
                    cropMode = enumOrDefault(bundle.getString("cropMode"), CropMode.Original),
                    cropLeft = bundle.getFloat("cropLeft", 0f),
                    cropTop = bundle.getFloat("cropTop", 0f),
                    cropRight = bundle.getFloat("cropRight", 1f),
                    cropBottom = bundle.getFloat("cropBottom", 1f),
                )
                .takeIf {
                    it.cropLeft in 0f..1f &&
                        it.cropRight in 0f..1f &&
                        it.cropLeft < it.cropRight &&
                        it.cropTop in 0f..1f &&
                        it.cropBottom in 0f..1f &&
                        it.cropTop < it.cropBottom &&
                        it.text.length <= 8192 &&
                        it.brushStrokes.size == bundle.getString("brushStrokes").recordCount() &&
                        it.healingStrokes.size == bundle.getString("healingStrokes").recordCount() &&
                        it.selectivePoints.size == bundle.getString("selectivePoints").recordCount()
                }
        },
    )

/**
 * Older projects only stored flattened pairs. An x coordinate reset marks the start of the next channel, so we can also
 * recover curves with extra control points saved by those builds.
 */
private fun restoreCurves(bundle: Bundle): Map<CurveChannel, List<CurvePoint>>? {
    val values = bundle.getFloatArray("curves") ?: return defaultCurves
    val channels = CurveChannel.entries
    if (values.size % 2 != 0 || values.size > channels.size * 512 || values.any { it !in 0f..1f }) return null
    val counts =
        bundle.getIntArray("curvePointCounts")
            ?: run {
                val starts = (0 until values.size step 2).filter { it == 0 || values[it] < values[it - 2] }
                (starts + values.size).zipWithNext { a, b -> (b - a) / 2 }.toIntArray()
            }
    if (counts.size != channels.size || counts.any { it !in 2..256 } || counts.sum() * 2 != values.size) return null
    var offset = 0
    return channels.associateWith { channel ->
        List(counts[channel.ordinal]) { CurvePoint(values[offset++], values[offset++]) }
            .also { if (it.zipWithNext().any { (a, b) -> a.x >= b.x }) return null }
    }
}

internal object FossinProjectSaverScope : SaverScope {
    override fun canBeSaved(value: Any): Boolean = true
}

private inline fun <reified T : Enum<T>> enumOrDefault(value: String?, default: T): T =
    value?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default

private fun String?.recordCount(): Int = if (isNullOrEmpty()) 0 else count { it == '|' } + 1

private val defaultPayload by lazy {
    requireNotNull(with(editorStateSaver) { FossinProjectSaverScope.save(EditorState()) })
}

// Editor state contains only scalar strings, numbers and primitive arrays. Check every
// incoming field before passing positions or numeric ranges to the UI and renderer.
@Suppress("DEPRECATION") // Bundle.get is needed to verify the heterogeneous field types.
private fun Bundle.isValidEditorPayload(): Boolean {
    if (size() > 256) return false
    return keySet().all { key ->
        val value = get(key)
        val expected = defaultPayload.get(key)
        when (value) {
            null -> expected == null || expected is String
            is String -> expected == null || expected is String
            is Int -> expected is Int && value in -360..360
            is Float -> expected is Float && value in -360f..360f
            is FloatArray -> expected is FloatArray && value.size <= 2560 && value.all { it in -360f..360f }
            is IntArray -> expected is IntArray && value.size <= CurveChannel.entries.size
            else -> false
        }
    }
}

/**
 * The schema already restores missing fields with the original defaults. Store only changed fields so a single contrast
 * slider does not write every curve, HSL channel and brush setting. Keep style as a marker and always pair modified curves
 * with their channel lengths.
 */
@Suppress("DEPRECATION") // Compare fields by their actual Bundle type, including primitive arrays.
private fun Bundle.compactEditorPayload(): Bundle {
    val result = Bundle(this)
    val changedCurves = !getFloatArray("curves").contentEquals(defaultPayload.getFloatArray("curves"))
    for (key in keySet()) {
        if (key == "style" || key == "gradingVersion" || key == "curvePointCounts" && changedCurves) continue
        val expected = defaultPayload.get(key)
        val equal =
            when (val value = get(key)) {
                is FloatArray -> expected is FloatArray && value.contentEquals(expected)
                is IntArray -> expected is IntArray && value.contentEquals(expected)
                else -> value == expected
            }
        if (equal) result.remove(key)
    }
    return result
}

/** Schema 6 stores typed values as JSON. Android's Parcel wire format changes between OS versions. */
@Suppress("DEPRECATION") // The default bundle is also the field type table for the portable schema.
internal fun encodeBundle(bundle: Bundle): JsonObject {
    val compact = bundle.compactEditorPayload()
    return JsonObject().apply {
        for (key in compact.keySet().sorted()) {
            when (val value = compact.get(key)) {
                null -> Unit // All nullable fields default to null.
                is String -> addProperty(key, value)
                is Int -> addProperty(key, value)
                is Float -> addProperty(key, value)
                is FloatArray -> add(key, JsonArray().apply { value.forEach { add(it) } })
                is IntArray -> add(key, JsonArray().apply { value.forEach { add(it) } })
                else -> error("Unsupported editor field $key")
            }
        }
    }
}

private fun JsonElement.numberText(): String = asJsonPrimitive.also { require(it.isNumber) }.asString

@Suppress("DEPRECATION")
internal fun decodeBundle(payload: JsonElement): Bundle? = runCatching {
    if (payload.isJsonPrimitive && payload.asJsonPrimitive.isString) {
        return@runCatching LegacyEditorState.read(payload.asString)
    }
    val fields = payload.asJsonObject
    require(fields.size() in 1..256 && fields.has("style"))
    Bundle().apply {
        for ((key, value) in fields.entrySet()) {
            require(defaultPayload.containsKey(key)) { "Unknown editor field $key" }
            when (defaultPayload.get(key)) {
                is String,
                null -> {
                    require(value.asJsonPrimitive.isString)
                    putString(key, value.asString)
                }
                is Int -> putInt(key, value.numberText().toInt())
                is Float -> putFloat(key, value.numberText().toFloat())
                is IntArray -> {
                    val items = value.asJsonArray
                    require(items.size() == CurveChannel.entries.size)
                    putIntArray(key, IntArray(items.size()) { items[it].numberText().toInt() })
                }
                is FloatArray -> {
                    val items = value.asJsonArray
                    val length = items.size()
                    require(
                        when (key) {
                            "hsl" -> length == HslChannel.entries.size * 3
                            "snapEffects" -> length == SnapEffect.entries.size
                            "curves" -> length in 4..2560 && fields.has("curvePointCounts")
                            else -> false
                        }
                    )
                    putFloatArray(key, FloatArray(length) { items[it].numberText().toFloat() })
                }
                else -> error("Unsupported editor field $key")
            }
        }
    }
}
    .getOrNull()

internal fun encodeBrushStrokes(strokes: List<BrushStroke>): String =
    strokes.joinToString("|") { stroke ->
        listOf(
                stroke.radius,
                stroke.exposure,
                stroke.saturation,
                stroke.warmth,
                stroke.points.joinToString(",") { "${it.x}:${it.y}" },
            )
            .joinToString(";")
    }

private fun String.coordinatePoints(): List<NormalizedPoint>? {
    if (isEmpty()) return null
    return splitToSequence(',')
        .map { sample ->
            val parts = sample.split(':', limit = 3)
            val x = parts.getOrNull(0)?.toFloatOrNull()
            val y = parts.getOrNull(1)?.toFloatOrNull()
            if (parts.size == 2 && x != null && x in 0f..1f && y != null && y in 0f..1f) NormalizedPoint(x, y) else null
        }
        .toList()
        .let { points ->
            if (points.any { it == null }) null else points.requireNoNulls()
        }
}

internal fun decodeBrushStrokes(value: String?): List<BrushStroke> =
    value
        .orEmpty()
        .splitToSequence('|')
        .mapNotNull { encoded ->
            val parts = encoded.split(';', limit = 5)
            if (parts.size != 5) return@mapNotNull null
            val radius = parts[0].toFloatOrNull()?.takeIf { it in 0f..1f } ?: return@mapNotNull null
            val exposure = parts[1].toFloatOrNull()?.takeIf { it in -4f..4f } ?: return@mapNotNull null
            val saturation = parts[2].toFloatOrNull()?.takeIf { it in 0f..2f } ?: return@mapNotNull null
            val warmth = parts[3].toFloatOrNull()?.takeIf { it in -1f..1f } ?: return@mapNotNull null
            BrushStroke(parts[4].coordinatePoints() ?: return@mapNotNull null, radius, exposure, saturation, warmth)
        }
        .toList()

internal fun encodeHealingStrokes(strokes: List<HealingStroke>): String =
    strokes.joinToString("|") { stroke ->
        listOf(
                stroke.radius,
                stroke.strength,
                stroke.points.joinToString(",") { "${it.x}:${it.y}" },
            )
            .joinToString(";")
    }

internal fun decodeHealingStrokes(value: String?): List<HealingStroke> =
    value
        .orEmpty()
        .splitToSequence('|')
        .mapNotNull { encoded ->
            val parts = encoded.split(';', limit = 3)
            if (parts.size != 3) return@mapNotNull null
            val radius = parts[0].toFloatOrNull()?.takeIf { it in 0f..1f } ?: return@mapNotNull null
            val strength = parts[1].toFloatOrNull()?.takeIf { it in 0f..1f } ?: return@mapNotNull null
            HealingStroke(parts[2].coordinatePoints() ?: return@mapNotNull null, radius, strength)
        }
        .toList()

internal fun encodeSelectivePoints(points: List<SelectivePoint>): String =
    points.joinToString("|") { point ->
        listOf(point.x, point.y, point.radius, point.exposure, point.contrast, point.saturation, point.structure)
            .joinToString(":")
    }

internal fun decodeSelectivePoints(value: String?): List<SelectivePoint> =
    value.orEmpty().split('|').mapNotNull { encoded ->
        if (encoded.isBlank()) return@mapNotNull null
        val values = encoded.split(':').mapNotNull(String::toFloatOrNull)
        if (values.size != 7 || values.any { !it.isFinite() }) return@mapNotNull null
        SelectivePoint(
            values[0].coerceIn(0f, 1f),
            values[1].coerceIn(0f, 1f),
            values[2].coerceIn(0.01f, 1f),
            values[3],
            values[4].coerceIn(0f, 2f),
            values[5].coerceIn(0f, 2f),
            values[6].coerceIn(-1f, 1f),
        )
    }
