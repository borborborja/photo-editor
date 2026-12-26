package com.hinnka.mycamera.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoRecordingLifecyclePolicyTest {

    @Test
    fun onlyARealModeChangeWhileIdleCanRebuildTheCamera() {
        for (current in CaptureMode.entries) {
            for (requested in CaptureMode.entries) {
                assertEquals(current != requested, VideoRecordingState().canChangeMode(current, requested))
                assertFalse(VideoRecordingState(isRecording = true).canChangeMode(current, requested))
                assertFalse(VideoRecordingState(isRecording = true, isPaused = true).canChangeMode(current, requested))
                assertFalse(VideoRecordingState(isProcessing = true).canChangeMode(current, requested))
            }
        }
    }

    @Test
    fun cameraInputIsAttachedOnlyWhileActivelyRecording() {
        assertTrue(VideoRecordingState(isRecording = true).shouldAttachCameraInput())
        assertFalse(
            VideoRecordingState(isRecording = true, isPaused = true).shouldAttachCameraInput()
        )
        assertFalse(VideoRecordingState(isProcessing = true).shouldAttachCameraInput())
        assertFalse(VideoRecordingState().shouldAttachCameraInput())
    }

    @Test
    fun theDisplayedTimeFreezesInPauseAndExcludesStartupAndEveryPause() {
        val active = VideoRecordingSegment(recordingStartNs = 8_000_000_000L)
        assertEquals(0L, active.activeDurationNs(7_999_999_999L))
        val pause = active.pause(9_000_000_001L)
        assertEquals(1_000_000_001L, pause.activeDurationNs(90_000_000_000L))
        val resumed = pause.resume(12_000_000_001L)
        assertEquals(1_000_000_001L, resumed.activeDurationNs(12_000_000_001L))
        val again = resumed.pause(13_000_000_000L).resume(18_000_000_000L)
        assertEquals(2_000_000L, again.startPtsUs)
        assertEquals(2_500_000_000L, again.activeDurationNs(18_500_000_000L))
    }

    @Test
    fun multiplePausesOnlyRemoveIdleTimeAndRestartAudioAgainstTheActiveClock() {
        val recording = VideoRecordingSegment(recordingStartNs = 5_000_000_000L)
        val firstPause = recording.pause(7_000_000_000L)
        assertTrue(firstPause.isPaused)
        val firstResume = firstPause.pause(7_500_000_000L).resume(8_500_000_000L)
        assertFalse(firstResume.isPaused)
        assertEquals(1_500_000_000L, firstResume.pausedNs)
        assertEquals(2_000_000L, firstResume.audioStartUs(1_960_000L))
        val secondResume = firstResume.pause(9_000_000_000L).resume(10_000_000_000L)
        assertEquals(2_500_000_000L, secondResume.pausedNs)
        assertEquals(2_500_000L, secondResume.audioStartUs(2_460_000L))
        assertEquals(2_503_000L, secondResume.audioStartUs(2_503_000L))
        assertEquals(secondResume, secondResume.resume(15_000_000_000L))
    }
}
