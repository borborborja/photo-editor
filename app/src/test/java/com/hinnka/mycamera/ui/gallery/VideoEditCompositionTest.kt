package com.hinnka.mycamera.ui.gallery

import android.app.Application
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class VideoEditCompositionTest {
    @Test fun previewKeepsAudioVideoAndTheMutableEffect() {
        val uri = Uri.parse("content://media/external/video/media/42")
        val effect = object : Effect {}
        val composition = videoEditComposition(uri, 1_234_000, effect)
        assertEquals(1, composition.sequences.size)
        val sequence = composition.sequences.single()
        assertEquals(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO), sequence.trackTypes)
        val item = sequence.editedMediaItems.single()
        assertEquals(uri, item.mediaItem.localConfiguration!!.uri)
        assertEquals(1_234_000, item.durationUs)
        assertSame(effect, item.effects.videoEffects.single())
    }

    @Test fun knownDurationIsConvertedFromMillisecondsWithoutOpeningTheUri() = runBlocking {
        assertEquals(1_234_000, videoEditDurationUs(
            RuntimeEnvironment.getApplication(), Uri.EMPTY, 1234
        ))
    }

    @Test(expected = IllegalArgumentException::class)
    fun overflowingDurationIsRejected() = runBlocking {
        videoEditDurationUs(RuntimeEnvironment.getApplication(), Uri.EMPTY, Long.MAX_VALUE)
        Unit
    }

    @Test(expected = IllegalArgumentException::class)
    fun unknownDurationCannotCreateAnUnplayableComposition() {
        videoEditComposition(Uri.EMPTY, C.TIME_UNSET, object : Effect {})
    }
}
