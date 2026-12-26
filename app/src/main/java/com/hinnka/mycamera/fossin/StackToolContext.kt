package com.hinnka.mycamera.fossin

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hinnka.mycamera.R
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun StackToolContext(
    tool: StackTool,
    operation: StackOperation,
    previewBitmap: Bitmap?,
    onState: ((EditorState) -> EditorState) -> Unit,
    onImportOverlay: () -> Unit,
    onPickNeutral: () -> Unit,
) {
    when (tool) {
        StackTool.Color -> StackColorRangePicker(operation.state, onState)
        StackTool.ColorGrading -> StackColorGradingWheels(operation.state, onState)
        StackTool.Curves -> StackCurveEditor(operation.state, previewBitmap, onState)
        StackTool.WhiteBalance -> StackWhiteBalanceContext(onPickNeutral)
        StackTool.Crop -> StackCropModeRow(operation.state, onState)
        StackTool.LensBlur -> StackLensShapeRow(operation.state, onState)
        StackTool.Hdr -> StackHdrPresets(operation.state, onState)
        StackTool.DoubleExposure -> StackDoubleExposureContext(operation.state, onState, onImportOverlay)
        StackTool.Text -> StackTextEditor(operation.state, onState)
        StackTool.Frame -> StackFrameChooser(operation.state, onState)
        StackTool.Expand ->
            ChoiceRow(
                ExpandStyle.entries,
                operation.state.expandStyle,
                { style ->
                    when (style) {
                        ExpandStyle.Black -> R.string.fossin_expand_black
                        ExpandStyle.White -> R.string.fossin_expand_white
                        ExpandStyle.Warm -> R.string.fossin_expand_warm
                        ExpandStyle.Stretch -> R.string.fossin_expand_stretch
                    }
                },
            ) { value ->
                onState { it.copy(expandStyle = value) }
            }
        StackTool.Brush,
        StackTool.Healing -> RetouchContext(tool, operation.state, onState)
        StackTool.Selective -> SelectiveContext(operation.state, onState)
        StackTool.Vignette -> Hint(R.string.editor_drag_hint)
        StackTool.HeadPose -> Hint(R.string.fossin_head_pose_hint)
        else -> Unit
    }
}

@Composable
private fun StackColorRangePicker(state: EditorState, onState: ((EditorState) -> EditorState) -> Unit) {
    ChoiceRow(
        HslChannel.entries,
        state.colorHslChannel,
        { channel ->
            when (channel) {
                HslChannel.Red -> R.string.recipe_lch_red
                HslChannel.Orange -> R.string.recipe_lch_orange
                HslChannel.Yellow -> R.string.recipe_lch_yellow
                HslChannel.Green -> R.string.recipe_lch_green
                HslChannel.Cyan -> R.string.recipe_lch_cyan
                HslChannel.Blue -> R.string.recipe_lch_blue
                HslChannel.Purple -> R.string.recipe_lch_purple
                HslChannel.Magenta -> R.string.recipe_lch_magenta
            }
        },
    ) { value ->
        onState { it.copy(colorHslChannel = value) }
    }
}

@Composable
private fun StackColorGradingWheels(state: EditorState, onState: ((EditorState) -> EditorState) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StackColorWheel(R.string.fossin_grading_shadows, state.gradingShadowHue, state.gradingShadowAmount) {
                hue,
                amount ->
                onState { it.copy(gradingShadowHue = hue, gradingShadowAmount = amount) }
            }
            StackColorWheel(R.string.fossin_grading_midtones, state.gradingMidtoneHue, state.gradingMidtoneAmount) {
                hue,
                amount ->
                onState { it.copy(gradingMidtoneHue = hue, gradingMidtoneAmount = amount) }
            }
            StackColorWheel(R.string.fossin_grading_highlights, state.gradingHighlightHue, state.gradingHighlightAmount) {
                hue,
                amount ->
                onState { it.copy(gradingHighlightHue = hue, gradingHighlightAmount = amount) }
            }
        }
    }
}

