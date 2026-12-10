package com.agentebolsa.app.ui

import com.agentebolsa.app.data.AgentRepository
import com.agentebolsa.app.data.PendingOrder
import com.agentebolsa.app.data.Portfolio
import com.agentebolsa.core.AiProvider
import com.agentebolsa.core.AlpacaBroker
import com.agentebolsa.core.CycleReport
import com.agentebolsa.core.RiskSettings
import com.agentebolsa.core.TradingMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatMessage(val fromUser: Boolean, val text: String)

data class SettingsState(
    val mode: TradingMode,
    val autoExecute: Boolean,
    val autoRun: Boolean,
    val intervalMinutes: Int,
    val model: String,
    val useNews: Boolean,
    val watchlist: String,
    val risk: RiskSettings,
    val hasPaperKeys: Boolean,
    val hasLiveKeys: Boolean,
    val hasClaudeKey: Boolean,
    val aiProvider: AiProvider,
    val openAiBaseUrl: String,
    val openAiModel: String,
    val hasOpenAiKey: Boolean,
    /** La IA elegida está lista para usarse. */
    val hasAiConfig: Boolean,
)

data class UiState(
    val portfolio: Portfolio? = null,
    val loadingPortfolio: Boolean = false,
    val analyzing: Boolean = false,
    val history: List<CycleReport> = emptyList(),
    val pending: List<PendingOrder> = emptyList(),
    val chat: List<ChatMessage> = emptyList(),
    val asking: Boolean = false,
    val message: String? = null,
    val connectionResult: String? = null,
    val testingConnection: Boolean = false,
)

/**
 * Versión de escritorio del ViewModel de Android: mismas funciones para que las pantallas
 * compartidas funcionen igual. El agente automático funciona mientras la app está abierta
 * (también cuando está minimizada en la bandeja del sistema).
 */
class MainViewModel {
    private val viewModelScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val repo = AgentRepository.get()
    private val store = repo.store
    private var autoJob: Job? = null

    private val _notifications = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Avisos del agente automático para mostrar como notificación del sistema. */
    val notifications: SharedFlow<String> = _notifications.asSharedFlow()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<SettingsState> = _settings.asStateFlow()

    init {
        reloadLocal()
        refresh()
        scheduleAuto(store.autoRun, store.intervalMinutes)
    }

    /** Programa (o apaga) el análisis periódico, como hace el trabajo en segundo plano en Android. */
    private fun scheduleAuto(enabled: Boolean, intervalMinutes: Int) {
        autoJob?.cancel()
        autoJob = null
        if (!enabled) return
        autoJob = viewModelScope.launch {
            while (isActive) {
                delay(intervalMinutes.coerceAtLeast(15) * 60_000L)
                runAutoCycle()
            }
        }
    }

    private suspend fun runAutoCycle() {
        if (!store.autoRun || !store.hasBrokerKeys() || !store.hasAiConfig() || _state.value.analyzing) return
        val open = runCatching {
            withContext(Dispatchers.IO) {
                val (k, s) = store.alpacaKeys(store.mode)
                AlpacaBroker(k, s, store.mode).isMarketOpen()
            }
        }.getOrDefault(false)
        if (!open) return
        _state.update { it.copy(analyzing = true) }
        val report = try {
            repo.runAnalysis()
        } catch (e: Exception) {
            null
        } finally {
            _state.update { it.copy(analyzing = false) }
        } ?: return
        reloadLocal(); refresh()
        val text = buildString {
            if (report.stopLossSells.isNotEmpty()) append("Stop-loss: vendidas ${report.stopLossSells.joinToString()}. ")
            if (report.executed.isNotEmpty()) append("Ejecutadas ${report.executed.size} órdenes. ")
            if (report.pending.isNotEmpty()) append("${report.pending.size} órdenes esperan tu confirmación. ")
            if (report.halted) append("Freno diario activado. ")
            if (report.errors.isNotEmpty()) append("Hubo errores: ${report.errors.first()}")
        }.trim()
        if (text.isNotEmpty() || report.mode == TradingMode.REAL) _notifications.tryEmit(text.ifEmpty { report.summary })
    }

    private fun readSettings() = SettingsState(
        mode = store.mode,
        autoExecute = store.autoExecute,
        autoRun = store.autoRun,
        intervalMinutes = store.intervalMinutes,
        model = store.model,
        useNews = store.useNews,
        watchlist = store.watchlist.joinToString(", "),
        risk = store.risk,
        hasPaperKeys = store.hasBrokerKeys(TradingMode.SIMULADO),
        hasLiveKeys = store.hasBrokerKeys(TradingMode.REAL),
        hasClaudeKey = store.hasClaudeKey(),
        aiProvider = store.aiProvider,
        openAiBaseUrl = store.openAiBaseUrl,
        openAiModel = store.openAiModel,
        hasOpenAiKey = store.hasOpenAiKey(),
        hasAiConfig = store.hasAiConfig(),
    )

