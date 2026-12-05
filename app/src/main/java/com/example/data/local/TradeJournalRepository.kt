package com.example.data.local

import android.content.Context
import com.example.domain.model.PerformanceAnalytics
import com.example.domain.model.PerformanceSnapshot
import com.example.domain.model.TradeDirection
import com.example.domain.model.TradeJournalEntry
import com.example.domain.model.TradeOutcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Calendar
import java.util.Locale

/** Registra las operaciones cerradas y expone métricas reales de la cuenta. */
class TradeJournalRepository(context: Context) {

    private val dao = AppDatabase.getInstance(context.applicationContext).tradeJournalDao()

    val entries: Flow<List<TradeJournalEntry>> = dao.observeEntries().map { list ->
        list.map { it.toDomain() }
    }

    suspend fun allEntries(): List<TradeJournalEntry> = dao.getAllEntries().map { it.toDomain() }

    /**
     * Registra el cierre de una operación aplicando la fricción del modelo de ejecución
     * (slippage de salida + comisión) para que el P&L sea realista.
     */
    suspend fun recordClose(
        order: ScheduledOrderEntity,
        exitPrice: Double,
        reason: String,
        commissionPerTradeUsd: Double,
        slippageBps: Double,
        closedAtMillis: Long = System.currentTimeMillis()
    ): TradeJournalEntry {
        val direction = runCatching { TradeDirection.valueOf(order.directionName) }
            .getOrDefault(TradeDirection.LONG)
        val entry = order.executedPrice ?: order.entryPriceEstimate
        val shares = order.shares.coerceAtLeast(0.0)

        // Slippage de salida: vender llena más bajo, recomprar un corto llena más alto.
        val slipFactor = (slippageBps.coerceIn(0.0, 100.0) / 10_000.0)
        val effectiveExit = when (direction) {
            TradeDirection.LONG -> exitPrice * (1.0 - slipFactor)
            TradeDirection.SHORT -> exitPrice * (1.0 + slipFactor)
        }

        val grossPnl = when (direction) {
            TradeDirection.LONG -> (effectiveExit - entry) * shares
            TradeDirection.SHORT -> (entry - effectiveExit) * shares
        }
        val netPnl = grossPnl - commissionPerTradeUsd.coerceAtLeast(0.0)
        val notional = (entry * shares).coerceAtLeast(0.01)
        val pnlPct = (netPnl / notional) * 100.0
        val outcome = when {
            netPnl > 0.01 -> TradeOutcome.WIN
            netPnl < -0.01 -> TradeOutcome.LOSS
            else -> TradeOutcome.BREAKEVEN
        }

        val entity = TradeJournalEntity(
            orderId = order.id,
            symbol = order.symbol,
            directionName = direction.name,
            entryPrice = entry,
            exitPrice = effectiveExit,
            shares = shares,
            realizedPnlUsd = netPnl,
            realizedPnlPct = pnlPct,
            outcomeName = outcome.name,
            reason = reason,
            closedAtMillis = closedAtMillis
        )
        val id = dao.insertEntry(entity)
        return entity.copy(id = id).toDomain()
    }

    suspend fun performance(startingCapital: Double): PerformanceSnapshot =
        PerformanceAnalytics.summarize(allEntries(), startingCapital)

    /** P&L neto del día (zona horaria local del dispositivo). */
    suspend fun dailyPnlUsd(startingCapital: Double): Double {
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return dao.getEntriesSince(startOfDay).sumOf { it.realizedPnlUsd }
    }

    suspend fun dailyPnlPct(startingCapital: Double): Double {
        if (startingCapital <= 0.0) return 0.0
        return (dailyPnlUsd(startingCapital) / startingCapital) * 100.0
    }

    /** Curva de capital para el gráfico de historial. */
    suspend fun equityCurve(startingCapital: Double): List<Double> =
        PerformanceAnalytics.equityCurve(allEntries(), startingCapital)

    /** Texto corto con el estado del cortacircuitos, para mostrar en la UI. */
    suspend fun circuitBreakerStatus(startingCapital: Double, maxDailyLossPct: Double): String {
        val pnlPct = dailyPnlPct(startingCapital)
        val pnlUsd = dailyPnlUsd(startingCapital)
        return String.format(
            Locale.US,
            "P&L hoy: %s%.2f$ (%s%.2f%% de capital) · límite -%.1f%%",
            if (pnlUsd >= 0) "+" else "",
            pnlUsd,
            if (pnlPct >= 0) "+" else "",
            pnlPct,
            maxDailyLossPct
        )
    }
}
