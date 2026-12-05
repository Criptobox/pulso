package com.example

import com.example.data.local.ScheduledOrderDataSource
import com.example.data.local.ScheduledOrderEntity
import com.example.domain.model.OrderStatus
import com.example.domain.model.OrderType
import com.example.domain.model.PositionSizingPlan
import com.example.domain.model.RiskCalculator
import com.example.domain.model.RiskConfig
import com.example.domain.model.TradeDirection
import com.example.ui.viewmodel.OrderUiState
import com.example.ui.viewmodel.OrderViewModel
import com.example.ui.viewmodel.RiskValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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

@OptIn(ExperimentalCoroutinesApi::class)
class OrderViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun validateRiskParameters_acceptsValid2PctLongAndShortPlans_andAddsToRoomList() = runTest {
        val fakeRepo = FakeRoomOrderRepository()
        val config = RiskConfig(
            accountCapital = 10_000.0,
            capitalRiskPct = 2.0,
            stopLossPct = 4.0,
            takeProfitPct = 8.0
        )
        val viewModel = OrderViewModel(
            orderRepository = fakeRepo,
            riskConfigDataSource = OrderViewModel.staticRiskSource(config)
        )

        val longPlan = RiskCalculator.calculatePlan(100.0, TradeDirection.LONG, config)
        val validation = viewModel.validateRiskParameters("NVDA", longPlan, config)
        assertTrue(validation is RiskValidationResult.Valid)

        var saved = false
        viewModel.scheduleValidatedOrder(
            symbol = "NVDA",
            orderType = OrderType.MARKET,
            plan = longPlan,
            scheduledAtMillis = System.currentTimeMillis() + 60_000L,
            executionMode = "PAPER_API",
            configOverride = config,
            onComplete = { saved = it }
        )
        advanceUntilIdle()

        assertTrue(saved)
        val storedList = fakeRepo.allOrders.first()
        assertEquals(1, storedList.size)
        assertEquals("NVDA", storedList.first().symbol)
        assertEquals(2.0, storedList.first().capitalRiskPct, 0.001)

        val uiState = viewModel.orderUiState.first { it is OrderUiState.Ready } as OrderUiState.Ready
        assertEquals(1, uiState.scheduledCount)
        assertEquals(2.0, uiState.totalScheduledRiskPct, 0.001)
    }

    @Test
    fun validateRiskParameters_rejectsCapitalRiskAbove2Pct_andDoesNotPersist() = runTest {
        val fakeRepo = FakeRoomOrderRepository()
        val excessiveConfig = RiskConfig(
            accountCapital = 10_000.0,
            capitalRiskPct = 3.5,
            stopLossPct = 4.0,
            takeProfitPct = 8.0
        )
        val viewModel = OrderViewModel(
            orderRepository = fakeRepo,
            riskConfigDataSource = OrderViewModel.staticRiskSource(excessiveConfig)
        )
        val excessivePlan = RiskCalculator.calculatePlan(100.0, TradeDirection.SHORT, excessiveConfig)

        val validation = viewModel.validateRiskParameters("TSLA", excessivePlan, excessiveConfig)
        assertTrue(validation is RiskValidationResult.Invalid)

        var saved = true
        viewModel.scheduleValidatedOrder(
            symbol = "TSLA",
            orderType = OrderType.LIMIT,
            plan = excessivePlan,
            scheduledAtMillis = System.currentTimeMillis() + 60_000L,
            executionMode = "LIVE_API",
            configOverride = excessiveConfig,
            onComplete = { saved = it }
        )
        advanceUntilIdle()

        assertFalse(saved)
        assertEquals(0, fakeRepo.allOrders.first().size)
        assertTrue(viewModel.validationFeedback.value is RiskValidationResult.Invalid)
    }

    @Test
    fun validateRiskParameters_rejectsMiscalculatedStopLossOrExcessiveLossUsd() = runTest {
        val fakeRepo = FakeRoomOrderRepository()
        val config = RiskConfig(
            accountCapital = 10_000.0,
            capitalRiskPct = 2.0,
            stopLossPct = 4.0,
            takeProfitPct = 8.0
        )
        val viewModel = OrderViewModel(
            orderRepository = fakeRepo,
            riskConfigDataSource = OrderViewModel.staticRiskSource(config)
        )
        val validPlan = RiskCalculator.calculatePlan(100.0, TradeDirection.LONG, config)
        val tamperedPlan = validPlan.copy(
            stopLossPrice = 90.0, // Wrong SL (10% instead of 4%)
            maxLossUsd = 500.0    // Exceeds $200 (2% of $10,000)
        )

        val validation = viewModel.validateRiskParameters("AAPL", tamperedPlan, config)
        assertTrue(validation is RiskValidationResult.Invalid)

        var saved = true
        viewModel.scheduleValidatedOrder(
            symbol = "AAPL",
            orderType = OrderType.MARKET,
            plan = tamperedPlan,
            scheduledAtMillis = System.currentTimeMillis() + 60_000L,
            executionMode = "LOCAL_SANDBOX",
            configOverride = config,
            onComplete = { saved = it }
        )
        advanceUntilIdle()

        assertFalse(saved)
        assertEquals(0, fakeRepo.allOrders.first().size)
    }

    private class FakeRoomOrderRepository : ScheduledOrderDataSource {
        private val backingList = MutableStateFlow<List<ScheduledOrderEntity>>(emptyList())
        private var nextId = 1L

        override val allOrders: Flow<List<ScheduledOrderEntity>> = backingList

        override suspend fun scheduleOrder(
            symbol: String,
            orderType: OrderType,
            plan: PositionSizingPlan,
            riskConfig: RiskConfig,
            scheduledAtMillis: Long,
            executionMode: String
        ): Long {
            val id = nextId++
            val entity = ScheduledOrderEntity(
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
            backingList.value = listOf(entity) + backingList.value
            return id
        }

        override suspend fun executeImmediately(order: ScheduledOrderEntity): Result<Unit> {
            backingList.value = backingList.value.map {
                if (it.id == order.id) it.copy(statusName = OrderStatus.EXECUTED.name) else it
            }
            return Result.success(Unit)
        }

        override suspend fun cancelOrder(order: ScheduledOrderEntity) {
            backingList.value = backingList.value.map {
                if (it.id == order.id) it.copy(statusName = OrderStatus.CANCELLED.name) else it
            }
        }

        override suspend fun deleteOrder(orderId: Long) {
            backingList.value = backingList.value.filterNot { it.id == orderId }
        }
    }
}
