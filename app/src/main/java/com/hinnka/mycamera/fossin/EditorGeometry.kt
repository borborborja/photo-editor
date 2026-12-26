package com.hinnka.mycamera.fossin

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import com.hinnka.mycamera.gallery.calculateBitmapDecodeTarget
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * All transforms share an explicit output rectangle. Bitmap.createBitmap with a translated matrix recentres its bounds,
 * cancelling pan and changing the resolution on every zoom. Crop in the rotated coordinate system and resample only once.
 */
internal fun prepareBitmap(bitmap: Bitmap, state: EditorState): Bitmap {
    val rotation = state.rotation % 360
    val swapAxes = abs(rotation) % 180 == 90
    val width = if (swapAxes) bitmap.height else bitmap.width
    val height = if (swapAxes) bitmap.width else bitmap.height
    val crop = state.cropRectangle(width, height)
    val straightening = state.rotationFine.coerceIn(-1f, 1f) * 15f
    val tilt = state.perspectiveRotate.coerceIn(-1f, 1f) * 18f + state.headPoseTilt.coerceIn(-1f, 1f) * 8f
    val dx = state.headPoseHorizontal.coerceIn(-1f, 1f) * width * 0.08f
    val dy = state.headPoseVertical.coerceIn(-1f, 1f) * height * 0.08f
    val insetX = state.perspectiveHorizontal.coerceIn(-1f, 1f) * width * 0.18f
    val insetY = state.perspectiveVertical.coerceIn(-1f, 1f) * height * 0.18f
    val zoom = 1f + state.perspectiveScale.coerceIn(-1f, 1f) * 0.25f
    if (
        rotation == 0 &&
            straightening == 0f &&
            tilt == 0f &&
            dx == 0f &&
            dy == 0f &&
            insetX == 0f &&
            insetY == 0f &&
            zoom == 1f
    ) {
        if (crop.width() == width && crop.height() == height) return bitmap
        return Bitmap.createBitmap(bitmap, crop.left, crop.top, crop.width(), crop.height())
    }
    val cx = width / 2f
    val cy = height / 2f
    val transform =
        Matrix().apply {
            setTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
            postRotate(rotation + straightening)
            postTranslate(cx, cy)
            if (insetX != 0f || insetY != 0f) {
                val perspective = Matrix()
                check(
                    perspective.setPolyToPoly(
                        floatArrayOf(0f, 0f, width.toFloat(), 0f, width.toFloat(), height.toFloat(), 0f, height.toFloat()),
                        0,
                        floatArrayOf(
                            insetX,
                            insetY,
                            width - insetX,
                            -insetY,
                            width + insetX,
                            height + insetY,
                            -insetX,
                            height - insetY,
                        ),
                        0,
                        4,
                    )
                )
                postConcat(perspective)
            }
            postRotate(tilt, cx, cy)
            // Keep straightened corners opaque, including on wide panoramas.
            val radians = Math.toRadians((straightening + tilt).toDouble())
            val fill = (abs(cos(radians)) + abs(sin(radians)) * maxOf(cx / cy, cy / cx)).toFloat()
            postScale(zoom * fill, zoom * fill, cx, cy)
            postTranslate(dx - crop.left, dy - crop.top)
        }
    val paint =
        Paint(Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(transform) }
        }
    return createBitmap(crop.width(), crop.height()).also { result ->
        Canvas(result).drawRect(0f, 0f, result.width.toFloat(), result.height.toFloat(), paint)
    }
}

private fun EditorState.cropRectangle(width: Int, height: Int): Rect {
    if (cropMode == CropMode.Free) {
        val left = (cropLeft * width).roundToInt().coerceIn(0, width - 1)
        val top = (cropTop * height).roundToInt().coerceIn(0, height - 1)
        val right = (cropRight * width).roundToInt().coerceIn(left + 1, width)
        val bottom = (cropBottom * height).roundToInt().coerceIn(top + 1, height)
        return Rect(left, top, right, bottom)
    }
    val ratio = cropMode.ratio ?: return Rect(0, 0, width, height)
    val cropWidth = (height * ratio).roundToInt().coerceIn(1, width)
    val cropHeight = (width / ratio).roundToInt().coerceIn(1, height)
    val left = (width - cropWidth) / 2
    val top = (height - cropHeight) / 2
    return Rect(left, top, left + cropWidth, top + cropHeight)
}

internal fun List<StackOperation>.hasEnabledCrop() = any { it.enabled && it.state.cropMode != CropMode.Original }

/**
 * Keep enough pixels for the requested *output* edge. The final crop may be much smaller than the original. Never enlarge a
 * small crop or change the interactive preview budget.
 */
internal fun List<StackOperation>.exportDecodeEdge(width: Int, height: Int, maxEdge: Int): Int {
    val sourceEdge = maxOf(width, height)
    if (maxEdge <= 0 || sourceEdge <= maxEdge || !hasEnabledCrop()) return maxEdge
    val resultEdge = projectedEdge(width, height)
    if (resultEdge <= maxEdge) return sourceEdge
    fun sourcePixels(output: Int): Int =
        ((sourceEdge.toLong() * output + resultEdge - 1) / resultEdge).coerceAtMost(sourceEdge.toLong()).toInt()

    // Start at the exact ratio. Only increase the decode size when a rounded crop
    // boundary would make the requested output too small. Bound the work on long stacks.
    var edge = sourcePixels(maxEdge).coerceAtLeast(maxEdge)
    repeat(4) {
        if (edge >= sourceEdge) return sourceEdge
        val target = calculateBitmapDecodeTarget(width, height, edge, assumedBytesPerPixel = 4)
        val missing = maxEdge - projectedEdge(target.width, target.height)
        if (missing <= 0) return edge
        edge = (edge.toLong() + sourcePixels(missing)).coerceAtMost(sourceEdge.toLong()).toInt()
    }
    return sourceEdge
}

private fun List<StackOperation>.projectedEdge(width: Int, height: Int): Int {
    var w = width
    var h = height
    for (operation in this) {
        if (!operation.enabled) continue
        val state = operation.state
        val swap = abs(state.rotation % 180) == 90
        val crop = if (swap) state.cropRectangle(h, w) else state.cropRectangle(w, h)
        w = crop.width()
        h = crop.height()
        fun pad(border: Int) {
            w = (w.toLong() + 2L * border).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            h = (h.toLong() + 2L * border).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }
        if (state.expandAmount > 0.001f) pad(expandBorder(w, h, state.expandAmount))
        if (state.frameWidth > 0.001f) pad(frameBorder(w, h, state.frameWidth))
    }
    return maxOf(w, h)
}

internal fun frameBorder(width: Int, height: Int, fraction: Float): Int =
    (minOf(width, height) * fraction.coerceIn(0f, 1f) * 0.12f).roundToInt().coerceAtLeast(1)

internal fun expandBorder(width: Int, height: Int, amount: Float): Int =
    (minOf(width, height) * amount.coerceIn(0f, 1f) * 0.28f).roundToInt()
