package com.example.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.local.ExecutionNotifier
import com.example.data.local.RiskSettingsStore
import com.example.data.local.ScheduledOrderEntity
import com.example.data.remote.MarketDataRepository
import com.example.data.remote.PaperBrokerClient
import com.example.data.security.SecureKeyVault
import com.example.domain.model.ExecutionCostModel
import com.example.domain.model.MarketClock
import com.example.domain.model.OrderStatus
import com.example.domain.model.OrderType
import com.example.domain.model.RiskCalculator
import com.example.domain.model.RiskConfig
import com.example.domain.model.TradeDirection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import java.util.Locale

private const val TAG = "ScheduledOrderWorker"

class ScheduledOrderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_ORDER_ID = "order_id"
        private const val MAX_ATTEMPTS = 3

        /** Errores transitorios (red, bróker 5xx) que merecen reintento. */
        private fun isRetryable(error: Throwable): Boolean {
            val message = error.localizedMessage.orEmpty()
            return message.contains("HTTP 5", ignoreCase = true) ||
                message.contains("timeout", ignoreCase = true) ||
                message.contains("Unable to resolve host", ignoreCase = true) ||
                message.contains("Failed to connect", ignoreCase = true) ||
                error is java.io.IOException
        }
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
                // Fallos de red/horario se reintentan; los de validación se marcan como fallidos.
                if (runAttemptCount < MAX_ATTEMPTS && isRetryable(err)) Result.retry() else Result.failure()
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

        val settings = riskStore.settingsFlow.first()
        val guardrails = settings.guardrails

        // Si se pidió no operar fuera de horario, se falla explícitamente en lugar de
        // ejecutar a precio de subasta o con el último cierre.
        if (settings.blockOutsideMarketHours) {
            val session = MarketClock.sessionInfo()
            if (!session.isOpen) {
                val msg = "${session.label}: la orden ${order.symbol} no se envió " +
                    "(bloqueo de horario activo, abre en ${session.countdownLabel})."
                dao.updateStatus(order.id, OrderStatus.FAILED.name, msg)
                ExecutionNotifier.notifyBlocked(context, msg)
                return kotlin.Result.failure(IllegalStateException(msg))
            }
        }

        val marketPrice = marketRepo.fetchSymbolSnapshot(order.symbol).getOrNull()?.currentPrice
        // Sin precio de mercado NO se opera a ciegas con la estimación: se falla con motivo.
        if (marketPrice == null || marketPrice <= 0.0) {
            val msg = "Sin cotización válida para ${order.symbol}. Orden no enviada (evita fills falsos)."
            dao.updateStatus(order.id, OrderStatus.FAILED.name, msg)
            ExecutionNotifier.notifyBlocked(context, msg)
            return kotlin.Result.failure(IllegalStateException(msg))
        }
        val livePrice = marketPrice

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
                clientOrderId = "pulso-${order.id}",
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
                    ExecutionNotifier.notifyExecution(context, order.symbol, fillPrice, envLabel)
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
            // Local Paper Sandbox Fill: aplica slippage para que el P&L sea realista.
            val fillPrice = ExecutionCostModel.applySlippage(livePrice, direction, guardrails.slippageBps)
            dao.updateExecutionResult(
                orderId = order.id,
                statusName = OrderStatus.EXECUTED.name,
                executedPrice = fillPrice,
                stopLossPrice = recalculated.stopLossPrice,
                takeProfitPrice = recalculated.takeProfitPrice,
                externalOrderId = "PAPER-SIM-${order.id}",
                statusMessage = "Paper ejecutada @ $${String.format(Locale.US, "%.2f", fillPrice)} " +
                    "(slippage ${String.format(Locale.US, "%.1f", guardrails.slippageBps)} bps · " +
                    "SL $${String.format(Locale.US, "%.2f", recalculated.stopLossPrice)} / " +
                    "TP $${String.format(Locale.US, "%.2f", recalculated.takeProfitPrice)})",
                executedAtMillis = System.currentTimeMillis()
            )
            ExecutionNotifier.notifyExecution(context, order.symbol, fillPrice, "Simulador local")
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
