package com.hinnka.mycamera.fossin

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.net.toUri
import com.hinnka.mycamera.lut.LutImageProcessor
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private suspend fun renderStackBitmap(
    context: Context,
    processor: LutImageProcessor,
    source: Bitmap,
    operations: List<StackOperation>,
): Bitmap =
    withContext(Dispatchers.Default) {
        var current = source
        try {
            operations.filter(StackOperation::enabled).forEach { operation ->
                currentCoroutineContext().ensureActive()
                val next = renderStackOperation(context, processor, current, operation)
                if (current !== source && current !== next && !current.isRecycled) current.recycle()
                current = next
            }
            current
        } catch (error: Throwable) {
            if (current !== source && !current.isRecycled) current.recycle()
            throw error
        }
    }

/** Exports own their decoded original; a failed decode must never substitute the preview. */
internal suspend fun <T> withStackExportBitmap(
    context: Context,
    processor: LutImageProcessor,
    renderMutex: Mutex,
    uri: Uri,
    rawDevelop: RawDevelopState?,
    maxEdge: Int,
    operations: List<StackOperation>,
    block: suspend (Bitmap) -> T,
): T = renderMutex.withLock {
    var original: Bitmap? = null
    var output: Bitmap? = null
    try {
        original =
            loadStackSource(context, processor, uri, rawDevelop, maxEdge, exportOperations = operations)?.bitmap
                ?: throw FileNotFoundException("Could not decode export source")
        output = renderStackBitmap(context, processor, original, operations)
        // Expansion and frames can make the final image larger than the requested file size.
        // On an unrestricted export never resample the rendered result.
        val sized =
            if (maxEdge > 0 && maxOf(output.width, output.height) > maxEdge) {
                withContext(Dispatchers.Default) { scaledPreviewBitmap(output, maxEdge) }
            } else output
        try {
            block(sized)
        } finally {
            if (sized !== output && !sized.isRecycled) sized.recycle()
        }
    } finally {
        output?.takeIf { it !== original && !it.isRecycled }?.recycle()
        original?.takeIf { !it.isRecycled }?.recycle()
        processor.releaseEditorImages()
    }
}

private suspend fun renderStackOperation(
    context: Context,
    processor: LutImageProcessor,
    input: Bitmap,
    operation: StackOperation,
    softenedMask: (StackMask) -> FloatArray? = ::softenedStackMask,
): Bitmap {
    val state = operation.state
    require(
        state.lut != null || state.lutName == null && state.lutUri == null && state.lutId == null || state.intensity == 0f
    ) {
        "Missing colour look"
    }
    val overlay =
        state.overlayUri
            ?.takeIf { state.overlayAlpha > 0f }
            ?.let { value ->
                loadBitmap(context, value.toUri(), maxOf(input.width, input.height))
                    ?: throw FileNotFoundException("Missing overlay")
            }
    val effect =
        try {
            renderEditorBitmap(processor, input, state, overlay)
        } finally {
            overlay?.recycle()
        }
    val mask = operation.mask ?: return effect
    if (effect === input) return input
    return try {
        blendStackMask(input, effect, mask, softenedMask(mask))
    } finally {
        effect.recycle()
    }
}

/**
 * Keeps the unchanged prefix of an edit stack alive while a draft changes. This makes adjusting the last operation
 * independent of the cost of every previously confirmed operation.
 */
internal class StackPreviewRenderer(
    private val context: Context,
    private val processor: LutImageProcessor,
) {
    private class Frame(val count: Int, val bitmap: Bitmap)

    private var source: Bitmap? = null
    private var previous: List<StackOperation> = emptyList()
    private val frames = ArrayDeque<Frame>()
    private val maskCache = StackMaskSofteningCache()
    internal var cachedBytes = 0L
        private set

    suspend fun render(input: Bitmap, operations: List<StackOperation>): Bitmap =
        withContext(Dispatchers.Default) {
            if (source !== input) {
                close()
                source = input
            }
            val enabled = operations.filter(StackOperation::enabled)
            var prefix = 0
            while (prefix < previous.size && prefix < enabled.size && previous[prefix] == enabled[prefix]) prefix++
            while (frames.isNotEmpty() && frames.last().count > prefix) {
                cachedBytes -= frames.removeLast().bitmap.allocationByteCount
            }
            previous = enabled
            var current = frames.lastOrNull()?.bitmap ?: input
            val start = frames.lastOrNull()?.count ?: 0
            for (index in start until enabled.size) {
                currentCoroutineContext().ensureActive()
                val next = renderStackOperation(context, processor, current, enabled[index], maskCache::softened)
                if (next === current) continue
                current = scaledPreviewBitmap(next, FossinPreviewQuality.SIMPLE_MAX_EDGE)
                if (current !== next) next.recycle()
                frames.addLast(Frame(index + 1, current))
                cachedBytes += current.allocationByteCount
                // The UI can still be drawing an evicted frame. Drop our references without
                // recycling borrowed bitmaps, and recompute from the nearest retained prefix.
                while (frames.size > 1 && (cachedBytes > CACHE_BYTES || frames.size > 8)) {
                    cachedBytes -= frames.removeFirst().bitmap.allocationByteCount
                }
            }
            current
        }

    fun close() {
        frames.clear()
        previous = emptyList()
        cachedBytes = 0
        maskCache.clear()
        source = null
    }

    companion object {
        const val CACHE_BYTES = 32L * 1024 * 1024
    }
}
