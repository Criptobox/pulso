package com.example.domain.indicators

import com.example.domain.model.Candle
import com.example.domain.model.TechnicalSnapshot
import com.example.domain.model.TradeDirection
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

object TechnicalIndicators {

    fun calculateEmaSeries(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty() || period <= 0) return emptyList()
        if (values.size < period) return listOf(values.average())
        val multiplier = 2.0 / (period + 1.0)
        val result = MutableList(values.size) { 0.0 }
        val initialSma = values.take(period).average()
        result[period - 1] = initialSma
        for (i in 0 until period - 1) {
            result[i] = values.take(i + 1).average()
        }
        var prevEma = initialSma
        for (i in period until values.size) {
            val current = (values[i] - prevEma) * multiplier + prevEma
            result[i] = current
            prevEma = current
        }
        return result
    }

    fun calculateRsi(closes: List<Double>, period: Int = 14): Double {
        if (closes.size <= period) return 50.0
        var gainSum = 0.0
        var lossSum = 0.0
        for (i in 1..period) {
            val change = closes[i] - closes[i - 1]
            if (change >= 0) gainSum += change else lossSum += abs(change)
        }
        var avgGain = gainSum / period
        var avgLoss = lossSum / period
        for (i in (period + 1) until closes.size) {
            val change = closes[i] - closes[i - 1]
            val gain = if (change > 0) change else 0.0
            val loss = if (change < 0) abs(change) else 0.0
            avgGain = ((avgGain * (period - 1)) + gain) / period
            avgLoss = ((avgLoss * (period - 1)) + loss) / period
        }
        if (avgLoss == 0.0) return 100.0
        val rs = avgGain / avgLoss
        return 100.0 - (100.0 / (1.0 + rs))
    }

    data class MacdResult(val line: Double, val signal: Double, val histogram: Double)

    fun calculateMacd(closes: List<Double>): MacdResult {
        if (closes.size < 26) return MacdResult(0.0, 0.0, 0.0)
        val ema12 = calculateEmaSeries(closes, 12)
        val ema26 = calculateEmaSeries(closes, 26)
        val macdLineSeries = ema12.indices.map { ema12[it] - ema26[it] }
        val validMacd = macdLineSeries.drop(25)
        val signalSeries = calculateEmaSeries(validMacd, 9)
        val macd = validMacd.lastOrNull() ?: 0.0
        val signal = signalSeries.lastOrNull() ?: 0.0
        return MacdResult(line = macd, signal = signal, histogram = macd - signal)
    }

    fun calculateAtr(candles: List<Candle>, period: Int = 14): Double {
        if (candles.size < 2) return 0.0
        val trs = mutableListOf<Double>()
        for (i in 1 until candles.size) {
            val cur = candles[i]
            val prevClose = candles[i - 1].close
            val tr = max(
                cur.high - cur.low,
                max(abs(cur.high - prevClose), abs(cur.low - prevClose))
            )
            trs.add(tr)
        }
        if (trs.size < period) return trs.average()
        var atr = trs.take(period).average()
        for (i in period until trs.size) {
            atr = ((atr * (period - 1)) + trs[i]) / period
        }
        return atr
    }

    data class BollingerResult(val upper: Double, val middle: Double, val lower: Double)

    fun calculateBollingerBands(closes: List<Double>, period: Int = 20, stdMult: Double = 2.0): BollingerResult {
        if (closes.isEmpty()) return BollingerResult(0.0, 0.0, 0.0)
        val slice = closes.takeLast(period)
        val mean = slice.average()
        val variance = slice.sumOf { (it - mean).pow(2) } / slice.size
        val stdDev = sqrt(variance)
        return BollingerResult(
            upper = mean + stdMult * stdDev,
            middle = mean,
            lower = mean - stdMult * stdDev
        )
    }

    fun analyzeStock(
        symbol: String,
        companyName: String,
        candles: List<Candle>
    ): TechnicalSnapshot {
        require(candles.isNotEmpty()) { "Candles cannot be empty for $symbol" }
        val closes = candles.map { it.close }
        val currentPrice = closes.last()
        val prevClose = if (closes.size >= 2) closes[closes.size - 2] else currentPrice
        val dailyChangePct = if (prevClose > 0) ((currentPrice - prevClose) / prevClose) * 100.0 else 0.0

        val rsi14 = calculateRsi(closes, 14)
        val ema9 = calculateEmaSeries(closes, 9).lastOrNull() ?: currentPrice
        val ema21 = calculateEmaSeries(closes, 21).lastOrNull() ?: currentPrice
        val ema50 = calculateEmaSeries(closes, 50).lastOrNull() ?: currentPrice
        val macd = calculateMacd(closes)
        val atr14 = calculateAtr(candles, 14)
        val atrPct = if (currentPrice > 0) (atr14 / currentPrice) * 100.0 else 0.0
        val bb = calculateBollingerBands(closes, 20, 2.0)

        val volumes = candles.takeLast(21).map { it.volume.toDouble() }
        val currentVol = volumes.lastOrNull() ?: 1.0
        val avgVol = if (volumes.size > 1) volumes.dropLast(1).average().coerceAtLeast(1.0) else currentVol.coerceAtLeast(1.0)
        val volumeRatio = currentVol / avgVol

        // Dual directional scoring: Bullish (Long) vs Bearish (Short)
        var bullPoints = 0
        var bearPoints = 0
        val bullReasons = mutableListOf<String>()
        val bearReasons = mutableListOf<String>()

        if (ema9 > ema21 && currentPrice > ema21) {
            bullPoints += 25
            bullReasons += "Cruce alcista EMA 9 > EMA 21 con precio sobre soporte dinámico."
        } else if (ema9 < ema21 && currentPrice < ema21) {
            bearPoints += 25
            bearReasons += "Estructura bajista EMA 9 < EMA 21 con presión vendedora."
        }

        if (currentPrice > ema50) {
            bullPoints += 15
            bullReasons += "Tendencia macro sobre EMA 50."
        } else {
            bearPoints += 15
            bearReasons += "Cotizando debajo de la media EMA 50."
        }

        when {
            rsi14 < 34.0 -> {
                bullPoints += 25
                bullReasons += "RSI(14) en ${rsi14.toInt()} (zona de sobreventa, potencial rebote)."
            }
            rsi14 in 45.0..68.0 -> {
                bullPoints += 15
                bullReasons += "RSI(14) saludable en ${rsi14.toInt()} con momentum alcista."
            }
            rsi14 > 74.0 && macd.histogram <= 0 -> {
                bearPoints += 25
                bearReasons += "RSI(14) sobrecomprado (${rsi14.toInt()}) con pérdida de impulso MACD."
            }
            rsi14 in 36.0..48.0 -> {
                bearPoints += 15
                bearReasons += "RSI(14) débil en ${rsi14.toInt()} favoreciendo continuidad bajista."
            }
        }

        if (macd.histogram > 0 && macd.line > macd.signal) {
            bullPoints += 20
            bullReasons += "MACD positivo con histograma expansivo al alza."
        } else if (macd.histogram < 0 && macd.line < macd.signal) {
            bearPoints += 20
            bearReasons += "MACD en cruce bajista con momentum negativo."
        }

        if (currentPrice <= bb.lower * 1.015) {
            bullPoints += 15
            bullReasons += "Precio cerca de Banda de Bollinger inferior (soporte estadístico)."
        } else if (currentPrice >= bb.upper * 0.985) {
            bearPoints += 15
            bearReasons += "Precio tocando Banda de Bollinger superior (posible rechazo)."
        }

        if (volumeRatio >= 1.2) {
            if (dailyChangePct >= 0) {
                bullPoints += 10
                bullReasons += "Volumen institucional ${String.format("%.1f", volumeRatio)}x sobre promedio."
            } else {
                bearPoints += 10
                bearReasons += "Volumen vendedor elevado (${String.format("%.1f", volumeRatio)}x promedio)."
            }
        }

        val slAtrSafe = atrPct == 0.0 || (4.0 >= atrPct * 1.25)
        val recommendedDirection = if (bullPoints >= bearPoints) TradeDirection.LONG else TradeDirection.SHORT
        val rawScore = max(bullPoints, bearPoints).coerceIn(25, 98)
        val strength = when {
            rawScore >= 75 -> "Confluencia Alta"
            rawScore >= 55 -> "Confluencia Media"
            else -> "Setup Especulativo"
        }

        val rationale = (if (recommendedDirection == TradeDirection.LONG) bullReasons else bearReasons).toMutableList()
        if (!slAtrSafe) {
            rationale += "Alerta volatilidad: ATR(14) es ${String.format("%.1f", atrPct)}%; el SL de 4% puede quedar ajustado."
        } else {
            rationale += "Volatilidad ATR(14) de ${String.format("%.1f", atrPct)}% compatible con Stop-Loss del 4%."
        }

        return TechnicalSnapshot(
            symbol = symbol,
            companyName = companyName,
            currentPrice = currentPrice,
            dailyChangePct = dailyChangePct,
            candles = candles,
            rsi14 = rsi14,
            ema9 = ema9,
            ema21 = ema21,
            ema50 = ema50,
            macdLine = macd.line,
            macdSignal = macd.signal,
            macdHistogram = macd.histogram,
            atr14 = atr14,
            atrPct = atrPct,
            bollingerUpper = bb.upper,
            bollingerLower = bb.lower,
            volumeRatio = volumeRatio,
            setupScore = rawScore,
            recommendedDirection = recommendedDirection,
            signalStrengthLabel = strength,
            rationaleBullets = rationale,
            slAtrSafe = slAtrSafe
        )
    }
}
