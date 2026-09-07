package com.hinnka.mycamera.utils

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class HalfFloatBitsTest {
    @Test fun allBinary16PatternsDecodeWithoutIntegerWidening() {
        for (bits in 0..0xffff) {
            val sign = if (bits and 0x8000 == 0) 1.0 else -1.0
            val exponent = (bits ushr 10) and 0x1f
            val mantissa = bits and 0x3ff
            val actual = halfBitsToFloat(bits.toShort())
            if (exponent == 31 && mantissa != 0) {
                assertTrue("NaN bits: $bits", actual.isNaN())
            } else {
                val expected = when (exponent) {
                    0 -> sign * Math.scalb(mantissa.toDouble(), -24)
                    31 -> sign * Double.POSITIVE_INFINITY
                    else -> sign * Math.scalb(1024.0 + mantissa, exponent - 25)
                }.toFloat()
                assertEquals("bits: $bits", expected.toRawBits(), actual.toRawBits())
            }
        }
    }
}
