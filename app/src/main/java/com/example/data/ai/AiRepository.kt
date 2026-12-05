package com.example.data.ai

import com.example.domain.model.AiDailyBriefing
import com.example.domain.model.AiOpportunityPick
import com.example.domain.model.RiskCalculator
import com.example.domain.model.RiskConfig
import com.example.domain.model.TechnicalSnapshot
import com.example.domain.model.TradeDirection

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
                takeProfitPrice = plan.takeProfitPrice
            )
        }

        return AiDailyBriefing(
            isPlaceholder = true,
            notice = "Análisis IA en Modo Muestra (Placeholder). Para generar tesis conversacionales en vivo con Gemini sin exponer claves en el código, se requiere habilitar Firebase AI Logic.",
            marketRegimeSummary = regime,
            topOpportunities = picks
        )
    }
}
