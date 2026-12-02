package com.agentebolsa.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RiskManagerTest {
    private val settings = RiskSettings()
    private val risk = RiskManager(settings)
    private val account = Account(equity = 10_000.0, cash = 10_000.0, buyingPower = 10_000.0, lastEquity = 10_000.0)

    private fun buy(sym: String, pct: Double, conf: Double = 0.8) = TradeIdea(sym, Side.BUY, pct, conf, "test")

    @Test fun capsBuyAtMaxPositionPct() {
        val d = risk.evaluate(listOf(buy("AAPL", 50.0)), account, emptyList(), mapOf("AAPL" to 100.0)).single()
        assertTrue(d.approved)
        assertEquals(10, d.order!!.qty) // 10 % de 10.000 = 1.000 USD -> 10 acciones
        assertEquals(95.0, d.order!!.stopLossPrice)
        assertEquals(115.0, d.order!!.takeProfitPrice)
    }

    @Test fun keepsMinimumCash() {
        val low = account.copy(cash = 2_500.0)
        val d = risk.evaluate(listOf(buy("AAPL", 10.0)), low, emptyList(), mapOf("AAPL" to 100.0)).single()
        assertTrue(d.approved)
        assertEquals(5, d.order!!.qty) // solo 500 USD por encima del 20 % mínimo
        val none = risk.evaluate(listOf(buy("AAPL", 10.0)), account.copy(cash = 2_000.0), emptyList(), mapOf("AAPL" to 100.0)).single()
        assertFalse(none.approved)
    }

    @Test fun rejectsLowConfidence() {
        val d = risk.evaluate(listOf(buy("AAPL", 5.0, conf = 0.3)), account, emptyList(), mapOf("AAPL" to 100.0)).single()
        assertFalse(d.approved)
        assertNotNull(d.rejectionReason)
    }

    @Test fun haltsBuysAfterDailyLossButAllowsSells() {
        val down = account.copy(equity = 9_700.0, lastEquity = 10_000.0)
        val pos = Position("MSFT", 3.0, 100.0, 90.0)
        val ds = risk.evaluate(
            listOf(buy("AAPL", 5.0), TradeIdea("MSFT", Side.SELL, 0.0, 0.9, "tesis rota")),
            down, listOf(pos), mapOf("AAPL" to 100.0, "MSFT" to 90.0),
        )
        assertTrue(risk.isHalted(down))
        assertTrue(ds.first { it.idea.symbol == "MSFT" }.approved)
        assertFalse(ds.first { it.idea.symbol == "AAPL" }.approved)
    }

    @Test fun rejectsSellOfUnheldSymbol() {
        val d = risk.evaluate(listOf(TradeIdea("TSLA", Side.SELL, 0.0, 0.9, "")), account, emptyList(), mapOf("TSLA" to 200.0)).single()
        assertFalse(d.approved)
    }

    @Test fun respectsExistingPositionSizeAndMaxPositions() {
        val pos = Position("AAPL", 9.0, 100.0, 100.0) // 900 USD ya invertidos
        val d = risk.evaluate(listOf(buy("AAPL", 10.0)), account, listOf(pos), mapOf("AAPL" to 100.0)).single()
        assertEquals(1, d.order!!.qty)

        val full = (1..8).map { Position("S$it", 1.0, 10.0, 10.0) }
        val r = risk.evaluate(listOf(buy("NEW", 5.0)), account, full, mapOf("NEW" to 10.0)).single()
        assertFalse(r.approved)
    }

    @Test fun limitsTradesPerCycle() {
        val ideas = listOf("A", "B", "C", "D").map { buy(it, 2.0) }
        val ds = risk.evaluate(ideas, account, emptyList(), ideas.associate { it.symbol to 10.0 })
        assertEquals(3, ds.count { it.approved })
    }

    @Test fun findsStopLossPositions() {
        val ps = listOf(Position("A", 1.0, 100.0, 94.0), Position("B", 1.0, 100.0, 97.0))
        assertEquals(listOf("A"), risk.positionsToStopOut(ps).map { it.symbol })
    }
}
