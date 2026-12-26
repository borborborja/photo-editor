package com.hinnka.mycamera.fossin

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.scale
import com.hinnka.mycamera.gallery.calculateBitmapDecodeTarget
import com.hinnka.mycamera.lut.LutImageProcessor
import com.hinnka.mycamera.model.ColorRecipeParams
import com.hinnka.mycamera.raw.RawDemosaicProcessor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Decode sensor data even when the device cannot run the GLES 3.1 compute pipeline. */
internal object EditorRawDecoder {
    init {
        System.loadLibrary("my-native-lib")
    }

    private external fun developNative(
        path: String,
        maxEdge: Int,
        autoWb: Boolean,
        exposure: Float,
        denoise: Float,
    ): Bitmap?

    private suspend fun developGpu(context: Context, staged: File, develop: RawDevelopState) =
        RawDemosaicProcessor.getInstance()
            .process(
                context = context.applicationContext,
                dngFilePath = staged.absolutePath,
                aspectRatio = null,
                cropRegion = null,
                rotation = 0,
                rawExposureCompensation = develop.exposure,
                rawHighlightsAdjustment = develop.highlights,
                rawShadowsAdjustment = develop.shadows,
                rawBlackPointCorrection = develop.blackPoint,
                rawWhitePointCorrection = develop.whitePoint,
                rawAutoWhiteBalanceEstimate = develop.whiteBalanceMode == RawWhiteBalanceMode.Auto,
                sharpeningValue = develop.sharpening,
                denoiseValue = develop.denoise,
            )

    suspend fun develop(
        context: Context,
        processor: LutImageProcessor,
        file: File,
        state: RawDevelopState,
        maxEdge: Int,
        exportOperations: List<StackOperation>,
    ): StackDecodedSource? =
        withContext(Dispatchers.Default) {
            val glVersion = context.getSystemService(ActivityManager::class.java).deviceConfigurationInfo.reqGlEsVersion
            val tryGpu = state.engine != RawEngine.LibRaw && glVersion >= 0x30001
            val gpu = if (tryGpu) developGpu(context, file, state) else null
            currentCoroutineContext().ensureActive()
            // Once chosen, the engine must stay stable across slider events, reopen and export.
            // Never replace a failed export on a compute-capable device by a different colour pipeline.
            if (tryGpu && state.engine == RawEngine.Gpu && gpu == null) return@withContext null
            val cpu = gpu == null
            val engine = if (cpu) RawEngine.LibRaw else RawEngine.Gpu
            var result =
                gpu
                    ?: developNative(
                        file.absolutePath,
                        // LibRaw's half-size mode would discard sensor pixels needed by a later crop.
                        if (exportOperations.hasEnabledCrop()) 0 else maxEdge,
                        state.whiteBalanceMode == RawWhiteBalanceMode.Auto,
                        state.exposure,
                        state.denoise,
                    )
                    ?: return@withContext null
            fun replace(next: Bitmap) {
                if (next !== result) result.recycle()
                result = next
            }
            try {
                currentCoroutineContext().ensureActive()
                val edge = exportOperations.exportDecodeEdge(result.width, result.height, maxEdge)
                if (edge > 0 && maxOf(result.width, result.height) > edge) {
                    val target = calculateBitmapDecodeTarget(result.width, result.height, edge, assumedBytesPerPixel = 4)
                    replace(result.scale(target.width, target.height))
                }
                val manual = state.whiteBalanceMode == RawWhiteBalanceMode.Manual
                val recipe =
                    ColorRecipeParams(
                        temperature = if (manual) state.temperature else 0f,
                        tint = if (manual) state.tint else 0f,
                        highlights = if (cpu) state.highlights else 0f,
                        shadows = if (cpu) state.shadows else 0f,
                        toneToe = if (cpu) state.blackPoint else 0f,
                        toneShoulder = if (cpu) state.whitePoint else 0f,
                    )
                if (!recipe.isDefault()) {
                    val adjusted = processor.applyLut(result, lutConfig = null, colorRecipeParams = recipe)
                    check(adjusted !== result) { "RAW colour correction failed" }
                    replace(adjusted)
                }
                if (cpu && state.sharpening > 0.001f) replace(applySharpen(result, state.sharpening))
                StackDecodedSource(result, state.copy(engine = engine))
            } catch (error: Throwable) {
                result.recycle()
                throw error
            }
        }
}
