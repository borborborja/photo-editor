package com.hinnka.mycamera.fossin

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.get
import com.hinnka.mycamera.R
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun DisplayedImageRect.normalize(offset: Offset) =
    NormalizedPoint(
        ((offset.x - left) / width).coerceIn(0f, 1f),
        ((offset.y - top) / height).coerceIn(0f, 1f),
    )

private fun DisplayedImageRect.contains(offset: Offset) =
    offset.x in left..(left + width) && offset.y in top..(top + height)

internal fun DisplayedImageRect.position(point: NormalizedPoint) = Offset(left + point.x * width, top + point.y * height)

/** Keep zoom centred in the letterboxed direction and clamp both gestures identically. */
internal fun DisplayedImageRect.clampPan(translation: Offset, zoom: Float): Offset {
    val x = ((width * (zoom - 1f)) * 0.5f - left).coerceAtLeast(0f)
    val y = ((height * (zoom - 1f)) * 0.5f - top).coerceAtLeast(0f)
    return Offset(if (x == 0f) 0f else translation.x.coerceIn(-x, x), if (y == 0f) 0f else translation.y.coerceIn(-y, y))
}

/** Hit-test against the bounds at ACTION_DOWN, then move or resize without inverting edges. */
internal class FreeCropDrag(
    private val initial: EditorState,
    private val start: NormalizedPoint,
    toleranceX: Float,
    toleranceY: Float,
) {
    private val left = abs(start.x - initial.cropLeft) <= minOf(toleranceX, (initial.cropRight - initial.cropLeft) / 3)
    private val right = abs(start.x - initial.cropRight) <= minOf(toleranceX, (initial.cropRight - initial.cropLeft) / 3)
    private val top = abs(start.y - initial.cropTop) <= minOf(toleranceY, (initial.cropBottom - initial.cropTop) / 3)
    private val bottom = abs(start.y - initial.cropBottom) <= minOf(toleranceY, (initial.cropBottom - initial.cropTop) / 3)
    private val inside = start.x in initial.cropLeft..initial.cropRight && start.y in initial.cropTop..initial.cropBottom
    private val gap = minOf(0.035f, initial.cropRight - initial.cropLeft, initial.cropBottom - initial.cropTop)

    fun move(point: NormalizedPoint): EditorState {
        if (left || right || top || bottom)
            return initial.copy(
                cropLeft =
                    if (left) point.x.coerceIn(0f, (initial.cropRight - gap).coerceAtLeast(0f)) else initial.cropLeft,
                cropRight =
                    if (right) point.x.coerceIn((initial.cropLeft + gap).coerceAtMost(1f), 1f) else initial.cropRight,
                cropTop = if (top) point.y.coerceIn(0f, (initial.cropBottom - gap).coerceAtLeast(0f)) else initial.cropTop,
                cropBottom =
                    if (bottom) point.y.coerceIn((initial.cropTop + gap).coerceAtMost(1f), 1f) else initial.cropBottom,
            )
        if (inside) {
            val dx = (point.x - start.x).coerceIn(-initial.cropLeft, 1f - initial.cropRight)
            val dy = (point.y - start.y).coerceIn(-initial.cropTop, 1f - initial.cropBottom)
            return initial.copy(
                cropLeft = initial.cropLeft + dx,
                cropRight = initial.cropRight + dx,
                cropTop = initial.cropTop + dy,
                cropBottom = initial.cropBottom + dy,
            )
        }
        if (abs(start.x - point.x) < gap || abs(start.y - point.y) < gap) return initial
        return initial.copy(
            cropLeft = minOf(start.x, point.x),
            cropRight = maxOf(start.x, point.x),
            cropTop = minOf(start.y, point.y),
            cropBottom = maxOf(start.y, point.y),
        )
    }
}

private data class ParameterActions(
    val parameters: List<EditorParameter<*>>,
    val activeKey: String?,
    val select: (String) -> Unit,
    val adjust: (String, Float) -> Unit,
)

private suspend fun PointerInputScope.adjustParameters(
    actions: () -> ParameterActions,
    indicator: (Offset?) -> Unit,
) {
    var phase = SnapseedGesturePhase.Pending
    var delta = Offset.Zero
    var anchor = 0f
    var startIndex = 0
    var selected: EditorParameter<*>? = null
    fun finish() {
        indicator(null)
    }
    detectDragGestures(
        onDragStart = {
            val current = actions()
            phase = SnapseedGesturePhase.Pending
            delta = Offset.Zero
            anchor = 0f
            startIndex = current.parameters.indexOfFirst { item -> item.key == current.activeKey }.coerceAtLeast(0)
            selected = current.parameters.getOrNull(startIndex)
        },
        onDragEnd = ::finish,
        onDragCancel = ::finish,
    ) { change, amount ->
        val current = actions()
        if (current.parameters.isEmpty()) return@detectDragGestures
        change.consume()
        delta += amount
        if (phase == SnapseedGesturePhase.Pending) {
            phase = snapseedInitialGesturePhase(delta.x, delta.y, 10.dp.toPx())
            if (phase == SnapseedGesturePhase.Selecting) anchor = delta.x
        }
        if (phase == SnapseedGesturePhase.Selecting) {
            val index = snapseedParameterIndexForDrag(startIndex, current.parameters.size, delta.y, 46.dp.toPx())
            val next = current.parameters[index]
            if (next.key != selected?.key) {
                anchor = delta.x
                selected = next
                current.select(next.key)
            }
            if (snapseedShouldBeginHorizontalAdjustment(delta.x - anchor, amount.x, amount.y, 12.dp.toPx())) {
                phase = SnapseedGesturePhase.Adjusting
            }
        }
        if (phase == SnapseedGesturePhase.Adjusting)
            selected?.let { active ->
                current.adjust(
                    active.key,
                    snapseedAdjustedValue(active.value, active.range, delta.x - anchor, 240.dp.toPx()),
                )
            }
        if (phase != SnapseedGesturePhase.Pending) indicator(change.position)
    }
}

