package com.agentebolsa.core

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.messages.Message
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.WebSearchTool20260209
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/** Analista basado en Claude (API de Anthropic). */
class ClaudeAnalyst(
    apiKey: String,
    private val model: String = DEFAULT_MODEL,
    /** Si es true, Claude busca noticias recientes en la web antes de decidir (más lento y algo más caro). */
    private val useNews: Boolean = true,
    private val client: AnthropicClient = AnthropicOkHttpClient.builder().apiKey(apiKey).build(),
) : Analyst {

    override fun analyze(context: AnalysisContext): AnalysisResult {
        val builder = MessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            .system(SYSTEM_PROMPT)
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.MEDIUM).build())
            .addUserMessage(buildPrompt(context))
        if (useNews) builder.addTool(WebSearchTool20260209.builder().maxUses(5L).build())
        val text = call(builder.build())
        return parseAnalysis(text)
    }

    override fun ask(question: String, context: AnalysisContext?): String {
        val prompt = buildString {
            if (context != null) {
                appendLine("Datos actuales de mi cartera:")
                appendLine(describe(context))
                appendLine()
            }
            appendLine("Mi pregunta: $question")
        }
        val builder = MessageCreateParams.builder()
            .model(model)
            .maxTokens(8000L)
            .system(CHAT_PROMPT)
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
            .addUserMessage(prompt)
        if (useNews) builder.addTool(WebSearchTool20260209.builder().maxUses(3L).build())
        return call(builder.build()).trim()
    }

    private fun call(params: MessageCreateParams): String {
        val message: Message = try {
            client.messages().create(params)
        } catch (e: UnauthorizedException) {
            throw AnalystException("La clave de Claude no es válida. Revísala en Ajustes.", e)
        } catch (e: RateLimitException) {
            throw AnalystException("Claude está saturado o has llegado a tu límite; inténtalo en un minuto.", e)
        } catch (e: AnthropicServiceException) {
            throw AnalystException("Error de la API de Claude (${e.statusCode()}): ${e.message}", e)
        } catch (e: Exception) {
            throw AnalystException("No se pudo conectar con Claude: ${e.message}", e)
        }
        if (message.stopReason().orElse(null) == StopReason.REFUSAL) {
            throw AnalystException("Claude no ha querido responder a esta petición.")
        }
        val text = message.content().mapNotNull { block -> block.text().orElse(null)?.text() }.joinToString("\n")
        if (text.isBlank()) throw AnalystException("Claude no devolvió ninguna respuesta. Vuelve a intentarlo.")
        return text
    }

    companion object {
        const val DEFAULT_MODEL = "claude-opus-5-5"
        val MODELS = listOf(
            "claude-opus-5-5" to "Claude Opus 5.5 (el más inteligente)",
            "claude-sonnet-5-5" to "Claude Sonnet 5.5 (equilibrado)",
            "claude-haiku-5-5" to "Claude Haiku 5.5 (el más barato)",
        )

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        internal val SYSTEM_PROMPT = """
            Eres un gestor de inversiones prudente que gestiona una cartera de acciones de EE. UU. para un inversor particular.
            Tu prioridad absoluta es no perder el capital: preservar el dinero importa más que ganar mucho.
            Principios:
            - Diversifica: no concentres la cartera en una acción ni en un solo sector.
            - Compra solo con una tesis clara (tendencia alcista sobre medias móviles, RSI no sobrecomprado, noticias favorables).
            - Si no hay oportunidades claras, no hagas nada. "Mantener" es una respuesta válida y a menudo la mejor.
            - Propón vender cuando la tesis se rompa (tendencia bajista, malas noticias, RSI muy alto tras subida fuerte).
            - Evita acciones muy volátiles, de pequeña capitalización o especulativas.
            - Un gestor de riesgo automático aplicará límites de tamaño, stop-loss y efectivo mínimo; aun así, sé conservador.
            Si tienes la herramienta de búsqueda web, úsala para revisar noticias recientes relevantes de las acciones que te planteas comprar o vender.

            Responde SOLO con un objeto JSON (sin texto antes ni después) con este formato:
            {"resumen": "2-4 frases en español sobre el mercado y tu decisión",
             "ideas": [{"simbolo": "AAPL", "accion": "COMPRAR" | "VENDER", "asignacion_pct": 5, "confianza": 0.7, "motivo": "explicación breve en español"}]}
            "asignacion_pct" es el % del valor total de la cartera que quieres invertir (solo para COMPRAR).
            "confianza" va de 0 a 1. No incluyas ideas de mantener; la lista puede estar vacía.
        """.trimIndent()

        internal val CHAT_PROMPT = """
            Eres un asesor financiero prudente que habla en español claro y sencillo con un inversor particular.
            Explica sin tecnicismos innecesarios, sé honesto sobre la incertidumbre y recuerda los riesgos cuando sea relevante.
            Nunca prometas beneficios. Respuestas breves (máximo 200 palabras) salvo que te pidan más detalle.
        """.trimIndent()

        fun describe(c: AnalysisContext): String = buildString {
            appendLine("Modo: ${if (c.mode == TradingMode.SIMULADO) "simulado (dinero ficticio)" else "REAL"}")
            appendLine("Valor total: ${f(c.account.equity)} USD · Efectivo: ${f(c.account.cash)} USD (${f(c.account.cashPct)} %) · Resultado hoy: ${f(c.account.dailyPnlPct)} %")
            if (c.positions.isEmpty()) appendLine("Posiciones: ninguna")
            else {
                appendLine("Posiciones:")
                c.positions.forEach {
                    appendLine("- ${it.symbol}: ${f(it.qty)} acciones, entrada ${f(it.avgEntryPrice)}, actual ${f(it.currentPrice)}, resultado ${f(it.unrealizedPlPct)} %")
                }
            }
        }

        fun buildPrompt(c: AnalysisContext): String = buildString {
            append(describe(c))
            appendLine()
            appendLine("Reglas de riesgo activas: máximo ${f(c.settings.maxPositionPct)} % por acción, stop-loss ${f(c.settings.stopLossPct)} %, " +
                "recogida de beneficios ${f(c.settings.takeProfitPct)} %, efectivo mínimo ${f(c.settings.minCashPct)} %, " +
                "máximo ${c.settings.maxOpenPositions} posiciones, máximo ${c.settings.maxTradesPerCycle} órdenes por análisis.")
            appendLine()
            appendLine("Datos técnicos (velas diarias):")
            c.snapshots.forEach { s ->
                appendLine("- ${s.symbol}: precio ${f(s.lastPrice)}, SMA20 ${f(s.sma20)}, SMA50 ${f(s.sma50)}, RSI14 ${f(s.rsi14)}, " +
                    "5d ${f(s.change5dPct)} %, 20d ${f(s.change20dPct)} %, volatilidad diaria ${f(s.volatility20dPct)} %")
            }
            appendLine()
            appendLine("Decide qué hacer hoy. Solo puedes comprar acciones de la lista anterior.")
        }

        private fun f(v: Double?): String = if (v == null) "n/d" else String.format(Locale.ROOT, "%.2f", v)

        /** Extrae el JSON de la respuesta y lo convierte en ideas. Tolera texto alrededor del JSON. */
        fun parseAnalysis(text: String): AnalysisResult {
            val start = text.indexOf('{')
            val end = text.lastIndexOf('}')
            if (start < 0 || end <= start) throw AnalystException("La respuesta de Claude no tenía el formato esperado.")
            val obj = try {
                json.parseToJsonElement(text.substring(start, end + 1)).jsonObject
            } catch (e: Exception) {
                throw AnalystException("La respuesta de Claude no tenía el formato esperado.", e)
            }
            val summary = obj["resumen"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val ideas = (obj["ideas"]?.jsonArray ?: emptyList()).mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val symbol = o.s("simbolo")?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val side = when (o.s("accion")?.trim()?.uppercase()) {
                    "COMPRAR", "BUY" -> Side.BUY
                    "VENDER", "SELL" -> Side.SELL
                    else -> return@mapNotNull null
                }
                TradeIdea(
                    symbol = symbol,
                    side = side,
                    allocationPct = o.d("asignacion_pct") ?: 0.0,
                    confidence = (o.d("confianza") ?: 0.0).coerceIn(0.0, 1.0),
                    reason = o.s("motivo").orEmpty(),
                )
            }
            return AnalysisResult(summary, ideas)
        }

        private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.contentOrNull
        private fun JsonObject.d(k: String) = this[k]?.jsonPrimitive?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }
    }
}
