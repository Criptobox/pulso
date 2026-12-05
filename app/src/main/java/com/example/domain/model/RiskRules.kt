package com.example.domain.model

import java.util.concurrent.TimeUnit

/**
 * Reglas de riesgo de la cuenta que se aplican además del 2% por operación.
 *
 * - [circuitBreakerPct]: pérdida neta máxima del día (medida sobre el capital de la cuenta).
 * - [maxConsecutiveStopOuts]: número de Stop-Loss consecutivos tras los que se bloquean entradas.
 * - [maxAggregateRiskPct]: suma máxima de riesgo 2% que puede estar programado/abierto a la vez.
 * - [maxPositionsPerSector]: exposición correlacionada máxima por sector.
 * - [slippageBps] / [commissionPerTradeUsd]: fricción realista usada en el paper trading.
 */
data class RiskGuardrails(
    val circuitBreakerPct: Double = 4.0,
    val maxConsecutiveStopOuts: Int = 2,
    val maxAggregateRiskPct: Double = 6.0,
    val maxPositionsPerSector: Int = 3,
    val slippageBps: Double = 5.0,
    val commissionPerTradeUsd: Double = 0.0
) {
    companion object {
        const val MAX_ALLOWED_AGGREGATE_RISK_PCT = 20.0
        const val MAX_ALLOWED_CIRCUIT_BREAKER_PCT = 20.0
        const val MAX_ALLOWED_SECTOR_POSITIONS = 10
        const val MAX_ALLOWED_SLIPPAGE_BPS = 100.0
        const val MAX_ALLOWED_COMMISSION_USD = 25.0

        /** Límites duros: lo que llega de preferencias se recorta a estos rangos. */
        fun sanitized(
            circuitBreakerPct: Double,
            maxConsecutiveStopOuts: Int,
            maxAggregateRiskPct: Double,
            maxPositionsPerSector: Int,
            slippageBps: Double,
            commissionPerTradeUsd: Double
        ): RiskGuardrails = RiskGuardrails(
            circuitBreakerPct = circuitBreakerPct.coerceIn(0.5, MAX_ALLOWED_CIRCUIT_BREAKER_PCT),
            maxConsecutiveStopOuts = maxConsecutiveStopOuts.coerceIn(1, 10),
            maxAggregateRiskPct = maxAggregateRiskPct.coerceIn(2.0, MAX_ALLOWED_AGGREGATE_RISK_PCT),
            maxPositionsPerSector = maxPositionsPerSector.coerceIn(1, MAX_ALLOWED_SECTOR_POSITIONS),
            slippageBps = slippageBps.coerceIn(0.0, MAX_ALLOWED_SLIPPAGE_BPS),
            commissionPerTradeUsd = commissionPerTradeUsd.coerceIn(0.0, MAX_ALLOWED_COMMISSION_USD)
        )
    }
}

/** Clasificación sectorial usada para limitar riesgo correlacionado (NVDA+AMD+QQQ no son 3 riesgos). */
enum class MarketSector(val labelEs: String) {
    TECH_SEMIS("Tecnología / Semis"),
    CONSUMER_GROWTH("Consumo discrecional"),
    ETF_INDEX("ETF / Índice"),
    CRYPTO_PROXY("Proxy cripto"),
    OTHER("Otro / Sin clasificar")
}

object SectorCatalog {
    private val BY_SYMBOL: Map<String, MarketSector> = buildMap {
        listOf("NVDA", "AMD", "INTC", "MU", "AVGO", "TSM", "QCOM", "ARM", "SMCI")
            .forEach { put(it, MarketSector.TECH_SEMIS) }
        listOf("AAPL", "MSFT", "GOOGL", "GOOG", "META", "AMZN", "PLTR", "CRM", "ORCL", "ADBE", "NFLX")
            .forEach { put(it, MarketSector.TECH_SEMIS) }
        listOf("TSLA", "NIO", "RIVN", "LCID", "F", "GM")
            .forEach { put(it, MarketSector.CONSUMER_GROWTH) }
        listOf("SPY", "QQQ", "IWM", "DIA", "VOO", "VTI")
            .forEach { put(it, MarketSector.ETF_INDEX) }
        listOf("COIN", "MSTR", "MARA", "RIOT", "HOOD")
            .forEach { put(it, MarketSector.CRYPTO_PROXY) }
    }

    fun of(symbol: String): MarketSector = BY_SYMBOL[symbol.trim().uppercase()] ?: MarketSector.OTHER
}

enum class TradeOutcome { WIN, LOSS, BREAKEVEN, UNKNOWN }

/** Journal que registra cada operación cerrada para calcular métricas reales (no supuestas). */
data class TradeJournalEntry(
    val id: Long = 0L,
    val orderId: Long,
    val symbol: String,
    val direction: TradeDirection,
    val entryPrice: Double,
    val exitPrice: Double,
    val shares: Double,
    val realizedPnlUsd: Double,
    val realizedPnlPct: Double,
    val outcome: TradeOutcome,
    val closedAtMillis: Long,
    val reason: String
)

