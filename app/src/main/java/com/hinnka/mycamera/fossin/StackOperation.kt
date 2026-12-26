package com.hinnka.mycamera.fossin

import android.net.Uri
import androidx.annotation.StringRes
import com.hinnka.mycamera.R
import java.util.UUID

internal enum class StackEditorTab {
    Styles,
    Tools,
    Export,
}

internal enum class StackExportMode {
    KeepProject,
    PhotoOnly,
}

internal enum class StackExportImageFormat(val mimeType: String) {
    Jpeg("image/jpeg"),
    Png("image/png"),
}

internal enum class RawEngine {
    Auto,
    Gpu,
    LibRaw,
}

internal enum class RawWhiteBalanceMode {
    AsShot,
    Auto,
    Manual,
}

/** Source-only settings. They are rendered before every non-destructive edit operation. */
internal data class RawDevelopState(
    val whiteBalanceMode: RawWhiteBalanceMode = RawWhiteBalanceMode.AsShot,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val exposure: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val blackPoint: Float = 0f,
    val whitePoint: Float = 0f,
    val denoise: Float = 0.2f,
    val sharpening: Float = 0.12f,
    val engine: RawEngine = RawEngine.Auto,
)

internal enum class StackToolCategory(@param:StringRes val labelRes: Int) {
    All(R.string.fossin_tool_category_all),
    Recent(R.string.fossin_tool_category_recent),
    Favorites(R.string.fossin_tool_category_favorites),
    Enhance(R.string.fossin_tool_category_enhance),
    Correct(R.string.fossin_tool_category_correct),
    Style(R.string.fossin_tool_category_style),
}

internal enum class StackTool(
    @param:StringRes val labelRes: Int,
    val category: StackToolCategory,
    val isGlobalGeometry: Boolean = false,
) {
    Looks(R.string.fossin_looks, StackToolCategory.Style),
    RawDevelop(R.string.fossin_raw_develop, StackToolCategory.Enhance),
    Tune(R.string.fossin_tune, StackToolCategory.Enhance),
    Details(R.string.fossin_details, StackToolCategory.Enhance),
    Dehaze(R.string.fossin_dehaze, StackToolCategory.Enhance),
    TonalContrast(R.string.fossin_tonal_contrast, StackToolCategory.Enhance),
    Curves(R.string.recipe_tab_curve, StackToolCategory.Correct),
    WhiteBalance(R.string.fossin_white_balance, StackToolCategory.Correct),
    Color(R.string.recipe_tab_color, StackToolCategory.Correct),
    ColorGrading(R.string.fossin_color_grading, StackToolCategory.Correct),
    LensBlur(R.string.fossin_lens_blur, StackToolCategory.Enhance),
    Vignette(R.string.recipe_param_vignette, StackToolCategory.Enhance),
    Selective(R.string.fossin_selective, StackToolCategory.Correct),
    Brush(R.string.fossin_brush, StackToolCategory.Correct),
    Healing(R.string.fossin_healing, StackToolCategory.Correct),
    Perspective(R.string.fossin_perspective, StackToolCategory.Correct, isGlobalGeometry = true),
    Crop(R.string.crop, StackToolCategory.Correct, isGlobalGeometry = true),
    Expand(R.string.fossin_expand, StackToolCategory.Correct, isGlobalGeometry = true),
    HeadPose(R.string.fossin_head_pose, StackToolCategory.Correct, isGlobalGeometry = true),
    Grain(R.string.recipe_param_film_grain, StackToolCategory.Style),
    Bloom(R.string.recipe_param_bloom, StackToolCategory.Style),
    Hdr(R.string.fossin_hdr_scape, StackToolCategory.Enhance),
    ChromaticAberration(R.string.fossin_chromatic_aberration, StackToolCategory.Correct),
    Halation(R.string.fossin_halation, StackToolCategory.Style),
    Vintage(R.string.fossin_vintage, StackToolCategory.Style),
    BlackWhite(R.string.fossin_black_white, StackToolCategory.Style),
    Drama(R.string.fossin_drama, StackToolCategory.Style),
    Noir(R.string.fossin_noir, StackToolCategory.Style),
    Grunge(R.string.fossin_grunge, StackToolCategory.Style),
    DoubleExposure(R.string.fossin_double_exposure, StackToolCategory.Style),
    Frame(R.string.fossin_frame, StackToolCategory.Style, isGlobalGeometry = true),
    Text(R.string.fossin_text, StackToolCategory.Style, isGlobalGeometry = true),
}

