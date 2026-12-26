package com.hinnka.mycamera.fossin

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class DisplayedImageRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

internal fun displayedImageRect(viewWidth: Float, viewHeight: Float, bitmap: Bitmap?): DisplayedImageRect {
    val safeWidth = viewWidth.coerceAtLeast(1f)
    val safeHeight = viewHeight.coerceAtLeast(1f)
    val bitmapAspect = bitmap?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: safeWidth / safeHeight
    val boxAspect = safeWidth / safeHeight
    val displayedWidth = if (bitmapAspect > boxAspect) safeWidth else safeHeight * bitmapAspect
    val displayedHeight = if (bitmapAspect > boxAspect) safeWidth / bitmapAspect else safeHeight
    return DisplayedImageRect(
        left = (safeWidth - displayedWidth) / 2f,
        top = (safeHeight - displayedHeight) / 2f,
        width = displayedWidth,
        height = displayedHeight,
    )
}

@Composable
internal fun BoxScope.StackMaskOverlay(mask: StackMask, bitmap: Bitmap) {
    val overlay by
        produceState<ImageBitmap?>(null, mask) {
            value =
                withContext(Dispatchers.Default) {
                    val softened = softenedStackMask(mask)
                    val pixels =
                        IntArray(mask.alpha.size) { i ->
                            val weight = softened?.get(i) ?: ((mask.alpha[i].toInt() and 255) / 255f)
                            val alpha = if (mask.inverted) 1f - weight else weight
                            android.graphics.Color.argb((alpha * 122f).roundToInt().coerceIn(0, 122), 255, 88, 82)
                        }
                    Bitmap.createBitmap(pixels, mask.width, mask.height, Bitmap.Config.ARGB_8888).asImageBitmap()
                }
        }
    val image = overlay ?: return
    ComposeCanvas(Modifier.fillMaxSize()) {
        val rect = displayedImageRect(size.width, size.height, bitmap)
        drawImage(
            image,
            dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
            dstSize = IntSize(rect.width.roundToInt().coerceAtLeast(1), rect.height.roundToInt().coerceAtLeast(1)),
        )
    }
}

@Composable
internal fun BoxScope.StackGestureIndicator(position: Offset) {
    ComposeCanvas(Modifier.fillMaxSize()) {
        drawCircle(Color.White.copy(alpha = 0.18f), radius = 26.dp.toPx(), center = position)
        drawCircle(Color(0xFF84E6C3).copy(alpha = 0.72f), radius = 5.dp.toPx(), center = position)
    }
}

@Composable
internal fun BoxScope.StackLensGuide(state: EditorState, bitmap: Bitmap) {
    ComposeCanvas(Modifier.fillMaxSize()) {
        val rect = displayedImageRect(size.width, size.height, bitmap)
        val center = Offset(rect.left + state.lensBlurX * rect.width, rect.top + state.lensBlurY * rect.height)
        when (state.lensBlurShape) {
            LensBlurShape.Radial -> {
                drawCircle(
                    Color(0xFF84E6C3),
                    state.lensBlurRadius * minOf(rect.width, rect.height),
                    center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f),
                )
            }
            LensBlurShape.Elliptical -> {
                val radius = state.lensBlurRadius * minOf(rect.width, rect.height)
                val aspect = state.lensBlurAspect.coerceIn(0.45f, 2.4f)
                rotate(state.lensBlurAngle * 180f, center) {
                    drawOval(
                        Color(0xFF84E6C3),
                        topLeft = Offset(center.x - radius / aspect, center.y - radius),
                        size = androidx.compose.ui.geometry.Size(radius * 2f / aspect, radius * 2f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f),
                    )
                }
            }
            LensBlurShape.Linear -> {
                val length = maxOf(rect.width, rect.height)
                val radians = state.lensBlurAngle * Math.PI.toFloat()
                val delta =
                    Offset(
                        kotlin.math.cos(radians.toDouble()).toFloat() * length,
                        kotlin.math.sin(radians.toDouble()).toFloat() * length,
                    )
                val radius = state.lensBlurRadius * minOf(rect.width, rect.height)
                val perpendicular = Offset(-kotlin.math.sin(radians) * radius, kotlin.math.cos(radians) * radius)
                drawLine(
                    Color(0xFF84E6C3),
                    center - delta + perpendicular,
                    center + delta + perpendicular,
                    strokeWidth = 2f,
                )
                drawLine(
                    Color(0xFF84E6C3),
                    center - delta - perpendicular,
                    center + delta - perpendicular,
                    strokeWidth = 2f,
                )
            }
        }
        drawCircle(Color.White, 5f, center)
    }
}