    private fun reloadLocal() {
        _state.update { it.copy(history = store.history, pending = store.pending) }
        _settings.value = readSettings()
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
    private fun show(msg: String) = _state.update { it.copy(message = msg) }

    fun refresh() {
        if (!store.hasBrokerKeys()) {
            _state.update { it.copy(portfolio = null) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(loadingPortfolio = true) }
            try {
                val p = repo.loadPortfolio()
                _state.update { it.copy(portfolio = p) }
            } catch (e: Exception) {
                show(e.message ?: "No se pudo cargar la cartera.")
            } finally {
                _state.update { it.copy(loadingPortfolio = false) }
            }
        }
    }

    fun analyze() {
        if (_state.value.analyzing) return
        viewModelScope.launch {
            _state.update { it.copy(analyzing = true) }
            try {
                val r = repo.runAnalysis()
                reloadLocal()
                show(
                    when {
                        r.errors.isNotEmpty() -> "Análisis con incidencias: ${r.errors.first()}"
                        r.executed.isNotEmpty() -> "Análisis hecho: ${r.executed.size} órdenes ejecutadas."
                        r.pending.isNotEmpty() -> "Análisis hecho: ${r.pending.size} órdenes esperan tu confirmación."
                        else -> "Análisis hecho: hoy no hay operaciones que hacer."
                    }
                )
                refresh()
            } catch (e: Exception) {
                show(e.message ?: "El análisis falló.")
            } finally {
                _state.update { it.copy(analyzing = false) }
            }
        }
    }

    fun confirm(p: PendingOrder) = viewModelScope.launch {
        try {
            repo.confirmPending(p)
            show("Orden enviada: ${p.order.symbol}.")
            reloadLocal(); refresh()
        } catch (e: Exception) {
            show(e.message ?: "No se pudo enviar la orden.")
        }
    }

    fun discard(p: PendingOrder) {
        repo.discardPending(p); reloadLocal()
    }

    fun sell(symbol: String) = viewModelScope.launch {
        try {
            repo.sellPosition(symbol); show("Venta de $symbol enviada."); refresh()
        } catch (e: Exception) {
            show(e.message ?: "No se pudo vender $symbol.")
        }
    }

    fun emergencyStop() = viewModelScope.launch {
        try {
            repo.emergencyStop()
            scheduleAuto(false, store.intervalMinutes)
            reloadLocal()
            show("Parada de emergencia: se ha vendido todo y el agente automático está apagado.")
            refresh()
        } catch (e: Exception) {
            show(e.message ?: "No se pudo completar la parada de emergencia.")
        }
    }

    fun ask(question: String) {
        if (question.isBlank() || _state.value.asking) return
        _state.update { it.copy(chat = it.chat + ChatMessage(true, question.trim()), asking = true) }
        viewModelScope.launch {
            val answer = try {
                repo.ask(question.trim())
            } catch (e: Exception) {
                "⚠️ ${e.message}"
            }
            _state.update { it.copy(chat = it.chat + ChatMessage(false, answer), asking = false) }
        }
    }

    fun testConnection() = viewModelScope.launch {
        _state.update { it.copy(testingConnection = true, connectionResult = null) }
        val r = runCatching { repo.testConnection() }.getOrElse { it.message ?: "Error" }
        _state.update { it.copy(testingConnection = false, connectionResult = r) }
    }

    // --- Ajustes ---
    fun saveKeys(paperKey: String, paperSecret: String, liveKey: String, liveSecret: String, claude: String) {
        if (paperKey.isNotBlank()) store.alpacaPaperKey = paperKey
        if (paperSecret.isNotBlank()) store.alpacaPaperSecret = paperSecret
        if (liveKey.isNotBlank()) store.alpacaLiveKey = liveKey
        if (liveSecret.isNotBlank()) store.alpacaLiveSecret = liveSecret
        if (claude.isNotBlank()) store.claudeKey = claude
        reloadLocal()
        show(if (store.keysInSystemKeyring) "Claves guardadas en el almacén de claves del sistema." else "Claves guardadas en este ordenador (archivo privado de tu usuario).")
        refresh()
    }

    fun deleteKeys() {
        store.alpacaPaperKey = ""; store.alpacaPaperSecret = ""
        store.alpacaLiveKey = ""; store.alpacaLiveSecret = ""
        store.claudeKey = ""
        store.openAiKey = ""
        store.autoRun = false
        scheduleAuto(false, store.intervalMinutes)
        reloadLocal(); refresh()
        show("Claves borradas.")
    }

    fun setMode(mode: TradingMode) {
        store.mode = mode
        store.pending = emptyList()
        reloadLocal(); refresh()
    }

    fun setAutoExecute(v: Boolean) { store.autoExecute = v; reloadLocal() }

    fun setAutoRun(v: Boolean) {
        store.autoRun = v
        scheduleAuto(v, store.intervalMinutes)
        reloadLocal()
    }

    fun setInterval(minutes: Int) {
        store.intervalMinutes = minutes
        scheduleAuto(store.autoRun, minutes)
        reloadLocal()
    }

    fun setModel(m: String) { store.model = m; reloadLocal() }
    fun setUseNews(v: Boolean) { store.useNews = v; reloadLocal() }
    fun setAiProvider(p: AiProvider) { store.aiProvider = p; reloadLocal() }
    fun saveOpenAi(baseUrl: String, model: String, key: String) {
        if (baseUrl.isNotBlank()) store.openAiBaseUrl = baseUrl
        if (model.isNotBlank()) store.openAiModel = model
        if (key.isNotBlank()) store.openAiKey = key
        reloadLocal()
        show("Configuración de la IA guardada.")
    }
    fun setWatchlist(text: String) {
        store.watchlist = text.split(',', ' ', ';', '\n').map { it.trim().uppercase() }.filter { it.isNotEmpty() }
        reloadLocal()
    }
    fun setRisk(r: RiskSettings) { store.risk = r; reloadLocal() }
}
