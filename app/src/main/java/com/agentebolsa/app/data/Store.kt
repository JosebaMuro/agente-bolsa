package com.agentebolsa.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.agentebolsa.core.AiProvider
import com.agentebolsa.core.ClaudeAnalyst
import com.agentebolsa.core.OpenAiCompatibleAnalyst
import com.agentebolsa.core.CycleReport
import com.agentebolsa.core.OrderRequest
import com.agentebolsa.core.RiskSettings
import com.agentebolsa.core.TradingMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PendingOrder(val order: OrderRequest, val createdAtMillis: Long, val mode: TradingMode)

/**
 * Almacenamiento local. Las claves de API van cifradas con el almacén de claves de Android
 * y nunca se escriben en el código ni salen del teléfono.
 */
class Store(context: Context) {
    private val app = context.applicationContext

    private val secure: SharedPreferences = EncryptedSharedPreferences.create(
        app,
        "claves_cifradas",
        MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
    private val prefs: SharedPreferences = app.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // --- Claves (cifradas) ---
    var alpacaPaperKey by SecureString("alpaca_paper_key")
    var alpacaPaperSecret by SecureString("alpaca_paper_secret")
    var alpacaLiveKey by SecureString("alpaca_live_key")
    var alpacaLiveSecret by SecureString("alpaca_live_secret")
    var claudeKey by SecureString("claude_key")
    var openAiKey by SecureString("openai_key")

    fun alpacaKeys(mode: TradingMode): Pair<String, String> = when (mode) {
        TradingMode.SIMULADO -> alpacaPaperKey to alpacaPaperSecret
        TradingMode.REAL -> alpacaLiveKey to alpacaLiveSecret
    }

    fun hasBrokerKeys(mode: TradingMode = this.mode): Boolean =
        alpacaKeys(mode).let { it.first.isNotBlank() && it.second.isNotBlank() }

    fun hasClaudeKey(): Boolean = claudeKey.isNotBlank()
    fun hasOpenAiKey(): Boolean = openAiKey.isNotBlank()

    /** true si la IA elegida tiene lo necesario para funcionar. */
    fun hasAiConfig(): Boolean = when (aiProvider) {
        AiProvider.CLAUDE -> hasClaudeKey()
        // La clave es opcional para servidores locales (Ollama, LM Studio).
        AiProvider.OPENAI_COMPATIBLE -> openAiBaseUrl.isNotBlank() && openAiModel.isNotBlank()
    }

    // --- Ajustes ---
    var mode: TradingMode
        get() = runCatching { TradingMode.valueOf(prefs.getString("mode", null) ?: "") }.getOrDefault(TradingMode.SIMULADO)
        set(v) = prefs.edit().putString("mode", v.name).apply()

    var autoExecute: Boolean
        get() = prefs.getBoolean("auto_execute", true)
        set(v) = prefs.edit().putBoolean("auto_execute", v).apply()

    var autoRun: Boolean
        get() = prefs.getBoolean("auto_run", false)
        set(v) = prefs.edit().putBoolean("auto_run", v).apply()

    var intervalMinutes: Int
        get() = prefs.getInt("interval_minutes", 60)
        set(v) = prefs.edit().putInt("interval_minutes", v).apply()

    var model: String
        get() = prefs.getString("model", null) ?: ClaudeAnalyst.DEFAULT_MODEL
        set(v) = prefs.edit().putString("model", v).apply()

    var aiProvider: AiProvider
        get() = runCatching { AiProvider.valueOf(prefs.getString("ai_provider", null) ?: "") }.getOrDefault(AiProvider.CLAUDE)
        set(v) = prefs.edit().putString("ai_provider", v.name).apply()

    var openAiBaseUrl: String
        get() = prefs.getString("openai_base_url", null) ?: OpenAiCompatibleAnalyst.DEFAULT_BASE_URL
        set(v) = prefs.edit().putString("openai_base_url", v.trim()).apply()

    var openAiModel: String
        get() = prefs.getString("openai_model", null) ?: "gpt-4o"
        set(v) = prefs.edit().putString("openai_model", v.trim()).apply()

    var useNews: Boolean
        get() = prefs.getBoolean("use_news", true)
        set(v) = prefs.edit().putBoolean("use_news", v).apply()

    var watchlist: List<String>
        get() = (prefs.getString("watchlist", null) ?: DEFAULT_WATCHLIST)
            .split(',', ' ', ';', '\n').map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        set(v) = prefs.edit().putString("watchlist", v.joinToString(", ")).apply()

    var risk: RiskSettings
        get() = prefs.getString("risk", null)?.let { runCatching { json.decodeFromString<RiskSettings>(it) }.getOrNull() }
            ?: RiskSettings()
        set(v) = prefs.edit().putString("risk", json.encodeToString(v)).apply()

    // --- Historial y órdenes pendientes ---
    var history: List<CycleReport>
        get() = prefs.getString("history", null)?.let { runCatching { json.decodeFromString<List<CycleReport>>(it) }.getOrNull() }
            ?: emptyList()
        private set(v) = prefs.edit().putString("history", json.encodeToString(v.take(MAX_HISTORY))).apply()

    fun addReport(report: CycleReport) {
        history = listOf(report) + history
    }

    var pending: List<PendingOrder>
        get() {
            val all = prefs.getString("pending", null)?.let { runCatching { json.decodeFromString<List<PendingOrder>>(it) }.getOrNull() }
                ?: emptyList()
            // Las órdenes pendientes caducan: el precio cambia y la idea deja de ser válida.
            val now = System.currentTimeMillis()
            return all.filter { now - it.createdAtMillis < PENDING_TTL_MS }
        }
        set(v) = prefs.edit().putString("pending", json.encodeToString(v)).apply()

    private inner class SecureString(private val key: String) {
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): String = secure.getString(key, null).orEmpty()
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: String) {
            secure.edit().putString(key, value.trim()).apply()
        }
    }

    companion object {
        const val DEFAULT_WATCHLIST = "SPY, QQQ, AAPL, MSFT, GOOGL, AMZN, JNJ, PG, KO, JPM, XOM, UNH"
        const val MAX_HISTORY = 40
        const val PENDING_TTL_MS = 2 * 60 * 60 * 1000L
    }
}
