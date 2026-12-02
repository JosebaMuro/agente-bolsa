package com.agentebolsa.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Analista para cualquier API compatible con OpenAI (endpoint /chat/completions):
 * OpenAI, OpenRouter, Groq, DeepSeek, Mistral, Together, Ollama o LM Studio en local, etc.
 */
class OpenAiCompatibleAnalyst(
    private val apiKey: String,
    baseUrl: String = DEFAULT_BASE_URL,
    private val model: String,
    private val http: OkHttpClient = defaultClient(),
) : Analyst {

    private val endpoint = baseUrl.trim().trimEnd('/').let {
        if (it.endsWith("/chat/completions")) it else "$it/chat/completions"
    }
    private val json = Json { ignoreUnknownKeys = true }

    override fun analyze(context: AnalysisContext): AnalysisResult =
        ClaudeAnalyst.parseAnalysis(complete(ClaudeAnalyst.SYSTEM_PROMPT, ClaudeAnalyst.buildPrompt(context)))

    override fun ask(question: String, context: AnalysisContext?): String {
        val prompt = buildString {
            if (context != null) {
                appendLine("Datos actuales de mi cartera:")
                appendLine(ClaudeAnalyst.describe(context))
                appendLine()
            }
            appendLine("Mi pregunta: $question")
        }
        return complete(ClaudeAnalyst.CHAT_PROMPT, prompt).trim()
    }

    private fun complete(system: String, user: String): String {
        if (model.isBlank()) throw AnalystException("Falta el nombre del modelo de la IA compatible con OpenAI. Añádelo en Ajustes.")
        val payload = buildJsonObject {
            put("model", model.trim())
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content", system) }
                addJsonObject { put("role", "user"); put("content", user) }
            }
        }
        val req = Request.Builder()
            .url(endpoint)
            .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer ${apiKey.trim()}") }
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val text = try {
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching {
                        json.parseToJsonElement(body).jsonObject["error"]?.let { e ->
                            (e as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: e.jsonPrimitive.contentOrNull
                        }
                    }.getOrNull() ?: body.take(200)
                    throw AnalystException(
                        when (resp.code) {
                            401, 403 -> "La clave de la IA no es válida ($msg). Revísala en Ajustes."
                            404 -> "No se encontró el modelo o la URL de la IA ($msg). Revisa Ajustes."
                            429 -> "La IA está saturada o has llegado a tu límite; inténtalo en un minuto."
                            else -> "Error de la IA (${resp.code}): $msg"
                        }
                    )
                }
                val root = json.parseToJsonElement(body).jsonObject
                root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
            }
        } catch (e: AnalystException) {
            throw e
        } catch (e: Exception) {
            throw AnalystException("No se pudo conectar con la IA: ${e.message}", e)
        }
        if (text.isNullOrBlank()) throw AnalystException("La IA no devolvió ninguna respuesta. Vuelve a intentarlo.")
        // Algunos modelos de razonamiento incluyen su pensamiento entre etiquetas <think>.
        return text.replace(Regex("(?s)<think>.*?</think>"), "").trim()
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .build()
    }
}