@Composable
private fun StackColorWheel(@StringRes label: Int, hue: Float, amount: Float, onChanged: (Float, Float) -> Unit) {
    val update by rememberUpdatedState(onChanged)
    val description = stringResource(label)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ComposeCanvas(
            Modifier.size(82.dp)
                .semantics { contentDescription = description }
                .pointerInput(Unit) {
                    fun apply(point: Offset) {
                        val dx = point.x - size.width / 2f
                        val dy = point.y - size.height / 2f
                        val distance = kotlin.math.sqrt(dx * dx + dy * dy)
                        val value = (distance / (minOf(size.width, size.height) / 2f)).coerceIn(0f, 1f)
                        if (value < 0.06f) update(0f, 0f)
                        else update(((kotlin.math.atan2(dy, dx) / (2 * Math.PI) + 1) % 1).toFloat(), value)
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        apply(down.position)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed || change.isConsumed) break
                            apply(change.position)
                            change.consume()
                        }
                    }
                }
        ) {
            val radius = size.minDimension / 2f
            val stops = List(13) { Color.hsv((it % 12) * 30f, 0.90f, 0.95f) }
            drawCircle(Brush.sweepGradient(stops), radius)
            drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), radius = radius), radius)
            val angle = hue * 2 * Math.PI
            val cursor =
                center + Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat()) * (radius * amount)
            drawCircle(Color.Black, 5.dp.toPx(), cursor)
            drawCircle(Color.White, 3.dp.toPx(), cursor)
        }
        Text(description, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun StackCurveEditor(state: EditorState, bitmap: Bitmap?, onState: ((EditorState) -> EditorState) -> Unit) {
    var channel by rememberSaveable { mutableStateOf(CurveChannel.Master) }
    var histogram by remember(bitmap) { mutableStateOf(IntArray(48)) }
    LaunchedEffect(bitmap) {
        if (bitmap != null) histogram = withContext(Dispatchers.Default) { stackHistogram(bitmap) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            item {
                TextButton(onClick = { onState { it.copy(curves = it.curves + (channel to defaultCurvePoints)) } }) {
                    Text(stringResource(R.string.crop_reset))
                }
            }
            items(CurveChannel.entries) { item ->
                FilterChip(
                    selected = item == channel,
                    onClick = { channel = item },
                    label = {
                        Text(
                            stringResource(
                                when (item) {
                                    CurveChannel.Master -> R.string.fossin_curve_rgb
                                    CurveChannel.Red -> R.string.fossin_curve_red
                                    CurveChannel.Green -> R.string.fossin_curve_green
                                    CurveChannel.Blue -> R.string.fossin_curve_blue
                                    CurveChannel.Luminance -> R.string.fossin_curve_luminance
                                }
                            ),
                            fontSize = 12.sp,
                        )
                    },
                )
            }
        }
        StackHistogramCurve(
            channel = channel,
            points = state.curves[channel] ?: defaultCurvePoints,
            histogram = histogram,
            onPoints = { points -> onState { it.copy(curves = it.curves + (channel to points)) } },
        )
    }
}

@Composable
private fun StackHistogramCurve(
    channel: CurveChannel,
    points: List<CurvePoint>,
    histogram: IntArray,
    onPoints: (List<CurvePoint>) -> Unit,
) {
    val update by rememberUpdatedState(onPoints)
    val current by rememberUpdatedState(points)
    ComposeCanvas(
        Modifier.fillMaxWidth().height(122.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF18181C)).pointerInput(
            channel
        ) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                fun point(position: Offset) =
                    CurvePoint(
                        (position.x / size.width).coerceIn(0f, 1f),
                        (1f - position.y / size.height).coerceIn(0f, 1f),
                    )
                val start = point(down.position)
                var working = current
                val nearest =
                    working.indices.minBy { i ->
                        val dx = (working[i].x - start.x) * size.width
                        val dy = (working[i].y - start.y) * size.height
                        dx * dx + dy * dy
                    }
                val touch = Offset(working[nearest].x * size.width, (1f - working[nearest].y) * size.height)
                val index =
                    if ((touch - down.position).getDistance() <= 20.dp.toPx()) nearest
                    else {
                        val close = working.indexOfFirst { kotlin.math.abs(it.x - start.x) < 0.02f }
                        if (close >= 0) close
                        else {
                            working = (working + start).sortedBy(CurvePoint::x)
                            update(working)
                            working.indexOf(start)
                        }
                    }
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed || !change.pressed) break
                    val position = point(change.position)
                    val x =
                        when (index) {
                            0 -> 0f
                            working.lastIndex -> 1f
                            else -> {
                                val min = working[index - 1].x + 0.015f
                                val max = working[index + 1].x - 0.015f
                                if (min <= max) position.x.coerceIn(min, max) else working[index].x
                            }
                        }
                    working = working.toMutableList().also { it[index] = CurvePoint(x, position.y) }
                    update(working)
                    change.consume()
                }
            }
        }
    ) {
        val largest = histogram.maxOrNull()?.coerceAtLeast(1) ?: 1
        histogram.forEachIndexed { index, value ->
            val height = (value.toFloat() / largest * size.height * 0.75f).coerceAtLeast(1f)
            drawRect(
                Color(0xFF33333A),
                Offset(index * size.width / 48f, size.height - height),
                androidx.compose.ui.geometry.Size(size.width / 56f, height),
            )
        }
        for (index in 0 until points.lastIndex) {
            val a = points[index]
            val b = points[index + 1]
            drawLine(
                Color(0xFF84E6C3),
                Offset(a.x * size.width, (1f - a.y) * size.height),
                Offset(b.x * size.width, (1f - b.y) * size.height),
                strokeWidth = 3f,
            )
        }
        points.forEach { point ->
            drawCircle(Color.White, 3.dp.toPx(), Offset(point.x * size.width, (1f - point.y) * size.height))
        }
    }
}

