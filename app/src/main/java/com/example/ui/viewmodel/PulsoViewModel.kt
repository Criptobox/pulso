package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiRepository
import com.example.data.ai.PlaceholderAiRepository
import com.example.data.local.OrderRepository
import com.example.data.local.PositionLifecycleManager
import com.example.data.local.RiskSettingsStore
import com.example.data.local.RiskUiSettings
import com.example.data.remote.MarketDataRepository
import com.example.data.remote.PaperBrokerClient
import com.example.data.security.SecureKeyVault
import com.example.data.security.VaultSummary
import com.example.domain.model.AiDailyBriefing
import com.example.domain.model.MarketClock
import com.example.domain.model.MarketSessionInfo
import com.example.domain.model.RiskConfig
import com.example.domain.model.TechnicalSnapshot
import com.example.domain.model.TradeDirection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed interface ScannerUiState {
    data object Loading : ScannerUiState
    data class Success(
        val snapshots: List<TechnicalSnapshot>,
        val fromCache: Boolean = false,
        val cacheAgeMillis: Long = 0L
    ) : ScannerUiState
    data class Error(val message: String) : ScannerUiState
}

sealed interface BrokerConnectionTestState {
    data object Idle : BrokerConnectionTestState
    data object Testing : BrokerConnectionTestState
    data class Success(val message: String) : BrokerConnectionTestState
    data class Error(val message: String) : BrokerConnectionTestState
}

enum class ScannerFilter(val labelEs: String) {
    ALL("Todos"),
    LONG_ONLY("Alcistas"),
    SHORT_ONLY("Bajistas"),
    HIGH_SCORE("Score ≥ 70")
}

class PulsoViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val marketRepository = MarketDataRepository(application)
    private val lifecycle = PositionLifecycleManager(application)
    private val aiRepository: AiRepository = PlaceholderAiRepository()
    private val orderRepository = OrderRepository(application)
    private val riskStore = RiskSettingsStore(application)
    private val secureVault = SecureKeyVault(application)
    private val brokerClient = PaperBrokerClient()

    private val _scannerState = MutableStateFlow<ScannerUiState>(ScannerUiState.Loading)
    val scannerState: StateFlow<ScannerUiState> = _scannerState.asStateFlow()

    private val _selectedFilter = MutableStateFlow(ScannerFilter.ALL)
    val selectedFilter: StateFlow<ScannerFilter> = _selectedFilter.asStateFlow()

    private val _aiBriefing = MutableStateFlow<AiDailyBriefing?>(null)
    val aiBriefing: StateFlow<AiDailyBriefing?> = _aiBriefing.asStateFlow()

    private val _selectedSnapshotForOrder = MutableStateFlow<TechnicalSnapshot?>(null)
    val selectedSnapshotForOrder: StateFlow<TechnicalSnapshot?> = _selectedSnapshotForOrder.asStateFlow()

    private val _initialOrderDirection = MutableStateFlow(TradeDirection.LONG)
    val initialOrderDirection: StateFlow<TradeDirection> = _initialOrderDirection.asStateFlow()

    private val _brokerTestState = MutableStateFlow<BrokerConnectionTestState>(BrokerConnectionTestState.Idle)
    val brokerTestState: StateFlow<BrokerConnectionTestState> = _brokerTestState.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    val riskConfig: StateFlow<RiskConfig> = riskStore.riskConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RiskConfig())

    val riskSettings: StateFlow<RiskUiSettings> = riskStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RiskUiSettings())

    /** Estado de la sesión de NY, refrescado periódicamente para el contador de la UI. */
    private val _marketSession = MutableStateFlow(MarketClock.sessionInfo())
    val marketSession: StateFlow<MarketSessionInfo> = _marketSession.asStateFlow()

    val vaultSummary: StateFlow<VaultSummary> = secureVault.summary

    init {
        viewModelScope.launch {
            orderRepository.ensureDefaultWatchlist()
            // Recupera órdenes que quedaron colgadas o sin encolar tras un cierre del proceso.
            runCatching { lifecycle.rearmPendingOrders() }
            runCatching { lifecycle.reapStuckOrders() }
            lifecycle.ensureMonitorScheduled()
            refreshMarketScanner()
        }
        viewModelScope.launch {
            while (true) {
                _marketSession.value = MarketClock.sessionInfo()
                kotlinx.coroutines.delay(60_000L)
            }
        }
    }

    fun saveRiskSettings(settings: RiskUiSettings) {
        viewModelScope.launch {
            riskStore.saveGuardrails(settings.guardrails)
            riskStore.saveAutomationSettings(settings.notifyOnExecution, settings.blockOutsideMarketHours)
            _bannerMessage.value = "Reglas de riesgo actualizadas: cortacircuitos " +
                "${settings.guardrails.circuitBreakerPct}% · riesgo agregado " +
                "${settings.guardrails.maxAggregateRiskPct}% · " +
                "${settings.guardrails.maxPositionsPerSector} por sector."
        }
    }

    fun setFilter(filter: ScannerFilter) {
        _selectedFilter.value = filter
    }

    fun clearBannerMessage() {
        _bannerMessage.value = null
    }

    fun refreshMarketScanner() {
        viewModelScope.launch {
            _scannerState.value = ScannerUiState.Loading
            try {
                val tickers = orderRepository.watchlistTickers.first()
                val universe = if (tickers.isNotEmpty()) {
                    tickers.map { it.symbol to it.displayName }
                } else {
                    MarketDataRepository.DEFAULT_UNIVERSE
                }
                val result = marketRepository.scanUniverse(universe)
                result.fold(
                    onSuccess = { list ->
                        val cachedAt = marketRepository.cachedAtMillis()
                        val fromCache = marketRepository.isCacheStale()
                        val age = if (cachedAt != null) System.currentTimeMillis() - cachedAt else 0L
                        _scannerState.value = ScannerUiState.Success(
                            snapshots = list,
                            fromCache = fromCache,
                            cacheAgeMillis = age.coerceAtLeast(0L)
                        )
                        _aiBriefing.value = aiRepository.generateDailyBriefing(list, riskConfig.value)
                    },
                    onFailure = { error ->
                        _scannerState.value = ScannerUiState.Error(
                            error.localizedMessage ?: "No se pudieron obtener datos de mercado."
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _scannerState.value = ScannerUiState.Error(
                    e.localizedMessage ?: "Error inesperado en el escáner."
                )
            }
        }
    }

    fun addTicker(symbolInput: String) {
        val clean = symbolInput.trim().uppercase()
        if (clean.isBlank() || clean.length > 10 || !clean.all { it.isLetterOrDigit() || it == '.' || it == '-' }) {
            _bannerMessage.value = "Símbolo inválido. Ejemplo: AAPL, NVDA, SPY."
            return
        }
        viewModelScope.launch {
            val check = marketRepository.fetchSymbolSnapshot(clean, clean)
            check.fold(
                onSuccess = { snap ->
                    orderRepository.addWatchlistTicker(snap.symbol, snap.companyName)
                    _bannerMessage.value = "${snap.symbol} agregado al escáner."
                    refreshMarketScanner()
                },
                onFailure = { err ->
                    _bannerMessage.value = "No se encontró $clean: ${err.localizedMessage ?: "error de red"}"
                }
            )
        }
    }

    fun removeTicker(symbol: String) {
        viewModelScope.launch {
            orderRepository.removeWatchlistTicker(symbol)
            refreshMarketScanner()
        }
    }

    fun openOrderTicket(snapshot: TechnicalSnapshot, direction: TradeDirection = snapshot.recommendedDirection) {
        _initialOrderDirection.value = direction
        _selectedSnapshotForOrder.value = snapshot
    }

    fun closeOrderTicket() {
        _selectedSnapshotForOrder.value = null
    }

    fun updateRiskConfig(config: RiskConfig) {
        viewModelScope.launch {
            riskStore.saveRiskConfig(config)
            val currentSnapshots = (_scannerState.value as? ScannerUiState.Success)?.snapshots.orEmpty()
            if (currentSnapshots.isNotEmpty()) {
                _aiBriefing.value = aiRepository.generateDailyBriefing(currentSnapshots, config)
            }
        }
    }

    fun saveVaultCredentials(
        baseUrl: String,
        apiKeyId: String,
        apiSecret: String,
        useExternal: Boolean,
        isLiveMode: Boolean
    ) {
        val result = secureVault.saveCredentials(baseUrl, apiKeyId, apiSecret, useExternal, isLiveMode)
        result.fold(
            onSuccess = { summary ->
                _brokerTestState.value = BrokerConnectionTestState.Idle
                val modeLabel = if (summary.isLiveMode) "LIVE (Bróker Real)" else "PAPER (Sandbox)"
                _bannerMessage.value = "Credenciales $modeLabel cifradas en Android Keystore."
            },
            onFailure = { err ->
                _brokerTestState.value = BrokerConnectionTestState.Error(
                    err.localizedMessage ?: "Error al guardar credenciales."
                )
            }
        )
    }

    fun toggleExternalPaperApi(enabled: Boolean) {
        secureVault.setUseExternalBrokerApi(enabled)
    }

    fun testPaperBrokerConnection() {
        val creds = secureVault.getDecryptedCredentials()
        if (creds == null) {
            _brokerTestState.value = BrokerConnectionTestState.Error(
                "Primero guarda tu API Key ID y Secret Key en la bóveda."
            )
            return
        }
        viewModelScope.launch {
            _brokerTestState.value = BrokerConnectionTestState.Testing
            val res = brokerClient.testConnection(creds)
            _brokerTestState.value = res.fold(
                onSuccess = { acct ->
                    val equityVal = acct.equity?.toDoubleOrNull()
                    if (equityVal != null && equityVal > 0.0) {
                        val current = riskConfig.value
                        riskStore.saveRiskConfig(current.copy(accountCapital = equityVal))
                    }
                    val envLabel = if (vaultSummary.value.isLiveMode) "LIVE" else "PAPER"
                    BrokerConnectionTestState.Success(
                        "Conectado [$envLabel] (${acct.status ?: "ACTIVE"}) · Equity sincronizado: $${acct.equity ?: "N/D"}"
                    )
                },
                onFailure = { err ->
                    BrokerConnectionTestState.Error(
                        err.localizedMessage ?: "No se pudo conectar al endpoint del bróker."
                    )
                }
            )
        }
    }

    fun clearVault() {
        secureVault.clearCredentials()
        _brokerTestState.value = BrokerConnectionTestState.Idle
        _bannerMessage.value = "Claves eliminadas de la bóveda local."
    }

    fun clearBrokerTestState() {
        _brokerTestState.value = BrokerConnectionTestState.Idle
    }

    fun refreshAiBriefing() {
        val snapshots = (_scannerState.value as? ScannerUiState.Success)?.snapshots.orEmpty()
        if (snapshots.isEmpty()) {
            _bannerMessage.value = "Actualiza el escáner para generar el briefing del agente."
            return
        }
        viewModelScope.launch {
            _aiBriefing.value = aiRepository.generateDailyBriefing(snapshots, riskConfig.value)
            _bannerMessage.value = "Briefing del agente recalculado con las cotizaciones actuales."
        }
    }
}