data class PerformanceSnapshot(
    val totalTrades: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val breakevens: Int = 0,
    val winRatePct: Double = 0.0,
    val expectancyPct: Double = 0.0,
    val totalPnlUsd: Double = 0.0,
    val grossProfitUsd: Double = 0.0,
    val grossLossUsd: Double = 0.0,
    val profitFactor: Double = 0.0,
    val maxDrawdownUsd: Double = 0.0,
    val maxDrawdownPct: Double = 0.0,
    val avgWinPct: Double = 0.0,
    val avgLossPct: Double = 0.0,
    val currentStreak: Int = 0,
    /** Negativo = racha de pérdidas (Stop-Loss consecutivos). */
    val consecutiveStopOuts: Int = 0
)

/** Distancia de sesión de mercado usada por el temporizador de la UI. */
data class MarketSessionInfo(
    val isOpen: Boolean,
    val label: String,
    val millisUntilNextEvent: Long
) {
    val countdownLabel: String
        get() {
            val totalMinutes = TimeUnit.MILLISECONDS.toMinutes(millisUntilNextEvent.coerceAtLeast(0L))
            val days = totalMinutes / (60 * 24)
            val hours = (totalMinutes % (60 * 24)) / 60
            val minutes = totalMinutes % 60
            return when {
                days > 0 -> "${days}d ${hours}h"
                hours > 0 -> "${hours}h ${minutes}m"
                else -> "${minutes}m"
            }
        }

    companion object {
        fun closed(nowMillis: Long = System.currentTimeMillis()) =
            MarketSessionInfo(isOpen = false, label = "Mercado cerrado", millisUntilNextEvent = 0L)
    }
}

/** Utilidades de zonas horarias: el mercado opera en ET, el usuario puede estar en cualquier TZ. */
object MarketClock {
    private const val ET_ZONE = "America/New_York"

    fun etZone(): java.util.TimeZone = java.util.TimeZone.getTimeZone(ET_ZONE)

    /** Próxima apertura (09:30 ET) o cierre (16:00 ET) según el estado actual, excluyendo fines de semana. */
    fun sessionInfo(nowMillis: Long = System.currentTimeMillis()): MarketSessionInfo {
        val zone = etZone()
        val cal = java.util.Calendar.getInstance(zone).apply { timeInMillis = nowMillis }
        val day = cal.get(java.util.Calendar.DAY_OF_WEEK)
        val minutesNow = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
        val isWeekday = day != java.util.Calendar.SATURDAY && day != java.util.Calendar.SUNDAY

        val openMin = 9 * 60 + 30
        val closeMin = 16 * 60

        if (isWeekday && minutesNow in openMin until closeMin) {
            val close = java.util.Calendar.getInstance(zone).apply {
                timeInMillis = nowMillis
                set(java.util.Calendar.HOUR_OF_DAY, 16)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            return MarketSessionInfo(
                isOpen = true,
                label = "Sesión NY abierta",
                millisUntilNextEvent = close.timeInMillis - nowMillis
            )
        }

        val nextOpen = java.util.Calendar.getInstance(zone).apply {
            timeInMillis = nowMillis
            set(java.util.Calendar.HOUR_OF_DAY, 9)
            set(java.util.Calendar.MINUTE, 30)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis) add(java.util.Calendar.DAY_OF_MONTH, 1)
            while (get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SATURDAY ||
                get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SUNDAY
            ) {
                add(java.util.Calendar.DAY_OF_MONTH, 1)
            }
        }
        return MarketSessionInfo(
            isOpen = false,
            label = "Mercado cerrado (próxima apertura 09:30 ET)",
            millisUntilNextEvent = nextOpen.timeInMillis - nowMillis
        )
    }

    /** Convierte un instante epoch a texto "HH:mm ET (HH:mm local)". */
    fun describeDualZone(epochMillis: Long): String {
        val etFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).apply { timeZone = etZone() }
        val localFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        val dateFmt = java.text.SimpleDateFormat("dd MMM", java.util.Locale.getDefault()).apply {
            timeZone = etZone()
        }
        return "${dateFmt.format(java.util.Date(epochMillis))} ${localFmt.format(java.util.Date(epochMillis))} local · ${etFmt.format(java.util.Date(epochMillis))} ET"
    }
}

/**
 * Fricción de mercado del paper trading: slippage y comisión.
 * Sin esto la esperanza matemática mostrada es optimista (asume fill perfecto).
 */
object ExecutionCostModel {
    fun applySlippage(price: Double, direction: TradeDirection, slippageBps: Double): Double {
        val factor = slippageBps.coerceIn(0.0, RiskGuardrails.MAX_ALLOWED_SLIPPAGE_BPS) / 10_000.0
        return when (direction) {
            // Comprar siempre llena un poco más caro, vender un poco más barato.
            TradeDirection.LONG -> price * (1.0 + factor)
            TradeDirection.SHORT -> price * (1.0 - factor)
        }
    }

    fun netPnlUsd(grossPnlUsd: Double, commissionUsd: Double): Double =
        grossPnlUsd - commissionUsd.coerceIn(0.0, RiskGuardrails.MAX_ALLOWED_COMMISSION_USD)
}