private fun stackHistogram(bitmap: Bitmap): IntArray {
    val preview = scaledPreviewBitmap(bitmap, 256)
    val pixels = IntArray(preview.width * preview.height)
    preview.getPixels(pixels, 0, preview.width, 0, 0, preview.width, preview.height)
    if (preview !== bitmap) preview.recycle()
    return IntArray(48).also { bins ->
        pixels.forEach { pixel ->
            val luma =
                (android.graphics.Color.red(pixel) * 0.2126f +
                    android.graphics.Color.green(pixel) * 0.7152f +
                    android.graphics.Color.blue(pixel) * 0.0722f) / 255f
            bins[(luma * (bins.size - 1)).roundToInt().coerceIn(0, bins.lastIndex)]++
        }
    }
}

@Composable
private fun StackLensShapeRow(state: EditorState, onState: ((EditorState) -> EditorState) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LensBlurShape.values().forEach { shape ->
                FilterChip(
                    selected = state.lensBlurShape == shape,
                    onClick = { onState { it.copy(lensBlurShape = shape) } },
                    label = {
                        Text(
                            stringResource(
                                when (shape) {
                                    LensBlurShape.Radial -> R.string.fossin_radial
                                    LensBlurShape.Elliptical -> R.string.fossin_elliptical
                                    LensBlurShape.Linear -> R.string.fossin_linear
                                }
                            ),
                            fontSize = 12.sp,
                        )
                    },
                )
            }
        }
        Text(stringResource(R.string.fossin_lens_blur_gesture_hint), color = Color(0xFFA8A8AF), fontSize = 12.sp)
    }
}

@Composable
private fun StackCropModeRow(state: EditorState, onState: ((EditorState) -> EditorState) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(CropMode.values().toList()) { mode ->
                FilterChip(
                    selected = state.cropMode == mode,
                    onClick = {
                        onState {
                            if (
                                mode == CropMode.Free &&
                                    it.cropLeft == 0f &&
                                    it.cropRight == 1f &&
                                    it.cropTop == 0f &&
                                    it.cropBottom == 1f
                            ) {
                                it.copy(
                                    cropMode = mode,
                                    cropLeft = 0.1f,
                                    cropRight = 0.9f,
                                    cropTop = 0.1f,
                                    cropBottom = 0.9f,
                                )
                            } else it.copy(cropMode = mode)
                        }
                    },
                    label = { Text(stringResource(stackCropModeLabel(mode)), fontSize = 12.sp) },
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(onClick = { onState { it.copy(rotation = (it.rotation + 270) % 360) } }) {
                Text(stringResource(R.string.fossin_rotate_left), color = Color.White)
            }
            TextButton(onClick = { onState { it.copy(rotation = (it.rotation + 90) % 360) } }) {
                Text(stringResource(R.string.fossin_rotate_right), color = Color.White)
            }
        }
    }
}

@Composable
private fun StackWhiteBalanceContext(onPickNeutral: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        TextButton(onClick = onPickNeutral) {
            Text(stringResource(R.string.fossin_pick_neutral), color = Color(0xFF84E6C3))
        }
    }
}

@StringRes
private fun stackCropModeLabel(mode: CropMode): Int =
    when (mode) {
        CropMode.Original -> R.string.fossin_original
        CropMode.Free -> R.string.fossin_free
        CropMode.Square -> R.string.fossin_square
        CropMode.ThreeTwo -> R.string.fossin_three_two
        CropMode.FourThree -> R.string.fossin_four_three
        CropMode.FiveFour -> R.string.fossin_five_four
        CropMode.SevenFive -> R.string.fossin_seven_five
        CropMode.SixteenNine -> R.string.fossin_sixteen_nine
    }

