package com.example

import com.example.domain.model.AggregateRiskEvaluator
import com.example.domain.model.ExecutionCostModel
import com.example.domain.model.MarketClock
import com.example.domain.model.MarketSector
import com.example.domain.model.OpenExposure
import com.example.domain.model.PerformanceAnalytics
import com.example.domain.model.RiskGateResult
import com.example.domain.model.RiskGuardrails
import com.example.domain.model.SectorCatalog
import com.example.domain.model.TradeDirection
import com.example.domain.model.TradeJournalEntry
import com.example.domain.model.TradeOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class RiskGuardsUnitTest {

    private fun trade(pnl: Double, outcome: TradeOutcome, at: Long) = TradeJournalEntry(
        orderId = 1L,
        symbol = "NVDA",
        direction = TradeDirection.LONG,
        entryPrice = 100.0,
        exitPrice = 100.0 + pnl / 10.0,
        shares = 10.0,
        realizedPnlUsd = pnl,
        realizedPnlPct = pnl / 10.0,
        outcome = outcome,
        closedAtMillis = at,
        reason = "test"
    )

    @Test
    fun circuitBreaker_blocksAfterConsecutiveStopOuts() {
        val gate = AggregateRiskEvaluator.evaluate(
            newSymbol = "AAPL",
            newRiskPct = 2.0,
            openExposures = emptyList(),
            guardrails = RiskGuardrails(maxConsecutiveStopOuts = 2),
            consecutiveStopOuts = 2,
            dailyPnlPct = -1.0
        )
        assertTrue(gate is RiskGateResult.Blocked)
        assertTrue((gate as RiskGateResult.Blocked).reasons.first().contains("Cortacircuitos"))
    }

    @Test
    fun dailyLossLimit_blocksNewEntriesWhenBreached() {
        val gate = AggregateRiskEvaluator.evaluate(
            newSymbol = "MSFT",
            newRiskPct = 2.0,
            openExposures = emptyList(),
            guardrails = RiskGuardrails(circuitBreakerPct = 4.0),
            consecutiveStopOuts = 0,
            dailyPnlPct = -4.5
        )
        assertTrue(gate is RiskGateResult.Blocked)
        assertTrue((gate as RiskGateResult.Blocked).reasons.any { it.contains("Pérdida diaria") })
    }

    @Test
    fun aggregateRisk_blockedWhenSumOfOpenRiskExceedsLimit() {
        val open = listOf(
            OpenExposure("NVDA", MarketSector.TECH_SEMIS, 2.0, 5_000.0),
            OpenExposure("TSLA", MarketSector.CONSUMER_GROWTH, 2.0, 5_000.0),
            OpenExposure("META", MarketSector.TECH_SEMIS, 2.0, 5_000.0)
        )
        val gate = AggregateRiskEvaluator.evaluate(
            newSymbol = "AAPL",
            newRiskPct = 2.0,
            openExposures = open,
            guardrails = RiskGuardrails(maxAggregateRiskPct = 6.0, maxPositionsPerSector = 5),
            consecutiveStopOuts = 0,
            dailyPnlPct = 0.0
        )
        assertTrue(gate is RiskGateResult.Blocked)
        assertTrue((gate as RiskGateResult.Blocked).reasons.any { it.contains("Riesgo agregado") })
    }

    @Test
    fun sectorCorrelation_blocksFourthTechPosition() {
        // NVDA, AMD y META son del mismo bloque tech; la cuarta tech debe bloquearse.
        val open = listOf("NVDA", "AMD", "META").map {
            OpenExposure(it, SectorCatalog.of(it), 0.5, 1_000.0)
        }
        val gate = AggregateRiskEvaluator.evaluate(
            newSymbol = "AAPL",
            newRiskPct = 0.5,
            openExposures = open,
            guardrails = RiskGuardrails(
                maxPositionsPerSector = 3,
                maxAggregateRiskPct = 20.0,
                maxConsecutiveStopOuts = 5
            ),
            consecutiveStopOuts = 0,
            dailyPnlPct = 0.0
        )
        assertTrue(gate is RiskGateResult.Blocked)
        assertTrue((gate as RiskGateResult.Blocked).reasons.any { it.contains("correlación") })

        // Una posición de otro sector sí pasa.
        val allowed = AggregateRiskEvaluator.evaluate(
            newSymbol = "SPY",
            newRiskPct = 0.5,
            openExposures = open,
            guardrails = RiskGuardrails(
                maxPositionsPerSector = 3,
                maxAggregateRiskPct = 20.0,
                maxConsecutiveStopOuts = 5
            ),
            consecutiveStopOuts = 0,
            dailyPnlPct = 0.0
        )
        assertTrue(allowed is RiskGateResult.Allowed)
    }

    @Test
    fun performanceMetrics_computeWinRateExpectancyAndDrawdown() {
        val now = System.currentTimeMillis()
        val trades = listOf(
            trade(400.0, TradeOutcome.WIN, now - 4_000),   // +8% del nocional (10 acc * 100 = 1000)
            trade(-200.0, TradeOutcome.LOSS, now - 3_000), // -4%
            trade(400.0, TradeOutcome.WIN, now - 2_000),
            trade(-200.0, TradeOutcome.LOSS, now - 1_000)
        )
        val snapshot = PerformanceAnalytics.summarize(trades, startingCapital = 10_000.0)

        assertEquals(4, snapshot.totalTrades)
        assertEquals(2, snapshot.wins)
        assertEquals(2, snapshot.losses)
        assertEquals(50.0, snapshot.winRatePct, 0.001)
        // avgWin = 40% del nocional, avgLoss = 20% -> (0.5 * 40) - (0.5 * 20) = +10%
        assertEquals(10.0, snapshot.expectancyPct, 0.001)
        assertEquals(400.0, snapshot.totalPnlUsd, 0.001)
        assertEquals(2.0, snapshot.profitFactor, 0.001)
        // La última operación es LOSS y la anterior WIN -> racha de pérdidas = 1.
        assertEquals(1, snapshot.consecutiveStopOuts)
        assertEquals(-1, snapshot.currentStreak)
        assertTrue(snapshot.maxDrawdownUsd > 0.0)
    }

    @Test
    fun slippage_makesLongFillWorseAndShortFillBetter() {
        val longFill = ExecutionCostModel.applySlippage(100.0, TradeDirection.LONG, 10.0)
        val shortFill = ExecutionCostModel.applySlippage(100.0, TradeDirection.SHORT, 10.0)
        assertEquals(100.10, longFill, 1e-9)
        assertEquals(99.90, shortFill, 1e-9)
        assertEquals(-1.0, ExecutionCostModel.netPnlUsd(0.0, 1.0), 1e-9)
    }

    @Test
    fun marketClock_knowsWeekendIsClosed() {
        val saturdayNoonEt = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.DECEMBER)
            set(Calendar.DAY_OF_MONTH, 5) // sábado
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val session = MarketClock.sessionInfo(saturdayNoonEt)
        assertFalse(session.isOpen)
        assertTrue(session.millisUntilNextEvent > 0L)
        assertTrue(session.countdownLabel.isNotBlank())
    }

    @Test
    fun guardrails_areClampedToSafeRanges() {
        val clean = RiskGuardrails.sanitized(
            circuitBreakerPct = 99.0,
            maxConsecutiveStopOuts = 0,
            maxAggregateRiskPct = 100.0,
            maxPositionsPerSector = 40,
            slippageBps = 500.0,
            commissionPerTradeUsd = 100.0
        )
        assertEquals(RiskGuardrails.MAX_ALLOWED_CIRCUIT_BREAKER_PCT, clean.circuitBreakerPct, 1e-9)
        assertEquals(1, clean.maxConsecutiveStopOuts)
        assertEquals(RiskGuardrails.MAX_ALLOWED_AGGREGATE_RISK_PCT, clean.maxAggregateRiskPct, 1e-9)
        assertEquals(RiskGuardrails.MAX_ALLOWED_SECTOR_POSITIONS, clean.maxPositionsPerSector)
        assertEquals(RiskGuardrails.MAX_ALLOWED_SLIPPAGE_BPS, clean.slippageBps, 1e-9)
        assertEquals(RiskGuardrails.MAX_ALLOWED_COMMISSION_USD, clean.commissionPerTradeUsd, 1e-9)
    }
}
