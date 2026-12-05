package com.example.domain.model

import java.util.Locale
import kotlin.math.abs

/**
 * Calcula métricas de desempeño reales a partir del journal de operaciones cerradas
 * (en lugar de la esperanza "teórica" que se mostraba antes).
 */
object PerformanceAnalytics {

    fun summarize(trades: List<TradeJournalEntry>, startingCapital: Double = 10_000.0): PerformanceSnapshot {
        if (trades.isEmpty()) return PerformanceSnapshot()

        val ordered = trades.sortedBy { it.closedAtMillis }
        val wins = ordered.filter { it.outcome == TradeOutcome.WIN }
        val losses = ordered.filter { it.outcome == TradeOutcome.LOSS }
        val breakevens = ordered.filter { it.outcome == TradeOutcome.BREAKEVEN }

        val grossProfit = wins.sumOf { it.realizedPnlUsd }
        val grossLoss = abs(losses.sumOf { it.realizedPnlUsd })
        val totalPnl = ordered.sumOf { it.realizedPnlUsd }

        // Drawdown sobre la curva de capital (capital inicial + P&L acumulado).
        var equity = startingCapital
        var peak = startingCapital
        var maxDd = 0.0
        var maxDdPct = 0.0
        ordered.forEach { trade ->
            equity += trade.realizedPnlUsd
            peak = maxOf(peak, equity)
            val dd = peak - equity
            if (dd > maxDd) {
                maxDd = dd
                maxDdPct = if (peak > 0) (dd / peak) * 100.0 else 0.0
            }
        }

        // Racha actual: positiva = ganadoras seguidas, negativa = perdedoras seguidas.
        var streak = 0
        for (trade in ordered.asReversed()) {
            when (trade.outcome) {
                TradeOutcome.WIN -> if (streak >= 0) streak += 1 else break
                TradeOutcome.LOSS -> if (streak <= 0) streak -= 1 else break
                else -> break
            }
        }
        val consecutiveLosses = ordered.takeLastWhile { it.outcome == TradeOutcome.LOSS }.size

        val winRate = (wins.size.toDouble() / ordered.size) * 100.0
        val avgWin = if (wins.isNotEmpty()) wins.map { it.realizedPnlPct }.average() else 0.0
        val avgLoss = if (losses.isNotEmpty()) abs(losses.map { it.realizedPnlPct }.average()) else 0.0
        val expectancy = (winRate / 100.0) * avgWin - (1.0 - winRate / 100.0) * avgLoss

        return PerformanceSnapshot(
            totalTrades = ordered.size,
            wins = wins.size,
            losses = losses.size,
            breakevens = breakevens.size,
            winRatePct = winRate,
            expectancyPct = expectancy,
            totalPnlUsd = totalPnl,
            grossProfitUsd = grossProfit,
            grossLossUsd = grossLoss,
            profitFactor = when {
                grossLoss > 0.0 -> grossProfit / grossLoss
                grossProfit > 0.0 -> Double.MAX_VALUE
                else -> 0.0
            },
            maxDrawdownUsd = maxDd,
            maxDrawdownPct = maxDdPct,
            avgWinPct = avgWin,
            avgLossPct = avgLoss,
            currentStreak = streak,
            consecutiveStopOuts = consecutiveLosses
        )
    }

    /** Curva de capital acumulada (para dibujar el historial de equity). */
    fun equityCurve(trades: List<TradeJournalEntry>, startingCapital: Double): List<Double> {
        var equity = startingCapital
        val points = mutableListOf(equity)
        trades.sortedBy { it.closedAtMillis }.forEach {
            equity += it.realizedPnlUsd
            points += equity
        }
        return points
    }
}

/** Evaluación de las reglas de riesgo de la cuenta antes de programar una nueva entrada. */
sealed interface RiskGateResult {
    data object Allowed : RiskGateResult
    data class Blocked(val reasons: List<String>) : RiskGateResult
}

/** Exposición ya comprometida (órdenes programadas y posiciones abiertas). */
data class OpenExposure(
    val symbol: String,
    val sector: MarketSector,
    val riskPct: Double,
    val notionalUsd: Double
)

/**
 * Cortacircuitos + riesgo agregado + correlación por sector.
 * Se evalúa ANTES de programar una entrada nueva.
 */
object AggregateRiskEvaluator {

    fun evaluate(
        newSymbol: String,
        newRiskPct: Double,
        openExposures: List<OpenExposure>,
        guardrails: RiskGuardrails,
        consecutiveStopOuts: Int,
        dailyPnlPct: Double
    ): RiskGateResult {
        val reasons = mutableListOf<String>()

        if (consecutiveStopOuts >= guardrails.maxConsecutiveStopOuts) {
            reasons += "Cortacircuitos activo: $consecutiveStopOuts Stop-Loss consecutivos " +
                "(límite ${guardrails.maxConsecutiveStopOuts}). Espera la próxima sesión o revisa el plan."
        }

        if (dailyPnlPct < 0.0 && dailyPnlPct <= -abs(guardrails.circuitBreakerPct)) {
            reasons += "Pérdida diaria ${formatPct(dailyPnlPct)} alcanzó el cortacircuitos de " +
                "-${formatPct(abs(guardrails.circuitBreakerPct))}. No se permiten nuevas entradas hoy."
        }

        val aggregate = openExposures.sumOf { it.riskPct } + newRiskPct
        if (aggregate > guardrails.maxAggregateRiskPct + 1e-6) {
            reasons += "Riesgo agregado ${formatPct(aggregate)} supera el máximo de " +
                "${formatPct(guardrails.maxAggregateRiskPct)} (abiertas + esta orden)."
        }

        val sector = SectorCatalog.of(newSymbol)
        val sectorCount = openExposures.count { it.sector == sector } +
            openExposures.count { it.symbol == newSymbol }
        if (sectorCount >= guardrails.maxPositionsPerSector) {
            reasons += "Ya hay $sectorCount posiciones en ${sector.labelEs} " +
                "(máximo ${guardrails.maxPositionsPerSector} por correlación)."
        }

        return if (reasons.isEmpty()) RiskGateResult.Allowed else RiskGateResult.Blocked(reasons.distinct())
    }

    /**
     * Reglas que dependen solo de la orden que se quiere añadir: cortacircuitos por racha y
     * pérdida diaria. Las que dependen de la cartera usan [evaluate] con las exposiciones.
     */
    fun preCheck(
        consecutiveStopOuts: Int,
        dailyPnlPct: Double,
        guardrails: RiskGuardrails
    ): RiskGateResult = evaluate(
        newSymbol = "",
        newRiskPct = 0.0,
        openExposures = emptyList(),
        guardrails = guardrails.copy(maxPositionsPerSector = Int.MAX_VALUE, maxAggregateRiskPct = Double.MAX_VALUE),
        consecutiveStopOuts = consecutiveStopOuts,
        dailyPnlPct = dailyPnlPct
    )

    private fun formatPct(value: Double) = String.format(Locale.US, "%.1f%%", value)
}