@Composable
private fun StackHdrPresets(state: EditorState, onState: ((EditorState) -> EditorState) -> Unit) {
    val items =
        listOf(
            R.string.fossin_hdr_nature to 0.35f,
            R.string.fossin_hdr_people to 0.22f,
            R.string.fossin_hdr_fine to 0.55f,
            R.string.fossin_hdr_intense to 0.82f,
        )
    LazyRow(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items) { item ->
            FilterChip(
                selected = kotlin.math.abs((state.snapEffects[SnapEffect.HdrScape] ?: 0f) - item.second) < 0.04f,
                onClick = { onState { it.copy(snapEffects = it.snapEffects + (SnapEffect.HdrScape to item.second)) } },
                label = { Text(stringResource(item.first), fontSize = 12.sp) },
            )
        }
    }
}

@Composable
private fun StackDoubleExposureContext(
    state: EditorState,
    onState: ((EditorState) -> EditorState) -> Unit,
    onImportOverlay: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        TextButton(onClick = onImportOverlay) { Text(stringResource(R.string.fossin_import_overlay)) }
        if (state.overlayUri == null) Hint(R.string.fossin_overlay_hint)
        else {
            ChoiceRow(
                OverlayBlendMode.entries,
                state.overlayBlendMode,
                { mode ->
                    when (mode) {
                        OverlayBlendMode.Normal -> R.string.fossin_blend_normal
                        OverlayBlendMode.Lighten -> R.string.fossin_blend_lighten
                        OverlayBlendMode.Darken -> R.string.fossin_blend_darken
                        OverlayBlendMode.Multiply -> R.string.fossin_blend_multiply
                        OverlayBlendMode.Screen -> R.string.fossin_blend_screen
                        OverlayBlendMode.Overlay -> R.string.fossin_blend_overlay
                    }
                },
            ) { mode ->
                onState { it.copy(overlayBlendMode = mode) }
            }
        }
    }
}

@Composable
private fun StackTextEditor(state: EditorState, onState: ((EditorState) -> EditorState) -> Unit) {
    OutlinedTextField(
        value = state.text,
        onValueChange = { text -> onState { it.copy(text = text.take(2048)) } },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        label = { Text(stringResource(R.string.fossin_text_hint)) },
        maxLines = 3,
    )
    ChoiceRow(
        TextStyle.entries,
        state.textStyle,
        { style ->
            when (style) {
                TextStyle.Plain -> R.string.fossin_text_style_plain
                TextStyle.Bold -> R.string.fossin_text_style_bold
                TextStyle.Outline -> R.string.fossin_text_style_outline
                TextStyle.Neon -> R.string.fossin_text_style_neon
                TextStyle.Stamp -> R.string.fossin_text_style_stamp
                TextStyle.Typewriter -> R.string.fossin_text_style_typewriter
            }
        },
    ) { value ->
        onState { it.copy(textStyle = value) }
    }
    ChoiceRow(
        TextColor.entries,
        state.textColor,
        { color ->
            when (color) {
                TextColor.White -> R.string.fossin_text_white
                TextColor.Black -> R.string.fossin_text_black
                TextColor.Warm -> R.string.fossin_text_warm
                TextColor.Accent -> R.string.fossin_text_accent
            }
        },
    ) { value ->
        onState { it.copy(textColor = value) }
    }
    Hint(R.string.editor_drag_hint)
}

@Composable
private fun StackFrameChooser(state: EditorState, onState: ((EditorState) -> EditorState) -> Unit) {
    ChoiceRow(
        FrameStyle.entries,
        state.frameStyle,
        { style ->
            when (style) {
                FrameStyle.White -> R.string.fossin_frame_white
                FrameStyle.Black -> R.string.fossin_frame_black
                FrameStyle.Warm -> R.string.fossin_frame_warm
                FrameStyle.Gray -> R.string.fossin_frame_gray
                FrameStyle.Cream -> R.string.fossin_frame_cream
            }
        },
    ) { value ->
        onState { it.copy(frameStyle = value) }
    }
}

@Composable
private fun <T> ChoiceRow(choices: List<T>, selected: T, label: (T) -> Int, onClick: (T) -> Unit) {
    LazyRow(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(choices) { choice ->
            FilterChip(
                selected = selected == choice,
                onClick = { onClick(choice) },
                label = { Text(stringResource(label(choice))) },
            )
        }
    }
}

