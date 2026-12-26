package com.hinnka.mycamera.lut

import com.hinnka.mycamera.color.TransferCurve
import com.hinnka.mycamera.model.ColorRecipeParams
import com.hinnka.mycamera.raw.ColorSpace
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * 3D LUT 配置数据类
 * 
 * @param size LUT 尺寸 (如 17, 32, 64)，表示每个维度的采样点数
 * @param data RGB 数据数组，大小为 size^3 * 3 (可选，用于兼容旧格式)
 * @param byteBuffer 预先包装好的 RGB8 数据 (可选，用于最高效加载)
 * @param title LUT 名称（可选）
 */
data class LutConfig(
    val size: Int,
    val data: FloatArray? = null,
    val byteBuffer: ByteBuffer? = null,
    val title: String = "",
    val configDataType: Int = CONFIG_DATA_TYPE_UINT8,
    val curve: TransferCurve = TransferCurve.SRGB,
    val colorSpace: ColorSpace = ColorSpace.SRGB,
    val outputColorSpace: android.graphics.ColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB),
) {
    companion object {
        const val CONFIG_DATA_TYPE_UINT8 = 0
        const val CONFIG_DATA_TYPE_UINT16 = 1
    }

    /**
     * 获取用于 OpenGL 纹理上传的 FloatBuffer
     * 注意：如果只有 byteBuffer，此操作可能较慢，建议优先使用 toByteBuffer() 上传 GL_RGB8 或 GL_RGB16F
     */
    fun toFloatBuffer(): FloatBuffer {
        if (data != null) {
            return FloatBuffer.wrap(data)
        }

        val buffer = toByteBuffer()
        val fb = FloatBuffer.allocate(size * size * size * 3)

        if (configDataType == CONFIG_DATA_TYPE_UINT16) {
            val shortBuffer = buffer.asShortBuffer()
            while (shortBuffer.hasRemaining()) {
                fb.put((shortBuffer.get().toInt() and 0xFFFF) / 65535f)
            }
        } else {
            while (buffer.hasRemaining()) {
                fb.put((buffer.get().toInt() and 0xFF) / 255f)
            }
        }
        fb.position(0)
        return fb
    }

    /**
     * 获取用于 OpenGL 纹理上传的 ByteBuffer (格式取决于 configDataType)
     * 将浮点数据转换为字节数据，或者直接返回已有的 byteBuffer
     */
    fun toByteBuffer(): ByteBuffer {
        if (byteBuffer != null) {
            // A duplicate has an independent cursor but resets the byte order to big endian.
            // Keep the storage order for 16-bit samples and never move the shared cursor.
            return byteBuffer.duplicate().order(byteBuffer.order()).apply { clear() }
        }

        val floatData = data ?: throw IllegalStateException("No data available in LutConfig")
        val buffer: ByteBuffer
        if (configDataType == CONFIG_DATA_TYPE_UINT16) {
            buffer = ByteBuffer.allocateDirect(floatData.size * 2)
                .order(ByteOrder.nativeOrder())
            val shortBuffer = buffer.asShortBuffer()
            for (f in floatData) {
                shortBuffer.put((f.coerceIn(0f, 1f) * 65535f + 0.5f).toInt().toShort())
            }
        } else {
            buffer = ByteBuffer.allocateDirect(floatData.size)
                .order(ByteOrder.nativeOrder())
            for (f in floatData) {
                buffer.put((f.coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
            }
        }
        buffer.position(0)
        return buffer
    }

    /**
     * 验证 LUT 数据是否有效
     */
    fun isValid(): Boolean {
        // The largest cube that could fit an Int-indexed RGB buffer has an edge of 894.
        if (size !in 1..894) return false
        if (configDataType != CONFIG_DATA_TYPE_UINT8 && configDataType != CONFIG_DATA_TYPE_UINT16) return false
        val count = size.toLong() * size.toLong() * size.toLong() * 3L
        if (count > Int.MAX_VALUE) return false
        val expectedCapacity = if (configDataType == CONFIG_DATA_TYPE_UINT16) count * 2L else count
        if (expectedCapacity > Int.MAX_VALUE) return false
        return (data != null || byteBuffer != null) &&
            (data == null || data.size == count.toInt()) &&
            (byteBuffer == null || byteBuffer.capacity() == expectedCapacity.toInt())
    }
}

/**
 * LUT 信息（用于列表展示）
 */
data class LutInfo(
    val id: String,
    val nameMap: Map<String, String>, // 多语言名称映射
    val fileName: String,
    val isBuiltIn: Boolean = true,
    val isDefault: Boolean = false, // 是否为默认 LUT
    val isVip: Boolean = false, // 是否为 VIP LUT
    val category: String = "", // 分类
    val isFavorite: Boolean = false, // 是否收藏
) {
    /**
     * 获取显示名称（优先当前系统语言）
     */
    fun getName(locale: java.util.Locale = java.util.Locale.getDefault()): String {
        return nameMap[locale.toLanguageTag()] ?: nameMap[locale.language] ?: nameMap["en"] ?: id
    }
}
