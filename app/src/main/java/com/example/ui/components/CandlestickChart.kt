package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.domain.indicators.TechnicalIndicators
import com.example.domain.model.Candle
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.ObsidianOutline
import kotlin.math.max
import kotlin.math.min

@Composable
fun CandlestickBracketChart(
    candles: List<Candle>,
    stopLossPrice: Double,
    takeProfitPrice: Double,
    entryPrice: Double,
    modifier: Modifier = Modifier
) {
    val recent = candles.takeLast(35)
    if (recent.isEmpty()) return

    val closes = recent.map { it.close }
    val ema9 = TechnicalIndicators.calculateEmaSeries(closes, 9)
    val ema21 = TechnicalIndicators.calculateEmaSeries(closes, 21)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(185.dp)
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val rawMin = min(recent.minOf { it.low }, min(stopLossPrice, takeProfitPrice))
        val rawMax = max(recent.maxOf { it.high }, max(stopLossPrice, takeProfitPrice))
        val span = (rawMax - rawMin).coerceAtLeast(0.01)
        val padMin = rawMin - span * 0.06
        val padMax = rawMax + span * 0.06
        val totalSpan = (padMax - padMin).coerceAtLeast(0.01)

        fun yForPrice(price: Double): Float {
            val norm = ((price - padMin) / totalSpan).toFloat()
            return h - (norm * h)
        }

        // Subtle horizontal grid
        for (i in 1..3) {
            val y = (h / 4f) * i
            drawLine(
                color = ObsidianOutline.copy(alpha = 0.5f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)

        // Take-Profit line (+8%)
        val tpY = yForPrice(takeProfitPrice)
        drawLine(
            color = BullEmerald.copy(alpha = 0.85f),
            start = Offset(0f, tpY),
            end = Offset(w, tpY),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = dashEffect
        )

        // Entry reference line
        val entryY = yForPrice(entryPrice)
        drawLine(
            color = Color.White.copy(alpha = 0.35f),
            start = Offset(0f, entryY),
            end = Offset(w, entryY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = dashEffect
        )

        // Stop-Loss line (-4%)
        val slY = yForPrice(stopLossPrice)
        drawLine(
            color = BearCrimson.copy(alpha = 0.85f),
            start = Offset(0f, slY),
            end = Offset(w, slY),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = dashEffect
        )

        val stepX = w / recent.size.coerceAtLeast(1)
        val bodyWidth = (stepX * 0.58f).coerceAtLeast(3f)

        recent.forEachIndexed { idx, candle ->
            val centerX = idx * stepX + stepX / 2f
            val isBull = candle.close >= candle.open
            val color = if (isBull) BullEmerald else BearCrimson

            val highY = yForPrice(candle.high)
            val lowY = yForPrice(candle.low)
            drawLine(
                color = color,
                start = Offset(centerX, highY),
                end = Offset(centerX, lowY),
                strokeWidth = 1.4.dp.toPx()
            )

            val openY = yForPrice(candle.open)
            val closeY = yForPrice(candle.close)
            val top = min(openY, closeY)
            val bodyH = max(2.dp.toPx(), kotlin.math.abs(closeY - openY))
            drawRect(
                color = color,
                topLeft = Offset(centerX - bodyWidth / 2f, top),
                size = Size(bodyWidth, bodyH)
            )
        }

        // EMA 9 overlay
        if (ema9.size == recent.size) {
            val path9 = Path()
            ema9.forEachIndexed { idx, v ->
                val x = idx * stepX + stepX / 2f
                val y = yForPrice(v)
                if (idx == 0) path9.moveTo(x, y) else path9.lineTo(x, y)
            }
            drawPath(path9, color = AccentCyan, style = Stroke(width = 1.6.dp.toPx()))
        }

        // EMA 21 overlay
        if (ema21.size == recent.size) {
            val path21 = Path()
            ema21.forEachIndexed { idx, v ->
                val x = idx * stepX + stepX / 2f
                val y = yForPrice(v)
                if (idx == 0) path21.moveTo(x, y) else path21.lineTo(x, y)
            }
            drawPath(path21, color = AccentAmber, style = Stroke(width = 1.6.dp.toPx()))
        }
    }
}
