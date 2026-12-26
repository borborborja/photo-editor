package com.hinnka.mycamera.fossin

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.hinnka.mycamera.R
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * The editor owns the viewpoint, independently of the surface used in portrait or landscape. Gestures run on the UI thread.
 * The GL thread reads one immutable position per frame.
 */
internal class PanoramaViewport(val projection: Panorama360Metadata) {
    data class Position(val yaw: Float, val pitch: Float, val fieldOfView: Float)

    private val center =
        with(projection) {
            Position(
                initialHeadingDegrees?.rem(360f) ?: ((croppedLeft + croppedWidth / 2f) / fullWidth - 0.5f) * 360f,
                (0.5f - (croppedTop + croppedHeight / 2f) / fullHeight) * 180f,
                70f,
            )
        }

    @Volatile
    var position = center
        private set

    fun recenter() {
        position = center
    }

    fun panBy(dx: Float, dy: Float) {
        val current = position
        position =
            current.copy(
                yaw = (current.yaw + dx * current.fieldOfView) % 360f,
                pitch = (current.pitch - dy * current.fieldOfView).coerceIn(-89f, 89f),
            )
    }

    fun zoomBy(scale: Float) {
        val current = position
        position = current.copy(fieldOfView = (current.fieldOfView / scale).coerceIn(35f, 100f))
    }

    companion object {
        fun saver(projection: Panorama360Metadata) =
            Saver<PanoramaViewport, FloatArray>(
                save = { with(it.position) { floatArrayOf(yaw, pitch, fieldOfView) } },
                restore = { saved ->
                    PanoramaViewport(projection).apply {
                        position = Position(saved[0], saved[1], saved[2])
                    }
                },
            )
    }
}

@Composable
internal fun rememberPanoramaViewport(projectId: String?, metadata: Panorama360Metadata): PanoramaViewport {
    val saver = remember(metadata) { PanoramaViewport.saver(metadata) }
    return rememberSaveable(projectId, metadata, saver = saver) { PanoramaViewport(metadata) }
}

/** Textures belong to the current GL context, never to the saved viewpoint. */
@Composable
internal fun Panorama360Viewer(
    bitmap: Bitmap,
    viewport: PanoramaViewport,
    onFailure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val currentFailure by rememberUpdatedState(onFailure)
    val view = remember(context) { PanoramaGlSurfaceView(context).apply { onRenderFailure = { currentFailure() } } }
    val description = stringResource(R.string.editor_panorama_hint)
    AndroidView(
        factory = { view },
        update = {
            it.contentDescription = description
            it.display(bitmap, viewport)
        },
        modifier = modifier,
    )
    LifecycleResumeEffect(view) {
        view.onResume()
        onPauseOrDispose { view.onPause() }
    }
}

private class PanoramaGlSurfaceView(context: Context) : GLSurfaceView(context) {
    lateinit var onRenderFailure: () -> Unit
    private val renderer = PanoramaGlRenderer {
        post { if (isAttachedToWindow) onRenderFailure() }
    }
    private var displayed: Bitmap? = null
    private var viewport: PanoramaViewport? = null
    private val pinch =
        ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val scale = detector.scaleFactor
                    if (scale.isFinite() && scale > 0) updateViewport { zoomBy(scale) }
                    return true
                }
            },
        )
    private val gestures =
        GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(event: MotionEvent) = true

                override fun onSingleTapUp(event: MotionEvent) = true

                override fun onScroll(
                    start: MotionEvent?,
                    event: MotionEvent,
                    distanceX: Float,
                    distanceY: Float,
                ): Boolean {
                    if (!pinch.isInProgress && event.pointerCount == 1) {
                        // Vertical field of view sets the angle per pixel on both axes.
                        val size = height.coerceAtLeast(1)
                        updateViewport { panBy(distanceX / size, distanceY / size) }
                    }
                    return true
                }
            },
        )

    init {
        setEGLContextClientVersion(3)
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
        isClickable = true
    }

    private inline fun updateViewport(action: PanoramaViewport.() -> Unit) {
        viewport?.action()
        requestRender()
    }

    fun display(bitmap: Bitmap, state: PanoramaViewport) {
        if (displayed === bitmap && viewport === state) return
        displayed = bitmap
        viewport = state
        queueEvent { renderer.display(bitmap, state) }
        requestRender()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        pinch.onTouchEvent(event)
        // The listener consumes ACTION_UP only for a tap, never for a drag or a fling.
        if (gestures.onTouchEvent(event) && event.actionMasked == MotionEvent.ACTION_UP) performClick()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        updateViewport { recenter() }
        return true
    }
}

