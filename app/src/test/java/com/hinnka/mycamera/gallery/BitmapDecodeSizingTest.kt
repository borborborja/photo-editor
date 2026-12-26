package com.hinnka.mycamera.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BitmapDecodeSizingTest {
    @Test
    fun longEdgeLimitDownscalesWithoutChangingAspectRatio() {
        val target = calculateBitmapDecodeTarget(
            sourceWidth = 8000,
            sourceHeight = 6000,
            maxEdge = 4096,
            assumedBytesPerPixel = 4,
        )

        assertEquals(4096, target.width)
        assertEquals(3072, target.height)
    }

    @Test
    fun exactEdgeIsNotReducedByFloatingPointRounding() {
        assertEquals(BitmapDecodeTarget(720, 360), calculateBitmapDecodeTarget(1142, 571, 720, assumedBytesPerPixel = 4))
        assertEquals(BitmapDecodeTarget(540, 1080), calculateBitmapDecodeTarget(1070, 2140, 1080, assumedBytesPerPixel = 4))
        assertEquals(BitmapDecodeTarget(4096, 4096), calculateBitmapDecodeTarget(4237, 4237, 4096, assumedBytesPerPixel = 4))
    }

    @Test
    fun thinPanoramasHonorBothTheByteBudgetAndTheRequestedEdge() {
        val width = Int.MAX_VALUE
        assertEquals(BitmapDecodeTarget(8, 1), calculateBitmapDecodeTarget(width, 1, 100, 32, 4))
        assertEquals(BitmapDecodeTarget(1, 8), calculateBitmapDecodeTarget(1, width, 100, 32, 4))
        assertEquals(BitmapDecodeTarget(1, 1), calculateBitmapDecodeTarget(width, width, 100, 4, 4))
    }

    @Test
    fun hdrByteBudgetCanTightenLongEdgeLimit() {
        val byteBudget = 80L * 1024L * 1024L
        val target = calculateBitmapDecodeTarget(
            sourceWidth = 8000,
            sourceHeight = 6000,
            maxEdge = 4096,
            maxByteCount = byteBudget,
            assumedBytesPerPixel = 8,
        )

        assertTrue(target.width < 4096)
        assertTrue(target.width.toLong() * target.height * 8L <= byteBudget)
        assertEquals(4.0 / 3.0, target.width.toDouble() / target.height, 0.001)
    }

    @Test
    fun squareHalfFloatBitmapAlsoStaysWithinByteBudget() {
        val byteBudget = 80L * 1024L * 1024L
        val target = calculateBitmapDecodeTarget(
            sourceWidth = 8000,
            sourceHeight = 8000,
            maxEdge = 4096,
            maxByteCount = byteBudget,
            assumedBytesPerPixel = 8,
        )

        assertEquals(target.width, target.height)
        assertTrue(target.width.toLong() * target.height * 8L <= byteBudget)
    }

    @Test
    fun smallerSourceIsNotUpscaled() {
        val target = calculateBitmapDecodeTarget(
            sourceWidth = 1920,
            sourceHeight = 1080,
            maxEdge = 4096,
            maxByteCount = 80L * 1024L * 1024L,
            assumedBytesPerPixel = 8,
        )

        assertEquals(BitmapDecodeTarget(1920, 1080), target)
    }
}
