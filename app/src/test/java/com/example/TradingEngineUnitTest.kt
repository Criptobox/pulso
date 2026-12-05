package com.example

import com.example.data.security.SecureKeyVault
import com.example.domain.indicators.TechnicalIndicators
import com.example.domain.model.Candle
import com.example.domain.model.RiskCalculator
import com.example.domain.model.RiskConfig
import com.example.domain.model.TradeDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TradingEngineUnitTest {

    @Test
    fun longPositionPlan_computes2PctRisk_4PctStopLoss_8PctTakeProfit() {
        val config = RiskConfig(
            accountCapital = 10_000.0,
            capitalRiskPct = 2.0,
            stopLossPct = 4.0,
            takeProfitPct = 8.0
        )
        val plan = RiskCalculator.calculatePlan(
            entryPrice = 100.0,
            direction = TradeDirection.LONG,
            config = config
        )
        assertEquals(50.0, plan.shares, 0.01)
        assertEquals(96.0, plan.stopLossPrice, 0.01)
        assertEquals(108.0, plan.takeProfitPrice, 0.01)
        assertEquals(200.0, plan.maxLossUsd, 0.01)
        assertEquals(400.0, plan.targetGainUsd, 0.01)
        assertEquals(2.0, plan.riskRewardRatio, 0.01)
    }

    @Test
    fun shortPositionPlan_invertsStopLossAndTakeProfitCorrectly() {
        val config = RiskConfig(
            accountCapital = 10_000.0,
            capitalRiskPct = 2.0,
            stopLossPct = 4.0,
            takeProfitPct = 8.0
        )
        val plan = RiskCalculator.calculatePlan(
            entryPrice = 100.0,
            direction = TradeDirection.SHORT,
            config = config
        )
        assertEquals(104.0, plan.stopLossPrice, 0.01)
        assertEquals(92.0, plan.takeProfitPrice, 0.01)
        assertEquals(200.0, plan.maxLossUsd, 0.01)
        assertEquals(400.0, plan.targetGainUsd, 0.01)
    }

    @Test
    fun expectancyAt40PctWinRate_isPositiveWith4And8PctBracket() {
        val expectancy = RiskCalculator.calculateExpectancyPct(
            winRatePct = 40.0,
            lossPct = 4.0,
            gainPct = 8.0
        )
        assertEquals(0.80, expectancy, 0.001)
    }

    @Test
    fun technicalIndicators_detectUptrendCorrectly() {
        val candles = (1..55).map { day ->
            val wave = if (day % 4 == 0) -0.8 else 0.9
            val close = 100.0 + day * 0.7 + wave
            Candle(
                timestampSec = day * 86_400L,
                open = close - 0.5,
                high = close + 0.8,
                low = close - 0.9,
                close = close,
                volume = 1_500_000L + day * 10_000L
            )
        }
        val snap = TechnicalIndicators.analyzeStock("TEST", "Test Corp", candles)
        assertEquals(TradeDirection.LONG, snap.recommendedDirection)
        assertTrue(snap.ema9 > snap.ema21)
        assertTrue(snap.rsi14 > 50.0)
        assertTrue(snap.setupScore >= 50)
    }

    @Test
    fun secureVault_allowsHttpsLiveAndPaperAndBlocksCleartextHttp() {
        assertTrue(SecureKeyVault.validateBrokerUrl("http://api.alpaca.markets").isFailure)
        assertTrue(SecureKeyVault.validateBrokerUrl("https://api.alpaca.markets/").isSuccess)
        assertTrue(SecureKeyVault.validateBrokerUrl("https://paper-api.alpaca.markets").isSuccess)
        assertTrue(SecureKeyVault.detectLiveEndpoint("https://api.alpaca.markets/"))
        assertFalse(SecureKeyVault.detectLiveEndpoint("https://paper-api.alpaca.markets/"))
        assertFalse(SecureKeyVault.maskSecret("AK1234567890").contains("123456"))
    }
}