@Composable
internal fun BoxScope.EditorPhoto(
    image: Bitmap,
    input: Bitmap,
    operation: StackOperation?,
    raw: Boolean,
    original: Boolean,
    gestures: Boolean,
    indicatorEnabled: Boolean,
    parameters: List<EditorParameter<*>>,
    selected: String?,
    onSelect: (String) -> Unit,
    onValue: (String, Float) -> Unit,
    onDrag: (Boolean) -> Unit,
    maskMode: Boolean,
    maskRadius: Float,
    maskAdd: Boolean,
    onMask: (List<NormalizedPoint>) -> Unit,
    pickingNeutral: Boolean,
    onNeutralPicked: () -> Unit,
    update: ((EditorState) -> EditorState) -> Unit,
) {
    val tool = operation?.tool
    val currentImage by rememberUpdatedState(image)
    val currentInput by rememberUpdatedState(input)
    val current by rememberUpdatedState(operation?.state)
    val actions by rememberUpdatedState(ParameterActions(parameters, selected, onSelect, onValue))
    val changeState by rememberUpdatedState(update)
    val changeMask by rememberUpdatedState(onMask)
    val finishPicker by rememberUpdatedState(onNeutralPicked)
    val drag by rememberUpdatedState(onDrag)
    val points = remember(operation?.id, maskMode) { mutableStateListOf<NormalizedPoint>() }
    var indicator by remember(operation?.id, maskMode, raw) { mutableStateOf<Offset?>(null) }
    val drawing = maskMode || tool == StackTool.Brush || tool == StackTool.Healing
    val freeCrop = tool == StackTool.Crop && current?.cropMode == CropMode.Free
    val direct =
        drawing ||
            freeCrop ||
            pickingNeutral ||
            tool == StackTool.Text ||
            tool == StackTool.Selective ||
            tool == StackTool.LensBlur ||
            tool == StackTool.Vignette
    val viewing = tool == null && !raw
    var zoom by remember(viewing) { mutableFloatStateOf(1f) }
    var translation by remember(viewing) { mutableStateOf(Offset.Zero) }
    val modifier =
        Modifier.fillMaxSize()
            .onSizeChanged {
                val rect = displayedImageRect(it.width.toFloat(), it.height.toFloat(), currentImage)
                translation = rect.clampPan(translation, zoom)
            }
            .pointerInput(viewing) {
                if (!viewing) return@pointerInput
                detectTapGestures(
                    onDoubleTap = { offset ->
                        zoom = if (zoom == 1f) 2.5f else 1f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val rect = displayedImageRect(size.width.toFloat(), size.height.toFloat(), currentImage)
                        translation = rect.clampPan((center - offset) * (zoom - 1f), zoom)
                    }
                )
            }
            .pointerInput(viewing) {
                if (!viewing) return@pointerInput
                detectTransformGestures { centroid, pan, scale, _ ->
                    val next = (zoom * scale).coerceIn(1f, 8f)
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val shift = centroid - center - (centroid - center - translation) * (next / zoom) + pan
                    val rect = displayedImageRect(size.width.toFloat(), size.height.toFloat(), currentImage)
                    translation = rect.clampPan(shift, next)
                    zoom = next
                }
            }
            .pointerInput(tool, maskMode, raw, freeCrop, pickingNeutral, gestures, original) {
                if (viewing || original) return@pointerInput
                if (!direct) {
                    if (gestures)
                        adjustParameters({ actions }) {
                            indicator = it
                            drag(it != null)
                        }
                    return@pointerInput
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val rect = displayedImageRect(size.width.toFloat(), size.height.toFloat(), currentImage)
                    if (!rect.contains(down.position)) return@awaitEachGesture
                    down.consume()
                    val state = current ?: return@awaitEachGesture
                    val start = rect.normalize(down.position)
                    val crop =
                        if (freeCrop) FreeCropDrag(state, start, 24.dp.toPx() / rect.width, 24.dp.toPx() / rect.height)
                        else null
                    if (pickingNeutral) {
                        val bitmap = currentInput
                        val pixel =
                            bitmap[
                                (start.x * (bitmap.width - 1)).roundToInt(), (start.y * (bitmap.height - 1)).roundToInt()]
                        changeState { it.neutralize(pixel) }
                        finishPicker()
                        return@awaitEachGesture
                    }
                    if (drawing) points.add(start)
                    if (!drawing && tool == StackTool.Selective) {
                        val selectedIndex =
                            state.selectivePoints.indexOfFirst {
                                (rect.position(NormalizedPoint(it.x, it.y)) - down.position).getDistance() <= 22.dp.toPx()
                            }
                        if (selectedIndex >= 0) changeState { it.selectPoint(selectedIndex) }
                        else changeState { it.copy(selectiveX = start.x, selectiveY = start.y) }
                    }
                    if (!drawing && tool == StackTool.Text) changeState { it.copy(textX = start.x, textY = start.y) }
                    var previous = down.position
                    var multiTouch = false
                    var completed = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (pointer.isConsumed) break
                            val point = rect.normalize(pointer.position)
                            val fingers = event.changes.count { it.pressed }
                            if (fingers > 1) multiTouch = true
                            when {
                                drawing && !multiTouch -> {
                                    if ((pointer.position - previous).getDistance() >= 1.5.dp.toPx()) {
                                        points.add(point)
                                        previous = pointer.position
                                    }
                                }
                                !drawing && tool == StackTool.LensBlur && fingers > 1 -> {
                                    val factor = event.calculateZoom()
                                    val rotation = event.calculateRotation() / 180f
                                    changeState {
                                        it.copy(
                                            lensBlurRadius = (it.lensBlurRadius * factor).coerceIn(0.05f, 1f),
                                            lensBlurAngle = (it.lensBlurAngle + rotation).coerceIn(-1f, 1f),
                                        )
                                    }
                                }
                                !multiTouch && !drawing ->
                                    when {
                                        crop != null -> changeState { crop.move(point) }
                                        tool == StackTool.Text -> changeState { it.copy(textX = point.x, textY = point.y) }
                                        tool == StackTool.Selective &&
                                            (pointer.position - down.position).getDistance() > 2.dp.toPx() ->
                                            changeState { it.copy(selectiveX = point.x, selectiveY = point.y) }
                                        tool == StackTool.LensBlur ->
                                            changeState { it.copy(lensBlurX = point.x, lensBlurY = point.y) }
                                        tool == StackTool.Vignette ->
                                            changeState { it.copy(vignetteX = point.x, vignetteY = point.y) }
                                    }
                            }
                            indicator = pointer.position
                            event.changes.forEach { it.consume() }
                            if (!pointer.pressed) {
                                completed = true
                                break
                            }
                        }
                        if (completed && drawing && !multiTouch && points.isNotEmpty()) {
                            val stroke = points.toList()
                            if (maskMode) changeMask(stroke) else changeState { it.addStroke(tool, stroke) }
                        }
                    } finally {
                        indicator = null
                        points.clear()
                    }
                }
            }
            .graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = translation.x
                translationY = translation.y
            }
    Image(image.asImageBitmap(), stringResource(R.string.fossin_preview), modifier, contentScale = ContentScale.Fit)
    if (drawing && !original) {
        val radius =
            when {
                maskMode -> maskRadius
                tool == StackTool.Brush -> current?.brushRadius
                else -> current?.healingRadius
            } ?: 0.05f
        Canvas(Modifier.fillMaxSize()) {
            if (points.isEmpty()) return@Canvas
            val rect = displayedImageRect(size.width, size.height, image)
            val width = minOf(rect.width, rect.height) * radius
            val color = if (maskMode && !maskAdd) Color(0xAAFF786C) else Color(0x8884E6C3)
            clipRect(rect.left, rect.top, rect.left + rect.width, rect.top + rect.height) {
                val head = rect.position(points.first())
                if (points.size == 1) drawCircle(color, width, head)
                else {
                    val path =
                        Path().apply {
                            moveTo(head.x, head.y)
                            for (i in 1 until points.size) {
                                val point = rect.position(points[i])
                                lineTo(point.x, point.y)
                            }
                        }
                    drawPath(path, color, style = Stroke(width * 2, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                drawCircle(Color.White, width, rect.position(points.last()), style = Stroke(1.dp.toPx()))
            }
        }
    }
    if (indicatorEnabled && !drawing) indicator?.let { StackGestureIndicator(it) }
}

internal fun EditorState.addStroke(tool: StackTool?, stroke: List<NormalizedPoint>): EditorState =
    when (tool) {
        StackTool.Brush ->
            copy(
                brushStrokes = brushStrokes + BrushStroke(stroke, brushRadius, brushExposure, brushSaturation, brushWarmth)
            )
        StackTool.Healing -> copy(healingStrokes = healingStrokes + HealingStroke(stroke, healingRadius, healingStrength))
        else -> this
    }

private fun EditorState.neutralize(pixel: Int): EditorState {
    val red = android.graphics.Color.red(pixel) / 255f
    val green = android.graphics.Color.green(pixel) / 255f
    val blue = android.graphics.Color.blue(pixel) / 255f
    return copy(
        warmth = ((blue - red) * 0.8f).coerceIn(-1f, 1f),
        tint = (((red + blue) * 0.5f - green) * 0.9f).coerceIn(-1f, 1f),
    )
}
