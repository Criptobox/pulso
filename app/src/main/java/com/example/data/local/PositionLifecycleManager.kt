package com.example.data.local

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.remote.MarketDataRepository
import com.example.domain.model.OrderStatus
import com.example.domain.model.RiskGuardrails
import com.example.domain.model.TradeDirection
import com.example.worker.PositionMonitorWorker
import com.example.worker.ScheduledOrderWorker
import kotlinx.coroutines.flow.first
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private const val TAG = "PositionLifecycle"

/**
 * Ciclo de vida de las posiciones del paper trading:
 *
 *  - Huérfanas: una orden en `EXECUTING` que quedó colgada pasa a `FAILED`.
 *  - Re-arme: vuelve a encolar las órdenes `SCHEDULED` tras reiniciar el proceso.
 *  - Monitor: cierra la posición al tocar SL/TP y mueve el Stop-Loss a break-even
 *    al alcanzar la mitad del Take-Profit.
 */
class PositionLifecycleManager(context: Context) {

    private val appContext = context.applicationContext
    private val db = AppDatabase.getInstance(appContext)
    private val orderDao = db.scheduledOrderDao()
    private val journal = TradeJournalRepository(appContext)
    private val riskStore = RiskSettingsStore(appContext)
    private val marketRepo = MarketDataRepository(appContext)

    private val workManager: WorkManager? by lazy {
        runCatching { WorkManager.getInstance(appContext) }.getOrNull()
    }

    companion object {
        const val WORK_NAME_POSITION_MONITOR = "pulso_position_monitor"

        /** Una orden en EXECUTING más vieja que esto se considera huérfana. */
        const val STUCK_EXECUTING_MILLIS = 5 * 60 * 1000L

        /** Cada cuánto se revisan los niveles SL/TP de las posiciones abiertas. */
        const val MONITOR_INTERVAL_MINUTES = 15L
    }

    /** Vuelve a encolar todas las órdenes SCHEDULED futuras (idempotente). */
    suspend fun rearmPendingOrders(nowMillis: Long = System.currentTimeMillis()): Int {
        val pending = orderDao.getOrdersByStatus(OrderStatus.SCHEDULED.name)
        var count = 0
        pending.forEach { order ->
            if (order.scheduledAtMillis > nowMillis) {
                enqueue(order.id, order.scheduledAtMillis - nowMillis)
                count++
            }
        }
        if (count > 0) Log.i(TAG, "Re-encoladas $count órdenes programadas")
        return count
    }

    /** Marca como FAILED las órdenes que quedaron atascadas en EXECUTING. */
    suspend fun reapStuckOrders(nowMillis: Long = System.currentTimeMillis()): Int {
        val executing = orderDao.getOrdersByStatus(OrderStatus.EXECUTING.name)
        var reaped = 0
        executing.forEach { order ->
            val started = order.executedAtMillis ?: order.createdAtMillis
            if (nowMillis - started >= STUCK_EXECUTING_MILLIS) {
                orderDao.updateStatus(
                    order.id,
                    OrderStatus.FAILED.name,
                    "Ejecución interrumpida (proceso cerrado o sin red). Reintenta la orden."
                )
                reaped++
            }
        }
        if (reaped > 0) Log.w(TAG, "Recolectadas $reaped órdenes huérfanas")
        return reaped
    }

