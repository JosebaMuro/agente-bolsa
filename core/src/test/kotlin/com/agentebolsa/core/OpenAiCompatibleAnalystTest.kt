package com.agentebolsa.core

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OpenAiCompatibleAnalystTest {
    private val ctx = AnalysisContext(
        Account(10_000.0, 10_000.0, 10_000.0, 10_000.0), emptyList(),
        listOf(MarketSnapshot("AAPL", 100.0, 99.0, 95.0, 55.0, 1.0, 3.0, 1.2)), RiskSettings(), TradingMode.SIMULADO,
    )

    @Test fun sendsChatCompletionAndParsesIdeas() {
        val server = MockWebServer()
        val content = """<think>pensando</think>{\"resumen\":\"Bien\",\"ideas\":[{\"simbolo\":\"AAPL\",\"accion\":\"COMPRAR\",\"asignacion_pct\":5,\"confianza\":0.8,\"motivo\":\"x\"}]}"""
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"$content"}}]}"""))
        server.start()
        val a = OpenAiCompatibleAnalyst("sk-test", server.url("/v1/").toString(), "gpt-test")
        val r = a.analyze(ctx)
        assertEquals("Bien", r.summary)
        assertEquals("AAPL", r.ideas.single().symbol)
        val req = server.takeRequest()
        assertEquals("/v1/chat/completions", req.path)
        assertEquals("Bearer sk-test", req.getHeader("Authorization"))
        assertTrue(req.body.readUtf8().contains("\"model\":\"gpt-test\""))
        server.shutdown()
    }

    @Test fun reportsInvalidKey() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Incorrect API key"}}"""))
        server.start()
        val a = OpenAiCompatibleAnalyst("bad", server.url("/v1").toString(), "gpt-test")
        val e = assertFailsWith<AnalystException> { a.ask("hola", null) }
        assertTrue(e.message!!.contains("clave"))
        server.shutdown()
    }
}
