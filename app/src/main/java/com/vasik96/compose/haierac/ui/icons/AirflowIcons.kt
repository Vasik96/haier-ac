package com.vasik96.compose.haierac.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * Louver position icons in the style of Material Symbols (24 dp grid, 2 dp rounded strokes):
 * an indoor unit with the air leaving it in the chosen direction, like the hOn app shows them.
 */
object AirflowIcons {

    /** Side view, positions 1..5: from straight ahead (horizontal) to straight down. */
    val vertical: List<ImageVector> = listOf(0f, 22f, 45f, 68f, 90f).mapIndexed { i, angle ->
        icon("AirflowVertical${i + 1}") {
            // Wall unit seen from the side, top right, with its outlet.
            roundedRect(left = 15f, top = 2f, right = 22f, bottom = 10f, radius = 2f)
            line(18f, 7f, 19.5f, 7f)
            // Two streams from the outlet, [angle] below the horizontal, fanning slightly apart.
            for ((offset, spread) in listOf(-1f to -7f, 1f to 7f)) {
                val rad = Math.toRadians((angle + spread).toDouble().coerceIn(-8.0, 98.0))
                val dx = -cos(rad).toFloat()
                val dy = sin(rad).toFloat()
                // Start points side by side, perpendicular to the stream.
                val base = Math.toRadians(angle.toDouble())
                val sx = 13f + sin(base).toFloat() * 2.4f * offset
                val sy = 11.5f + cos(base).toFloat() * 2.4f * offset
                line(sx, sy, sx + dx * 8f, sy + dy * 8f)
            }
        }
    }

    /**
     * Front view, positions 1..5 as in the hOn app: centre, wide, far left, left, right.
     * Each entry lists the stream angles (degrees from straight down; negative = left).
     */
    val horizontal: List<ImageVector> = listOf(
        listOf(-14f, 0f, 14f),
        listOf(-42f, 0f, 42f),
        listOf(-70f, -45f),
        listOf(-38f, -14f),
        listOf(14f, 38f),
    ).mapIndexed { i, angles ->
        icon("AirflowHorizontal${i + 1}") {
            // Wide unit seen from the front, at the top.
            roundedRect(left = 2f, top = 2.5f, right = 22f, bottom = 9.5f, radius = 2f)
            line(7f, 6f, 17f, 6f)
            val spread = if (angles.size == 3) 5f else 5f
            // Smaller angles start further left, so the streams fan out and never touch.
            angles.sorted().forEachIndexed { k, angle ->
                val rad = Math.toRadians(angle.toDouble())
                val dx = sin(rad).toFloat()
                val dy = cos(rad).toFloat()
                val sx = 12f + (k - (angles.size - 1) / 2f) * spread
                line(sx, 12.5f, sx + dx * 8.5f, 12.5f + dy * 8.5f)
            }
        }
    }

    private fun icon(name: String, content: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = content,
        ).build()

    private fun PathBuilder.line(x1: Float, y1: Float, x2: Float, y2: Float) {
        moveTo(x1, y1)
        lineTo(x2, y2)
    }

    private fun PathBuilder.roundedRect(left: Float, top: Float, right: Float, bottom: Float, radius: Float) {
        moveTo(left + radius, top)
        lineTo(right - radius, top)
        arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = right, y1 = top + radius)
        lineTo(right, bottom - radius)
        arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = right - radius, y1 = bottom)
        lineTo(left + radius, bottom)
        arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = left, y1 = bottom - radius)
        lineTo(left, top + radius)
        arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = left + radius, y1 = top)
        close()
    }
}
