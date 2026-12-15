package com.vellum.latex.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Minimalist 1.5dp uniform-stroke SF-inspired vector icons drawn natively.
 */
@Composable
fun VIcon(
    name: String,
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.082f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (name) {
            "back" -> {
                val p = Path().apply {
                    moveTo(w * 0.62f, h * 0.20f)
                    lineTo(w * 0.32f, h * 0.50f)
                    lineTo(w * 0.62f, h * 0.80f)
                }
                drawPath(p, tint, style = stroke)
            }
            "plus" -> {
                drawLine(tint, Offset(w * 0.50f, h * 0.20f), Offset(w * 0.50f, h * 0.80f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.20f, h * 0.50f), Offset(w * 0.80f, h * 0.50f), sw, StrokeCap.Round)
            }
            "search" -> {
                drawCircle(tint, radius = w * 0.27f, center = Offset(w * 0.44f, h * 0.44f), style = stroke)
                drawLine(tint, Offset(w * 0.64f, h * 0.64f), Offset(w * 0.83f, h * 0.83f), sw, StrokeCap.Round)
            }
            "share" -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(w * 0.20f, h * 0.44f),
                    size = Size(w * 0.60f, h * 0.42f),
                    cornerRadius = CornerRadius(w * 0.10f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.50f, h * 0.16f), Offset(w * 0.50f, h * 0.60f), sw, StrokeCap.Round)
                val p = Path().apply {
                    moveTo(w * 0.34f, h * 0.30f)
                    lineTo(w * 0.50f, h * 0.15f)
                    lineTo(w * 0.66f, h * 0.30f)
                }
                drawPath(p, tint, style = stroke)
            }
            "outline" -> {
                drawLine(tint, Offset(w * 0.18f, h * 0.28f), Offset(w * 0.82f, h * 0.28f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.28f, h * 0.50f), Offset(w * 0.82f, h * 0.50f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.72f), Offset(w * 0.82f, h * 0.72f), sw, StrokeCap.Round)
            }
            "split" -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(w * 0.16f, h * 0.20f),
                    size = Size(w * 0.68f, h * 0.60f),
                    cornerRadius = CornerRadius(w * 0.10f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.16f, h * 0.50f), Offset(w * 0.84f, h * 0.50f), sw, StrokeCap.Round)
            }
            "eye" -> {
                val p = Path().apply {
                    moveTo(w * 0.12f, h * 0.50f)
                    quadraticTo(w * 0.50f, h * 0.16f, w * 0.88f, h * 0.50f)
                    quadraticTo(w * 0.50f, h * 0.84f, w * 0.12f, h * 0.50f)
                }
                drawPath(p, tint, style = stroke)
                drawCircle(tint, radius = w * 0.13f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
            }
            "edit" -> {
                val p = Path().apply {
                    moveTo(w * 0.20f, h * 0.80f)
                    lineTo(w * 0.28f, h * 0.56f)
                    lineTo(w * 0.68f, h * 0.16f)
                    lineTo(w * 0.84f, h * 0.32f)
                    lineTo(w * 0.44f, h * 0.72f)
                    close()
                }
                drawPath(p, tint, style = stroke)
            }
            "table" -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(w * 0.15f, h * 0.20f),
                    size = Size(w * 0.70f, h * 0.60f),
                    cornerRadius = CornerRadius(w * 0.08f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.15f, h * 0.42f), Offset(w * 0.85f, h * 0.42f), sw)
                drawLine(tint, Offset(w * 0.15f, h * 0.62f), Offset(w * 0.85f, h * 0.62f), sw)
                drawLine(tint, Offset(w * 0.48f, h * 0.20f), Offset(w * 0.48f, h * 0.80f), sw)
            }
            "sigma" -> {
                val p = Path().apply {
                    moveTo(w * 0.76f, h * 0.22f)
                    lineTo(w * 0.24f, h * 0.22f)
                    lineTo(w * 0.54f, h * 0.50f)
                    lineTo(w * 0.24f, h * 0.78f)
                    lineTo(w * 0.76f, h * 0.78f)
                }
                drawPath(p, tint, style = stroke)
            }
            "history" -> {
                drawCircle(tint, radius = w * 0.34f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.32f), Offset(w * 0.50f, h * 0.52f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.64f, h * 0.60f), sw, StrokeCap.Round)
            }
            "folder" -> {
                val p = Path().apply {
                    moveTo(w * 0.16f, h * 0.26f)
                    lineTo(w * 0.42f, h * 0.26f)
                    lineTo(w * 0.50f, h * 0.36f)
                    lineTo(w * 0.84f, h * 0.36f)
                    lineTo(w * 0.84f, h * 0.76f)
                    lineTo(w * 0.16f, h * 0.76f)
                    close()
                }
                drawPath(p, tint, style = stroke)
            }
            "pin" -> {
                drawCircle(tint, radius = w * 0.18f, center = Offset(w * 0.50f, h * 0.34f), style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.50f, h * 0.84f), sw, StrokeCap.Round)
            }
            "trash" -> {
                drawLine(tint, Offset(w * 0.22f, h * 0.28f), Offset(w * 0.78f, h * 0.28f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.20f), Offset(w * 0.62f, h * 0.20f), sw, StrokeCap.Round)
                val p = Path().apply {
                    moveTo(w * 0.28f, h * 0.28f)
                    lineTo(w * 0.32f, h * 0.82f)
                    lineTo(w * 0.68f, h * 0.82f)
                    lineTo(w * 0.72f, h * 0.28f)
                }
                drawPath(p, tint, style = stroke)
            }
            "more" -> {
                val r = w * 0.065f
                drawCircle(tint, r, Offset(w * 0.24f, h * 0.50f))
                drawCircle(tint, r, Offset(w * 0.50f, h * 0.50f))
                drawCircle(tint, r, Offset(w * 0.76f, h * 0.50f))
            }
            "close" -> {
                drawLine(tint, Offset(w * 0.25f, h * 0.25f), Offset(w * 0.75f, h * 0.75f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.75f, h * 0.25f), Offset(w * 0.25f, h * 0.75f), sw, StrokeCap.Round)
            }
            "image" -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(w * 0.16f, h * 0.20f),
                    size = Size(w * 0.68f, h * 0.60f),
                    cornerRadius = CornerRadius(w * 0.08f),
                    style = stroke
                )
                drawCircle(tint, w * 0.07f, Offset(w * 0.34f, h * 0.38f))
                val p = Path().apply {
                    moveTo(w * 0.20f, h * 0.74f)
                    lineTo(w * 0.44f, h * 0.52f)
                    lineTo(w * 0.60f, h * 0.66f)
                    lineTo(w * 0.72f, h * 0.54f)
                    lineTo(w * 0.82f, h * 0.74f)
                }
                drawPath(p, tint, style = stroke)
            }
            "theme" -> {
                drawCircle(tint, radius = w * 0.30f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
                drawArc(
                    tint, startAngle = -90f, sweepAngle = 180f, useCenter = true,
                    topLeft = Offset(w * 0.20f, h * 0.20f), size = Size(w * 0.60f, h * 0.60f)
                )
            }
            "check" -> {
                val p = Path().apply {
                    moveTo(w * 0.22f, h * 0.52f)
                    lineTo(w * 0.42f, h * 0.72f)
                    lineTo(w * 0.80f, h * 0.28f)
                }
                drawPath(p, tint, style = stroke)
            }
            "undo" -> {
                val p = Path().apply {
                    moveTo(w * 0.34f, h * 0.24f)
                    lineTo(w * 0.18f, h * 0.40f)
                    lineTo(w * 0.34f, h * 0.56f)
                }
                drawPath(p, tint, style = stroke)
                val arc = Path().apply {
                    moveTo(w * 0.20f, h * 0.40f)
                    lineTo(w * 0.58f, h * 0.40f)
                    quadraticTo(w * 0.82f, h * 0.40f, w * 0.82f, h * 0.60f)
                    quadraticTo(w * 0.82f, h * 0.78f, w * 0.56f, h * 0.78f)
                    lineTo(w * 0.36f, h * 0.78f)
                }
                drawPath(arc, tint, style = stroke)
            }
            "redo" -> {
                val p = Path().apply {
                    moveTo(w * 0.66f, h * 0.24f)
                    lineTo(w * 0.82f, h * 0.40f)
                    lineTo(w * 0.66f, h * 0.56f)
                }
                drawPath(p, tint, style = stroke)
                val arc = Path().apply {
                    moveTo(w * 0.80f, h * 0.40f)
                    lineTo(w * 0.42f, h * 0.40f)
                    quadraticTo(w * 0.18f, h * 0.40f, w * 0.18f, h * 0.60f)
                    quadraticTo(w * 0.18f, h * 0.78f, w * 0.44f, h * 0.78f)
                    lineTo(w * 0.64f, h * 0.78f)
                }
                drawPath(arc, tint, style = stroke)
            }
            "doc" -> {
                val p = Path().apply {
                    moveTo(w * 0.24f, h * 0.16f)
                    lineTo(w * 0.60f, h * 0.16f)
                    lineTo(w * 0.78f, h * 0.34f)
                    lineTo(w * 0.78f, h * 0.84f)
                    lineTo(w * 0.24f, h * 0.84f)
                    close()
                }
                drawPath(p, tint, style = stroke)
                drawLine(tint, Offset(w * 0.36f, h * 0.50f), Offset(w * 0.66f, h * 0.50f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.36f, h * 0.66f), Offset(w * 0.58f, h * 0.66f), sw, StrokeCap.Round)
            }
            else -> {
                drawCircle(tint, radius = w * 0.25f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
            }
        }
    }
}
