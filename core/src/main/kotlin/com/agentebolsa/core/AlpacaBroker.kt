package com.agentebolsa.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * Cliente de la API REST de Alpaca (https://docs.alpaca.markets).
 * En modo SIMULADO usa paper-api.alpaca.markets, que opera con dinero ficticio.
 */
class AlpacaBroker(
    private val keyId: String,
    private val secretKey: String,
    mode: TradingMode,
    private val http: OkHttpClient = defaultClient(),
    tradingBaseUrl: String? = null,
    dataBaseUrl: String? = null,
) : Broker {

    private val tradingUrl = (tradingBaseUrl ?: when (mode) {
        TradingMode.SIMULADO -> "https://paper-api.alpaca.markets"
        TradingMode.REAL -> "https://api.alpaca.markets"
    }).trimEnd('/')
    private val dataUrl = (dataBaseUrl ?: "https://data.alpaca.markets").trimEnd('/')
    private val json = Json { ignoreUnknownKeys = true }

    override fun account(): Account {
        val o = get("$tradingUrl/v2/account").jsonObject
        return Account(
            equity = o.num("equity"),
            cash = o.num("cash"),
            buyingPower = o.num("buying_power"),
            lastEquity = o.num("last_equity"),
        )
    }

    override fun positions(): List<Position> =
        get("$tradingUrl/v2/positions").jsonArray.map {
            val o = it.jsonObject
            Position(
                symbol = o.str("symbol"),
                qty = o.num("qty"),
                avgEntryPrice = o.num("avg_entry_price"),
                currentPrice = o.num("current_price"),
            )
        }

    override fun isMarketOpen(): Boolean =
        get("$tradingUrl/v2/clock").jsonObject["is_open"]?.jsonPrimitive?.booleanOrNull ?: false

    override fun dailyBars(symbols: List<String>, days: Int): Map<String, List<Bar>> {
        val clean = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return emptyMap()
        val result = mutableMapOf<String, MutableList<Bar>>()
        val start = Instant.now().minus(days.toLong(), ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        var pageToken: String? = null
        do {
            val url = "$dataUrl/v2/stocks/bars".toHttpUrl().newBuilder()
                .addQueryParameter("symbols", clean.joinToString(","))
                .addQueryParameter("timeframe", "1Day")
                .addQueryParameter("start", start.toString())
                .addQueryParameter("limit", "10000")
                .addQueryParameter("adjustment", "all")
                .addQueryParameter("feed", "iex")
                .apply { pageToken?.let { addQueryParameter("page_token", it) } }
                .build().toString()
            val body = get(url).jsonObject
            (body["bars"] as? JsonObject)?.forEach { (sym, arr) ->
                val list = result.getOrPut(sym) { mutableListOf() }
                (arr as? JsonArray)?.forEach { b ->
                    val o = b.jsonObject
                    list += Bar(o.str("t"), o.num("o"), o.num("h"), o.num("l"), o.num("c"), o.num("v"))
                }
            }
            pageToken = body["next_page_token"]?.jsonPrimitive?.contentOrNull
        } while (!pageToken.isNullOrEmpty())
        return result
    }

    override fun submit(order: OrderRequest): String {
        val payload = buildJsonObject {
            put("symbol", order.symbol)
            put("qty", order.qty.toString())
            put("side", if (order.side == Side.BUY) "buy" else "sell")
            put("type", "market")
            if (order.side == Side.BUY && order.stopLossPrice != null && order.takeProfitPrice != null) {
                // Orden "bracket": el broker coloca el stop-loss y la recogida de beneficios automáticamente.
                put("time_in_force", "gtc")
                put("order_class", "bracket")
                putJsonObject("take_profit") { put("limit_price", money(order.takeProfitPrice)) }
                putJsonObject("stop_loss") { put("stop_price", money(order.stopLossPrice)) }
            } else {
                put("time_in_force", "day")
            }
        }
        val o = send("POST", "$tradingUrl/v2/orders", payload.toString()).jsonObject
        return o.str("id")
    }

    override fun closePosition(symbol: String) {
        val sym = symbol.trim().uppercase()
        val openOrders = get(
            "$tradingUrl/v2/orders".toHttpUrl().newBuilder()
                .addQueryParameter("status", "open")
                .addQueryParameter("symbols", sym)
                .addQueryParameter("nested", "false")
                .build().toString()
        ).jsonArray
        for (o in openOrders) send("DELETE", "$tradingUrl/v2/orders/${o.jsonObject.str("id")}")
        send("DELETE", "$tradingUrl/v2/positions/$sym")
    }

    override fun closeAll() {
        send("DELETE", "$tradingUrl/v2/positions?cancel_orders=true")
    }

    // --- HTTP ---

    private fun get(url: String): JsonElement = send("GET", url)

    private fun send(method: String, url: String, body: String? = null): JsonElement {
        val req = Request.Builder()
            .url(url)
            .header("APCA-API-KEY-ID", keyId)
            .header("APCA-API-SECRET-KEY", secretKey)
            .header("Accept", "application/json")
            .method(method, body?.toRequestBody(JSON_TYPE))
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { json.parseToJsonElement(text).jsonObject.str("message") }
                        .getOrNull()?.takeIf { it.isNotBlank() } ?: text.take(200)
                    throw BrokerException(
                        when (resp.code) {
                            401, 403 -> "Alpaca rechazó las claves ($msg). Revísalas en Ajustes."
                            422 -> "Alpaca rechazó la orden: $msg"
                            429 -> "Demasiadas peticiones a Alpaca; espera un minuto."
                            else -> "Error de Alpaca ${resp.code}: $msg"
                        }
                    )
                }
                return if (text.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(text)
            }
        } catch (e: BrokerException) {
            throw e
        } catch (e: Exception) {
            throw BrokerException("No se pudo conectar con Alpaca: ${e.message}", e)
        }
    }

    private fun JsonObject.str(key: String): String = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun JsonObject.num(key: String): Double {
        val p = this[key] as? JsonPrimitive ?: return 0.0
        return p.doubleOrNull ?: p.contentOrNull?.toDoubleOrNull() ?: 0.0
    }

    companion object {
        private val JSON_TYPE = "application/json".toMediaType()
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        private fun money(v: Double): String = String.format(java.util.Locale.ROOT, "%.2f", v)
    }
}
