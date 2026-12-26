package com.hinnka.mycamera.fossin

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class EditorPreview(
    val image: Bitmap?,
    val styleInput: Bitmap?,
    val rendering: Boolean,
    val failed: Boolean,
    val committed: Boolean,
)

private enum class PreviewStatus {
    Pending,
    Ready,
    Failed,
}

/**
 * Keep the previous frame visible during a gesture. A cancelled request must never mark a newer preview as finished or
 * enable Apply for pixels which have not yet been rendered.
 */
@Composable
internal fun rememberEditorPreview(
    uri: Uri?,
    input: Bitmap?,
    operations: List<StackOperation>,
    draft: StackOperation?,
    editingId: String?,
    editingRaw: Boolean,
    showMask: Boolean,
    renderer: StackPreviewRenderer,
    mutex: Mutex,
): EditorPreview {
    var rendered by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var styleInput by remember(uri) { mutableStateOf<Bitmap?>(null) }
    val committed = draft == null && !editingRaw
    val visible =
        remember(operations, draft, editingId, showMask) {
            if (draft == null) operations
            else {
                val pending = if (showMask && draft.tool == StackTool.Crop) draft else draft.previewDraft()
                if (editingId == null) operations + pending else operations.map { if (it.id == editingId) pending else it }
            }
        }
    var status by remember(input, visible, committed) { mutableStateOf(PreviewStatus.Pending) }
    LaunchedEffect(input, visible, committed) {
        if (input == null) return@LaunchedEffect
        val next = readEditorMedia { mutex.withLock { renderer.render(input, visible) } }
        currentCoroutineContext().ensureActive()
        rendered = next
        if (committed) styleInput = next
        status = if (next != null) PreviewStatus.Ready else PreviewStatus.Failed
    }
    return EditorPreview(rendered, styleInput, status == PreviewStatus.Pending, status == PreviewStatus.Failed, committed)
}
