package com.hinnka.mycamera.fossin

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hinnka.mycamera.R
import com.hinnka.mycamera.gallery.GalleryRepository
import com.hinnka.mycamera.ui.icons.AppIcons
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val FOSSIN_LIBRARY_PREFERENCES = "fossin_library_preferences"
private const val FOSSIN_LIBRARY_ENTRIES = "recent_entries"
private const val FOSSIN_LIBRARY_MAX_ENTRIES = 72

internal enum class FossinLibraryKind(@param:StringRes val labelRes: Int) {
    Imported(R.string.fossin_library_imported),
    Edited(R.string.fossin_library_edited),
    Camera(R.string.fossin_library_camera_photo),
}

internal data class FossinLibraryItem(
    val uri: Uri,
    val kind: FossinLibraryKind,
    val timestamp: Long,
    val name: String? = null,
)

/**
 * Small local-only index for photos the editor has opened or exported. Camera photos are intentionally read from the camera
 * gallery instead, so this never tries to duplicate them.
 */
internal object FossinLibraryStore {
    fun entries(context: Context): List<FossinLibraryItem> {
        val prefs =
            context.applicationContext.getSharedPreferences(
                FOSSIN_LIBRARY_PREFERENCES,
                Context.MODE_PRIVATE,
            )
        return prefs
            .getStringSet(FOSSIN_LIBRARY_ENTRIES, emptySet())
            .orEmpty()
            .mapNotNull(::decode)
            .sortedByDescending(FossinLibraryItem::timestamp)
    }

    fun forget(context: Context, uri: Uri) {
        val remaining = entries(context).filterNot { it.uri == uri }.map(::encode).toSet()
        context.applicationContext.getSharedPreferences(FOSSIN_LIBRARY_PREFERENCES, Context.MODE_PRIVATE).edit {
            putStringSet(FOSSIN_LIBRARY_ENTRIES, remaining)
        }
    }

    /** One-shot VIEW grants expire on return to the sender. The pinned project remains usable. */
    suspend fun record(context: Context, uri: Uri, kind: FossinLibraryKind) {
        if (uri.scheme != "content") return
        readEditorMedia {
            withContext(Dispatchers.IO) {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                val entry = FossinLibraryItem(uri, kind, System.currentTimeMillis(), displayName(context, uri))
                val encoded =
                    (listOf(entry) + entries(context).filterNot { it.uri == uri })
                        .take(FOSSIN_LIBRARY_MAX_ENTRIES)
                        .map(::encode)
                        .toSet()
                context.applicationContext.getSharedPreferences(FOSSIN_LIBRARY_PREFERENCES, Context.MODE_PRIVATE).edit {
                    putStringSet(FOSSIN_LIBRARY_ENTRIES, encoded)
                }
            }
        }
    }

    /** Filter old entries for which Android no longer grants read access, in a single binder call. */
    fun availableEntries(context: Context): List<FossinLibraryItem> {
        val grants =
            context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.mapTo(hashSetOf()) { it.uri }
        return entries(context).filter { it.uri in grants || it.uri.scheme == "file" }
    }

    private fun encode(entry: FossinLibraryItem): String =
        listOf(
                entry.timestamp.toString(),
                entry.kind.name,
                Uri.encode(entry.uri.toString()),
                Uri.encode(entry.name.orEmpty()),
            )
            .joinToString("|")

    private fun decode(value: String): FossinLibraryItem? = runCatching {
        val parts = value.split('|', limit = 4)
        FossinLibraryItem(
            uri = Uri.decode(parts[2]).toUri(),
            kind = FossinLibraryKind.valueOf(parts[1]),
            timestamp = parts[0].toLong(),
            name = parts.getOrNull(3)?.let(Uri::decode)?.takeIf(String::isNotBlank),
        )
    }
        .getOrNull()
}

