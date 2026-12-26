package com.hinnka.mycamera.video

/**
 * Shared timing snapshot for camera input, the GL thread and the audio reader. All wall times use elapsedRealtimeNanos.
 * Only active time belongs in the MP4.
 */
internal data class VideoRecordingSegment(
    private val recordingStartNs: Long,
    val pausedNs: Long = 0L,
    val startPtsUs: Long = 0L,
    private val pauseStartedNs: Long? = null,
) {
    val isPaused: Boolean
        get() = pauseStartedNs != null

    fun activeDurationNs(nowNs: Long): Long = ((pauseStartedNs ?: nowNs) - recordingStartNs - pausedNs).coerceAtLeast(0L)

    fun pause(nowNs: Long) = if (isPaused) this else copy(pauseStartedNs = nowNs)

    fun resume(nowNs: Long): VideoRecordingSegment {
        val pause = pauseStartedNs ?: return this
        return copy(
            pausedNs = pausedNs + (nowNs - pause).coerceAtLeast(0L),
            startPtsUs = activeDurationNs(nowNs) / 1000L,
            pauseStartedNs = null,
        )
    }

    /**
     * Frame counts keep a single segment sample-accurate. Resume on the shared recording clock so audio device restart
     * times do not accumulate, without overlapping an earlier sample.
     */
    fun audioStartUs(nextSampleUs: Long): Long = maxOf(startPtsUs, nextSampleUs)
}