/**
 * Stable operation groups persisted with each layer. `StackTool` remains the UI entry point; this type is the
 * renderer/project contract which lets new controls be added without treating a project as a single opaque recipe.
 */
internal enum class StackOperationType {
    Look,
    Tone,
    Detail,
    Dehaze,
    TonalContrast,
    Curves,
    WhiteBalance,
    Color,
    ColorGrading,
    LensBlur,
    Vignette,
    LocalAdjustment,
    Retouch,
    Geometry,
    Effect,
    Overlay,
    Decoration,
}

internal val StackTool.operationType: StackOperationType
    get() =
        when (this) {
            StackTool.Looks -> StackOperationType.Look
            StackTool.Tune -> StackOperationType.Tone
            StackTool.Details -> StackOperationType.Detail
            StackTool.Dehaze -> StackOperationType.Dehaze
            StackTool.TonalContrast -> StackOperationType.TonalContrast
            StackTool.Curves -> StackOperationType.Curves
            StackTool.WhiteBalance -> StackOperationType.WhiteBalance
            StackTool.Color -> StackOperationType.Color
            StackTool.ColorGrading -> StackOperationType.ColorGrading
            StackTool.LensBlur -> StackOperationType.LensBlur
            StackTool.Vignette -> StackOperationType.Vignette
            StackTool.Selective,
            StackTool.Brush -> StackOperationType.LocalAdjustment
            StackTool.Healing -> StackOperationType.Retouch
            StackTool.Perspective,
            StackTool.Crop,
            StackTool.Expand,
            StackTool.HeadPose -> StackOperationType.Geometry
            StackTool.Grain,
            StackTool.Bloom,
            StackTool.Hdr,
            StackTool.ChromaticAberration,
            StackTool.Halation,
            StackTool.Vintage,
            StackTool.BlackWhite,
            StackTool.Drama,
            StackTool.Noir,
            StackTool.Grunge -> StackOperationType.Effect
            StackTool.DoubleExposure -> StackOperationType.Overlay
            StackTool.Frame,
            StackTool.Text -> StackOperationType.Decoration
            StackTool.RawDevelop -> StackOperationType.Tone
        }

internal val StackTool.isExpensivePreviewOperation: Boolean
    get() =
        when (this) {
            StackTool.Details,
            StackTool.Dehaze,
            StackTool.Curves,
            StackTool.LensBlur,
            StackTool.Healing,
            StackTool.Hdr,
            StackTool.DoubleExposure -> true
            else -> false
        }

internal data class StackMask(
    val alpha: ByteArray,
    val width: Int,
    val height: Int,
    val inverted: Boolean = false,
    val feather: Float = 0.08f,
) {
    init {
        require(width > 0 && height > 0 && alpha.size.toLong() == width.toLong() * height)
        require(feather.isFinite() && feather in 0f..0.4f)
    }
}

internal data class StackOperation(
    val id: String = UUID.randomUUID().toString(),
    val tool: StackTool,
    val type: StackOperationType = tool.operationType,
    val payloadVersion: Int = 1,
    val state: EditorState = EditorState(),
    val preset: String? = null,
    val mask: StackMask? = null,
    val enabled: Boolean = true,
)

/**
 * Stack operations are intentionally immutable. These helpers create a new list so an operation reorder or duplicate is an
 * undoable edit just like changing a parameter.
 */
internal fun List<StackOperation>.duplicateStackOperation(id: String): List<StackOperation> {
    val index = indexOfFirst { it.id == id }
    if (index < 0) return this
    val copy = this[index].copy(id = UUID.randomUUID().toString())
    return toMutableList().apply { add(index + 1, copy) }
}

internal fun List<StackOperation>.moveStackOperation(id: String, offset: Int): List<StackOperation> {
    val index = indexOfFirst { it.id == id }
    val destination = index + offset
    if (index < 0 || destination !in indices) return this
    return toMutableList().apply { add(destination, removeAt(index)) }
}

internal data class StackProjectSummary(
    val id: String,
    val uri: Uri,
    val title: String,
    val updatedAt: Long,
    val previewUri: Uri? = null,
    val rawDevelop: RawDevelopState? = null,
    val panorama: Panorama360Metadata? = null,
)

internal data class StackProject(
    val id: String,
    val uri: Uri,
    val title: String,
    val operations: List<StackOperation>,
    val rawDevelop: RawDevelopState? = null,
    val panorama: Panorama360Metadata? = null,
)