@Composable
internal fun BoxScope.StackVignetteGuide(state: EditorState, bitmap: Bitmap) {
    ComposeCanvas(Modifier.fillMaxSize()) {
        val rect = displayedImageRect(size.width, size.height, bitmap)
        val center = Offset(rect.left + state.vignetteX * rect.width, rect.top + state.vignetteY * rect.height)
        drawCircle(
            Color(0xFF84E6C3),
            state.vignetteRadius * minOf(rect.width, rect.height),
            center,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8f),
        )
        drawCircle(Color(0xFF84E6C3), 5f, center)
    }
}

@Composable
internal fun BoxScope.StackCropGuide(state: EditorState, bitmap: Bitmap) {
    if (state.cropMode != CropMode.Free) return
    ComposeCanvas(Modifier.fillMaxSize()) {
        val rect = displayedImageRect(size.width, size.height, bitmap)
        val left = rect.left + state.cropLeft * rect.width
        val top = rect.top + state.cropTop * rect.height
        val right = rect.left + state.cropRight * rect.width
        val bottom = rect.top + state.cropBottom * rect.height
        val shade = Color.Black.copy(alpha = 0.48f)
        drawRect(
            shade,
            Offset(rect.left, rect.top),
            androidx.compose.ui.geometry.Size(rect.width, (top - rect.top).coerceAtLeast(0f)),
        )
        drawRect(
            shade,
            Offset(rect.left, bottom),
            androidx.compose.ui.geometry.Size(rect.width, (rect.top + rect.height - bottom).coerceAtLeast(0f)),
        )
        drawRect(
            shade,
            Offset(rect.left, top),
            androidx.compose.ui.geometry.Size((left - rect.left).coerceAtLeast(0f), (bottom - top).coerceAtLeast(0f)),
        )
        drawRect(
            shade,
            Offset(right, top),
            androidx.compose.ui.geometry.Size(
                (rect.left + rect.width - right).coerceAtLeast(0f),
                (bottom - top).coerceAtLeast(0f),
            ),
        )
        val line = Color.White
        val grid = Color.White.copy(alpha = 0.55f)
        for (i in 1..2) {
            val x = left + (right - left) * i / 3
            val y = top + (bottom - top) * i / 3
            drawLine(grid, Offset(x, top), Offset(x, bottom), 1.dp.toPx())
            drawLine(grid, Offset(left, y), Offset(right, y), 1.dp.toPx())
        }
        val handle = minOf(18.dp.toPx(), (right - left) / 3, (bottom - top) / 3)
        for (x in listOf(left, right)) for (y in listOf(top, bottom)) {
            drawLine(line, Offset(x, y), Offset(if (x == left) x + handle else x - handle, y), 3.dp.toPx())
            drawLine(line, Offset(x, y), Offset(x, if (y == top) y + handle else y - handle), 3.dp.toPx())
        }
        drawRect(line, Offset(left, top), androidx.compose.ui.geometry.Size((right - left).coerceAtLeast(0f), 2f))
        drawRect(line, Offset(left, bottom - 2f), androidx.compose.ui.geometry.Size((right - left).coerceAtLeast(0f), 2f))
        drawRect(line, Offset(left, top), androidx.compose.ui.geometry.Size(2f, (bottom - top).coerceAtLeast(0f)))
        drawRect(line, Offset(right - 2f, top), androidx.compose.ui.geometry.Size(2f, (bottom - top).coerceAtLeast(0f)))
    }
}

@Composable
internal fun BoxScope.StackSelectiveGuide(state: EditorState, bitmap: Bitmap) {
    ComposeCanvas(Modifier.fillMaxSize()) {
        val rect = displayedImageRect(size.width, size.height, bitmap)
        val points = state.selectivePoints.ifEmpty { listOf(state.primarySelective()) }
        points.forEachIndexed { index, point ->
            val center = rect.position(NormalizedPoint(point.x, point.y))
            val accent = if (index == 0) Color(0xFF84E6C3) else Color.White
            if (index == 0) {
                val radius = point.radius * minOf(rect.width, rect.height)
                drawCircle(Color.Black.copy(alpha = 0.45f), radius, center, style = Stroke(3.dp.toPx()))
                drawCircle(accent, radius, center, style = Stroke(1.dp.toPx()))
            }
            drawCircle(Color.Black.copy(alpha = 0.75f), 7.dp.toPx(), center)
            drawCircle(accent, 5.dp.toPx(), center)
        }
    }
}
