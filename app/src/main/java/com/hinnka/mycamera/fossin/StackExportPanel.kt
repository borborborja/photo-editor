package com.hinnka.mycamera.fossin

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hinnka.mycamera.R

@Composable
internal fun StackExportPanel(
    rawSource: Boolean,
    maxEdge: Int,
    preferences: PhotoEditorPreferences,
    onSize: (Int) -> Unit,
    onQuality: (Int) -> Unit,
    onMetadata: (PhotoEditorExportMetadata) -> Unit,
    onExport: () -> Unit,
    onExportAndDelete: () -> Unit,
    onExportPng: () -> Unit,
    onShare: () -> Unit,
    onEditablePackage: () -> Unit,
) {
    var options by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp)) {
        EditorActions {
            val padding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
            Button(onClick = onExport, contentPadding = padding) {
                Text(stringResource(R.string.editor_save_jpeg), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
            OutlinedButton(onClick = onShare, contentPadding = padding) {
                Text(stringResource(R.string.share), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { options = !options }
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val quality = stringResource(R.string.fossin_gesture_percent, preferences.jpegQuality)
            val policy = stringResource(preferences.metadata.labelRes)
            Text("JPEG $quality  ·  $policy", Modifier.weight(1f), style = type.bodyMedium, color = colors.onSurfaceVariant)
            Icon(Icons.Default.Settings, stringResource(R.string.settings), tint = colors.primary)
        }
        if (options) {
            Text(stringResource(R.string.editor_jpeg_quality), style = type.labelLarge)
            OptionsRow(
                listOf(80, 90, 96, 100),
                preferences.jpegQuality,
                {
                    stringResource(R.string.fossin_gesture_percent, it)
                },
                onQuality,
            )
            Text(stringResource(R.string.editor_metadata), style = type.labelLarge)
            OptionsRow(PhotoEditorExportMetadata.entries, preferences.metadata, { stringResource(it.labelRes) }, onMetadata)
        }
        Text(
            stringResource(if (rawSource) R.string.fossin_raw_export_size else R.string.photo_info_resolution),
            style = type.labelLarge,
        )
        SizeOptions(maxEdge, onSize)
        ExportOption(R.string.fossin_export_png, R.string.fossin_export_png_note, onExportPng)
        ExportOption(R.string.fossin_export_editable_package, R.string.fossin_export_package_message, onEditablePackage)
        HorizontalDivider(color = colors.surfaceVariant)
        TextButton(onClick = onExportAndDelete, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.fossin_export_photo_only), color = colors.error, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ExportOption(@StringRes title: Int, @StringRes hint: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    HorizontalDivider(color = colors.surfaceVariant)
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(title), color = colors.primary, style = MaterialTheme.typography.titleSmall)
        Text(stringResource(hint), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun ConfirmExportAndDelete(onPhotoOnly: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.editor_delete_project)) },
        text = { Text(stringResource(R.string.editor_export_delete)) },
        confirmButton = {
            TextButton(onClick = onPhotoOnly) {
                Text(stringResource(R.string.fossin_export_photo_only), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
