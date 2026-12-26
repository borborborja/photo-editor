package com.hinnka.mycamera.fossin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hinnka.mycamera.R
import com.hinnka.mycamera.ui.icons.AppIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StackLayersSheet(
    operations: List<StackOperation>,
    designCount: Int,
    rawDevelop: RawDevelopState?,
    onDismiss: () -> Unit,
    onEditRaw: () -> Unit,
    onEdit: (StackOperation) -> Unit,
    onMask: (StackOperation) -> Unit,
    onToggle: (String) -> Unit,
    onDuplicate: (String) -> Unit,
    onMove: (String, Int) -> Unit,
    onDelete: (String) -> Unit,
    onSaveDesign: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val atCapacity = designCount >= StackDesignStore.MAX_DESIGNS
    val canSave = !atCapacity && StackDesignStore.canSave(operations)
    var naming by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.fossin_layers), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Image, null, tint = colors.onSurfaceVariant)
                    Text(stringResource(R.string.fossin_original_layer), Modifier.weight(1f).padding(start = 12.dp))
                    if (rawDevelop != null) {
                        TextButton(onClick = onEditRaw) { Text(stringResource(R.string.fossin_raw_develop)) }
                    }
                }
            }
            itemsIndexed(operations, key = { _, operation -> operation.id }) { index, operation ->
                var menu by remember { mutableStateOf(false) }
                val id = operation.id
                val enabled = operation.enabled
                Surface(shape = RoundedCornerShape(14.dp), color = colors.surfaceContainer) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { onToggle(id) }) {
                            Icon(
                                if (enabled) AppIcons.Visibility else AppIcons.VisibilityOff,
                                stringResource(if (enabled) R.string.fossin_disable else R.string.fossin_enable),
                                tint = if (enabled) colors.primary else colors.onSurfaceVariant,
                            )
                        }
                        val edit = stringResource(R.string.fossin_edit)
                        Row(
                            Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = edit) { onEdit(operation) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                listOf((index + 1).toString(), stringResource(operation.tool.labelRes)).joinToString(" · "),
                                Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = if (enabled) colors.onSurface else colors.onSurfaceVariant,
                            )
                            if (operation.mask != null)
                                Icon(AppIcons.SelectAll, null, Modifier.size(18.dp), tint = colors.primary)
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(AppIcons.MoreHoriz, stringResource(R.string.more_options))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text(edit) },
                                    onClick = {
                                        menu = false
                                        onEdit(operation)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.fossin_mask)) },
                                    onClick = {
                                        menu = false
                                        onMask(operation)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.fossin_duplicate)) },
                                    onClick = {
                                        menu = false
                                        onDuplicate(id)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.fossin_move_up)) },
                                    enabled = index > 0,
                                    onClick = {
                                        menu = false
                                        onMove(id, -1)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.fossin_move_down)) },
                                    enabled = index < operations.lastIndex,
                                    onClick = {
                                        menu = false
                                        onMove(id, 1)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.fossin_delete), color = colors.error) },
                                    onClick = {
                                        menu = false
                                        onDelete(id)
                                    },
                                )
                            }
                        }
                    }
                }
            }
            if (!canSave && operations.isNotEmpty())
                item {
                    Text(
                        if (atCapacity) stringResource(R.string.editor_design_capacity, StackDesignStore.MAX_DESIGNS)
                        else stringResource(R.string.editor_design_files),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
        }
        if (canSave)
            Button(onClick = { naming = true }, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text(stringResource(R.string.fossin_save_design))
            }
    }
    if (naming) {
        var name by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text(stringResource(R.string.fossin_save_design)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.preset_name_label)) },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        naming = false
                        onSaveDesign(name)
                    },
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