@Composable
internal fun StackEditorHall(
    onImport: () -> Unit,
    onImportPackage: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProject: (StackProjectSummary) -> Unit,
    onOpenLibraryPhoto: (Uri, String?) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val hasCamera = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    val scope = rememberCoroutineScope()
    var projects by remember { mutableStateOf<List<StackProjectSummary>>(emptyList()) }
    var recentPhotos by remember { mutableStateOf<List<FossinLibraryItem>>(emptyList()) }
    var cameraPhotos by remember { mutableStateOf<List<FossinLibraryItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var revision by remember { mutableIntStateOf(0) }
    var rename by remember { mutableStateOf<StackProjectSummary?>(null) }
    var delete by remember { mutableStateOf<StackProjectSummary?>(null) }

    fun modifyProject(action: suspend () -> Boolean) {
        scope.launch {
            if (readEditorMedia(action) == true) revision++
            else Toast.makeText(context, R.string.editor_action_failed, Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) revision++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val locale = LocalResources.current.configuration.locales[0]
    LaunchedEffect(revision, locale) {
        if (revision == 0) return@LaunchedEffect
        val library =
            withContext(Dispatchers.IO) {
                val saved = StackProjectStore.list(context)
                val camera = readEditorMedia {
                    val dateFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
                    GalleryRepository(context.applicationContext)
                        .getPhotosPage(0, 36)
                        .filter { it.isImage }
                        .distinctBy { it.uri }
                        .map { photo ->
                            val kind =
                                if (photo.metadata?.isImported == true) FossinLibraryKind.Imported
                                else FossinLibraryKind.Camera
                            // Internal captures all use the same filename. Give each a useful library and project title.
                            val title =
                                if (photo.uri.scheme == "file" && photo.displayName.startsWith("original.")) {
                                    dateFormat.format(Date(photo.dateAdded))
                                } else photo.displayName
                            FossinLibraryItem(photo.uri, kind, photo.dateAdded, title)
                        }
                }
                    .orEmpty()
                Triple(saved, readEditorMedia { FossinLibraryStore.availableEntries(context) }.orEmpty().take(36), camera)
            }
        projects = library.first
        recentPhotos = library.second
        cameraPhotos = library.third
        loading = false
    }

    val empty = projects.isEmpty() && recentPhotos.isEmpty() && cameraPhotos.isEmpty()
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(38.dp).background(colors.primary, RoundedCornerShape(12.dp)), Alignment.Center) {
                            Icon(AppIcons.Layers, null, tint = colors.onPrimary)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                stringResource(R.string.fossin_library_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Filled.Settings, stringResource(R.string.settings))
                        }
                    }
                }
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (empty && !loading) {
                            Text(
                                stringResource(R.string.fossin_empty_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Button(
                            onClick = onImport,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Icon(AppIcons.AddPhotoAlternate, null)
                            Text(
                                stringResource(R.string.fossin_import),
                                Modifier.padding(start = 10.dp),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        EditorActions {
                            if (hasCamera) {
                                LibraryAction(AppIcons.CameraAlt, R.string.fossin_library_camera_photo, onOpenCamera)
                            }
                            LibraryAction(AppIcons.Article, R.string.editor_open_project, onImportPackage)
                        }
                    }
                }
                if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) }
                if (empty && !loading)
                    item {
                        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            SampleCard { onOpenLibraryPhoto(samplePhotoUri(context), null) }
                            Text(
                                stringResource(R.string.editor_saved_locally),
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                if (projects.isNotEmpty())
                    item {
                        LibrarySection(R.string.fossin_library_projects) {
                            items(projects, key = StackProjectSummary::id) { project ->
                                PhotoCard(
                                    uri = project.previewUri ?: project.uri,
                                    title = project.title,
                                    project = project,
                                    onOpen = { onOpenProject(project) },
                                    onRename = { rename = project },
                                    onRemove = { delete = project },
                                )
                            }
                        }
                    }
                if (recentPhotos.isNotEmpty())
                    item {
                        LibrarySection(R.string.fossin_library_recent) {
                            items(recentPhotos, key = { it.uri.toString() }) { entry ->
                                PhotoCard(
                                    uri = entry.uri,
                                    title = entry.name ?: stringResource(entry.kind.labelRes),
                                    subtitle = entry.name?.let { stringResource(entry.kind.labelRes) },
                                    onOpen = { onOpenLibraryPhoto(entry.uri, entry.name) },
                                    onRemove = {
                                        FossinLibraryStore.forget(context, entry.uri)
                                        recentPhotos = recentPhotos - entry
                                    },
                                )
                            }
                        }
                    }
                if (cameraPhotos.isNotEmpty())
                    item {
                        val title =
                            if (cameraPhotos.any { it.kind == FossinLibraryKind.Imported }) R.string.gallery
                            else R.string.fossin_library_camera_photos
                        LibrarySection(title) {
                            items(cameraPhotos, key = { it.uri.toString() }) { entry ->
                                PhotoCard(
                                    uri = entry.uri,
                                    title = entry.name ?: stringResource(entry.kind.labelRes),
                                    subtitle = entry.name?.let { stringResource(entry.kind.labelRes) },
                                    onOpen = { onOpenLibraryPhoto(entry.uri, entry.name) },
                                )
                            }
                        }
                    }
            }
        }
    }
    delete?.let { project ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text(stringResource(R.string.editor_delete_project)) },
            text = { Text(stringResource(R.string.editor_delete_project_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        delete = null
                        modifyProject { StackProjectStore.delete(context, project.id) }
                    }
                ) {
                    Text(stringResource(R.string.delete), color = colors.error)
                }
            },
            dismissButton = { TextButton(onClick = { delete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    rename?.let { project ->
        var name by rememberSaveable(project.id) { mutableStateOf(project.title) }
        AlertDialog(
            onDismissRequest = { rename = null },
            title = { Text(stringResource(R.string.rename)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(128) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.name)) },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        rename = null
                        modifyProject { StackProjectStore.rename(context, project.id, name) }
                    },
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = { TextButton(onClick = { rename = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun LibraryAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: Int,
    onClick: () -> Unit,
) {
    OutlinedButton(
        modifier = Modifier.heightIn(min = 56.dp),
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        Icon(icon, null, Modifier.size(20.dp))
        Text(stringResource(label), Modifier.padding(start = 6.dp), textAlign = TextAlign.Center)
    }
}

@Composable
private fun SampleCard(onClick: () -> Unit) {
    val context = LocalContext.current
    var image by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(Unit) { image = readEditorMedia { loadBitmap(context, samplePhotoUri(context), 1080) } }
    Box(
        Modifier.fillMaxWidth()
            .heightIn(max = 320.dp)
            .aspectRatio(1.28f)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        image?.let {
            Image(
                it.asImageBitmap(),
                null,
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xE0091211))))
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.editor_sample),
                Modifier.weight(1f),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Icon(AppIcons.ChevronRight, null, tint = Color.White)
        }
    }
}

@Composable
private fun LibrarySection(label: Int, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(label),
            Modifier.padding(horizontal = 20.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 20.dp),
            content = content,
        )
    }
}

