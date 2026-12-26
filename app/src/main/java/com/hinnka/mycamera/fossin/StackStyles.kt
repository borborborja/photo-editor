package com.hinnka.mycamera.fossin

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hinnka.mycamera.R
import com.hinnka.mycamera.lut.LutImageProcessor
import com.hinnka.mycamera.lut.LutParser
import com.hinnka.mycamera.ui.icons.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal suspend fun bundledLooks(context: Context): List<LutChoice> =
    withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val locale = context.resources.configuration.locales[0]
        LutParser.listAvailableLuts(app).mapNotNull { info ->
            if (info.fileName.isBlank()) return@mapNotNull null
            LutChoice(
                info.getName(locale),
                lazy { LutParser.parseFromAssets(app, info.fileName) },
                info.id,
                info.nameMap.values,
            )
        }
    }

/** New projects refer to the ID. A translated display name is only a fallback for older projects. */
internal fun EditorState.resolveBuiltIn(choices: List<LutChoice>): EditorState {
    if (lut != null || lutUri != null) return this
    val match =
        when {
            lutId != null -> choices.firstOrNull { it.id == lutId }
            lutName != null -> choices.firstOrNull { it.name == lutName || lutName in it.aliases }
            else -> null
        } ?: return this
    return copy(lut = match, lutName = match.name, lutId = match.id)
}

/** Lazily render only visible tiles. Each photo has one small source and one cache. */
internal class StylePreviews(
    private val processor: LutImageProcessor,
    private val renderMutex: Mutex,
) {
    private val results = mutableMapOf<Any, Bitmap>()
    // Only one thumbnail may queue for the shared renderer. Sliders and export can go next.
    private val thumbnailQueue = Mutex()
    private var sample: Bitmap? = null

    suspend fun get(image: Bitmap, style: StylePreset, lut: LutChoice?): Bitmap {
        val key = lut ?: style
        return thumbnailQueue.withLock {
            results[key]?.let {
                return@withLock it
            }
            val small = sample ?: withContext(Dispatchers.Default) { scaledPreviewBitmap(image, 168) }.also { sample = it }
            val result = renderMutex.withLock {
                renderEditorBitmap(processor, small, EditorState(style = style, lut = lut))
            }
            results[key] = result
            result
        }
    }
}

private enum class LookGroup {
    Styles,
    Luts,
    Saved,
}

@Composable
internal fun StackStylesPanel(
    image: Bitmap,
    previews: StylePreviews,
    builtIns: List<LutChoice>,
    designs: List<StackDesign>,
    current: EditorState?,
    onImport: () -> Unit,
    onSelect: (StylePreset, LutChoice?) -> Unit,
    onApplyDesign: (List<StackOperation>) -> Unit,
    onDeleteDesign: (String) -> Unit = {},
    showSaved: Boolean = false,
    onSavedShown: () -> Unit = {},
) {
    var group by rememberSaveable { mutableStateOf(if (current?.lut != null) LookGroup.Luts else LookGroup.Styles) }
    var confirmDelete by rememberSaveable { mutableStateOf<String?>(null) }
    val shape = RoundedCornerShape(14.dp)
    LaunchedEffect(designs.size, showSaved) {
        if (group == LookGroup.Saved && designs.isEmpty()) group = LookGroup.Styles
        if (showSaved && designs.isNotEmpty()) {
            group = LookGroup.Saved
            onSavedShown()
        }
    }
    designs
        .firstOrNull { it.id == confirmDelete }
        ?.let { design ->
            AlertDialog(
                onDismissRequest = { confirmDelete = null },
                title = { Text(stringResource(R.string.preset_delete_confirm)) },
                text = { Text(design.name) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmDelete = null
                            onDeleteDesign(design.id)
                        }
                    ) {
                        Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        LazyRow(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
        ) {
            item {
                FilterChip(
                    selected = group == LookGroup.Styles,
                    onClick = { group = LookGroup.Styles },
                    label = { Text(stringResource(R.string.fossin_styles)) },
                )
            }
            item {
                FilterChip(
                    selected = group == LookGroup.Luts,
                    onClick = { group = LookGroup.Luts },
                    label = { Text(stringResource(R.string.recipe_param_lut_intensity)) },
                )
            }
            if (designs.isNotEmpty())
                item {
                    FilterChip(
                        selected = group == LookGroup.Saved,
                        onClick = { group = LookGroup.Saved },
                        label = { Text(stringResource(R.string.preset_title)) },
                    )
                }
            item {
                TextButton(
                    onClick = {
                        group = LookGroup.Luts
                        onImport()
                    }
                ) {
                    Text(stringResource(R.string.fossin_import_lut))
                }
            }
        }
        androidx.compose.runtime.key(group) {
            LazyRow(
                Modifier.fillMaxWidth().height(88.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                when (group) {
                    LookGroup.Styles ->
                        items(StylePreset.entries.filter { it != StylePreset.None }) { style ->
                            StyleTile(
                                image,
                                previews,
                                stringResource(style.labelRes),
                                style,
                                null,
                                current?.style == style && current.lut == null,
                            ) {
                                onSelect(style, null)
                            }
                        }
                    LookGroup.Luts -> {
                        val imported = current?.lut?.takeIf { current.lutUri != null }
                        if (imported != null)
                            item {
                                StyleTile(image, previews, imported.name, StylePreset.None, imported, true) {}
                            }
                        items(builtIns, key = { it.id ?: it.name }) { lut ->
                            StyleTile(image, previews, lut.name, StylePreset.None, lut, current?.lutId == lut.id) {
                                onSelect(StylePreset.None, lut)
                            }
                        }
                    }
                    LookGroup.Saved ->
                        items(designs.asReversed()) { design ->
                            Column(
                                Modifier.width((editorTileWidth() + 24.dp).coerceAtLeast(128.dp))
                                    .height(88.dp)
                                    .clip(shape)
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .clickable(role = Role.Button) { onApplyDesign(design.operations) }
                                    .padding(start = 12.dp, end = 4.dp, bottom = 8.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Icon(AppIcons.Layers, null, tint = MaterialTheme.colorScheme.primary)
                                    IconButton(onClick = { confirmDelete = design.id }) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            stringResource(R.string.delete),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(
                                    design.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                }
            }
        }
    }
}

@Composable
private fun StyleTile(
    image: Bitmap,
    previews: StylePreviews,
    name: String,
    style: StylePreset,
    lut: LutChoice?,
    active: Boolean,
    onClick: () -> Unit,
) {
    var preview by remember(image, style, lut) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(image, style, lut) { preview = readEditorMedia { previews.get(image, style, lut) } }
    val shape = RoundedCornerShape(12.dp)
    val border = if (active) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier
    Box(
        Modifier.width((editorTileWidth() + 12.dp).coerceAtLeast(92.dp))
            .height(88.dp)
            .then(border)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .semantics { selected = active }
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Image(
            (preview ?: image).asImageBitmap(),
            null,
            Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alpha = if (preview == null) 0.35f else 1f,
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 1f to Color(0xE6000000))))
        Text(
            name,
            Modifier.align(Alignment.BottomStart).padding(horizontal = 7.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
