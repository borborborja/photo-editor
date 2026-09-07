package com.hinnka.mycamera.ui.gallery

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** CompositionPlayer requires a known duration; resolve missing library metadata off the UI thread. */
internal suspend fun videoEditDurationUs(context: Context, uri: Uri, knownDurationMs: Long?): Long =
    withContext(Dispatchers.IO) {
        val durationMs = knownDurationMs?.takeIf { it > 0 } ?: MediaMetadataRetriever().use {
            it.setDataSource(context, uri)
            it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        }
        require(durationMs != null && durationMs > 0 && durationMs <= Long.MAX_VALUE / 1000) {
            "Video duration is unavailable or invalid"
        }
        durationMs * 1000
    }

/** Use Media3's public editing model so replay does not depend on library-private renderers. */
@UnstableApi
internal fun videoEditComposition(uri: Uri, durationUs: Long, effect: Effect): Composition {
    require(durationUs > 0) { "Video duration must be positive" }
    val item = EditedMediaItem.Builder(MediaItem.fromUri(uri))
        .setDurationUs(durationUs)
        .setEffects(Effects(emptyList(), listOf(effect)))
        .build()
    val sequence = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO))
        .addItem(item)
        .build()
    return Composition.Builder(sequence).build()
}
