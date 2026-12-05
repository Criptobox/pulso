package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.OrderRepository
import com.example.data.local.RiskConfigDataSource
import com.example.data.local.RiskSettingsStore
import com.example.data.local.ScheduledOrderDataSource
import com.example.data.local.ScheduledOrderEntity
import com.example.data.local.TradeJournalRepository
import com.example.data.remote.MarketDataRepository
import com.example.domain.model.AggregateRiskEvaluator
import com.example.domain.model.MarketSector
import com.example.domain.model.OpenExposure
import com.example.domain.model.OrderStatus
import com.example.domain.model.OrderType
import com.example.domain.model.PerformanceSnapshot
import com.example.domain.model.PositionSizingPlan
import com.example.domain.model.RiskCalculator
import com.example.domain.model.RiskConfig
import com.example.domain.model.RiskGateResult
import com.example.domain.model.RiskGuardrails
import com.example.domain.model.SectorCatalog
import com.example.domain.model.TradeDirection
import com.example.domain.model.TradeJournalEntry
import com.example.domain.model.TradeOutcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

sealed interface OrderUiState {
    data object Loading : OrderUiState
    data class Ready(
        val orders: List<ScheduledOrderEntity>,
        val scheduledCount: Int,
        val executedCount: Int,
        val totalScheduledRiskPct: Double
    ) : OrderUiState
}

sealed interface RiskValidationResult {
    data class Valid(val plan: PositionSizingPlan) : RiskValidationResult
    data class Invalid(val reasons: List<String>) : RiskValidationResult
}

