package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.ObsidianOutline
import kotlin.math.max
import kotlin.math.min

/**
 * Curva de capital acumulada a partir del journal. Verde si el equity neto sube,
 * rojo si baja; la línea punteada marca el capital inicial.
 */
@Composable
fun EquityCurveChart(
    equityPoints: List<Double>,
    startingCapital: Double,
    modifier: Modifier = Modifier
) {
    if (equityPoints.size < 2) {
        Canvas(
            modifier = modifier
                .fillMaxWidth()
                .height(120.dp)
        ) {
            drawLine(
                color = ObsidianOutline,
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            )
        }
        return
    }

    val minValue = min(equityPoints.min(), startingCapital)
    val maxValue = max(equityPoints.max(), startingCapital)
    val span = (maxValue - minValue).coerceAtLeast(0.01)
    val paddedMin = minValue - span * 0.08
    val paddedMax = maxValue + span * 0.08
    val totalSpan = (paddedMax - paddedMin).coerceAtLeast(0.01)
    val isUp = equityPoints.last() >= startingCapital
    val lineColor = if (isUp) BullEmerald else BearCrimson

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(120.dp)
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        fun yFor(value: Double): Float {
            val norm = ((value - paddedMin) / totalSpan).toFloat()
            return h - (norm * h)
        }

        val stepX = w / (equityPoints.size - 1).coerceAtLeast(1)

        // Capital inicial de referencia
        val baselineY = yFor(startingCapital)
        drawLine(
            color = ObsidianOutline,
            start = Offset(0f, baselineY),
            end = Offset(w, baselineY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
        )

        val linePath = Path()
        equityPoints.forEachIndexed { index, value ->
            val x = index * stepX
            val y = yFor(value)
            if (index == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
        }

        // Área bajo la curva con degradado
        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)
            )
        )
        drawPath(linePath, color = lineColor, style = Stroke(width = 2.dp.toPx()))
    }
}
