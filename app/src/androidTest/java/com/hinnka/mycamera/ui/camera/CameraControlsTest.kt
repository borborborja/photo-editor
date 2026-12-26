package com.hinnka.mycamera.ui.camera

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hinnka.mycamera.camera.CameraState
import com.hinnka.mycamera.video.CaptureMode
import com.hinnka.mycamera.video.VideoRecordingState
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CameraControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun shutterAndPauseActionsReflectCameraReadinessAndKeepTheDurationReadable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val spanish = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("es-ES")) }
        val resources = context.createConfigurationContext(spanish).resources
        val state = mutableStateOf(CameraState(captureMode = CaptureMode.VIDEO))
        val requestedModes = mutableListOf<CaptureMode>()
        var taps = 0
        var pauses = 0
        compose.setContent {
            CompositionLocalProvider(
                LocalResources provides resources,
                LocalDensity provides Density(LocalDensity.current.density, 2f),
            ) {
                MaterialTheme {
                    Column(Modifier.width(320.dp)) {
                        PixelCameraTopBar(
                            captureMode = state.value.captureMode,
                            recording = state.value.videoRecordingState,
                            flashMode = 0,
                            videoTorchEnabled = false,
                            isPro = false,
                            rawEnabled = false,
                            lutEnabled = false,
                            focusLocked = false,
                            onFlashClick = {},
                            onControlsClick = {},
                        )
                        PixelCameraCaptureControls(
                            state = state.value,
                            latestPhoto = null,
                            onGalleryClick = {},
                            onSwitchCameraClick = {},
                            onCaptureClick = { taps++ },
                            onLongPressStart = {},
                            onLongPressEnd = {},
                            onModeSelected = { requestedModes.add(it) },
                            onPauseToggle = { pauses++ },
                            onVideoFrameCapture = {},
                            allowLongPress = false,
                        )
                    }
                }
            }
        }
        fun control(description: String) = compose.onNodeWithContentDescription(description)
        control("Iniciar grabación").assertIsNotEnabled()
        control("Vídeo").performClick()
        control("Foto").performClick()
        compose.runOnIdle {
            assertEquals(listOf(CaptureMode.PHOTO), requestedModes)
            state.value = state.value.copy(isPreviewActive = true)
        }
        control("Iniciar grabación").assertIsEnabled().performClick()
        val recording = VideoRecordingState(isRecording = true, elapsedMs = 3_661_500L)
        compose.runOnIdle {
            assertEquals(1, taps)
            state.value = state.value.copy(videoRecordingState = recording)
        }
        control("Grabando, 1:01:01").assertIsDisplayed()
        control("Controles de la cámara").assertIsDisplayed()
        control("Pausar grabación").performClick()
        compose.runOnIdle {
            assertEquals(1, pauses)
            state.value = state.value.copy(isPreviewActive = false, videoRecordingState = recording.copy(isPaused = true))
        }
        control("Grabación en pausa, 1:01:01").assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("1:01:01", useUnmergedTree = true).performSemanticsAction(
            SemanticsActions.GetTextLayoutResult
        ) {
            it(layouts)
        }
        assertTrue(layouts.isNotEmpty() && layouts.none { it.hasVisualOverflow })
        control("Reanudar grabación").assertIsDisplayed()
        control("Detener grabación").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(2, taps) }
    }
}
