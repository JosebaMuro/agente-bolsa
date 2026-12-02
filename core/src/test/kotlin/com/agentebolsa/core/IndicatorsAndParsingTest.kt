package com.agentebolsa.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IndicatorsAndParsingTest {
    @Test fun smaAndChange() {
        val v = (1..30).map { it.toDouble() }
        assertEquals(20.5, Indicators.sma(v, 20))
        assertNull(Indicators.sma(v, 50))
        assertEquals((30.0 - 25.0) / 25.0 * 100, Indicators.changePct(v, 5)!!, 1e-9)
    }

    @Test fun rsiExtremes() {
        val up = (1..30).map { it.toDouble() }
        assertEquals(100.0, Indicators.rsi(up))
        val down = up.reversed()
        assertTrue(Indicators.rsi(down)!! < 1.0)
    }

    @Test fun parsesClaudeJsonWithSurroundingText() {
        val text = """Aquí va mi análisis:
            {"resumen":"Mercado tranquilo.","ideas":[
              {"simbolo":"aapl","accion":"COMPRAR","asignacion_pct":5,"confianza":0.8,"motivo":"Tendencia alcista"},
              {"simbolo":"MSFT","accion":"MANTENER","asignacion_pct":0,"confianza":0.5,"motivo":""},
              {"simbolo":"TSLA","accion":"VENDER","confianza":"0.9","motivo":"Volatilidad"}]}
            Fin."""
        val r = ClaudeAnalyst.parseAnalysis(text)
        assertEquals("Mercado tranquilo.", r.summary)
        assertEquals(listOf("AAPL" to Side.BUY, "TSLA" to Side.SELL), r.ideas.map { it.symbol to it.side })
        assertEquals(0.9, r.ideas[1].confidence)
    }

    @Test fun rejectsNonJson() {
        assertFailsWith<AnalystException> { ClaudeAnalyst.parseAnalysis("no hay json") }
    }
}
