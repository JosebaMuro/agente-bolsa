package com.agentebolsa.core

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AlpacaBrokerTest {
    @Test fun parsesAccountAndSendsBracketOrder() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"equity":"10500.5","cash":"8000","buying_power":"16000","last_equity":"10000"}"""))
        server.enqueue(MockResponse().setBody("""{"id":"abc"}"""))
        server.start()
        val url = server.url("/").toString()
        val b = AlpacaBroker("k", "s", TradingMode.SIMULADO, tradingBaseUrl = url, dataBaseUrl = url)

        val a = b.account()
        assertEquals(10500.5, a.equity)
        assertEquals(5.005, a.dailyPnlPct, 1e-9)
        val req1 = server.takeRequest()
        assertEquals("k", req1.getHeader("APCA-API-KEY-ID"))

        assertEquals("abc", b.submit(OrderRequest("AAPL", Side.BUY, 3, 100.0, 95.0, 115.0)))
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("\"order_class\":\"bracket\""))
        assertTrue(body.contains("\"stop_price\":\"95.00\""))
        server.shutdown()
    }

    @Test fun readsPaginatedBarsAndReportsAuthErrors() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"bars":{"AAPL":[{"t":"1","o":1,"h":1,"l":1,"c":1,"v":1}]},"next_page_token":"p2"}"""))
        server.enqueue(MockResponse().setBody("""{"bars":{"AAPL":[{"t":"2","o":2,"h":2,"l":2,"c":2,"v":2}]},"next_page_token":null}"""))
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"unauthorized"}"""))
        server.start()
        val url = server.url("/").toString()
        val b = AlpacaBroker("k", "s", TradingMode.SIMULADO, tradingBaseUrl = url, dataBaseUrl = url)
        assertEquals(listOf(1.0, 2.0), b.dailyBars(listOf("aapl"))["AAPL"]!!.map { it.close })
        val e = assertFailsWith<BrokerException> { b.account() }
        assertTrue(e.message!!.contains("claves"))
        server.shutdown()
    }
}
