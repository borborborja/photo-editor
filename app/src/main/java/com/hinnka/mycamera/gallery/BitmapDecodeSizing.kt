package com.hinnka.mycamera.gallery

import kotlin.math.floor
import kotlin.math.sqrt

internal data class BitmapDecodeTarget(
    val width: Int,
    val height: Int,
)

/**
 * Resolves a decode size without upscaling while honoring both a dimension limit and a
 * conservative decoded-byte budget. The byte budget is evaluated before allocation so a bitmap
 * that is safe to keep in memory is also safe to hand to a recording Canvas.
 */
internal fun calculateBitmapDecodeTarget(
    sourceWidth: Int,
    sourceHeight: Int,
    maxEdge: Int? = null,
    maxByteCount: Long? = null,
    assumedBytesPerPixel: Int,
): BitmapDecodeTarget {
    require(sourceWidth > 0 && sourceHeight > 0) {
        "Source dimensions must be positive: ${sourceWidth}x$sourceHeight"
    }
    require(maxEdge == null || maxEdge > 0) { "maxEdge must be positive" }
    require(assumedBytesPerPixel > 0) { "assumedBytesPerPixel must be positive" }
    require(maxByteCount == null || maxByteCount >= assumedBytesPerPixel.toLong()) {
        "maxByteCount must fit at least one pixel"
    }

    val longEdge = maxOf(sourceWidth, sourceHeight)
    val edge = minOf(maxEdge ?: longEdge, longEdge)
    // Multiplying a floating-point ratio back by the source can turn 720 into
    // 719.999999. Integer products of two positive Int dimensions fit in a Long.
    fun scaled(dimension: Int) = (dimension.toLong() * edge / longEdge).toInt().coerceAtLeast(1)
    val target = BitmapDecodeTarget(scaled(sourceWidth), scaled(sourceHeight))
    if (maxByteCount == null || target.width.toLong() * target.height <= maxByteCount / assumedBytesPerPixel) {
        return target
    }

    val scale = sqrt(maxByteCount.toDouble() / assumedBytesPerPixel / sourceWidth / sourceHeight)
    var targetWidth = floor(sourceWidth * scale).toInt().coerceAtLeast(1)
    var targetHeight = floor(sourceHeight * scale).toInt().coerceAtLeast(1)

    // A very narrow image still needs at least one pixel on each axis. Clamp
    // the other axis in one step even when the requested budget is very small.
    val maxPixels = maxByteCount / assumedBytesPerPixel
    if (targetWidth.toLong() * targetHeight > maxPixels) {
        if (targetWidth >= targetHeight) {
            targetWidth = (maxPixels / targetHeight).toInt().coerceAtLeast(1)
        } else {
            targetHeight = (maxPixels / targetWidth).toInt().coerceAtLeast(1)
        }
    }

    return BitmapDecodeTarget(targetWidth, targetHeight)
}