class OrderViewModel(
    private val orderRepository: ScheduledOrderDataSource,
    riskConfigDataSource: RiskConfigDataSource,
    private val quoteLookup: suspend (String) -> Result<Double> = { Result.failure(IllegalStateException("Sin fuente de cotización")) },
    private val guardrailsFlow: Flow<RiskGuardrails> = flowOf(RiskGuardrails()),
    journalEntries: Flow<List<TradeJournalEntry>> = flowOf(emptyList()),
    /** Permite congelar el reloj en tests y desactivar el chequeo de horario. */
    private val clock: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    // Eagerly: el cortacircuitos lee .value aunque la UI no esté suscrita en ese instante.
    val riskConfig: StateFlow<RiskConfig> = riskConfigDataSource.riskConfigFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, RiskConfig())

    val guardrails: StateFlow<RiskGuardrails> = guardrailsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, RiskGuardrails())

    /** Journal de operaciones cerradas (métricas reales, no teóricas). */
    val journal: StateFlow<List<TradeJournalEntry>> = journalEntries
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Desempeño real de la cuenta calculado sobre el journal. */
    val performance: StateFlow<PerformanceSnapshot> = combine(journal, riskConfig) { trades, config ->
        com.example.domain.model.PerformanceAnalytics.summarize(trades, config.accountCapital)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PerformanceSnapshot())

    val orders: StateFlow<List<ScheduledOrderEntity>> = orderRepository.allOrders
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val orderUiState: StateFlow<OrderUiState> = orderRepository.allOrders
        .map { list ->
            val scheduled = list.filter { it.statusName == OrderStatus.SCHEDULED.name }
            val executed = list.count { it.statusName == OrderStatus.EXECUTED.name }
            val activeRiskPct = scheduled.sumOf { it.capitalRiskPct }
            OrderUiState.Ready(
                orders = list,
                scheduledCount = scheduled.size,
                executedCount = executed,
                totalScheduledRiskPct = activeRiskPct
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OrderUiState.Loading)

    private val _validationFeedback = MutableStateFlow<RiskValidationResult?>(null)
    val validationFeedback: StateFlow<RiskValidationResult?> = _validationFeedback.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    fun clearBannerMessage() {
        _bannerMessage.value = null
    }

    fun clearValidationFeedback() {
        _validationFeedback.value = null
    }

    /**
     * Validates that the order's 2% capital risk rule and Stop-Loss / Take-Profit sizing
     * are mathematically accurate before persisting to the local Room database.
     */
    fun validateRiskParameters(
        symbol: String,
        plan: PositionSizingPlan,
        config: RiskConfig = riskConfig.value,
        scheduledAtMillis: Long = System.currentTimeMillis() + 60_000L
    ): RiskValidationResult {
        val reasons = mutableListOf<String>()
        val cleanSymbol = symbol.trim().uppercase()

        if (cleanSymbol.isBlank() || cleanSymbol.length > 10 || !cleanSymbol.all { it.isLetterOrDigit() || it == '.' || it == '-' }) {
            reasons += "Símbolo de activo inválido."
        }
        if (!plan.entryPrice.isFinite() || plan.entryPrice <= 0.0) {
            reasons += "El precio de entrada debe ser mayor a $0.00."
        }
        if (!config.accountCapital.isFinite() || config.accountCapital <= 0.0) {
            reasons += "El capital de la cuenta debe ser positivo."
        }
        if (!config.capitalRiskPct.isFinite() || config.capitalRiskPct <= 0.0 || config.capitalRiskPct > MAX_CAPITAL_RISK_PCT + EPSILON) {
            reasons += "El riesgo por operación (${config.capitalRiskPct}%) debe mantenerse dentro del límite del 2.0% del capital."
        }
        if (!config.stopLossPct.isFinite() || config.stopLossPct <= 0.0 || !config.takeProfitPct.isFinite() || config.takeProfitPct <= 0.0) {
            reasons += "Los porcentajes de Stop-Loss y Take-Profit deben ser mayores a 0%."
        }
        if (!plan.shares.isFinite() || plan.shares <= 0.0) {
            reasons += "La cantidad calculada de acciones debe ser mayor a 0."
        }
        if (!plan.positionNotional.isFinite() || plan.positionNotional > config.accountCapital + 0.01) {
            reasons += "El nocional de la posición excede el capital disponible en cuenta."
        }
        if (scheduledAtMillis <= 0L) {
            reasons += "La fecha de ejecución programada no es válida."
        }

        when (plan.direction) {
            TradeDirection.LONG -> {
                if (plan.stopLossPrice >= plan.entryPrice || plan.takeProfitPrice <= plan.entryPrice) {
                    reasons += "En orden Largo (Alcista), el Stop-Loss debe ser menor y el Take-Profit mayor a la entrada."
                }
            }
            TradeDirection.SHORT -> {
                if (plan.stopLossPrice <= plan.entryPrice || plan.takeProfitPrice >= plan.entryPrice) {
                    reasons += "En orden Corto (Bajista), el Stop-Loss debe ser mayor y el Take-Profit menor a la entrada."
                }
            }
        }

        if (reasons.isEmpty()) {
            val expected = RiskCalculator.calculatePlan(plan.entryPrice, plan.direction, config)
            if (abs(plan.stopLossPrice - expected.stopLossPrice) > PRICE_TOLERANCE) {
                reasons += "El Stop-Loss calculado no coincide con el ${config.stopLossPct}% esperado."
            }
            if (abs(plan.takeProfitPrice - expected.takeProfitPrice) > PRICE_TOLERANCE) {
                reasons += "El Take-Profit calculado no coincide con el ${config.takeProfitPct}% esperado."
            }
            if (abs(plan.shares - expected.shares) > SHARES_TOLERANCE) {
                reasons += "El tamaño de posición (${plan.shares} acc.) no coincide con el cálculo de riesgo del 2%."
            }
            if (abs(plan.maxLossUsd - expected.maxLossUsd) > USD_TOLERANCE) {
                reasons += "La pérdida máxima en USD no coincide con la regla de riesgo configurada."
            }
            val actualRiskPct = (plan.maxLossUsd / config.accountCapital) * 100.0
            if (!actualRiskPct.isFinite() || actualRiskPct > MAX_CAPITAL_RISK_PCT + RISK_PCT_TOLERANCE) {
                reasons += "El impacto real en cuenta (${String.format(Locale.US, "%.2f", actualRiskPct)}%) supera el máximo de 2.0%."
            }
        }

        return if (reasons.isEmpty()) {
            RiskValidationResult.Valid(plan)
        } else {
            RiskValidationResult.Invalid(reasons)
        }
    }

    /**
     * Validates the risk parameters (2% rule) and, only if valid, inserts the scheduled order
     * into the local Room database list.
     */
    fun scheduleValidatedOrder(
        symbol: String,
        orderType: OrderType,
        plan: PositionSizingPlan,
        scheduledAtMillis: Long,
        executionMode: String,
        configOverride: RiskConfig? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        val activeConfig = configOverride ?: riskConfig.value
        val validation = validateRiskParameters(
            symbol = symbol,
            plan = plan,
            config = activeConfig,
            scheduledAtMillis = scheduledAtMillis
        )
        _validationFeedback.value = validation

        val accountGate = if (validation is RiskValidationResult.Valid) {
            evaluateAccountRisk(symbol, validation.plan)
        } else {
            RiskGateResult.Allowed
        }

        when (validation) {
            is RiskValidationResult.Invalid -> {
                _bannerMessage.value = validation.reasons.firstOrNull()
                    ?: "Parámetros de riesgo inválidos. No se guardó la orden."
                onComplete(false)
            }
            is RiskValidationResult.Valid -> if (accountGate is RiskGateResult.Blocked) {
                _validationFeedback.value = RiskValidationResult.Invalid(accountGate.reasons)
                _bannerMessage.value = accountGate.reasons.firstOrNull()
                    ?: "La operación fue bloqueada por las reglas de riesgo de la cuenta."
                onComplete(false)
            } else {
                val cleanSymbol = symbol.trim().uppercase()
                viewModelScope.launch {
                    orderRepository.scheduleOrder(
                        symbol = cleanSymbol,
                        orderType = orderType,
                        plan = validation.plan,
                        riskConfig = activeConfig,
                        scheduledAtMillis = scheduledAtMillis,
                        executionMode = executionMode
                    )
                    val envTag = when (executionMode) {
                        "LIVE_API" -> "Bróker LIVE"
                        "PAPER_API" -> "Paper API"
                        else -> "Simulador Local"
                    }
                    _bannerMessage.value = "Orden validada (riesgo ≤ 2%) y programada ($envTag) para $cleanSymbol."
                    onComplete(true)
                }
            }
        }
    }

    /**
     * Cortacircuitos de cuenta + riesgo agregado + correlación por sector.
     * Devuelve [RiskGateResult.Blocked] con motivos legibles si la entrada no debe abrirse.
     */
    fun evaluateAccountRisk(symbol: String, plan: PositionSizingPlan): RiskGateResult {
        val config = riskConfig.value
        val guards = guardrails.value
        val trades = journal.value

        val todayPnlPct = trades.filter { isToday(it.closedAtMillis) }
            .sumOf { it.realizedPnlPct }
        val consecutive = trades.sortedBy { it.closedAtMillis }
            .takeLastWhile { it.outcome == TradeOutcome.LOSS }
            .size

        val preCheck = AggregateRiskEvaluator.preCheck(
            consecutiveStopOuts = consecutive,
            dailyPnlPct = todayPnlPct,
            guardrails = guards
        )
        if (preCheck is RiskGateResult.Blocked) return preCheck

        val exposures = orders.value
            .filter { it.statusName == OrderStatus.EXECUTED.name || it.statusName == OrderStatus.SCHEDULED.name }
            .map { order ->
                OpenExposure(
                    symbol = order.symbol,
                    sector = SectorCatalog.of(order.symbol),
                    riskPct = order.capitalRiskPct,
                    notionalUsd = order.shares * order.entryPriceEstimate
                )
            }

        return AggregateRiskEvaluator.evaluate(
            newSymbol = symbol,
            newRiskPct = plan.accountImpactLossPct.coerceAtMost(config.capitalRiskPct),
            openExposures = exposures,
            guardrails = guards,
            consecutiveStopOuts = consecutive,
            dailyPnlPct = todayPnlPct
        )
    }

    private fun isToday(millis: Long): Boolean {
        val cal = Calendar.getInstance()
        val now = cal.clone() as Calendar
        cal.timeInMillis = millis
        return cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
    }

    fun executeOrderImmediately(order: ScheduledOrderEntity) {
        viewModelScope.launch {
            val result = orderRepository.executeImmediately(order)
            _bannerMessage.value = result.fold(
                onSuccess = { "Orden ${order.symbol} procesada correctamente." },
                onFailure = { err -> "Fallo al ejecutar ${order.symbol}: ${err.localizedMessage}" }
            )
        }
    }

    fun cancelOrder(order: ScheduledOrderEntity) {
        viewModelScope.launch {
            orderRepository.cancelOrder(order)
            _bannerMessage.value = "Orden ${order.symbol} cancelada."
        }
    }

    /** Revisa SL/TP y break-even de las posiciones abiertas y avisa por snackbar. */
    fun refreshOpenPositions() {
        val repo = orderRepository as? OrderRepository ?: return
        viewModelScope.launch {
            val events = repo.refreshOpenPositions()
            _bannerMessage.value = when {
                events.isEmpty() -> "Posiciones abiertas revisadas: sin cambios de precio relevantes."
                else -> events.joinToString(" · ")
            }
        }
    }

    fun closePosition(order: ScheduledOrderEntity) {
        val repo = orderRepository as? OrderRepository ?: return
        viewModelScope.launch {
            repo.closePosition(order).fold(
                onSuccess = { _bannerMessage.value = it },
                onFailure = { _bannerMessage.value = "No se pudo cerrar ${order.symbol}: ${it.localizedMessage}" }
            )
        }
    }

    fun deleteOrder(orderId: Long) {
        viewModelScope.launch {
            orderRepository.deleteOrder(orderId)
        }
    }

    fun lookupSymbolPrice(symbol: String, onResult: (Double?) -> Unit) {
        val clean = symbol.trim().uppercase()
        if (clean.isBlank()) {
            onResult(null)
            return
        }
        viewModelScope.launch {
            val res = quoteLookup(clean)
            res.fold(
                onSuccess = { price -> onResult(price) },
                onFailure = { err ->
                    _bannerMessage.value = "No se pudo cotizar $clean: ${err.localizedMessage ?: "error de red"}"
                    onResult(null)
                }
            )
        }
    }

    /** Re-runs the 2% / 4% SL / 8% TP validation for a plan with the currently active risk config. */
    fun revalidatePlan(symbol: String, plan: PositionSizingPlan): RiskValidationResult =
        validateRiskParameters(symbol = symbol, plan = plan)

    companion object {
        const val MAX_CAPITAL_RISK_PCT = 2.0
        private const val EPSILON = 1e-6
        private const val PRICE_TOLERANCE = 0.02
        private const val SHARES_TOLERANCE = 0.02
        private const val USD_TOLERANCE = 0.50
        private const val RISK_PCT_TOLERANCE = 0.05

        fun provideFactory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(OrderViewModel::class.java)) {
                        val appCtx = context.applicationContext
                        val orderRepo = OrderRepository(appCtx)
                        val riskStore = RiskSettingsStore(appCtx)
                        val marketRepo = MarketDataRepository(appCtx)
                        return OrderViewModel(
                            orderRepository = orderRepo,
                            riskConfigDataSource = riskStore,
                            guardrailsFlow = riskStore.guardrailsFlow,
                            journalEntries = TradeJournalRepository(appCtx).entries,
                            quoteLookup = { sym ->
                                marketRepo.fetchSymbolSnapshot(sym, sym).map { it.currentPrice }
                            }
                        ) as T
                    }
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }

        fun staticRiskSource(config: RiskConfig): RiskConfigDataSource =
            object : RiskConfigDataSource {
                override val riskConfigFlow: Flow<RiskConfig> = flowOf(config)
            }
    }
}
