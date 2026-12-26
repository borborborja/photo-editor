package com.hinnka.mycamera.video

import android.Manifest
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Size
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoPauseTest {
    private val context =
        object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun checkPermission(permission: String, pid: Int, uid: Int): Int =
                if (permission == Manifest.permission.RECORD_AUDIO) PackageManager.PERMISSION_DENIED
                else super.checkPermission(permission, pid, uid)
        }

    @Test
    fun emptyRecordingIsNeverPublished() {
        val empty = requireNotNull(VideoMediaStoreWriter.createPendingVideo(context))
        try {
            assertNull(VideoMediaStoreWriter.publishPendingVideo(context, empty))
        } finally {
            VideoMediaStoreWriter.discardPendingVideo(context, empty)
        }
    }

    @Test
    fun stoppingBeforeCameraInputDoesNotPublishAnAudioOnlyContainer() {
        val recorder = VideoRecorder(context)
        val finished = CompletableFuture<Uri?>()
        try {
            check(
                recorder.startRecording(
                    size = Size(320, 240),
                    fps = 30,
                    bitrateMbps = 2,
                    codecMime = MediaFormat.MIMETYPE_VIDEO_AVC,
                    onFinished = { finished.complete(it) },
                )
            )
            check(!recorder.pauseRecording())
            recorder.stopRecording()
            assertNull(finished.get(12, TimeUnit.SECONDS))
        } finally {
            recorder.release()
            finished.getNow(null)?.let { context.contentResolver.delete(it, null, null) }
        }
    }

    /** Camera2 can return already submitted buffers after the repeating target is detached. */
    @LargeTest
    @Test
    fun queuedFramesDuringPauseDoNotStallTheProducerAndVideoContinuesAfterResume() {
        val recorder = VideoRecorder(context)
        val finished = CompletableFuture<Uri?>()
        val producer = Executors.newSingleThreadExecutor()
        try {
            check(
                recorder.startRecording(
                    size = Size(320, 240),
                    fps = 30,
                    bitrateMbps = 2,
                    codecMime = MediaFormat.MIMETYPE_VIDEO_AVC,
                    onFinished = { finished.complete(it) },
                )
            )
            check(recorder.onCameraInputStarted())
            val surface = checkNotNull(recorder.cameraInputSurface)
            fun frames(color: Int, count: Int) {
                producer
                    .submit {
                        repeat(count) {
                            val canvas = surface.lockCanvas(null)
                            try {
                                canvas.drawColor(color)
                            } finally {
                                surface.unlockCanvasAndPost(canvas)
                            }
                            Thread.sleep(35)
                        }
                    }
                    .get(12, TimeUnit.SECONDS)
            }
            frames(Color.RED, 18)
            recorder.pauseRecording()
            frames(Color.GREEN, 8)
            Thread.sleep(500)
            recorder.resumeRecording()
            frames(Color.BLUE, 18)
            recorder.stopRecording()
            val video = requireNotNull(finished.get(12, TimeUnit.SECONDS))
            verifyVideo(video)
            verifyCopy(video)
        } finally {
            if (recorder.isRecording()) {
                recorder.stopRecording()
                finished.get(12, TimeUnit.SECONDS)
            }
            producer.shutdownNow()
            recorder.release()
            finished.getNow(null)?.let { context.contentResolver.delete(it, null, null) }
        }
    }

    private fun verifyCopy(uri: Uri) {
        val source = File.createTempFile("recording-", ".mp4", context.cacheDir)
        try {
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                source.outputStream().use { input.copyTo(it) }
            }
            val copy = requireNotNull(runBlocking { VideoMediaStoreWriter.publishVideo(context, source) })
            try {
                check(copy != uri)
                requireNotNull(context.contentResolver.openInputStream(copy)).use { input ->
                    assertTrue("The published copy is incomplete", source.readBytes().contentEquals(input.readBytes()))
                }
            } finally {
                context.contentResolver.delete(copy, null, null)
            }
        } finally {
            source.delete()
        }
    }

    private fun verifyVideo(uri: Uri) {
        val extractor = MediaExtractor()
        val timestamps = mutableListOf<Long>()
        try {
            extractor.setDataSource(context, uri, null)
            extractor.selectTrack(
                (0 until extractor.trackCount).first {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                }
            )
            while (extractor.sampleTime >= 0) {
                timestamps.add(extractor.sampleTime)
                if (!extractor.advance()) break
            }
        } finally {
            extractor.release()
        }
        assertTrue("No video samples after resume: $timestamps", timestamps.size >= 12)
        val intervals = timestamps.zipWithNext { a, b -> b - a }
        assertTrue("Pause left a gap in the stream: $intervals", intervals.all { it in 1..490_000L })
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(context, uri)
            fun pixelAt(time: Long): Int {
                val frame = requireNotNull(reader.getFrameAtTime(time, MediaMetadataRetriever.OPTION_CLOSEST))
                return try {
                    frame.getPixel(frame.width / 2, frame.height / 2)
                } finally {
                    frame.recycle()
                }
            }
            val first = pixelAt(timestamps.first())
            val last = pixelAt(timestamps.last())
            assertTrue("First frame must be red", Color.red(first) > 160 && Color.blue(first) < 70)
            assertTrue("Last frame must be blue", Color.blue(last) > 160 && Color.red(last) < 70)
        } finally {
            reader.release()
        }
    }
}
