package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.RiskConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.riskDataStore: DataStore<Preferences> by preferencesDataStore(name = "pulso_risk_prefs")

interface RiskConfigDataSource {
    val riskConfigFlow: Flow<RiskConfig>
}

class RiskSettingsStore(context: Context) : RiskConfigDataSource {
    private val appContext = context.applicationContext

    companion object {
        private val KEY_CAPITAL = doublePreferencesKey("account_capital")
        private val KEY_RISK_PCT = doublePreferencesKey("capital_risk_pct")
        private val KEY_SL_PCT = doublePreferencesKey("stop_loss_pct")
        private val KEY_TP_PCT = doublePreferencesKey("take_profit_pct")
    }

    override val riskConfigFlow: Flow<RiskConfig> = appContext.riskDataStore.data.map { prefs ->
        RiskConfig(
            accountCapital = prefs[KEY_CAPITAL] ?: 10_000.0,
            capitalRiskPct = prefs[KEY_RISK_PCT] ?: 2.0,
            stopLossPct = prefs[KEY_SL_PCT] ?: 4.0,
            takeProfitPct = prefs[KEY_TP_PCT] ?: 8.0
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
}
