package com.hinnka.mycamera.camera

import java.math.BigDecimal
import kotlin.math.abs
import kotlin.math.roundToLong

/** Human-readable sidecar values must round-trip when a photo is opened in another locale. */
internal object CaptureValues {
    private const val NANOS_PER_SECOND = 1_000_000_000L

    fun aperture(value: Float?): String? = value?.positive()?.let { "f/${decimal(it)}" }

    fun focalLength(value: Float?): String? = value?.positive()?.let { "${decimal(it)}mm" }

    fun shutter(nanoseconds: Long?): String? {
        val duration = nanoseconds?.takeIf { it > 0 } ?: return null
        // Use the short photographic fraction only when it represents the actual duration.
        if (duration < NANOS_PER_SECOND) {
            val divisor = (NANOS_PER_SECOND.toDouble() / duration).roundToLong()
            val reconstructed = (NANOS_PER_SECOND.toDouble() / divisor).roundToLong()
            if (abs(reconstructed - duration) <= 1) return "1/${divisor}s"
        }
        return BigDecimal.valueOf(duration, 9).stripTrailingZeros().toPlainString() + "s"
    }

    private fun decimal(value: Float): String = value.toString().removeSuffix(".0")

    private fun Float.positive(): Float? = takeIf { it.isFinite() && it > 0 }

    // Previous camera builds used the display locale for persisted dimensions and shutter labels.
    private fun String.normalized(): String {
        val raw = trim()
        if (raw.all { it != ',' && it.code <= 127 }) return raw
        return buildString(raw.length) {
            for (character in raw) {
                append(
                    when {
                        character == ',' || character == '٫' -> '.'
                        character.isDigit() -> character.digitToInt().digitToChar()
                        else -> character
                    }
                )
            }
        }
    }

    fun apertureNumber(value: String?): Float? = value?.substringAfter('/')?.normalized()?.toFloatOrNull()?.positive()

    fun focalLengthNumber(value: String?): Float? = value?.substringBefore("mm")?.normalized()?.toFloatOrNull()?.positive()

    fun nanos(seconds: Double): Long? {
        val duration = seconds * NANOS_PER_SECOND
        return duration.takeIf { it >= 1 && it < Long.MAX_VALUE.toDouble() }?.roundToLong()
    }

    fun parseShutter(value: String?): Long? {
        val parts = value?.substringBefore('s')?.substringBefore('"')?.normalized()?.split('/') ?: return null
        val numerator = parts.first().toDoubleOrNull() ?: return null
        if (parts.size == 1) return nanos(numerator)
        if (parts.size != 2) return null
        val denominator = parts.last().toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        return nanos(numerator / denominator)
    }
}
