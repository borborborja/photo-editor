package com.hinnka.mycamera.lut

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES30
import android.opengl.Matrix
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hinnka.mycamera.model.ColorRecipeParams
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CameraColorPassTest {
    private val width = 256
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }

    /** Compare every 8-bit channel value against the original full pass with its controls turned off. */
    @Test
    fun optimizedCameraPassMatchesFullShaderWithAndWithoutDisplayLut() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val lut = LutParser.parseFromAssets(context, "luts/standard.plut")
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(EGL14.eglInitialize(display, null, 0, null, 0))
        val attributes =
            intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE,
                0x40, // EGL_OPENGL_ES3_BIT_KHR
                EGL14.EGL_SURFACE_TYPE,
                EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE,
                8,
                EGL14.EGL_GREEN_SIZE,
                8,
                EGL14.EGL_BLUE_SIZE,
                8,
                EGL14.EGL_ALPHA_SIZE,
                8,
                EGL14.EGL_NONE,
            )
        val configs = arrayOfNulls<EGLConfig>(1)
        check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, IntArray(1), 0))
        val config = requireNotNull(configs.single())
        val gl =
            EGL14.eglCreateContext(
                display,
                config,
                EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE),
                0,
            )
        val surface =
            EGL14.eglCreatePbufferSurface(
                display,
                config,
                intArrayOf(EGL14.EGL_WIDTH, width, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE),
                0,
            )
        val programs = PreviewColorProgramCache()
        val textures = IntArray(2)
        try {
            check(EGL14.eglMakeCurrent(display, surface, surface, gl))
            GLES30.glViewport(0, 0, width, 1)
            GLES30.glDisable(GLES30.GL_DITHER)
            val ramp = ByteBuffer.allocateDirect(width * 4)
            repeat(width) { i -> ramp.put(i.toByte()).put((255 - i).toByte()).put((i * 13).toByte()).put(0xff.toByte()) }
            ramp.rewind()
            GLES30.glGenTextures(1, textures, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[0])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D,
                0,
                GLES30.GL_RGBA8,
                width,
                1,
                0,
                GLES30.GL_RGBA,
                GLES30.GL_UNSIGNED_BYTE,
                ramp,
            )
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            textures[1] = GlUtils.create3DTexture(lut)
            assertTrue(textures[1] != 0)
            for (enabled in listOf(false, true)) {
                val fast =
                    PreviewColorShaderVariant.forPass(
                        PreviewColorTextureSource.TEXTURE_2D,
                        ColorRecipeParams.DEFAULT,
                        lut,
                        enabled,
                        false,
                        false,
                    )
                val full = fast.copy(includeColorRecipe = true, includeLut = true, directSrgbLut = false)
                val result = render(requireNotNull(programs.get(fast)), enabled, lut.size)
                val reference = render(requireNotNull(programs.get(full)), enabled, lut.size)
                val largestDifference = result.indices.maxOf { abs(result[it] - reference[it]) }
                assertTrue("LUT=$enabled, maximum error $largestDifference", largestDifference <= 1)
                val changed = result.indices.count { abs(result[it] - (ramp.get(it).toInt() and 255)) > 1 }
                if (enabled) assertTrue(changed > 0) else assertEquals(0, changed)
            }
        } finally {
            programs.release()
            GLES30.glDeleteTextures(2, textures, 0)
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, gl)
            EGL14.eglTerminate(display)
        }
    }

    private fun render(pass: ColorPassLocations, enabled: Boolean, size: Int): IntArray =
        with(pass) {
            GLES30.glUseProgram(programId)
            GLES30.glUniformMatrix4fv(uMVPMatrixLocation, 1, false, identity, 0)
            GLES30.glUniformMatrix4fv(uSTMatrixLocation, 1, false, identity, 0)
            GLES30.glUniform4f(uCropRectLocation, 0f, 0f, 1f, 1f)
            GLES30.glUniform1i(uLutTextureLocation, 1)
            GLES30.glUniform1i(uBasicToneLutLocation, 1)
            GLES30.glUniform1f(uLutSizeLocation, size.toFloat())
            GLES30.glUniform1f(uLutIntensityLocation, 1f)
            GLES30.glUniform1i(uLutEnabledLocation, if (enabled) 1 else 0)
            fun bind(slot: Int, data: FloatArray) {
                val buffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
                buffer.put(data).rewind()
                GLES30.glEnableVertexAttribArray(slot)
                GLES30.glVertexAttribPointer(slot, 2, GLES30.GL_FLOAT, false, 0, buffer)
            }
            bind(aPositionLocation, Shaders.FULL_QUAD_VERTICES)
            bind(aTexCoordLocation, Shaders.TEXTURE_COORDS)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            val output = ByteBuffer.allocateDirect(width * 4)
            GLES30.glReadPixels(0, 0, width, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, output)
            GLES30.glDisableVertexAttribArray(aPositionLocation)
            GLES30.glDisableVertexAttribArray(aTexCoordLocation)
            assertEquals(GLES30.GL_NO_ERROR, GLES30.glGetError())
            IntArray(output.capacity()) { output.get(it).toInt() and 255 }
        }
}
