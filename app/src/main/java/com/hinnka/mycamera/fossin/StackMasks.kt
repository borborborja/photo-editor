package com.hinnka.mycamera.fossin

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import kotlin.math.roundToInt

internal const val STACK_MASK_EDGE = 512

/**
 * Feathering a 512px mask is inexpensive once, but doing it again for every horizontal gesture causes visible latency.
 * Cache the immutable softened alpha for each operation until its mask changes; cached values are preview-only and are
 * discarded with the renderer.
 */
internal class StackMaskSofteningCache {
    private class Entry(val mask: StackMask, val pixels: FloatArray)

    private val values = ArrayDeque<Entry>()

    fun softened(mask: StackMask): FloatArray? {
        // Alpha arrays are immutable snapshots. A content hash costs a full pass and
        // hash collisions used to substitute the wrong mask. Inversion is applied later.
        values
            .firstOrNull {
                it.mask.alpha === mask.alpha && it.mask.width == mask.width && it.mask.feather == mask.feather
            }
            ?.let {
                return it.pixels
            }
        val pixels = softenedStackMask(mask) ?: return null
        if (values.size >= 3) values.removeFirst()
        values.addLast(Entry(mask, pixels))
        return pixels
    }

    fun clear() = values.clear()
}

internal fun blendStackMask(input: Bitmap, effect: Bitmap, mask: StackMask, softenedMask: FloatArray? = null): Bitmap {
    if (input === effect) return input
    val width = effect.width
    val height = effect.height
    val output = createBitmap(width, height)
    val base =
        if (input.width == width && input.height == height) input
        else {
            android.graphics
                .Canvas(output)
                .drawBitmap(
                    input,
                    null,
                    android.graphics.Rect(0, 0, width, height),
                    android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
                )
            output
        }
    // A pair of small strips replaces three full image buffers for large RAW exports.
    val rows = minOf(height, (64 * 1024 / width).coerceAtLeast(1))
    val original = IntArray(width * rows)
    val pixels = IntArray(width * rows)
    val values = softenedMask ?: FloatArray(mask.alpha.size) { (mask.alpha[it].toInt() and 255) / 255f }
    val column = FloatArray(width) { (((it + 0.5f) * mask.width / width) - 0.5f).coerceIn(0f, mask.width - 1f) }
    for (top in 0 until height step rows) {
        val count = minOf(rows, height - top)
        base.getPixels(original, 0, width, 0, top, width, count)
        effect.getPixels(pixels, 0, width, 0, top, width, count)
        for (row in 0 until count) {
            val y = (((top + row + 0.5f) * mask.height / height) - 0.5f).coerceIn(0f, mask.height - 1f)
            val a = y.toInt() * mask.width
            val b = minOf(y.toInt() + 1, mask.height - 1) * mask.width
            val fy = y - y.toInt()
            for (x in 0 until width) {
                val left = column[x].toInt()
                val right = minOf(left + 1, mask.width - 1)
                val fx = column[x] - left
                val upper = values[a + left] + fx * (values[a + right] - values[a + left])
                val lower = values[b + left] + fx * (values[b + right] - values[b + left])
                val alpha = upper + fy * (lower - upper)
                val i = row * width + x
                pixels[i] = blendStackPixel(original[i], pixels[i], if (mask.inverted) 1f - alpha else alpha)
            }
        }
        output.setPixels(pixels, 0, width, 0, top, width, count)
    }
    return output
}

private fun blendStackPixel(base: Int, effect: Int, alpha: Float): Int {
    if (alpha <= 0f) return base
    if (alpha >= 1f) return effect
    val amount = alpha
    fun component(from: Int, to: Int) = (from + (to - from) * amount).roundToInt().coerceIn(0, 255)
    return android.graphics.Color.argb(
        component(android.graphics.Color.alpha(base), android.graphics.Color.alpha(effect)),
        component(android.graphics.Color.red(base), android.graphics.Color.red(effect)),
        component(android.graphics.Color.green(base), android.graphics.Color.green(effect)),
        component(android.graphics.Color.blue(base), android.graphics.Color.blue(effect)),
    )
}

internal fun sampleStackMask(mask: StackMask, nx: Float, ny: Float): Float {
    val x = (nx.coerceIn(0f, 1f) * (mask.width - 1)).roundToInt()
    val y = (ny.coerceIn(0f, 1f) * (mask.height - 1)).roundToInt()
    return (mask.alpha[y * mask.width + x].toInt() and 0xff) / 255f
}

internal fun sampleStackMask(values: FloatArray, width: Int, height: Int, nx: Float, ny: Float): Float {
    val x = (nx.coerceIn(0f, 1f) * (width - 1)).roundToInt()
    val y = (ny.coerceIn(0f, 1f) * (height - 1)).roundToInt()
    return values[y * width + x]
}

