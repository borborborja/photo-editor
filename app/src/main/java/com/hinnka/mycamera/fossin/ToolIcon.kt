package com.hinnka.mycamera.fossin

import androidx.compose.foundation.Canvas
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import com.hinnka.mycamera.ui.icons.AppIcons

@Composable
internal fun ToolIcon(tool: StackTool, modifier: Modifier, color: Color) {
    val vector =
        when (tool) {
            StackTool.Looks -> AppIcons.FilterVintage
            StackTool.RawDevelop -> AppIcons.CameraAlt
            StackTool.Tune -> AppIcons.Tune
            StackTool.Details -> AppIcons.GridView
            StackTool.TonalContrast -> AppIcons.BarChart
            StackTool.Color -> AppIcons.Palette
            StackTool.Crop -> AppIcons.Crop169
            StackTool.Expand -> AppIcons.OpenInFull
            StackTool.HeadPose -> AppIcons.ScreenRotation
            StackTool.Grain -> AppIcons.Grain
            StackTool.Bloom -> AppIcons.AutoAwesome
            StackTool.Hdr -> AppIcons.FilterNone
            StackTool.Vintage -> AppIcons.FilterVintage
            StackTool.BlackWhite -> AppIcons.Contrast
            StackTool.Drama -> AppIcons.Bolt
            StackTool.Grunge -> AppIcons.GridView
            StackTool.DoubleExposure -> AppIcons.Layers
            StackTool.Frame -> AppIcons.FilterFrames
            else -> null
        }
    if (vector != null) {
        Icon(vector, null, modifier, tint = color)
        return
    }
    Canvas(modifier) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(color, Offset(x1, y1), Offset(x2, y2), 1.8f, StrokeCap.Round)
            fun ring(x: Float, y: Float, radius: Float) = drawCircle(color, radius, Offset(x, y), style = Stroke(1.7f))
            when (tool) {
                StackTool.Brush -> {
                    drawPath(
                        Path().apply {
                            moveTo(8f, 13f)
                            lineTo(19f, 2f)
                            quadraticTo(23f, 1f, 21f, 5f)
                            lineTo(11f, 16f)
                            close()
                        },
                        color,
                    )
                    drawPath(
                        Path().apply {
                            moveTo(2f, 21f)
                            cubicTo(6f, 18f, 3f, 14f, 8f, 15f)
                            cubicTo(13f, 18f, 8f, 23f, 2f, 21f)
                        },
                        color,
                    )
                }
                StackTool.Healing -> {
                    drawPath(
                        Path().apply {
                            moveTo(4f, 14f)
                            lineTo(14f, 4f)
                            cubicTo(19f, -1f, 25f, 6f, 20f, 10f)
                            lineTo(10f, 20f)
                            cubicTo(5f, 25f, -1f, 18f, 4f, 14f)
                        },
                        color,
                        style = Stroke(1.8f),
                    )
                    line(6.7f, 11.3f, 12.7f, 17.3f)
                    line(11.3f, 6.7f, 17.3f, 12.7f)
                    drawCircle(color, 1.1f, Offset(12f, 12f))
                }
                StackTool.Curves -> {
                    line(3f, 3f, 3f, 21f)
                    line(3f, 21f, 21f, 21f)
                    drawPath(
                        Path().apply {
                            moveTo(3f, 18f)
                            cubicTo(18f, 18f, 6f, 5f, 21f, 5f)
                        },
                        color,
                        style = Stroke(1.8f),
                    )
                    drawCircle(color, 2.5f, Offset(12f, 11.5f))
                }
                StackTool.Perspective ->
                    drawPath(
                        Path().apply {
                            moveTo(2f, 6f)
                            lineTo(22f, 3f)
                            lineTo(18f, 21f)
                            lineTo(6f, 18f)
                            close()
                        },
                        color,
                        style = Stroke(2f),
                    )
                StackTool.Text -> {
                    line(4f, 7f, 4f, 4f)
                    line(4f, 4f, 20f, 4f)
                    line(20f, 4f, 20f, 7f)
                    line(12f, 4f, 12f, 20f)
                    line(8f, 20f, 16f, 20f)
                }
                StackTool.Dehaze -> {
                    line(3f, 6f, 18f, 6f)
                    line(7f, 12f, 21f, 12f)
                    line(3f, 18f, 16f, 18f)
                }
                StackTool.WhiteBalance -> {
                    ring(12f, 12f, 5f)
                    repeat(8) { i ->
                        val a = i * Math.PI / 4
                        val x = kotlin.math.cos(a).toFloat()
                        val y = kotlin.math.sin(a).toFloat()
                        line(12f + x * 8f, 12f + y * 8f, 12f + x * 10f, 12f + y * 10f)
                    }
                }
                StackTool.ColorGrading -> {
                    ring(12f, 7f, 5f)
                    ring(7f, 16f, 5f)
                    ring(17f, 16f, 5f)
                }
                StackTool.ChromaticAberration -> {
                    ring(8f, 12f, 6f)
                    ring(16f, 12f, 6f)
                }
                StackTool.Noir -> {
                    ring(12f, 12f, 9f)
                    drawArc(color, 90f, 180f, true, Offset(3f, 3f), Size(18f, 18f))
                }
                StackTool.Selective -> {
                    ring(12f, 12f, 7f)
                    line(2f, 12f, 8f, 12f)
                    line(16f, 12f, 22f, 12f)
                    line(12f, 2f, 12f, 8f)
                    line(12f, 16f, 12f, 22f)
                }
                StackTool.Vignette -> {
                    drawRect(color, Offset(2f, 4f), Size(20f, 16f), style = Stroke(1.7f))
                    drawOval(color, Offset(6f, 8f), Size(12f, 8f), style = Stroke(1.7f))
                }
                StackTool.Halation -> {
                    ring(12f, 12f, 9f)
                    drawCircle(color, 5f, Offset(12f, 12f))
                }
                StackTool.LensBlur -> {
                    ring(12f, 12f, 9f)
                    ring(12f, 12f, 5f)
                }
                else -> Unit
            }
        }
    }
}
