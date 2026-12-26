package com.hinnka.mycamera.fossin

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Local CPU effects read at most 64K pixels per strip, including in native-resolution exports. When an effect needs a
 * blurred reference, use the destination itself as its initial buffer. Each strip is read before it is overwritten. A
 * cancelled gesture releases its private output.
 */
private suspend inline fun mapPixels(
    source: Bitmap,
    blurFactor: Int = 0,
    transform: (x: Int, y: Int, color: Int, blurred: Int) -> Int,
): Bitmap {
    val width = source.width
    val height = source.height
    val rows = minOf(height, (64 * 1024 / width).coerceAtLeast(1))
    val colors = IntArray(width * rows)
    val blur = if (blurFactor > 1) IntArray(colors.size) else null
    val context = currentCoroutineContext()
    context.ensureActive()
    val result = createBitmap(width, height)
    try {
        if (blur != null) {
            val small =
                source.scale(
                    (width / blurFactor).coerceAtLeast(1),
                    (height / blurFactor).coerceAtLeast(1),
                    true,
                )
            try {
                Canvas(result).drawBitmap(small, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
            } finally {
                if (small !== source) small.recycle()
            }
        }
        for (start in 0 until height step rows) {
            context.ensureActive()
            val count = minOf(rows, height - start)
            source.getPixels(colors, 0, width, 0, start, width, count)
            if (blur != null) result.getPixels(blur, 0, width, 0, start, width, count)
            var index = 0
            for (y in start until start + count) {
                for (x in 0 until width) {
                    colors[index] = transform(x, y, colors[index], blur?.get(index) ?: colors[index])
                    index++
                }
            }
            result.setPixels(colors, 0, width, 0, start, width, count)
        }
        return result
    } catch (failure: Throwable) {
        result.recycle()
        throw failure
    }
}

private fun Float.channel() = roundToInt().coerceIn(0, 255)

private fun luminance(color: Int) = Color.red(color) * 0.2126f + Color.green(color) * 0.7152f + Color.blue(color) * 0.0722f

private fun scaledColor(color: Int, scale: Float, add: Float = 0f) =
    Color.argb(
        Color.alpha(color),
        (Color.red(color) * scale + add).channel(),
        (Color.green(color) * scale + add).channel(),
        (Color.blue(color) * scale + add).channel(),
    )

private fun mixBlur(color: Int, blur: Int, weight: Float, lift: Float = 1f): Int {
    val baseScale = (1f - weight) * lift
    val blurScale = weight * lift
    return Color.argb(
        Color.alpha(color),
        (Color.red(color) * baseScale + Color.red(blur) * blurScale).channel(),
        (Color.green(color) * baseScale + Color.green(blur) * blurScale).channel(),
        (Color.blue(color) * baseScale + Color.blue(blur) * blurScale).channel(),
    )
}

/** Use a fixed lookup table instead of searching all curve points for each pixel. */
private suspend inline fun mapLuminance(bitmap: Bitmap, transform: (Float) -> Float): Bitmap {
    val table = FloatArray(1025) { transform(it / 1024f) * 255f }
    return mapPixels(bitmap) { _, _, color, _ ->
        val value = luminance(color)
        val mapped = table[(value * (1024f / 255f)).roundToInt().coerceIn(table.indices)]
        // A raised black point must also affect pure black.
        if (value <= 0.001f) scaledColor(color, 0f, mapped) else scaledColor(color, mapped / value)
    }
}

internal suspend fun applyLuminanceCurve(bitmap: Bitmap, points: List<CurvePoint>?): Bitmap {
    if (points == null || points.size < 2 || points == defaultCurvePoints) return bitmap
    val curve = points.sortedBy(CurvePoint::x)
    return mapLuminance(bitmap) { value ->
        val right = curve.indexOfFirst { it.x >= value }.takeIf { it >= 0 } ?: curve.lastIndex
        val a = curve[(right - 1).coerceAtLeast(0)]
        val b = curve[right]
        val fraction = ((value - a.x) / (b.x - a.x).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
        (a.y + (b.y - a.y) * fraction).coerceIn(0f, 1f)
    }
}

internal suspend fun applyTonalContrast(bitmap: Bitmap, state: EditorState) =
    mapLuminance(bitmap) {
        tonalContrastValue(it, state.tonalContrastShadows, state.tonalContrastMidtones, state.tonalContrastHighlights)
    }

internal suspend fun applyVignette(bitmap: Bitmap, state: EditorState): Bitmap {
    val radius = state.vignetteRadius.coerceAtLeast(0.05f) * minOf(bitmap.width, bitmap.height)
    val cx = state.vignetteX * bitmap.width
    val cy = state.vignetteY * bitmap.height
    val inner = state.vignetteInner.coerceIn(-1f, 1f) * 0.35f
    val outer = state.vignette.coerceIn(-1f, 1f) * 0.82f
    return mapPixels(bitmap) { x, y, color, _ ->
        val dx = x + 0.5f - cx
        val dy = y + 0.5f - cy
        val edge = (sqrt(dx * dx + dy * dy) / radius).coerceAtMost(1f)
        val smooth = edge * edge * (3f - 2f * edge)
        scaledColor(color, 1f + inner + (outer - inner) * smooth)
    }
}

internal suspend fun applySharpen(bitmap: Bitmap, strength: Float): Bitmap {
    val amount = strength.coerceIn(0f, 1f) * 1.7f
    return mapPixels(bitmap, blurFactor = 6) { _, _, color, blur -> mixBlur(color, blur, -amount) }
}

/** Local, model-free portrait approximation used by older projects. */
internal suspend fun applyPortrait(bitmap: Bitmap, spotlight: Float, smoothing: Float, eyeClarity: Float): Bitmap {
    val hsv = FloatArray(3)
    return mapPixels(bitmap, blurFactor = 8) { x, y, color, blur ->
        Color.colorToHSV(color, hsv)
        val skin = (hsv[0] <= 55f || hsv[0] >= 330f) && hsv[1] in 0.12f..0.9f && hsv[2] > 0.12f
        val dx = (x + 0.5f) / bitmap.width - 0.5f
        val dy = (y + 0.5f) / bitmap.height - 0.42f
        val centre = (1f - sqrt(dx * dx + dy * dy) / 0.72f).coerceAtLeast(0f)
        val soft = smoothing * if (skin) 0.85f else 0.12f * centre
        val clarity = eyeClarity * if (skin) 0.85f else 0.16f * centre
        val lift = spotlight * if (skin) 0.9f else centre * 0.18f
        mixBlur(color, blur, soft - clarity * 0.75f, 1f + lift * 0.10f)
    }
}

private class PixelSelection(val point: SelectivePoint, width: Int, height: Int) {
    val x = point.x * width - 0.5f
    val y = point.y * height - 0.5f
    private val radius = point.radius.coerceAtLeast(0.01f) * minOf(width, height)
    val inverseSquare = 1f / (radius * radius)
    val gain = 2f.pow(point.exposure.coerceIn(-4f, 4f))
}

internal suspend fun applySelective(bitmap: Bitmap, state: EditorState): Bitmap {
    val points =
        state.selectivePoints
            .ifEmpty { listOf(state.primarySelective()) }
            .map { PixelSelection(it, bitmap.width, bitmap.height) }
    val blurFactor = if (points.any { it.point.structure != 0f }) 4 else 0
    return mapPixels(bitmap, blurFactor) { x, y, color, blur ->
        var nearest = 1f
        var selected: PixelSelection? = null
        for (i in points.indices) {
            val candidate = points[i]
            val dx = x - candidate.x
            val dy = y - candidate.y
            val distance = (dx * dx + dy * dy) * candidate.inverseSquare
            if (distance < nearest) {
                nearest = distance
                selected = candidate
            }
        }
        if (selected == null) return@mapPixels color
        val point = selected.point
        val weight = 1f - sqrt(nearest)
        val luma = luminance(color)
        val detail = (luma - luminance(blur)) * point.structure
        val contrast = 1f + (point.contrast - 1f) * weight
        val saturation = 1f + (point.saturation - 1f) * weight
        val exposure = 1f + (selected.gain - 1f) * weight
        val lift = luma * (1f - saturation) * exposure * contrast + 127.5f * (1f - contrast) + detail * weight
        scaledColor(color, saturation * exposure * contrast, lift)
    }
}

internal suspend fun applyLensBlur(bitmap: Bitmap, state: EditorState): Bitmap {
    val edge = minOf(bitmap.width, bitmap.height)
    val radius = state.lensBlurRadius.coerceAtLeast(0.01f) * edge
    val transition = state.lensBlurTransition.coerceAtLeast(0.02f) * edge
    val strength = state.lensBlurStrength.coerceIn(0f, 1f)
    val aspect = state.lensBlurAspect.coerceIn(0.45f, 2.4f)
    val angle = state.lensBlurAngle * Math.PI.toFloat()
    val sine = sin(angle)
    val cosine = cos(angle)
    val cx = state.lensBlurX * bitmap.width
    val cy = state.lensBlurY * bitmap.height
    return mapPixels(bitmap, blurFactor = (edge / 140).coerceIn(4, 32)) { x, y, color, blur ->
        val dx = x + 0.5f - cx
        val dy = y + 0.5f - cy
        val distance =
            when (state.lensBlurShape) {
                LensBlurShape.Radial -> sqrt(dx * dx + dy * dy)
                LensBlurShape.Elliptical -> {
                    val u = (dx * cosine + dy * sine) * aspect
                    val v = dy * cosine - dx * sine
                    sqrt(u * u + v * v)
                }
                LensBlurShape.Linear -> abs(dx * sine - dy * cosine)
            }
        val weight = ((distance - radius) / transition).coerceIn(0f, 1f) * strength
        if (weight <= 0f) color else mixBlur(color, blur, weight)
    }
}
