package com.hinnka.mycamera.fossin

import android.os.Bundle
import android.util.Base64
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Read the primitive subset emitted by the old stack editor (schemas 2–5). Android 11 wrote float arrays as a Java float[]
 * stream. Later releases assigned a dedicated Parcel tag and Android 16 can append a trailing zero word to the bundle. Read
 * just those known fields without asking Android to instantiate arbitrary objects.
 */
internal object LegacyEditorState {
    private const val BUNDLE_MAGIC = 0x4c444e42
    private const val MAX_FLOATS = 2560

    fun read(text: String): Bundle {
        require(text.isNotBlank() && text.length <= StackArchiveFiles.MAX_MANIFEST_BYTES)
        val data = ByteBuffer.wrap(Base64.decode(text, Base64.DEFAULT)).order(ByteOrder.LITTLE_ENDIAN)
        val length = data.int
        require(data.int == BUNDLE_MAGIC && length > 0 && length % 4 == 0)
        require(data.remaining() == length || data.remaining() == length + 4)
        val end = data.position() + length
        val count = data.int
        require(count in 1..256)
        val state = Bundle(count)
        repeat(count) {
            val name = data.string(128)
            require(name.isNotEmpty() && !state.containsKey(name))
            when (data.int) {
                -1 -> state.putString(name, null)
                0 -> state.putString(name, data.string(data.remaining() / 2))
                1 -> state.putInt(name, data.int)
                7 -> state.putFloat(name, data.float)
                18 -> state.putIntArray(name, IntArray(data.boundedCount(CurveChannel.entries.size)) { data.int })
                21 -> state.putFloatArray(name, data.legacyFloats())
                32 -> state.putFloatArray(name, FloatArray(data.boundedCount(MAX_FLOATS)) { data.float })
                else -> error("Unsupported legacy editor field")
            }
        }
        require(data.position() == end && (data.remaining() == 0 || data.int == 0))
        require(state.containsKey("style"))
        return state
    }

    private fun ByteBuffer.boundedCount(maximum: Int) = int.also { require(it in 0..maximum) }

    private fun ByteBuffer.align() {
        position((position() + 3) and -4)
    }

    private fun ByteBuffer.string(maximum: Int): String {
        val size = boundedCount(maximum)
        require(size * 2 + 2 <= remaining())
        val start = position()
        position(start + size * 2)
        require(short.toInt() == 0)
        align()
        return String(array(), start, size * 2, Charsets.UTF_16LE)
    }

    private fun ByteBuffer.legacyFloats(): FloatArray {
        require(string(2) == "[F")
        val bytes = boundedCount(27 + MAX_FLOATS * 4)
        require(bytes <= remaining())
        val stream = slice().order(ByteOrder.BIG_ENDIAN)
        // The fixed descriptor of a one-dimensional primitive float array.
        require(stream.int == 0xaced0005.toInt() && stream.int == 0x75720002)
        require(stream.short.toInt() == 0x5b46 && stream.long == 0x0b9c818922e00c42L)
        require(stream.get().toInt() == 2 && stream.int == 0x00007870)
        val length = stream.boundedCount(MAX_FLOATS)
        require(stream.position() + length * 4 == bytes)
        position(position() + bytes)
        align()
        return FloatArray(length) { stream.float }
    }
}
