package com.example.domain.model

import kotlin.math.abs
import kotlin.math.floor

enum class TradeDirection(val labelEs: String, val apiSide: String) {
    LONG("ALCISTA (Long)", "buy"),
    SHORT("BAJISTA (Short)", "sell")
}

enum class OrderType(val labelEs: String, val apiType: String) {
    MARKET("Mercado", "market"),
    LIMIT("Límite", "limit")
}

enum class OrderStatus(val labelEs: String) {
    SCHEDULED("Programada"),
    EXECUTING("Ejecutando"),
    EXECUTED("Abierta (Paper)"),
    CLOSED("Cerrada (Paper)"),
    FAILED("Error"),
    CANCELLED("Cancelada");

    /** Posición viva: el monitor de precio la vigila y puede cerrarla. */
    val isOpenPosition: Boolean get() = this == EXECUTED
}

data class Candle(
    val timestampSec: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Long
)

data class TechnicalSnapshot(
    val symbol: String,
    val companyName: String,
    val currentPrice: Double,
    val dailyChangePct: Double,
    val candles: List<Candle>,
    val rsi14: Double,
    val ema9: Double,
    val ema21: Double,
    val ema50: Double,
    val macdLine: Double,
    val macdSignal: Double,
    val macdHistogram: Double,
    val atr14: Double,
    val atrPct: Double,
    val bollingerUpper: Double,
    val bollingerLower: Double,
    val volumeRatio: Double,
    val setupScore: Int,
    val recommendedDirection: TradeDirection,
    val signalStrengthLabel: String,
    val rationaleBullets: List<String>,
    val slAtrSafe: Boolean,
    val fetchedAtMillis: Long = System.currentTimeMillis()
)

data class RiskConfig(
    val accountCapital: Double = 10_000.0,
    val capitalRiskPct: Double = 2.0,
    val stopLossPct: Double = 4.0,
    val takeProfitPct: Double = 8.0
)

data class PositionSizingPlan(
    val direction: TradeDirection,
    val entryPrice: Double,
    val stopLossPrice: Double,
    val takeProfitPrice: Double,
    val positionNotional: Double,
    val shares: Double,
    val maxLossUsd: Double,
    val targetGainUsd: Double,
    val accountImpactLossPct: Double,
    val accountImpactGainPct: Double,
    val riskRewardRatio: Double
)

object RiskCalculator {
    fun calculatePlan(
        entryPrice: Double,
        direction: TradeDirection,
        config: RiskConfig
    ): PositionSizingPlan {
        val safeEntry = entryPrice.coerceAtLeast(0.01)
        val slFrac = (config.stopLossPct / 100.0).coerceAtLeast(0.001)
        val tpFrac = (config.takeProfitPct / 100.0).coerceAtLeast(0.001)
        val riskFrac = (config.capitalRiskPct / 100.0).coerceAtLeast(0.001)

        val maxCapitalRiskUsd = config.accountCapital * riskFrac
        // Position notional derived from 2% account risk divided by SL distance (e.g. 4% SL -> 50% capital allocated)
        val rawNotional = maxCapitalRiskUsd / slFrac
        val cappedNotional = rawNotional.coerceAtMost(config.accountCapital)
        val shares = floor((cappedNotional / safeEntry) * 100.0) / 100.0

        val actualNotional = shares * safeEntry
        val actualLossUsd = actualNotional * slFrac
        val actualGainUsd = actualNotional * tpFrac

        val slPrice = when (direction) {
            TradeDirection.LONG -> safeEntry * (1.0 - slFrac)
            TradeDirection.SHORT -> safeEntry * (1.0 + slFrac)
        }
        val tpPrice = when (direction) {
            TradeDirection.LONG -> safeEntry * (1.0 + tpFrac)
            TradeDirection.SHORT -> safeEntry * (1.0 - tpFrac)
        }

        val lossImpactPct = if (config.accountCapital > 0) (actualLossUsd / config.accountCapital) * 100.0 else 0.0
        val gainImpactPct = if (config.accountCapital > 0) (actualGainUsd / config.accountCapital) * 100.0 else 0.0
        val rr = abs(tpFrac / slFrac)

        return PositionSizingPlan(
            direction = direction,
            entryPrice = safeEntry,
            stopLossPrice = slPrice,
            takeProfitPrice = tpPrice,
            positionNotional = actualNotional,
            shares = shares,
            maxLossUsd = actualLossUsd,
            targetGainUsd = actualGainUsd,
            accountImpactLossPct = lossImpactPct,
            accountImpactGainPct = gainImpactPct,
            riskRewardRatio = rr
        )
    }

    fun calculateExpectancyPct(winRatePct: Double, lossPct: Double, gainPct: Double): Double {
        val w = (winRatePct / 100.0).coerceIn(0.0, 1.0)
        return (w * gainPct) - ((1.0 - w) * lossPct)
    }
}

data class AiDailyBriefing(
    val isPlaceholder: Boolean,
    val notice: String,
    val marketRegimeSummary: String,
    val topOpportunities: List<AiOpportunityPick>,
    val generatedAtMillis: Long = System.currentTimeMillis()
)

data class AiOpportunityPick(
    val symbol: String,
    val direction: TradeDirection,
    val confidenceScore: Int,
    val entryWindowNote: String,
    val thesis: String,
    val stopLossPrice: Double,
    val takeProfitPrice: Double,
    /** Notas auditables: por qué el agente propone este pick (indicadores reales). */
    val whyNotes: List<String> = emptyList()
)
