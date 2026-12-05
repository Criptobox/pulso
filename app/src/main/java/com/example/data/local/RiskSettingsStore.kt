package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.RiskConfig
import com.example.domain.model.RiskGuardrails
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.riskDataStore: DataStore<Preferences> by preferencesDataStore(name = "pulso_risk_prefs")

interface RiskConfigDataSource {
    val riskConfigFlow: Flow<RiskConfig>
}

/** Ajustes secundarios que la UI consume junto a las reglas de riesgo. */
data class RiskUiSettings(
    val guardrails: RiskGuardrails = RiskGuardrails(),
    val notifyOnExecution: Boolean = true,
    val blockOutsideMarketHours: Boolean = true
)

class RiskSettingsStore(context: Context) : RiskConfigDataSource {
    private val appContext = context.applicationContext

    companion object {
        private val KEY_CAPITAL = doublePreferencesKey("account_capital")
        private val KEY_RISK_PCT = doublePreferencesKey("capital_risk_pct")
        private val KEY_SL_PCT = doublePreferencesKey("stop_loss_pct")
        private val KEY_TP_PCT = doublePreferencesKey("take_profit_pct")

        private val KEY_CIRCUIT_BREAKER = doublePreferencesKey("circuit_breaker_pct")
        private val KEY_MAX_STOP_OUTS = intPreferencesKey("max_consecutive_stop_outs")
        private val KEY_MAX_AGGREGATE = doublePreferencesKey("max_aggregate_risk_pct")
        private val KEY_MAX_SECTOR = intPreferencesKey("max_positions_per_sector")
        private val KEY_SLIPPAGE = doublePreferencesKey("slippage_bps")
        private val KEY_COMMISSION = doublePreferencesKey("commission_usd")

        private val KEY_NOTIFY = booleanPreferencesKey("notify_on_execution")
        private val KEY_BLOCK_OUTSIDE_HOURS = booleanPreferencesKey("block_outside_market_hours")
    }

    override val riskConfigFlow: Flow<RiskConfig> = appContext.riskDataStore.data.map { prefs ->
        RiskConfig(
            accountCapital = prefs[KEY_CAPITAL] ?: 10_000.0,
            capitalRiskPct = prefs[KEY_RISK_PCT] ?: 2.0,
            stopLossPct = prefs[KEY_SL_PCT] ?: 4.0,
            takeProfitPct = prefs[KEY_TP_PCT] ?: 8.0
        )
    }

    val guardrailsFlow: Flow<RiskGuardrails> = appContext.riskDataStore.data.map { prefs ->
        RiskGuardrails.sanitized(
            circuitBreakerPct = prefs[KEY_CIRCUIT_BREAKER] ?: 4.0,
            maxConsecutiveStopOuts = prefs[KEY_MAX_STOP_OUTS] ?: 2,
            maxAggregateRiskPct = prefs[KEY_MAX_AGGREGATE] ?: 6.0,
            maxPositionsPerSector = prefs[KEY_MAX_SECTOR] ?: 3,
            slippageBps = prefs[KEY_SLIPPAGE] ?: 5.0,
            commissionPerTradeUsd = prefs[KEY_COMMISSION] ?: 0.0
        )
    }

    val settingsFlow: Flow<RiskUiSettings> = appContext.riskDataStore.data.map { prefs ->
        RiskUiSettings(
            guardrails = RiskGuardrails.sanitized(
                circuitBreakerPct = prefs[KEY_CIRCUIT_BREAKER] ?: 4.0,
                maxConsecutiveStopOuts = prefs[KEY_MAX_STOP_OUTS] ?: 2,
                maxAggregateRiskPct = prefs[KEY_MAX_AGGREGATE] ?: 6.0,
                maxPositionsPerSector = prefs[KEY_MAX_SECTOR] ?: 3,
                slippageBps = prefs[KEY_SLIPPAGE] ?: 5.0,
                commissionPerTradeUsd = prefs[KEY_COMMISSION] ?: 0.0
            ),
            notifyOnExecution = prefs[KEY_NOTIFY] ?: true,
            blockOutsideMarketHours = prefs[KEY_BLOCK_OUTSIDE_HOURS] ?: true
        )
    }

    suspend fun saveRiskConfig(config: RiskConfig) {
        appContext.riskDataStore.edit { prefs ->
            prefs[KEY_CAPITAL] = config.accountCapital.coerceIn(100.0, 10_000_000.0)
            prefs[KEY_RISK_PCT] = config.capitalRiskPct.coerceIn(0.25, 10.0)
            prefs[KEY_SL_PCT] = config.stopLossPct.coerceIn(0.5, 25.0)
            prefs[KEY_TP_PCT] = config.takeProfitPct.coerceIn(1.0, 50.0)
        }
    }

    suspend fun saveGuardrails(guardrails: RiskGuardrails) {
        val clean = RiskGuardrails.sanitized(
            circuitBreakerPct = guardrails.circuitBreakerPct,
            maxConsecutiveStopOuts = guardrails.maxConsecutiveStopOuts,
            maxAggregateRiskPct = guardrails.maxAggregateRiskPct,
            maxPositionsPerSector = guardrails.maxPositionsPerSector,
            slippageBps = guardrails.slippageBps,
            commissionPerTradeUsd = guardrails.commissionPerTradeUsd
        )
        appContext.riskDataStore.edit { prefs ->
            prefs[KEY_CIRCUIT_BREAKER] = clean.circuitBreakerPct
            prefs[KEY_MAX_STOP_OUTS] = clean.maxConsecutiveStopOuts
            prefs[KEY_MAX_AGGREGATE] = clean.maxAggregateRiskPct
            prefs[KEY_MAX_SECTOR] = clean.maxPositionsPerSector
            prefs[KEY_SLIPPAGE] = clean.slippageBps
            prefs[KEY_COMMISSION] = clean.commissionPerTradeUsd
        }
    }

    suspend fun saveAutomationSettings(notifyOnExecution: Boolean, blockOutsideMarketHours: Boolean) {
        appContext.riskDataStore.edit { prefs ->
            prefs[KEY_NOTIFY] = notifyOnExecution
            prefs[KEY_BLOCK_OUTSIDE_HOURS] = blockOutsideMarketHours
        }
    }
}