/** A two-pass box blur is O(mask pixels), unlike the former per-output-pixel neighbourhood scan. */
internal fun softenedStackMask(mask: StackMask): FloatArray? {
    val radius = (mask.feather.coerceIn(0f, 0.4f) * minOf(mask.width, mask.height)).roundToInt()
    if (radius <= 0) return null
    val source = FloatArray(mask.alpha.size) { index -> (mask.alpha[index].toInt() and 0xff) / 255f }
    val horizontal = FloatArray(source.size)
    val output = FloatArray(source.size)
    for (y in 0 until mask.height) {
        var sum = 0f
        var count = 0
        for (x in -radius..radius) {
            if (x in 0 until mask.width) {
                sum += source[y * mask.width + x]
                count++
            }
        }
        for (x in 0 until mask.width) {
            horizontal[y * mask.width + x] = sum / count.coerceAtLeast(1)
            val remove = x - radius
            val add = x + radius + 1
            if (remove in 0 until mask.width) {
                sum -= source[y * mask.width + remove]
                count--
            }
            if (add in 0 until mask.width) {
                sum += source[y * mask.width + add]
                count++
            }
        }
    }
    for (x in 0 until mask.width) {
        var sum = 0f
        var count = 0
        for (y in -radius..radius) {
            if (y in 0 until mask.height) {
                sum += horizontal[y * mask.width + x]
                count++
            }
        }
        for (y in 0 until mask.height) {
            output[y * mask.width + x] = sum / count.coerceAtLeast(1)
            val remove = y - radius
            val add = y + radius + 1
            if (remove in 0 until mask.height) {
                sum -= horizontal[remove * mask.width + x]
                count--
            }
            if (add in 0 until mask.height) {
                sum += horizontal[add * mask.width + x]
                count++
            }
        }
    }
    return output
}

/**
 * Offline, seeded region growing for the quick mask. It deliberately uses local colour, texture and luma-edge evidence
 * rather than a cloud/semantic model: a rough stroke stays on the contiguous object while strong edges stop the selection.
 * The soft score becomes the initial antialiased mask and can always be corrected with the advanced brush.
 */
internal fun seededStackMask(bitmap: Bitmap, point: NormalizedPoint): StackMask {
    val scale = minOf(1f, STACK_MASK_EDGE.toFloat() / maxOf(bitmap.width, bitmap.height))
    val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
    val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
    val small = if (width == bitmap.width && height == bitmap.height) bitmap else bitmap.scale(width, height, true)
    val pixels = IntArray(width * height)
    small.getPixels(pixels, 0, width, 0, 0, width, height)
    if (small !== bitmap) small.recycle()
    val startX = (point.x.coerceIn(0f, 1f) * (width - 1)).roundToInt()
    val startY = (point.y.coerceIn(0f, 1f) * (height - 1)).roundToInt()
    val luma =
        FloatArray(pixels.size) { index ->
            val color = pixels[index]
            (android.graphics.Color.red(color) * 0.2126f +
                android.graphics.Color.green(color) * 0.7152f +
                android.graphics.Color.blue(color) * 0.0722f) / 255f
        }
    val texture =
        FloatArray(pixels.size) { index ->
            val x = index % width
            val y = index / width
            val right = if (x + 1 < width) luma[index + 1] else luma[index]
            val below = if (y + 1 < height) luma[index + width] else luma[index]
            (kotlin.math.abs(luma[index] - right) + kotlin.math.abs(luma[index] - below)) * 0.5f
        }
    var seedR = 0f
    var seedG = 0f
    var seedB = 0f
    var seedTexture = 0f
    var sampleCount = 0
    for (y in (startY - 2).coerceAtLeast(0)..(startY + 2).coerceAtMost(height - 1)) {
        for (x in (startX - 2).coerceAtLeast(0)..(startX + 2).coerceAtMost(width - 1)) {
            val color = pixels[y * width + x]
            seedR += android.graphics.Color.red(color) / 255f
            seedG += android.graphics.Color.green(color) / 255f
            seedB += android.graphics.Color.blue(color) / 255f
            seedTexture += texture[y * width + x]
            sampleCount++
        }
    }
    seedR /= sampleCount.coerceAtLeast(1)
    seedG /= sampleCount.coerceAtLeast(1)
    seedB /= sampleCount.coerceAtLeast(1)
    seedTexture /= sampleCount.coerceAtLeast(1)
    val alpha = ByteArray(width * height)
    val visited = BooleanArray(alpha.size)
    val queue = IntArray(alpha.size)
    var head = 0
    var tail = 0
    queue[tail++] = startY * width + startX
    visited[startY * width + startX] = true
    val colorTolerance = 0.31f
    val textureTolerance = 0.20f
    val edgeBarrier = 0.17f
    while (head < tail) {
        val index = queue[head++]
        val color = pixels[index]
        val red = android.graphics.Color.red(color) / 255f
        val green = android.graphics.Color.green(color) / 255f
        val blue = android.graphics.Color.blue(color) / 255f
        val colorDistance =
            kotlin.math
                .sqrt(
                    ((red - seedR) * (red - seedR) + (green - seedG) * (green - seedG) + (blue - seedB) * (blue - seedB))
                        .toDouble()
                )
                .toFloat()
        val textureDistance = kotlin.math.abs(texture[index] - seedTexture)
        val score = colorDistance / colorTolerance + textureDistance / textureTolerance * 0.45f
        if (score > 1f) continue
        alpha[index] = ((1f - score * 0.42f) * 255f).roundToInt().coerceIn(0, 255).toByte()
        val x = index % width
        val y = index / width
        intArrayOf(index - 1, index + 1, index - width, index + width).forEach { neighbor ->
            if (neighbor !in pixels.indices || visited[neighbor]) return@forEach
            val nx = neighbor % width
            val ny = neighbor / width
            if (kotlin.math.abs(nx - x) + kotlin.math.abs(ny - y) != 1) return@forEach
            // Do not leak across an abrupt local luma edge. A slight relaxation preserves
            // subjects with texture while still respecting hard object boundaries.
            if (kotlin.math.abs(luma[index] - luma[neighbor]) > edgeBarrier + texture[index] * 0.35f) return@forEach
            visited[neighbor] = true
            queue[tail++] = neighbor
        }
    }
    return StackMask(alpha, width, height)
}

