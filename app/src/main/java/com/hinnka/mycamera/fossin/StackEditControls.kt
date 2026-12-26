package com.hinnka.mycamera.fossin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hinnka.mycamera.R
import com.hinnka.mycamera.ui.icons.AppIcons
import kotlin.math.roundToInt

/** Keep cancel and apply out of the scrollable tool area, even with large system fonts. */
@Composable
internal fun EditTopBar(
    tool: StackTool,
    original: Boolean,
    mask: Boolean,
    canConfirm: Boolean,
    onCompare: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    onMask: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) }
        Text(
            text = stringResource(if (mask) R.string.fossin_mask else tool.labelRes),
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        CompareButton(original, onCompare)
        if (tool != StackTool.RawDevelop) {
            IconButton(
                onClick = onMask,
                modifier = Modifier.background(if (mask) colors.secondaryContainer else Color.Transparent, CircleShape),
            ) {
                Icon(
                    AppIcons.SelectAll,
                    stringResource(R.string.fossin_mask),
                    tint = if (mask) colors.primary else colors.onSurface,
                )
            }
        }
        FilledIconButton(onClick = onConfirm, enabled = canConfirm) {
            Icon(Icons.Filled.Check, stringResource(R.string.fossin_apply))
        }
    }
}

@Composable
private fun EditorParameter<*>.valueText(): String =
    when (key) {
        "brightness",
        "raw-exposure" -> String.format(java.util.Locale.getDefault(), "%+.2f", value)
        "straighten" -> stringResource(R.string.fossin_rotation, (value * 15).roundToInt())
        "text-rotation" -> stringResource(R.string.fossin_rotation, (value * 45).roundToInt())
        "angle" -> stringResource(R.string.fossin_rotation, (value * 180).roundToInt())
        else -> stringResource(R.string.fossin_gesture_percent, (value * 100).roundToInt())
    }

@Composable
internal fun ParameterIndicator(parameter: EditorParameter<*>) {
    Surface(shape = RoundedCornerShape(14.dp), color = Color(0xE81B2020)) {
        Text(
            listOf(stringResource(parameter.labelRes), parameter.valueText()).joinToString("  "),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 14.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
internal fun <T> AdjustmentControls(
    parameters: List<EditorParameter<T>>,
    active: EditorParameter<T>,
    onSelect: (String) -> Unit,
    onValue: (Float) -> Unit,
    onReset: () -> Unit,
    onAuto: (() -> Unit)? = null,
) {
    val label = stringResource(active.labelRes)
    val displayValue = active.valueText()
    val list = rememberLazyListState()
    LaunchedEffect(active.key) {
        val index = parameters.indexOfFirst { it.key == active.key }
        val visible = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        if (
            index >= 0 &&
                (visible == null || visible.offset < 0 || visible.offset + visible.size > list.layoutInfo.viewportEndOffset)
        ) {
            list.scrollToItem(index)
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (parameters.size == 1) {
                Text(
                    label,
                    Modifier.weight(1f).padding(start = 12.dp),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                LazyRow(
                    Modifier.weight(1f),
                    state = list,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(parameters, key = { it.key }) { parameter ->
                        FilterChip(
                            selected = parameter.key == active.key,
                            onClick = { onSelect(parameter.key) },
                            label = { Text(stringResource(parameter.labelRes)) },
                        )
                    }
                }
            }
            if (onAuto != null) {
                TextButton(onClick = onAuto, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(stringResource(R.string.fossin_auto))
                }
            }
            IconButton(onClick = onReset) {
                Icon(AppIcons.RestartAlt, stringResource(R.string.crop_reset), Modifier.size(21.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val decrease = stringResource(R.string.fossin_decrease)
            IconButton(
                onClick = { onValue(active.step(-1)) },
                enabled = active.value > active.range.start,
                modifier = Modifier.semantics { contentDescription = decrease },
            ) {
                Box(
                    Modifier.size(16.dp, 2.dp).background(androidx.compose.material3.LocalContentColor.current, CircleShape)
                )
            }
            Slider(
                value = active.value.coerceIn(active.range),
                onValueChange = { onValue(it.coerceIn(active.range)) },
                valueRange = active.range,
                modifier =
                    Modifier.weight(1f).semantics {
                        contentDescription = label
                        stateDescription = displayValue
                    },
            )
            IconButton(onClick = { onValue(active.step(1)) }, enabled = active.value < active.range.endInclusive) {
                Icon(Icons.Default.Add, stringResource(R.string.fossin_increase))
            }
            Text(
                displayValue,
                Modifier.padding(end = 10.dp),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun RawWhiteBalanceSelector(state: RawDevelopState, select: (RawWhiteBalanceMode) -> Unit) {
    LazyRow(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(RawWhiteBalanceMode.entries) { mode ->
            val label =
                when (mode) {
                    RawWhiteBalanceMode.AsShot -> R.string.fossin_raw_as_shot
                    RawWhiteBalanceMode.Auto -> R.string.fossin_auto
                    RawWhiteBalanceMode.Manual -> R.string.fossin_raw_manual
                }
            FilterChip(
                selected = state.whiteBalanceMode == mode,
                onClick = { select(mode) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}
