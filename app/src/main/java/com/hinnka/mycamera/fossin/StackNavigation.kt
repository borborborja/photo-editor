package com.hinnka.mycamera.fossin

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hinnka.mycamera.R
import com.hinnka.mycamera.ui.icons.AppIcons

@Composable
internal fun StackTopBar(
    canUndo: Boolean,
    canRedo: Boolean,
    original: Boolean,
    panoramaAvailable: Boolean,
    panoramaEnabled: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onHoldOriginal: (Boolean) -> Unit,
    onLayers: () -> Unit,
    onTogglePanorama: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onUndo, enabled = canUndo) {
            Icon(AppIcons.AutoMirroredOutlinedUndo, stringResource(R.string.fossin_undo))
        }
        IconButton(onClick = onRedo, enabled = canRedo) {
            Icon(AppIcons.AutoMirroredOutlinedUndo, stringResource(R.string.fossin_redo), Modifier.scale(-1f, 1f))
        }
        CompareButton(original, onHoldOriginal)
        if (panoramaAvailable) {
            IconButton(onClick = onTogglePanorama, modifier = Modifier.semantics { selected = panoramaEnabled }) {
                Icon(
                    AppIcons.Public,
                    stringResource(R.string.editor_panorama),
                    tint = if (panoramaEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        IconButton(onClick = onLayers) { Icon(AppIcons.Layers, stringResource(R.string.fossin_layers)) }
    }
}

@Composable
internal fun CompareButton(original: Boolean, onCompare: (Boolean) -> Unit) {
    val update by rememberUpdatedState(onCompare)
    val current by rememberUpdatedState(original)
    Box(
        Modifier.size(48.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                selected = original
                onClick {
                    update(!current)
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        update(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            update(false)
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            AppIcons.Visibility,
            stringResource(R.string.fossin_compare),
            tint = if (original) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
internal fun StackMainNavigation(selected: StackEditorTab, onSelected: (StackEditorTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    HorizontalDivider(color = colors.surfaceVariant)
    BoxWithConstraints(Modifier.fillMaxWidth().background(colors.surface).padding(4.dp)) {
        val measurer = rememberTextMeasurer()
        val titleStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
        val labelWidth = constraints.maxWidth / StackEditorTab.entries.size
        Row(Modifier.fillMaxWidth()) {
            StackEditorTab.entries.forEach { tab ->
                val (icon, label) =
                    when (tab) {
                        StackEditorTab.Styles -> AppIcons.FilterVintage to R.string.fossin_styles
                        StackEditorTab.Tools -> AppIcons.Tune to R.string.fossin_tools
                        StackEditorTab.Export -> AppIcons.Output to R.string.export
                    }
                val fullName = stringResource(label)
                val compactName =
                    when (tab) {
                        StackEditorTab.Tools -> stringResource(R.string.edit)
                        StackEditorTab.Export -> stringResource(R.string.save)
                        StackEditorTab.Styles -> fullName
                    }
                val fullWidth = measurer.measure(fullName, titleStyle, softWrap = false).size.width
                val short =
                    fullWidth > labelWidth &&
                        fullName != compactName &&
                        measurer.measure(compactName, titleStyle, softWrap = false).size.width < fullWidth
                val active = tab == selected
                val color = if (active) colors.primary else colors.onSurfaceVariant
                Column(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(active, role = Role.Tab) { onSelected(tab) }
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Box(
                        Modifier.size(54.dp, 26.dp)
                            .background(if (active) colors.primaryContainer else Color.Transparent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, null, Modifier.size(20.dp), tint = color)
                    }
                    Text(
                        if (short) compactName else fullName,
                        modifier = Modifier.fillMaxWidth().semantics { if (short) contentDescription = fullName },
                        color = color,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
internal fun StackToolGrid(
    expanded: Boolean,
    rawAvailable: Boolean,
    recent: List<StackTool>,
    favorites: List<StackTool>,
    onTool: (StackTool) -> Unit,
    onToggleFavorite: (StackTool) -> Unit,
) {
    var category by rememberSaveable { mutableStateOf(StackToolCategory.All) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    androidx.activity.compose.BackHandler(enabled = searching) {
        searching = false
        query = ""
    }
    val resources = LocalResources.current
    val term = remember(query) { searchText(query) }
    val visible =
        when (if (searching) StackToolCategory.All else category) {
            StackToolCategory.All -> StackTool.entries
            StackToolCategory.Recent -> recent
            StackToolCategory.Favorites -> favorites
            else -> StackTool.entries.filter { it.category == category }
        }.filter { tool ->
            (rawAvailable || tool != StackTool.RawDevelop) &&
                (!searching || searchText(resources.getString(tool.labelRes)).contains(term))
        }
    val categories =
        listOf(
            StackToolCategory.All,
            StackToolCategory.Enhance,
            StackToolCategory.Correct,
            StackToolCategory.Style,
            StackToolCategory.Recent,
            StackToolCategory.Favorites,
        )
    Column(if (expanded) Modifier.fillMaxSize() else Modifier.fillMaxWidth().heightIn(max = 314.dp)) {
        Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (searching) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f).padding(start = 12.dp, bottom = 6.dp).focusRequester(focus),
                    placeholder = { Text(stringResource(R.string.editor_search)) },
                    singleLine = true,
                )
                IconButton(
                    onClick = {
                        searching = false
                        query = ""
                    }
                ) {
                    Icon(Icons.Default.Close, stringResource(R.string.close))
                }
            } else {
                LazyRow(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    items(categories) { item ->
                        FilterChip(
                            selected = item == category,
                            onClick = { category = item },
                            label = { Text(stringResource(item.labelRes)) },
                        )
                    }
                }
                IconButton(onClick = { searching = true }) {
                    Icon(Icons.Default.Search, stringResource(R.string.editor_search))
                }
            }
        }
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f).padding(20.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(
                        when {
                            searching -> R.string.editor_no_tools
                            category == StackToolCategory.Recent -> R.string.fossin_tool_recent_empty
                            else -> R.string.fossin_tool_favorites_empty
                        }
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else
            androidx.compose.runtime.key(category, query) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(editorTileWidth()),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 8.dp, top = 2.dp),
                ) {
                    gridItems(visible, key = { it.name }) { tool ->
                        val favorite = tool in favorites
                        val action =
                            stringResource(if (favorite) R.string.remove_from_favorites else R.string.add_to_favorites)
                        val colors = MaterialTheme.colorScheme
                        Box(
                            Modifier.clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceContainer)
                                .combinedClickable(
                                    role = Role.Button,
                                    onClick = {
                                        if (searching) {
                                            searching = false
                                            query = ""
                                        }
                                        onTool(tool)
                                    },
                                    onLongClickLabel = action,
                                    onLongClick = { onToggleFavorite(tool) },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .heightIn(min = 78.dp)
                                        .padding(horizontal = 3.dp, vertical = 7.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
                            ) {
                                ToolIcon(tool, Modifier.size(23.dp), colors.primary)
                                Text(
                                    stringResource(tool.labelRes),
                                    color = colors.onSurface,
                                    style = MaterialTheme.typography.labelMedium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (favorite)
                                Icon(
                                    Icons.Default.Star,
                                    stringResource(R.string.favorite),
                                    Modifier.align(Alignment.TopEnd).padding(5.dp).size(12.dp),
                                    tint = colors.primary,
                                )
                        }
                    }
                    if (!searching)
                        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                            Text(
                                stringResource(R.string.fossin_tool_favorite_hint),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                }
            }
    }
}

/** Match the accents in labels such as “Viñeta” even on an unaccented keyboard. */
internal fun searchText(value: String): String =
    java.text.Normalizer.normalize(value.trim().lowercase(), java.text.Normalizer.Form.NFD).filterNot {
        it.category == CharCategory.NON_SPACING_MARK
    }
