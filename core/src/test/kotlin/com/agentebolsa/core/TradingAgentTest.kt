package com.agentebolsa.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TradingAgentTest {
    class FakeBroker(var acct: Account, var pos: MutableList<Position>) : Broker {
        val submitted = mutableListOf<OrderRequest>()
        val closed = mutableListOf<String>()
        override fun account() = acct
        override fun positions() = pos.toList()
        override fun isMarketOpen() = true
        override fun dailyBars(symbols: List<String>, days: Int) =
            symbols.associateWith { s -> (1..60).map { Bar("d$it", 100.0, 101.0, 99.0, 100.0 + it * 0.1, 1e6) } }
        override fun submit(order: OrderRequest): String { submitted += order; return "id" }
        override fun closePosition(symbol: String) { closed += symbol; pos.removeAll { it.symbol == symbol } }
        override fun closeAll() { pos.clear() }
    }

    class FakeAnalyst(private val ideas: List<TradeIdea>) : Analyst {
        override fun analyze(context: AnalysisContext) = AnalysisResult("ok", ideas)
        override fun ask(question: String, context: AnalysisContext?) = "respuesta"
    }

    private val acct = Account(10_000.0, 10_000.0, 10_000.0, 10_000.0)

    @Test fun simulatedAutoExecutesApprovedOrders() {
        val broker = FakeBroker(acct, mutableListOf())
        val agent = TradingAgent(broker, FakeAnalyst(listOf(TradeIdea("AAPL", Side.BUY, 5.0, 0.8, "x"))), RiskSettings(), TradingMode.SIMULADO, true)
        val r = agent.runCycle(listOf("AAPL"))
        assertEquals(1, broker.submitted.size)
        assertEquals(1, r.executed.size)
        assertTrue(r.pending.isEmpty())
    }

    @Test fun realModeNeverExecutesWithoutConfirmation() {
        val broker = FakeBroker(acct, mutableListOf())
        val agent = TradingAgent(broker, FakeAnalyst(listOf(TradeIdea("AAPL", Side.BUY, 5.0, 0.8, "x"))), RiskSettings(), TradingMode.REAL, true)
        val r = agent.runCycle(listOf("AAPL"))
        assertTrue(broker.submitted.isEmpty())
        assertEquals(1, r.pending.size)
    }

    @Test fun ignoresIdeasOutsideWatchlistAndAppliesStopLoss() {
        val broker = FakeBroker(acct, mutableListOf(Position("XYZ", 5.0, 100.0, 90.0)))
        val agent = TradingAgent(broker, FakeAnalyst(listOf(TradeIdea("GME", Side.BUY, 5.0, 0.99, "x"))), RiskSettings(), TradingMode.SIMULADO, true)
        val r = agent.runCycle(listOf("AAPL"))
        assertEquals(listOf("XYZ"), broker.closed)
        assertEquals(1, r.stopLossSells.size)
        assertTrue(broker.submitted.isEmpty())
    }
}
