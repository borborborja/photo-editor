package com.hinnka.mycamera.fossin

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/** Measure below the toolbar and inside system insets, including the on-screen keyboard. */
@Composable
internal fun EditorWorkspace(
    searchingWithKeyboard: Boolean,
    photo: @Composable BoxScope.() -> Unit,
    controls: @Composable (expanded: Boolean) -> Unit,
    navigation: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Don't move the focused text field to a new composition when the keyboard reduces the available height.
        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val wide = maxWidth >= 840.dp || (maxWidth >= 560.dp && landscape)
        if (wide) {
            val panelWidth = (maxWidth * 0.43f).coerceIn(300.dp, 448.dp)
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight().clipToBounds(), Alignment.Center, content = photo)
                VerticalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                Column(Modifier.width(panelWidth).fillMaxHeight().background(MaterialTheme.colorScheme.surface)) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        controls(true)
                    }
                    navigation()
                }
            }
        } else {
            // Reserve enough height for the image when a large font wraps the panel labels.
            val panelHeight =
                if (searchingWithKeyboard) (maxHeight * 0.86f).coerceAtLeast(152.dp)
                else (maxHeight * 0.58f).coerceAtLeast(92.dp)
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds(), Alignment.Center, content = photo)
                Box(Modifier.fillMaxWidth().heightIn(max = panelHeight)) {
                    controls(false)
                }
                navigation()
            }
        }
    }
}

/** Keep the labels of the library and export actions intact, including translations and enlarged fonts. */
@Composable
internal fun EditorActions(content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxWidth()) { buttons, constraints ->
        val gap = 10.dp.roundToPx()
        val width = constraints.maxWidth
        val natural = buttons.map { it.maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(width) }
        val spare = width - natural.sum() - gap * (buttons.size - 1)
        val horizontal = spare >= 0
        val children = buttons.mapIndexed { i, child ->
            val w = if (horizontal) natural[i] + spare / buttons.size else width
            child.measure(Constraints.fixedWidth(w))
        }
        val height =
            if (horizontal) children.maxOfOrNull { it.height } ?: 0
            else children.sumOf { it.height } + gap * (buttons.size - 1)
        layout(width, height) {
            var next = 0
            children.forEach { child ->
                if (horizontal) child.placeRelative(next, (height - child.height) / 2) else child.placeRelative(0, next)
                next += (if (horizontal) child.width else child.height) + gap
            }
        }
    }
}

/** Reserve roughly six em for each label while preserving room for two columns on compact phones. */
@Composable
internal fun editorTileWidth() =
    with(LocalDensity.current) {
        (MaterialTheme.typography.labelMedium.fontSize.toDp() * 6f).coerceIn(80.dp, 144.dp)
    }
