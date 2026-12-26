package com.hinnka.mycamera.fossin

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Work in image pixels so the radius stays circular on landscape and portrait photos. The nearest segment determines
 * coverage once per stroke, even if the finger pauses or crosses its path. Strip buffers keep the cost independent of the
 * export height.
 */
internal suspend fun applyRetouchStrokes(
    source: Bitmap,
    brushes: List<BrushStroke>,
    healing: List<HealingStroke>,
): Bitmap {
    val result = source.copy(Bitmap.Config.ARGB_8888, true)
    try {
        val raster = StrokeRaster(result)
        for (stroke in brushes) {
            val exposure = 2f.pow(stroke.exposure.coerceIn(-4f, 4f))
            val warmth = stroke.warmth.coerceIn(-1f, 1f) * 0.3f
            val saturation = stroke.saturation.coerceIn(0f, 2f)
            raster.paint(stroke.points, stroke.radius) { base, _, weight ->
                val r = Color.red(base)
                val g = Color.green(base)
                val b = Color.blue(base)
                val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                Color.argb(
                    Color.alpha(base),
                    mixChannel(r, (luma + (r - luma) * saturation) * exposure * (1f + warmth), weight),
                    mixChannel(g, (luma + (g - luma) * saturation) * exposure, weight),
                    mixChannel(b, (luma + (b - luma) * saturation) * exposure * (1f - warmth), weight),
                )
            }
        }
        for (stroke in healing) {
            raster.paint(stroke.points, stroke.radius, sampleNearby = true) { base, sample, weight ->
                val amount = stroke.strength.coerceIn(0f, 1f) * weight
                Color.argb(
                    Color.alpha(base),
                    mixChannel(Color.red(base), Color.red(sample).toFloat(), amount),
                    mixChannel(Color.green(base), Color.green(sample).toFloat(), amount),
                    mixChannel(Color.blue(base), Color.blue(sample).toFloat(), amount),
                )
            }
        }
        return result
    } catch (error: Throwable) {
        result.recycle()
        throw error
    }
}

private fun mixChannel(base: Int, target: Float, weight: Float): Int =
    (base + (target - base) * weight).roundToInt().coerceIn(0, 255)

private class StrokeRaster(private val bitmap: Bitmap) {
    private val width = bitmap.width
    private val height = bitmap.height
    private val rows = minOf(height, (128 * 1024 / width).coerceAtLeast(1))
    private val distances = FloatArray(width * rows)
    private val pixels = IntArray(width * rows)
    private val samples = IntArray(width * rows)

    suspend inline fun paint(
        points: List<NormalizedPoint>,
        radiusFraction: Float,
        sampleNearby: Boolean = false,
        adjust: (Int, Int, Float) -> Int,
    ) {
        if (points.isEmpty()) return
        val radius = (minOf(width, height) * radiusFraction.coerceIn(0.001f, 1f)).coerceAtLeast(1f)
        val xs = FloatArray(points.size) { points[it].x.coerceIn(0f, 1f) * (width - 1) }
        val ys = FloatArray(points.size) { points[it].y.coerceIn(0f, 1f) * (height - 1) }
        val left = (xs.min() - radius).toInt().coerceAtLeast(0)
        val right = (xs.max() + radius).toInt().coerceAtMost(width - 1)
        val top = (ys.min() - radius).toInt().coerceAtLeast(0)
        val bottom = (ys.max() + radius).toInt().coerceAtMost(height - 1)
        val span = right - left + 1
        val radiusSquared = radius * radius
        // Sample perpendicular to the stroke on the side with more free space. Traversing
        // away from the destination avoids re-sampling pixels written by a previous strip.
        val verticalSample = right - left > bottom - top
        val distance = (radius * 2.2f).roundToInt().coerceAtLeast(1)
        val dx = if (verticalSample) 0 else sampleOffset(left, right, width, distance)
        val dy = if (verticalSample) sampleOffset(top, bottom, height, distance) else 0
        val starts = top..bottom step rows
        for (y in if (sampleNearby && dy < 0) starts.reversed() else starts) {
            currentCoroutineContext().ensureActive()
            val count = minOf(rows, bottom - y + 1)
            distances.fill(radiusSquared, 0, span * count)
            for (i in xs.indices) {
                val prior = (i - 1).coerceAtLeast(0)
                val x0 = xs[prior]
                val y0 = ys[prior]
                val x1 = xs[i]
                val y1 = ys[i]
                if (maxOf(y0, y1) + radius < y || minOf(y0, y1) - radius >= y + count) continue
                val vx = x1 - x0
                val vy = y1 - y0
                val length2 = vx * vx + vy * vy
                val firstX = (minOf(x0, x1) - radius).toInt().coerceAtLeast(left)
                val lastX = (maxOf(x0, x1) + radius).toInt().coerceAtMost(right)
                val firstY = (minOf(y0, y1) - radius).toInt().coerceAtLeast(y)
                val lastY = (maxOf(y0, y1) + radius).toInt().coerceAtMost(y + count - 1)
                for (py in firstY..lastY) for (px in firstX..lastX) {
                    val index = (py - y) * span + px - left
                    val t = if (length2 == 0f) 0f else (((px - x0) * vx + (py - y0) * vy) / length2).coerceIn(0f, 1f)
                    val sx = px - x0 - vx * t
                    val sy = py - y0 - vy * t
                    distances[index] = minOf(distances[index], sx * sx + sy * sy)
                }
            }
            bitmap.getPixels(pixels, 0, span, left, y, span, count)
            if (sampleNearby) bitmap.getPixels(samples, 0, span, left + dx, y + dy, span, count)
            for (index in 0 until span * count) {
                if (distances[index] >= radiusSquared) continue
                val edge = (1f - sqrt(distances[index]) / radius).coerceIn(0f, 1f)
                val coverage = if (sampleNearby) (edge * 2f).coerceAtMost(1f) else edge
                val weight = coverage * coverage * (3f - 2f * coverage)
                pixels[index] = adjust(pixels[index], samples[index], weight)
            }
            bitmap.setPixels(pixels, 0, span, left, y, span, count)
        }
    }

    private fun sampleOffset(first: Int, last: Int, extent: Int, desired: Int): Int {
        val remaining = extent - 1 - last
        return if (first >= remaining) -minOf(desired, first) else minOf(desired, remaining)
    }
}

internal fun EditorState.legacyBrush(): List<BrushStroke> =
    if (brushExposure != 0f || brushSaturation != 1f || brushWarmth != 0f) {
        listOf(
            BrushStroke(listOf(NormalizedPoint(brushX, brushY)), brushRadius, brushExposure, brushSaturation, brushWarmth)
        )
    } else emptyList()

internal fun EditorState.legacyHealing(): List<HealingStroke> =
    if (healingStrength > 0f) {
        listOf(HealingStroke(listOf(NormalizedPoint(healingX, healingY)), healingRadius, healingStrength))
    } else emptyList()
