package com.example

import com.example.data.local.ScheduledOrderDataSource
import com.example.data.local.ScheduledOrderEntity
import com.example.domain.model.OrderStatus
import com.example.domain.model.OrderType
import com.example.domain.model.PositionSizingPlan
import com.example.domain.model.RiskCalculator
import com.example.domain.model.RiskConfig
import com.example.domain.model.RiskGuardrails
import com.example.domain.model.TradeDirection
import com.example.domain.model.TradeJournalEntry
import com.example.domain.model.TradeOutcome
import com.example.ui.viewmodel.OrderViewModel
import com.example.ui.viewmodel.RiskValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * El cortacircuitos y el riesgo agregado deben bloquear la orden ANTES de escribir en Room.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OrderRiskGateTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val config = RiskConfig(
        accountCapital = 10_000.0,
        capitalRiskPct = 2.0,
        stopLossPct = 4.0,
        takeProfitPct = 8.0
    )

    private fun lossTrade(pnl: Double, at: Long) = TradeJournalEntry(
        orderId = 1L,
        symbol = "NVDA",
        direction = TradeDirection.LONG,
        entryPrice = 100.0,
        exitPrice = 96.0,
        shares = 10.0,
        realizedPnlUsd = pnl,
        realizedPnlPct = -4.0,
        outcome = TradeOutcome.LOSS,
        closedAtMillis = at,
        reason = "SL"
    )

    @Test
    fun scheduleIsBlockedAfterTwoConsecutiveStopOuts() = runTest {
        val repo = FakeRepo()
        val now = System.currentTimeMillis()
        val viewModel = OrderViewModel(
            orderRepository = repo,
            riskConfigDataSource = OrderViewModel.staticRiskSource(config),
            guardrailsFlow = flowOf(RiskGuardrails(maxConsecutiveStopOuts = 2)),
            journalEntries = flowOf(
                listOf(lossTrade(-200.0, now - 2_000), lossTrade(-200.0, now - 1_000))
            )
        )
        advanceUntilIdle()

        val plan = RiskCalculator.calculatePlan(100.0, TradeDirection.LONG, config)
        var saved = true
        viewModel.scheduleValidatedOrder(
            symbol = "AAPL",
            orderType = OrderType.MARKET,
            plan = plan,
            scheduledAtMillis = now + 60_000L,
            executionMode = "LOCAL_SANDBOX",
            configOverride = config,
            onComplete = { saved = it }
        )
        advanceUntilIdle()

        assertFalse(saved)
        assertEquals(0, repo.ordersFlow.value.size)
        assertTrue(viewModel.validationFeedback.value is RiskValidationResult.Invalid)
        val reasons = (viewModel.validationFeedback.value as RiskValidationResult.Invalid).reasons
        // Puede bloquearlo el cortacircuitos por racha o la pérdida diaria; ambos son válidos.
        assertTrue(reasons.any { it.contains("Cortacircuitos") || it.contains("Pérdida diaria") })
    }

    @Test
    fun scheduleIsBlockedByAggregateRiskWithOpenPositions() = runTest {
        val repo = FakeRepo()
        // 3 x 2% abiertos = 6%; una entrada más llegaría a 8% (> 6% permitido).
        val open = listOf(
            openOrder(id = 1, symbol = "NVDA", risk = 2.0),
            openOrder(id = 2, symbol = "TSLA", risk = 2.0),
            openOrder(id = 3, symbol = "COIN", risk = 2.0)
        )
        repo.ordersFlow.value = open

        val viewModel = OrderViewModel(
            orderRepository = repo,
            riskConfigDataSource = OrderViewModel.staticRiskSource(config),
            guardrailsFlow = flowOf(
                RiskGuardrails(maxAggregateRiskPct = 6.0, maxPositionsPerSector = 5)
            )
        )
        advanceUntilIdle()

        val plan = RiskCalculator.calculatePlan(100.0, TradeDirection.LONG, config)
        var saved = true
        viewModel.scheduleValidatedOrder(
            symbol = "AAPL",
            orderType = OrderType.MARKET,
            plan = plan,
            scheduledAtMillis = System.currentTimeMillis() + 60_000L,
            executionMode = "LOCAL_SANDBOX",
            configOverride = config,
            onComplete = { saved = it }
        )
        advanceUntilIdle()

        assertFalse(saved)
        val reasons = (viewModel.validationFeedback.value as RiskValidationResult.Invalid).reasons
        assertTrue(reasons.any { it.contains("Riesgo agregado") })
    }

    @Test
    fun allRulesPass_schedulesOrderSuccessfully() = runTest {
        val repo = FakeRepo()
        val viewModel = OrderViewModel(
            orderRepository = repo,
            riskConfigDataSource = OrderViewModel.staticRiskSource(config),
            guardrailsFlow = flowOf(RiskGuardrails()),
            journalEntries = flowOf(emptyList())
        )
        advanceUntilIdle()

        val plan = RiskCalculator.calculatePlan(100.0, TradeDirection.SHORT, config)
        var saved = false
        viewModel.scheduleValidatedOrder(
            symbol = "AAPL",
            orderType = OrderType.LIMIT,
            plan = plan,
            scheduledAtMillis = System.currentTimeMillis() + 60_000L,
            executionMode = "PAPER_API",
            configOverride = config,
            onComplete = { saved = it }
        )
        advanceUntilIdle()

        assertTrue(saved)
        assertEquals(1, repo.ordersFlow.value.size)
    }

    private fun openOrder(id: Long, symbol: String, risk: Double) = ScheduledOrderEntity(
        id = id,
        symbol = symbol,
        directionName = TradeDirection.LONG.name,
        orderTypeName = OrderType.MARKET.name,
        shares = 10.0,
        entryPriceEstimate = 100.0,
        stopLossPrice = 96.0,
        takeProfitPrice = 108.0,
        capitalRiskPct = risk,
        stopLossPct = 4.0,
        takeProfitPct = 8.0,
        scheduledAtMillis = System.currentTimeMillis() - 60_000L,
        executionMode = "LOCAL_SANDBOX",
        statusName = OrderStatus.EXECUTED.name,
        executedPrice = 100.0
    )

    private class FakeRepo : ScheduledOrderDataSource {
        private var nextId = 10L

        override val allOrders: Flow<List<ScheduledOrderEntity>> get() = ordersFlow
        val ordersFlow = MutableStateFlow<List<ScheduledOrderEntity>>(emptyList())

        override suspend fun scheduleOrder(
            symbol: String,
            orderType: OrderType,
            plan: PositionSizingPlan,
            riskConfig: RiskConfig,
            scheduledAtMillis: Long,
            executionMode: String
        ): Long {
            val id = nextId++
            ordersFlow.value = ordersFlow.value + ScheduledOrderEntity(
                id = id,
                symbol = symbol,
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
                executionMode = executionMode,
                statusName = OrderStatus.SCHEDULED.name
            )
            return id
        }

        override suspend fun executeImmediately(order: ScheduledOrderEntity): Result<Unit> =
            Result.success(Unit)

        override suspend fun cancelOrder(order: ScheduledOrderEntity) {
            ordersFlow.value = ordersFlow.value.map {
                if (it.id == order.id) it.copy(statusName = OrderStatus.CANCELLED.name) else it
            }
        }

        override suspend fun deleteOrder(orderId: Long) {
            ordersFlow.value = ordersFlow.value.filterNot { it.id == orderId }
        }
    }
}
