package com.hinnka.mycamera.lut

import android.app.Application
import com.hinnka.mycamera.color.TransferCurve
import com.hinnka.mycamera.model.ColorRecipeParams
import com.hinnka.mycamera.raw.ColorSpace
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class LutImportTest {
    @Test
    fun onlyDisplaySrgbLutsCanSkipTheTransferAndGamutRoundTrip() {
        fun variant(lut: LutConfig, log: Boolean = false) =
            PreviewColorShaderVariant.forPass(
                PreviewColorTextureSource.EXTERNAL_OES,
                ColorRecipeParams.DEFAULT,
                lut,
                lutEnabled = true,
                videoLogEnabled = log,
                hlgInput = false,
            )

        val srgb = LutConfig(size = 2, data = FloatArray(24))
        assertTrue(variant(srgb).directSrgbLut)
        assertFalse(variant(srgb, log = true).directSrgbLut)
        assertFalse(variant(srgb.copy(curve = TransferCurve.LINEAR)).directSrgbLut)
        assertFalse(variant(srgb.copy(colorSpace = ColorSpace.BT2020)).directSrgbLut)
        val masked = variant(srgb).copy(includeLutMask = true)
        assertTrue(PreviewColorShader.source(masked).contains("effectiveLutIntensity *= lutMaskWeight"))
    }

    @Test
    fun fragmentedPlutReadsPreserveUnsignedValuesOrderAndSharedCursor() {
        for (type in listOf(LutConfig.CONFIG_DATA_TYPE_UINT8, LutConfig.CONFIG_DATA_TYPE_UINT16)) {
            val file = ByteBuffer.allocate(16 + 24 * (type + 1)).order(ByteOrder.LITTLE_ENDIAN)
            file.put("PLUT".toByteArray())
            file.putInt(1).putInt(2).putInt(type)
            repeat(24) {
                if (type == 0) file.put(0x80.toByte()) else file.putShort(0x8001.toShort())
            }
            val shortReads =
                object : ByteArrayInputStream(file.array()) {
                    override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
                        super.read(bytes, offset, minOf(1, length))
                }
            val lut = LutParser.parse(shortReads)
            assertTrue(lut.isValid())
            val shared = requireNotNull(lut.byteBuffer)
            shared.position(5)
            val bytes = lut.toByteBuffer()
            assertTrue(bytes.isDirect)
            assertEquals(0, bytes.position())
            assertEquals(ByteOrder.LITTLE_ENDIAN, bytes.order())
            val floats = lut.toFloatBuffer()
            assertEquals(24, floats.remaining())
            assertEquals(if (type == 0) 128f / 255f else 32769f / 65535f, floats.get(23), 0.00001f)
            assertEquals(5, shared.position())
        }
    }

    @Test
    fun cubeReadsWhitespaceCommentsDomainsAndPendingRowsIndependently() {
        val cube = buildString {
            append("\uFEFFTITLE \"Forest #2\"\r\n")
            appendLine("DOMAIN_MIN -1 -1 -1")
            appendLine("DOMAIN_MAX 1 1 1")
            appendLine("-1 -1 -1")
            appendLine("1 -1 -1")
            appendLine("LUT_3D_SIZE 2  # eight entries")
            repeat(6) { appendLine("\t1   -1\t1.0E+0 # sample") }
        }
        val lut = LutParser.parse(cube.byteInputStream())
        assertEquals("Forest #2", lut.title)
        val data = requireNotNull(lut.data)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f), data.copyOf(9), 0f)
        assertEquals(24, data.size)
        assertFalse(lut.copy(size = Int.MAX_VALUE).isValid())
    }
}