    /**
     * Revisa las posiciones abiertas: cierra por SL/TP y aplica break-even.
     * Devuelve mensajes legibles para la UI / notificación.
     */
    suspend fun monitorOpenPositions(nowMillis: Long = System.currentTimeMillis()): List<String> {
        val guardrails = riskStore.guardrailsFlow.first()
        val open = orderDao.getOrdersByStatus(OrderStatus.EXECUTED.name)
        if (open.isEmpty()) return emptyList()

        val results = mutableListOf<String>()
        open.filter { it.executedPrice != null }.forEach { order ->
            val quote = marketRepo.fetchSymbolSnapshot(order.symbol).getOrNull()?.currentPrice ?: return@forEach
            val direction = runCatching { TradeDirection.valueOf(order.directionName) }
                .getOrDefault(TradeDirection.LONG)
            val entry = order.executedPrice ?: return@forEach
            val sl = order.stopLossPrice
            val tp = order.takeProfitPrice

            val hitStop = when (direction) {
                TradeDirection.LONG -> quote <= sl
                TradeDirection.SHORT -> quote >= sl
            }
            val hitTarget = when (direction) {
                TradeDirection.LONG -> quote >= tp
                TradeDirection.SHORT -> quote <= tp
            }

            when {
                hitTarget -> {
                    val trade = close(
                        order = order,
                        exitPrice = tp,
                        reason = "Take-Profit alcanzado (+${order.takeProfitPct}%)",
                        guardrails = guardrails,
                        nowMillis = nowMillis
                    )
                    results += "${order.symbol}: TP ${usd(tp)} → P&L ${signed(trade.realizedPnlUsd)}"
                }

                hitStop -> {
                    val trade = close(
                        order = order,
                        exitPrice = sl,
                        reason = "Stop-Loss alcanzado (-${order.stopLossPct}%)",
                        guardrails = guardrails,
                        nowMillis = nowMillis
                    )
                    results += "${order.symbol}: SL ${usd(sl)} → P&L ${signed(trade.realizedPnlUsd)}"
                }

                else -> {
                    val halfway = when (direction) {
                        TradeDirection.LONG -> entry + (tp - entry) * 0.5
                        TradeDirection.SHORT -> entry - (entry - tp) * 0.5
                    }
                    val alreadySafe = when (direction) {
                        TradeDirection.LONG -> sl >= entry - 0.005
                        TradeDirection.SHORT -> sl <= entry + 0.005
                    }
                    val reachedHalfway = when (direction) {
                        TradeDirection.LONG -> quote >= halfway
                        TradeDirection.SHORT -> quote <= halfway
                    }
                    if (!alreadySafe && reachedHalfway) {
                        orderDao.updateExecutionResult(
                            orderId = order.id,
                            statusName = OrderStatus.EXECUTED.name,
                            executedPrice = entry,
                            stopLossPrice = entry,
                            takeProfitPrice = tp,
                            externalOrderId = order.externalOrderId,
                            statusMessage = "Break-even aplicado: Stop-Loss movido a ${usd(entry)} " +
                                "(precio actual ${usd(quote)}). Riesgo eliminado.",
                            executedAtMillis = order.executedAtMillis
                        )
                        results += "${order.symbol}: SL movido a break-even ${usd(entry)}"
                    }
                }
            }
        }
        return results
    }

    /** Cierra manualmente una posición abierta al precio actual. */
    suspend fun closeNow(order: ScheduledOrderEntity): String {
        val guardrails = riskStore.guardrailsFlow.first()
        val quote = marketRepo.fetchSymbolSnapshot(order.symbol).getOrNull()?.currentPrice
            ?: order.executedPrice
            ?: order.entryPriceEstimate
        val trade = close(order, quote, "Cierre manual del usuario", guardrails, System.currentTimeMillis())
        return "${order.symbol} cerrada a ${usd(trade.exitPrice)} · P&L ${signed(trade.realizedPnlUsd)}"
    }

    private suspend fun close(
        order: ScheduledOrderEntity,
        exitPrice: Double,
        reason: String,
        guardrails: RiskGuardrails,
        nowMillis: Long
    ) = journal.recordClose(
        order = order,
        exitPrice = exitPrice,
        reason = reason,
        commissionPerTradeUsd = guardrails.commissionPerTradeUsd,
        slippageBps = guardrails.slippageBps,
        closedAtMillis = nowMillis
    ).also { trade ->
        orderDao.closePosition(
            orderId = order.id,
            statusName = OrderStatus.CLOSED.name,
            exitPrice = trade.exitPrice,
            message = "${trade.reason} · P&L ${signed(trade.realizedPnlUsd)} " +
                "(${signed(trade.realizedPnlPct)}%)",
            executedAtMillis = nowMillis
        )
        ExecutionNotifier.notifyClosed(appContext, order.symbol, trade.realizedPnlUsd, reason)
    }

    private fun enqueue(orderId: Long, delayMillis: Long) {
        val input = Data.Builder().putLong(ScheduledOrderWorker.KEY_ORDER_ID, orderId).build()
        val request = OneTimeWorkRequestBuilder<ScheduledOrderWorker>()
            .setInitialDelay(delayMillis.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .setInputData(input)
            .build()
        workManager?.enqueue(request)
    }

    /** Programa (o mantiene) el monitor periódico de posiciones. */
    fun ensureMonitorScheduled() {
        val request = PeriodicWorkRequestBuilder<PositionMonitorWorker>(
            MONITOR_INTERVAL_MINUTES, TimeUnit.MINUTES
        )
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()
        runCatching {
            workManager?.enqueueUniquePeriodicWork(
                WORK_NAME_POSITION_MONITOR,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }

    private fun usd(value: Double) = String.format(Locale.US, "$%,.2f", value)

    private fun signed(value: Double) =
        String.format(Locale.US, "%s$%,.2f", if (value >= 0) "+" else "-", abs(value))
}