private class PanoramaGlRenderer(private val onFailure: () -> Unit) : GLSurfaceView.Renderer {
    private var program = 0
    private var texture = 0
    private var bitmap: Bitmap? = null
    private var viewport: PanoramaViewport? = null
    private var uploadPending = true
    private var aspect = 1f
    private var position = -1
    private var aspectUniform = -1
    private var yawUniform = -1
    private var pitchUniform = -1
    private var fovUniform = -1
    private var cropUniform = -1
    private val vertices =
        ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    fun display(value: Bitmap, state: PanoramaViewport) {
        if (bitmap !== value || viewport?.projection != state.projection) uploadPending = true
        viewport = state
        bitmap = value
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // A context loss invalidates the texture name even if Compose retains the same image.
        uploadPending = true
        program = linkProgram()
        if (program == 0) {
            onFailure()
            return
        }
        position = GLES20.glGetAttribLocation(program, "aPosition")
        aspectUniform = GLES20.glGetUniformLocation(program, "uAspect")
        yawUniform = GLES20.glGetUniformLocation(program, "uYaw")
        pitchUniform = GLES20.glGetUniformLocation(program, "uPitch")
        fovUniform = GLES20.glGetUniformLocation(program, "uFov")
        cropUniform = GLES20.glGetUniformLocation(program, "uCrop")
        GLES20.glUseProgram(program)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uTexture"), 0)
        texture = IntArray(1).also { GLES20.glGenTextures(1, it, 0) }[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        aspect = width.coerceAtLeast(1).toFloat() / height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val image = bitmap ?: return
        val state = viewport ?: return
        val region = state.projection
        val direction = state.position
        if (program == 0) return
        if (uploadPending) {
            val wrap = if (region.croppedWidth == region.fullWidth) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
            try {
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, image, 0)
            } catch (_: IllegalArgumentException) {
                onFailure()
                return
            }
            if (GLES20.glGetError() != GLES20.GL_NO_ERROR) {
                onFailure()
                return
            }
            GLES20.glUniform4f(
                cropUniform,
                region.croppedLeft.toFloat() / region.fullWidth,
                region.croppedTop.toFloat() / region.fullHeight,
                region.croppedWidth.toFloat() / region.fullWidth,
                region.croppedHeight.toFloat() / region.fullHeight,
            )
            uploadPending = false
        }
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, vertices)
        GLES20.glUniform1f(aspectUniform, aspect)
        GLES20.glUniform1f(yawUniform, Math.toRadians(direction.yaw.toDouble()).toFloat())
        GLES20.glUniform1f(pitchUniform, Math.toRadians(direction.pitch.toDouble()).toFloat())
        GLES20.glUniform1f(fovUniform, Math.toRadians(direction.fieldOfView.toDouble()).toFloat())
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(position)
    }

    private fun linkProgram(): Int {
        val id = GLES20.glCreateProgram()
        if (id == 0) return 0
        for ((type, source) in listOf(GLES20.GL_VERTEX_SHADER to VERTEX, GLES20.GL_FRAGMENT_SHADER to FRAGMENT)) {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            GLES20.glAttachShader(id, shader)
            GLES20.glDeleteShader(shader)
        }
        GLES20.glLinkProgram(id)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, linked, 0)
        if (linked[0] == GLES20.GL_TRUE) return id
        GLES20.glDeleteProgram(id)
        return 0
    }

    private companion object {
        const val VERTEX =
            """
            attribute vec2 aPosition;
            varying vec2 vPosition;
            void main() {
                vPosition = aPosition;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """
        const val FRAGMENT =
            """
            precision highp float;
            varying vec2 vPosition;
            uniform sampler2D uTexture;
            uniform float uAspect, uYaw, uPitch, uFov;
            uniform vec4 uCrop;
            void main() {
                float t = tan(uFov * 0.5);
                vec3 d = normalize(vec3(vPosition.x * uAspect * t, vPosition.y * t, 1.0));
                float cp = cos(uPitch), sp = sin(uPitch);
                d = vec3(d.x, cp*d.y + sp*d.z, -sp*d.y + cp*d.z);
                float cy = cos(uYaw), sy = sin(uYaw);
                d = vec3(cy*d.x + sy*d.z, d.y, -sy*d.x + cy*d.z);
                float u = fract(atan(d.x, d.z) / 6.28318530718 + 0.5);
                float v = 0.5 - asin(clamp(d.y, -1.0, 1.0)) / 3.14159265359;
                vec2 uv = (vec2(u, v) - uCrop.xy) / uCrop.zw;
                bool outside = any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)));
                gl_FragColor = outside ? vec4(0.0, 0.0, 0.0, 1.0) : texture2D(uTexture, uv);
            }
        """
    }
}
