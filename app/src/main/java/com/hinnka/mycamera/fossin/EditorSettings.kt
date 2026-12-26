package com.hinnka.mycamera.fossin

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hinnka.mycamera.BuildConfig
import com.hinnka.mycamera.R
import com.hinnka.mycamera.update.AppUpdateManager
import com.hinnka.mycamera.update.AppUpdateRelease
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun PhotoEditorSettingsScreen(
    preferences: PhotoEditorPreferences,
    preferencesRepository: PhotoEditorPreferencesRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var release by remember { mutableStateOf<AppUpdateRelease?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    fun notifyUser(message: Int) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    fun update(transform: (PhotoEditorPreferences) -> PhotoEditorPreferences) {
        scope.launch {
            if (readEditorMedia { preferencesRepository.update(transform) } == null)
                notifyUser(R.string.editor_action_failed)
        }
    }

    fun checkOrDownload(selected: AppUpdateRelease?) {
        if (checking) return
        checking = true
        scope.launch {
            try {
                if (selected == null) {
                    release = AppUpdateManager.checkForUpdate()
                    if (release == null) notifyUser(R.string.update_no_update)
                } else {
                    val apk = AppUpdateManager.downloadApk(context, selected)
                    if (!AppUpdateManager.startInstall(context, apk)) notifyUser(R.string.update_install_permission_hint)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notifyUser(R.string.update_failed)
            } finally {
                checking = false
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                Text(
                    stringResource(R.string.settings),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SettingsSection(stringResource(R.string.editor_theme)) {
                    OptionsRow(
                        PhotoEditorThemeMode.entries,
                        preferences.theme,
                        { mode ->
                            stringResource(
                                when (mode) {
                                    PhotoEditorThemeMode.System -> R.string.gallery_system
                                    PhotoEditorThemeMode.Light -> R.string.settings_widget_theme_light
                                    PhotoEditorThemeMode.Dark -> R.string.settings_widget_theme_dark
                                }
                            )
                        },
                    ) { mode ->
                        update { it.copy(theme = mode) }
                    }
                }
                SettingsSection(stringResource(R.string.edit)) {
                    SettingsToggle(R.string.editor_gestures, preferences.gesturesEnabled) { value ->
                        update { it.copy(gesturesEnabled = value) }
                    }
                    SettingsNote(R.string.editor_gesture_hint)
                    SettingsToggle(R.string.editor_touch, preferences.touchIndicatorEnabled) { value ->
                        update { it.copy(touchIndicatorEnabled = value) }
                    }
                    SettingsToggle(R.string.editor_haptics, preferences.hapticsEnabled) { value ->
                        update { it.copy(hapticsEnabled = value) }
                    }
                }
                SettingsSection(stringResource(R.string.fossin_export)) {
                    SettingsLabel(R.string.photo_info_resolution)
                    SizeOptions(preferences.exportMaxEdge) { value -> update { it.copy(exportMaxEdge = value) } }
                    SettingsLabel(R.string.fossin_raw_export_size)
                    SizeOptions(preferences.rawExportMaxEdge) { value -> update { it.copy(rawExportMaxEdge = value) } }
                    SettingsLabel(R.string.editor_jpeg_quality)
                    OptionsRow(
                        listOf(80, 90, 96, 100),
                        preferences.jpegQuality,
                        {
                            stringResource(R.string.fossin_gesture_percent, it)
                        },
                    ) { value ->
                        update { it.copy(jpegQuality = value) }
                    }
                    SettingsLabel(R.string.editor_metadata)
                    PhotoEditorExportMetadata.entries.forEach { mode ->
                        val label = mode.labelRes
                        val active = mode == preferences.metadata
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(active, role = Role.RadioButton) {
                                update { it.copy(metadata = mode) }
                            },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            androidx.compose.material3.RadioButton(selected = active, onClick = null)
                            Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    SettingsNote(R.string.editor_pano_metadata)
                }
                SettingsSection(stringResource(R.string.editor_storage)) {
                    SettingsNote(R.string.editor_saved_locally)
                    OutlinedButton(onClick = { confirmClear = true }, enabled = !clearing && !checking) {
                        Text(stringResource(R.string.editor_clear_cache))
                    }
                }
                SettingsSection(stringResource(R.string.app_name)) {
                    Text(stringResource(R.string.settings_check_update_description, BuildConfig.VERSION_NAME))
                    SettingsNote(R.string.editor_about)
                    OutlinedButton(onClick = { checkOrDownload(null) }, enabled = !checking && !clearing) {
                        Text(
                            stringResource(
                                if (checking) R.string.settings_check_update_running else R.string.settings_check_update
                            )
                        )
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.editor_clear_cache)) },
            text = { Text(stringResource(R.string.editor_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        clearing = true
                        scope.launch {
                            val ok = readEditorMedia { preferencesRepository.clearTransientData() } == true
                            clearing = false
                            notifyUser(if (ok) R.string.editor_cleared else R.string.editor_action_failed)
                        }
                    }
                ) {
                    Text(stringResource(R.string.settings_baseline_clear))
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    release?.let { available ->
        AlertDialog(
            onDismissRequest = { release = null },
            title = { Text(listOfNotNull(stringResource(R.string.app_name), available.versionName).joinToString(" ")) },
            text = { Text(stringResource(R.string.update_source_disclosure)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        release = null
                        checkOrDownload(available)
                    }
                ) {
                    Text(stringResource(R.string.update_install_now))
                }
            },
            dismissButton = { TextButton(onClick = { release = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                title,
                Modifier.semantics { heading() },
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            content()
        }
    }
}

@Composable
private fun SettingsNote(label: Int) {
    Text(
        stringResource(label),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun SettingsLabel(label: Int) {
    Text(stringResource(label), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun SettingsToggle(label: Int, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
internal fun SizeOptions(value: Int, change: (Int) -> Unit) {
    OptionsRow(
        listOf(0, 4096, 2048),
        value,
        { edge ->
            stringResource(
                when (edge) {
                    4096 -> R.string.fossin_raw_export_4k
                    2048 -> R.string.fossin_raw_export_2k
                    else -> R.string.fossin_original
                }
            )
        },
        change,
    )
}

@Composable
internal fun <T> OptionsRow(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    change: (T) -> Unit,
) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = selected == option, onClick = { change(option) }, label = { Text(label(option)) })
        }
    }
}

internal val PhotoEditorExportMetadata.labelRes: Int
    get() =
        when (this) {
            PhotoEditorExportMetadata.Preserve -> R.string.editor_preserve
            PhotoEditorExportMetadata.RemoveLocation -> R.string.editor_no_location
            PhotoEditorExportMetadata.Minimal -> R.string.editor_minimal
        }