internal fun emptyStackMask(bitmap: Bitmap): StackMask {
    val scale = minOf(1f, STACK_MASK_EDGE.toFloat() / maxOf(bitmap.width, bitmap.height))
    val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
    val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
    return StackMask(ByteArray(width * height), width, height)
}

/** Soft raster brush used after the automatic seed has created a mask. */
internal fun paintStackMask(
    mask: StackMask,
    point: NormalizedPoint,
    add: Boolean,
    radiusFraction: Float = 0.065f,
    hardness: Float = 0.45f,
    from: NormalizedPoint = point,
): StackMask =
    mask.copy(alpha = mask.alpha.copyOf()).also {
        paintSegment(it, from, point, add, radiusFraction, hardness)
    }

/** A drag is one immutable edit regardless of the number of MotionEvents in it. */
internal fun applyMaskStroke(
    bitmap: Bitmap,
    mask: StackMask?,
    points: List<NormalizedPoint>,
    automatic: Boolean,
    add: Boolean,
    radius: Float,
    hardness: Float,
): StackMask {
    require(points.isNotEmpty())
    val result =
        when {
            mask != null -> mask.copy(alpha = mask.alpha.copyOf())
            automatic && add -> seededStackMask(bitmap, points.first())
            else -> emptyStackMask(bitmap)
        }
    for (index in points.indices) {
        if (index == 0 && automatic && mask == null && add) continue
        paintSegment(result, points[(index - 1).coerceAtLeast(0)], points[index], add, radius, hardness)
    }
    return result
}

private fun paintSegment(
    mask: StackMask,
    from: NormalizedPoint,
    point: NormalizedPoint,
    add: Boolean,
    radiusFraction: Float,
    hardness: Float,
) {
    val centerX = point.x.coerceIn(0f, 1f) * (mask.width - 1)
    val centerY = point.y.coerceIn(0f, 1f) * (mask.height - 1)
    val radius = (minOf(mask.width, mask.height) * radiusFraction.coerceIn(0.01f, 0.35f)).coerceAtLeast(1f)
    val startX = from.x.coerceIn(0f, 1f) * (mask.width - 1)
    val startY = from.y.coerceIn(0f, 1f) * (mask.height - 1)
    val dx = centerX - startX
    val dy = centerY - startY
    val length2 = dx * dx + dy * dy
    val left = (minOf(centerX, startX) - radius).roundToInt().coerceAtLeast(0)
    val right = (maxOf(centerX, startX) + radius).roundToInt().coerceAtMost(mask.width - 1)
    val top = (minOf(centerY, startY) - radius).roundToInt().coerceAtLeast(0)
    val bottom = (maxOf(centerY, startY) + radius).roundToInt().coerceAtMost(mask.height - 1)
    val output = mask.alpha
    val innerRadius = radius * hardness.coerceIn(0f, 0.98f)
    for (y in top..bottom) for (x in left..right) {
        val t = if (length2 == 0f) 0f else (((x - startX) * dx + (y - startY) * dy) / length2).coerceIn(0f, 1f)
        val px = x - startX - dx * t
        val py = y - startY - dy * t
        val distance = kotlin.math.sqrt(px * px + py * py)
        if (distance > radius) continue
        val falloff =
            if (distance <= innerRadius) 1f
            else {
                ((radius - distance) / (radius - innerRadius).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
            }
        val strength = (falloff * 255f).roundToInt().coerceIn(0, 255)
        val index = y * mask.width + x
        val previous = output[index].toInt() and 0xff
        output[index] = if (add) maxOf(previous, strength).toByte() else (previous - strength).coerceAtLeast(0).toByte()
    }
}