@Composable
private fun Hint(@StringRes label: Int) {
    Text(
        stringResource(label),
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun RetouchContext(tool: StackTool, state: EditorState, update: ((EditorState) -> EditorState) -> Unit) {
    val brush = tool == StackTool.Brush
    val hasStroke = if (brush) state.brushStrokes.isNotEmpty() else state.healingStrokes.isNotEmpty()
    Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Hint(R.string.editor_draw_hint) }
        TextButton(
            enabled = hasStroke,
            onClick = {
                update {
                    if (brush) it.copy(brushStrokes = it.brushStrokes.dropLast(1))
                    else it.copy(healingStrokes = it.healingStrokes.dropLast(1))
                }
            },
        ) {
            Text(stringResource(R.string.fossin_undo))
        }
    }
}

@Composable
private fun SelectiveContext(state: EditorState, update: ((EditorState) -> EditorState) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        TextButton(
            onClick = {
                update {
                    val points = it.selectivePoints.ifEmpty { listOf(it.primarySelective()) }
                    val next = EditorState(selectiveX = 0.35f, selectiveY = 0.35f).primarySelective()
                    it.copy(selectivePoints = points + next).selectPoint(points.size)
                }
            }
        ) {
            Text(stringResource(R.string.fossin_add_point))
        }
        TextButton(
            enabled = state.selectivePoints.size > 1,
            onClick = {
                update { it.copy(selectivePoints = it.selectivePoints.drop(1)).selectPoint(0) }
            },
        ) {
            Text(stringResource(R.string.fossin_delete))
        }
    }
    Hint(R.string.editor_drag_hint)
}

@Composable
internal fun StackMaskControls(
    advanced: Boolean,
    hasMask: Boolean,
    addMode: Boolean,
    overlayVisible: Boolean,
    feather: Float,
    brushSize: Float,
    brushHardness: Float,
    onAdd: () -> Unit,
    onSubtract: () -> Unit,
    onAdvanced: () -> Unit,
    onInvert: () -> Unit,
    onOverlay: () -> Unit,
    onFeather: (Float) -> Unit,
    onBrushSize: (Float) -> Unit,
    onBrushHardness: (Float) -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
) {
    var control by rememberSaveable { mutableIntStateOf(0) }
    if (!advanced) {
        Hint(R.string.fossin_mask_auto_hint)
        TextButton(onClick = onAdvanced, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(stringResource(R.string.fossin_mask_advanced))
        }
    } else {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(selected = addMode, onClick = onAdd, label = { Text(stringResource(R.string.fossin_mask_add)) })
            FilterChip(
                selected = !addMode,
                enabled = hasMask,
                onClick = onSubtract,
                label = { Text(stringResource(R.string.fossin_mask_subtract)) },
            )
            TextButton(onClick = onInvert, enabled = hasMask) { Text(stringResource(R.string.fossin_mask_invert)) }
            FilterChip(
                selected = overlayVisible,
                onClick = onOverlay,
                label = { Text(stringResource(R.string.fossin_mask_overlay)) },
            )
        }
        val labels = listOf(R.string.fossin_mask_brush_size, R.string.fossin_mask_brush_softness, R.string.editor_feather)
        ChoiceRow(if (hasMask) labels else labels.take(2), labels[control], { it }) { control = labels.indexOf(it) }
        val value =
            when (control) {
                0 -> brushSize
                1 -> 1f - brushHardness
                else -> feather
            }
        val label = stringResource(labels[control])
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Slider(
                value = value,
                modifier = Modifier.weight(1f).semantics { contentDescription = label },
                valueRange =
                    when (control) {
                        0 -> 0.01f..0.35f
                        1 -> 0f..1f
                        else -> 0f..0.4f
                    },
                onValueChange = {
                    when (control) {
                        0 -> onBrushSize(it)
                        1 -> onBrushHardness(1f - it)
                        else -> onFeather(it)
                    }
                },
            )
            Text(
                stringResource(R.string.fossin_gesture_percent, (value * 100).roundToInt()),
                Modifier.padding(start = 12.dp),
            )
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(
            onClick = {
                control = 0
                onClear()
            },
            enabled = hasMask,
        ) {
            Text(stringResource(R.string.editor_mask_clear))
        }
        TextButton(onClick = onDone) { Text(stringResource(R.string.close)) }
    }
}
