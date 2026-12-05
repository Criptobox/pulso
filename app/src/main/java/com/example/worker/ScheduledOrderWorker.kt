package com.example.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.local.RiskSettingsStore
import com.example.data.local.ScheduledOrderEntity
import com.example.data.remote.MarketDataRepository
import com.example.data.remote.PaperBrokerClient
import com.example.data.security.SecureKeyVault
import com.example.domain.model.OrderStatus
import com.example.domain.model.OrderType
import com.example.domain.model.RiskCalculator
import com.example.domain.model.RiskConfig
import com.example.domain.model.TradeDirection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.firstOrNull
import java.util.Locale

private const val TAG = "ScheduledOrderWorker"

class ScheduledOrderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_ORDER_ID = "order_id"
    }

    override suspend fun doWork(): Result {
        val orderId = inputData.getLong(KEY_ORDER_ID, -1L)
        if (orderId <= 0L) return Result.failure()

        val db = AppDatabase.getInstance(applicationContext)
        val dao = db.scheduledOrderDao()
        val order = dao.getOrderById(orderId) ?: return Result.success()

        if (order.statusName == OrderStatus.CANCELLED.name || order.statusName == OrderStatus.EXECUTED.name) {
            return Result.success()
        }

        dao.updateStatus(orderId, OrderStatus.EXECUTING.name, "Ejecutando orden programada...")

        return executeOrderNow(
            order = order,
            context = applicationContext,
            db = db
        ).fold(
            onSuccess = { Result.success() },
            onFailure = { err ->
                Log.e(TAG, "Scheduled execution failed for order $orderId", err)
                Result.failure()
            }
        )
    }
}

suspend fun executeOrderNow(
    order: ScheduledOrderEntity,
    context: Context,
    db: AppDatabase = AppDatabase.getInstance(context)
): kotlin.Result<Unit> {
    val dao = db.scheduledOrderDao()
    val marketRepo = MarketDataRepository()
    val vault = SecureKeyVault(context)
    val riskStore = RiskSettingsStore(context)
    val brokerClient = PaperBrokerClient()

    return try {
        val direction = runCatching { TradeDirection.valueOf(order.directionName) }
            .getOrDefault(TradeDirection.LONG)
        val orderType = runCatching { OrderType.valueOf(order.orderTypeName) }
            .getOrDefault(OrderType.MARKET)

        val livePrice = marketRepo.fetchSymbolSnapshot(order.symbol).getOrNull()?.currentPrice
            ?: order.entryPriceEstimate

        val currentRiskConfig = riskStore.riskConfigFlow.firstOrNull() ?: RiskConfig()

        val recalculated = RiskCalculator.calculatePlan(
            entryPrice = livePrice,
            direction = direction,
            config = RiskConfig(
                accountCapital = currentRiskConfig.accountCapital,
                capitalRiskPct = order.capitalRiskPct,
                stopLossPct = order.stopLossPct,
                takeProfitPct = order.takeProfitPct
            )
        )

        val credentials = vault.getDecryptedCredentials()
        val isExternalMode = order.executionMode == "LIVE_API" || order.executionMode == "PAPER_API"

        if (isExternalMode) {
            if (credentials == null) {
                val msg = "Faltan credenciales en la Bóveda API para ejecutar la orden ${order.symbol}."
                dao.updateStatus(order.id, OrderStatus.FAILED.name, msg)
                return kotlin.Result.failure(IllegalStateException(msg))
            }
            val apiResult = brokerClient.submitBracketPaperOrder(
                credentials = credentials,
                symbol = order.symbol,
                shares = order.shares,
                direction = direction,
                orderType = orderType,
                limitPrice = if (orderType == OrderType.LIMIT) livePrice else null,
                takeProfitPrice = recalculated.takeProfitPrice,
                stopLossPrice = recalculated.stopLossPrice
            )
            apiResult.fold(
                onSuccess = { dto ->
                    val fillPrice = dto.filledAvgPrice?.toDoubleOrNull() ?: livePrice
                    val envLabel = if (order.executionMode == "LIVE_API") "Bróker LIVE" else "Paper API"
                    dao.updateExecutionResult(
                        orderId = order.id,
                        statusName = OrderStatus.EXECUTED.name,
                        executedPrice = fillPrice,
                        stopLossPrice = recalculated.stopLossPrice,
                        takeProfitPrice = recalculated.takeProfitPrice,
                        externalOrderId = dto.id,
                        statusMessage = "Enviada a $envLabel (${dto.status ?: "accepted"}) @ $${String.format(Locale.US, "%.2f", fillPrice)}",
                        executedAtMillis = System.currentTimeMillis()
                    )
                    kotlin.Result.success(Unit)
                },
                onFailure = { ex ->
                    dao.updateStatus(
                        orderId = order.id,
                        statusName = OrderStatus.FAILED.name,
                        message = ex.localizedMessage ?: "Error al enviar orden al bróker"
                    )
                    kotlin.Result.failure(ex)
                }
            )
        } else {
            // Local Paper Sandbox Fill using real latest quote
            dao.updateExecutionResult(
                orderId = order.id,
                statusName = OrderStatus.EXECUTED.name,
                executedPrice = livePrice,
                stopLossPrice = recalculated.stopLossPrice,
                takeProfitPrice = recalculated.takeProfitPrice,
                externalOrderId = "PAPER-SIM-${order.id}",
                statusMessage = "Simulación Paper ejecutada @ $${String.format(Locale.US, "%.2f", livePrice)} (SL $${String.format(Locale.US, "%.2f", recalculated.stopLossPrice)} / TP $${String.format(Locale.US, "%.2f", recalculated.takeProfitPrice)})",
                executedAtMillis = System.currentTimeMillis()
            )
            kotlin.Result.success(Unit)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        dao.updateStatus(
            orderId = order.id,
            statusName = OrderStatus.FAILED.name,
            message = e.localizedMessage ?: "Error inesperado durante la ejecución"
        )
        kotlin.Result.failure(e)
    }
}
