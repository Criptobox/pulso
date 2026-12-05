package com.example.data.ai

import com.example.domain.model.AiDailyBriefing
import com.example.domain.model.AiOpportunityPick
import com.example.domain.model.RiskCalculator
import com.example.domain.model.RiskConfig
import com.example.domain.model.TechnicalSnapshot
import com.example.domain.model.TradeDirection
import java.util.Locale

interface AiRepository {
    suspend fun generateDailyBriefing(
        snapshots: List<TechnicalSnapshot>,
        riskConfig: RiskConfig
    ): AiDailyBriefing
}

/**
 * Placeholder implementation used when Firebase AI Logic is not enabled.
 * Synthesizes clearly labeled sample commentary directly from the real computed
 * technical indicators without embedding any API keys.
 */
class PlaceholderAiRepository : AiRepository {
    override suspend fun generateDailyBriefing(
        snapshots: List<TechnicalSnapshot>,
        riskConfig: RiskConfig
    ): AiDailyBriefing {
        val sorted = snapshots.sortedByDescending { it.setupScore }
        val bullishCount = sorted.count { it.recommendedDirection == TradeDirection.LONG }
        val bearishCount = sorted.size - bullishCount

        val regime = when {
            sorted.isEmpty() -> "Sin cotizaciones cargadas todavía. Actualiza el escáner para calcular oportunidades."
            bullishCount > bearishCount ->
                "Muestra diaria: Sesgo mayormente ALCISTA ($bullishCount alcistas vs $bearishCount bajistas). Prioriza entradas tras retroceso a EMA 9/21 con Stop-Loss al ${riskConfig.stopLossPct}% y Take-Profit al ${riskConfig.takeProfitPct}%."
            bearishCount > bullishCount ->
                "Muestra diaria: Presión BAJISTA dominante ($bearishCount bajistas vs $bullishCount alcistas). Ideal para buscar cortos en rechazos de resistencia o RSI sobrecomprado."
            else ->
                "Muestra diaria: Mercado mixto ($bullishCount alcistas / $bearishCount bajistas). Opera selectivamente solo activos con Score ≥ 70 y ATR compatible con SL del ${riskConfig.stopLossPct}%."
        }

        val picks = sorted.take(4).map { snap ->
            val plan = RiskCalculator.calculatePlan(snap.currentPrice, snap.recommendedDirection, riskConfig)
            val window = if (snap.recommendedDirection == TradeDirection.LONG) {
                "Apertura NY 09:35–10:15 EST tras confirmación de volumen"
            } else {
                "Rechazo en apertura 09:35–10:30 EST o pérdida de soporte intradía"
            }
            AiOpportunityPick(
                symbol = snap.symbol,
                direction = snap.recommendedDirection,
                confidenceScore = snap.setupScore,
                entryWindowNote = window,
                thesis = "[Muestra] " + snap.rationaleBullets.take(2).joinToString(" "),
                stopLossPrice = plan.stopLossPrice,
                takeProfitPrice = plan.takeProfitPrice,
                // Explicación trazable: cada pick se puede auditar contra los indicadores reales.
                whyNotes = buildList {
                    add(
                        "RSI(14) " + fmt1(snap.rsi14) + " · EMA 9/21 " +
                            (if (snap.ema9 >= snap.ema21) "alcista" else "bajista") +
                            " · MACD " + fmtSigned(snap.macdHistogram)
                    )
                    add(
                        "ATR(14) " + fmt1(snap.atrPct) + "% vs SL " + fmt1(riskConfig.stopLossPct) + "% " +
                            (if (snap.slAtrSafe) "(compatible)" else "(ajustado: reduce tamaño)")
                    )
                    val riskPerShare = plan.maxLossUsd / plan.shares.coerceAtLeast(0.0001)
                    add(
                        "Volumen " + fmt1(snap.volumeRatio) + "x promedio · " +
                            fmt1(plan.shares) + " acc. · riesgo " + fmtUsd(riskPerShare) + "/acción"
                    )
                }
            )
        }

        return AiDailyBriefing(
            isPlaceholder = true,
            notice = "Análisis IA en Modo Muestra (Placeholder). Cada pick incluye sus notas de por qué " +
                "para que puedas auditarlo; para tesis conversacionales con Gemini se requiere " +
                "habilitar Firebase AI Logic o un proxy propio.",
            marketRegimeSummary = regime,
            topOpportunities = picks
        )
    }
}

private fun fmt1(value: Double): String = String.format(Locale.US, "%.1f", value)
private fun fmtSigned(value: Double): String = String.format(Locale.US, "%+.2f", value)
private fun fmtUsd(value: Double): String = String.format(Locale.US, "$%.2f", value)
