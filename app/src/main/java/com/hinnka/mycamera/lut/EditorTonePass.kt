package com.hinnka.mycamera.lut

import android.graphics.ColorSpace
import android.opengl.GLES30
import android.opengl.Matrix
import com.hinnka.mycamera.model.ColorRecipeParams

/** Single-texture colour pass for the most frequent slider gestures. No camera, HLG or LUT inputs. */
internal class EditorTonePass(val program: Int) {
    private val source = GLES30.glGetUniformLocation(program, "uImageTexture")
    private val transform = GLES30.glGetUniformLocation(program, "uMVPMatrix")
    private val tone = GLES30.glGetUniformLocation(program, "uTone")
    private val balance = GLES30.glGetUniformLocation(program, "uBalance")
    private val weights = GLES30.glGetUniformLocation(program, "uWeights")
    private val identity = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    fun bind(texture: Int, parameters: ColorRecipeParams, colorSpace: ColorSpace) {
        GLES30.glUseProgram(program)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
        GLES30.glUniform1i(source, 0)
        GLES30.glUniformMatrix4fv(transform, 1, false, identity, 0)
        GLES30.glUniform4f(tone, parameters.exposure, parameters.contrast, parameters.saturation, parameters.fade)
        GLES30.glUniform2f(balance, parameters.temperature, parameters.tint)
        if (colorSpace == ColorSpace.get(ColorSpace.Named.DISPLAY_P3)) {
            GLES30.glUniform3f(weights, 0.2290f, 0.6917f, 0.0793f)
        } else {
            GLES30.glUniform3f(weights, 0.2126f, 0.7152f, 0.0722f)
        }
    }

    companion object {
        // Clearing the supported fields and reusing isDefault keeps new effects on the full path.
        fun supports(parameters: ColorRecipeParams) =
            parameters
                .copy(
                    exposure = 0f,
                    contrast = 1f,
                    saturation = 1f,
                    temperature = 0f,
                    tint = 0f,
                    fade = 0f,
                )
                .isDefault()

        // Keep the transfer curve, order, negative-channel clamp and alpha contract of the full pass.
        val fragmentBody =
            """
            in vec2 vTexCoord;
            out vec4 fragColor;
            uniform vec4 uTone;
            uniform vec2 uBalance;
            uniform vec3 uWeights;

            ${PreviewColorShaderModules.COLOR_TRANSFER_CORE}
            ${PreviewColorShaderModules.EXPOSURE}

            void main() {
                vec4 pixel = sampleImage(vTexCoord);
                vec3 rgb = pixel.rgb;
                if (abs(uTone.x) > 0.001) rgb = applyExposureInLinearSpace(rgb, uTone.x);
                rgb = (rgb - 0.5) * uTone.y + 0.5;
                rgb.r += uBalance.x * 0.1;
                rgb.b -= uBalance.x * 0.1;
                rgb.g -= uBalance.y * 0.05;
                rgb = max(mix(vec3(dot(rgb, uWeights)), rgb, uTone.z), vec3(0.0));
                if (uTone.w > 0.0) {
                    float fade = uTone.w * 0.3;
                    rgb = mix(rgb, vec3(0.5), fade) + fade * 0.1;
                }
                fragColor = vec4(clamp(rgb, 0.0, 1.0) * pixel.a, pixel.a);
            }
        """
                .trimIndent()
    }
}
