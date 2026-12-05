package com.example.data.local

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.remote.MarketDataRepository
import com.example.domain.model.OrderStatus
import com.example.domain.model.OrderType
import com.example.domain.model.PositionSizingPlan
import com.example.domain.model.RiskConfig
import com.example.worker.ScheduledOrderWorker
import com.example.worker.executeOrderNow
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import java.util.concurrent.TimeUnit

interface ScheduledOrderDataSource {
    val allOrders: Flow<List<ScheduledOrderEntity>>

    suspend fun scheduleOrder(
        symbol: String,
        orderType: OrderType,
        plan: PositionSizingPlan,
        riskConfig: RiskConfig,
        scheduledAtMillis: Long,
        executionMode: String
    ): Long

    suspend fun executeImmediately(order: ScheduledOrderEntity): Result<Unit>

    suspend fun cancelOrder(order: ScheduledOrderEntity)

    suspend fun deleteOrder(orderId: Long)
}

class OrderRepository(context: Context) : ScheduledOrderDataSource {

    private val appContext = context.applicationContext
    private val db = AppDatabase.getInstance(appContext)
    private val orderDao = db.scheduledOrderDao()
    private val watchlistDao = db.watchlistDao()
    private val workManager: WorkManager? by lazy {
        runCatching { WorkManager.getInstance(appContext) }.getOrNull()
    }

    override val allOrders: Flow<List<ScheduledOrderEntity>> = orderDao.observeAllOrders()
    val watchlistTickers: Flow<List<WatchlistTickerEntity>> = watchlistDao.observeTickers()

    suspend fun ensureDefaultWatchlist() {
        if (watchlistDao.getTickersOnce().isEmpty()) {
            val defaults = MarketDataRepository.DEFAULT_UNIVERSE.map { (sym, name) ->
                WatchlistTickerEntity(symbol = sym, displayName = name)
            }
            watchlistDao.insertAll(defaults)
        }
    }

    suspend fun addWatchlistTicker(symbol: String, displayName: String) {
        val clean = symbol.trim().uppercase()
        if (clean.isNotEmpty()) {
            watchlistDao.insertTicker(
                WatchlistTickerEntity(symbol = clean, displayName = displayName.ifBlank { clean })
            )
        }
    }

    suspend fun removeWatchlistTicker(symbol: String) {
        watchlistDao.deleteTicker(symbol)
    }

    override suspend fun scheduleOrder(
        symbol: String,
        orderType: OrderType,
        plan: PositionSizingPlan,
        riskConfig: RiskConfig,
        scheduledAtMillis: Long,
        executionMode: String
    ): Long {
        val mode = executionMode
        val entity = ScheduledOrderEntity(
            symbol = symbol.trim().uppercase(),
            directionName = plan.direction.name,
            orderTypeName = orderType.name,
            shares = plan.shares,
            entryPriceEstimate = plan.entryPrice,
            stopLossPrice = plan.stopLossPrice,
            takeProfitPrice = plan.takeProfitPrice,
            capitalRiskPct = riskConfig.capitalRiskPct,
            stopLossPct = riskConfig.stopLossPct,
            takeProfitPct = riskConfig.takeProfitPct,
            scheduledAtMillis = scheduledAtMillis,
            executionMode = mode,
            statusName = OrderStatus.SCHEDULED.name,
            statusMessage = "Programada para ejecución automática"
        )
        val newId = orderDao.insertOrder(entity)

        val delayMillis = (scheduledAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val input = Data.Builder()
            .putLong(ScheduledOrderWorker.KEY_ORDER_ID, newId)
            .build()

        val request = OneTimeWorkRequestBuilder<ScheduledOrderWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            // Reemplaza cualquier reintento previo de la MISMA orden (evita duplicados).
            .addTag(orderTag(newId))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setInputData(input)
            .build()

        workManager?.enqueueUniqueWork(
            orderTag(newId),
            ExistingWorkPolicy.REPLACE,
            request
        )
        // El monitor de posiciones se asegura con cada nueva orden programada.
        PositionLifecycleManager(appContext).ensureMonitorScheduled()
        orderDao.updateWorkRequestId(newId, request.id.toString())
        return newId
    }

    private fun orderTag(orderId: Long) = "pulso_order_$orderId"

    /** Cierra una posición abierta al precio actual (paper). */
    suspend fun closePosition(order: ScheduledOrderEntity): Result<String> = runCatching {
        PositionLifecycleManager(appContext).closeNow(order)
    }

    /** Revisa las posiciones abiertas ahora mismo (SL/TP/break-even). */
    suspend fun refreshOpenPositions(): List<String> =
        PositionLifecycleManager(appContext).monitorOpenPositions()

    override suspend fun executeImmediately(order: ScheduledOrderEntity): Result<Unit> {
        if (order.workRequestId.isNotBlank()) {
            runCatching { workManager?.cancelWorkById(UUID.fromString(order.workRequestId)) }
        }
        return executeOrderNow(order = order, context = appContext, db = db)
    }

    override suspend fun cancelOrder(order: ScheduledOrderEntity) {
        if (order.workRequestId.isNotBlank()) {
            runCatching { workManager?.cancelWorkById(UUID.fromString(order.workRequestId)) }
        }
        orderDao.updateStatus(order.id, OrderStatus.CANCELLED.name, "Cancelada por el usuario")
    }

    override suspend fun deleteOrder(orderId: Long) {
        orderDao.deleteOrderById(orderId)
    }
}
