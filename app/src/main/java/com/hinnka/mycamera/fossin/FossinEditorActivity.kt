package com.hinnka.mycamera.fossin

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.hinnka.mycamera.MainActivity
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class FossinEditorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            val preferencesRepository = remember { PhotoEditorPreferencesRepository(applicationContext) }
            val editorPreferences by preferencesRepository.preferences.collectAsState(initial = PhotoEditorPreferences())
            val initialUri = remember {
                val incoming =
                    when (intent.action) {
                        Intent.ACTION_SEND ->
                            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                        Intent.ACTION_VIEW -> intent.data
                        else -> null
                    }
                incoming?.takeIf { it.scheme == "content" }
            }
            var incoming by rememberSaveable {
                mutableStateOf(
                    if (initialUri == null || intent.type?.startsWith("image/") == true) EditorInput.Photo else null
                )
            }
            if (initialUri != null && incoming == null) {
                EditorTheme(dark = true) { EditorLoading() }
                LaunchedEffect(initialUri) {
                    val input =
                        withContext(Dispatchers.IO) {
                            resolveEditorInput(this@FossinEditorActivity, initialUri, intent.type)
                        }
                    if (input == EditorInput.Lut) {
                        startActivity(
                            Intent(this@FossinEditorActivity, MainActivity::class.java)
                                .setAction(Intent.ACTION_VIEW)
                                .setDataAndType(initialUri, intent.type)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        )
                        finish()
                    } else {
                        incoming = input
                    }
                }
                return@setContent
            }
            FossinStackEditor(
                initialUri = initialUri,
                initialProject = incoming == EditorInput.Project,
                onOpenCamera = { startActivity(Intent(this, MainActivity::class.java)) },
                onFinish = { finish() },
                preferences = editorPreferences,
                preferencesRepository = preferencesRepository,
            )
        }
    }
}

internal enum class EditorInput {
    Photo,
    Project,
    Lut,
}

/**
 * A project and a bundle of camera LUTs can both arrive as application/zip. Read just the first header. Exports always put
 * the sidecar first. Import itself validates every entry and all project references.
 */
internal fun resolveEditorInput(context: Context, uri: Uri, mime: String?): EditorInput {
    val extension = extensionFor(context, uri, "")
    if (extension in setOf("cube", "plut", "xmp")) return EditorInput.Lut
    val zip = mime == "application/zip" || mime == "application/x-zip-compressed" || extension == "zip"
    if (!zip && extension.isNotEmpty()) return EditorInput.Photo
    val first = runCatching {
        openUriStream(context, uri)?.use { ZipInputStream(it.buffered()).use { archive -> archive.nextEntry?.name } }
    }
        .getOrNull()
    return when {
        first == StackArchiveFiles.MANIFEST || first?.startsWith("original/") == true -> EditorInput.Project
        first != null -> EditorInput.Lut
        zip -> EditorInput.Project
        else -> EditorInput.Photo
    }
}