@Composable
private fun PhotoCard(
    uri: Uri,
    title: String,
    project: StackProjectSummary? = null,
    subtitle: String? = null,
    onOpen: () -> Unit,
    onRename: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var preview by remember(uri, project?.updatedAt) { mutableStateOf<Bitmap?>(null) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(uri, project?.updatedAt) {
        preview =
            readEditorMedia { loadBitmap(context, uri, 480) }
                ?: project?.uri?.takeIf { it != uri }?.let { readEditorMedia { loadBitmap(context, it, 480) } }
    }
    Surface(
        modifier = Modifier.width(if (project == null) 148.dp else 192.dp),
        shape = RoundedCornerShape(16.dp),
        onClick = onOpen,
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1.22f).background(MaterialTheme.colorScheme.surfaceVariant)) {
                val bitmap = preview
                if (bitmap == null) {
                    Icon(
                        AppIcons.Image,
                        stringResource(R.string.frame_editor_preview_unavailable),
                        Modifier.align(Alignment.Center),
                    )
                } else {
                    Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                if (project?.panorama != null) {
                    Icon(
                        AppIcons.Public,
                        stringResource(R.string.editor_panorama),
                        Modifier.padding(8.dp)
                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                            .padding(5.dp)
                            .size(18.dp),
                        tint = Color.White,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(vertical = 5.dp)) {
                    Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (onRemove != null)
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(AppIcons.MoreHoriz, stringResource(R.string.more_options))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (onRename != null)
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.rename)) },
                                    onClick = {
                                        menu = false
                                        onRename()
                                    },
                                )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (project != null) R.string.delete else R.string.editor_remove_recent
                                        )
                                    )
                                },
                                onClick = {
                                    menu = false
                                    onRemove()
                                },
                            )
                        }
                    }
            }
        }
    }
}
