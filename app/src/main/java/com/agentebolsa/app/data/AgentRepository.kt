package com.agentebolsa.app.data

import android.content.Context
import com.agentebolsa.core.Account
import com.agentebolsa.core.AiProvider
import com.agentebolsa.core.AlpacaBroker
import com.agentebolsa.core.Analyst
import com.agentebolsa.core.AnalysisContext
import com.agentebolsa.core.Bar
import com.agentebolsa.core.ClaudeAnalyst
import com.agentebolsa.core.CycleReport
import com.agentebolsa.core.Indicators
import com.agentebolsa.core.OpenAiCompatibleAnalyst
import com.agentebolsa.core.OrderRequest
import com.agentebolsa.core.Position
import com.agentebolsa.core.RiskManager
import com.agentebolsa.core.TradingAgent
import com.agentebolsa.core.TradingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class Portfolio(
    val account: Account,
    val positions: List<Position>,
    val history: Map<String, List<Double>>,
    val marketOpen: Boolean,
    val halted: Boolean,
)

class MissingKeysException(message: String) : Exception(message)

/** Punto único de acceso al broker y a la IA, compartido por la interfaz y el trabajo en segundo plano. */
class AgentRepository private constructor(context: Context) {
    val store = Store(context)

    private fun broker(mode: TradingMode = store.mode): AlpacaBroker {
        if (!store.hasBrokerKeys(mode)) {
            throw MissingKeysException(
                if (mode == TradingMode.SIMULADO) "Faltan las claves de Alpaca (simulado). Añádelas en Ajustes."
                else "Faltan las claves de Alpaca para dinero real. Añádelas en Ajustes."
            )
        }
        val (k, s) = store.alpacaKeys(mode)
        return AlpacaBroker(k, s, mode)
    }

    private fun analyst(): Analyst = when (store.aiProvider) {
        AiProvider.CLAUDE -> {
            if (!store.hasClaudeKey()) throw MissingKeysException("Falta la clave de Claude. Añádela en Ajustes.")
            ClaudeAnalyst(store.claudeKey, store.model, store.useNews)
        }
        AiProvider.OPENAI_COMPATIBLE -> {
            if (!store.hasAiConfig()) throw MissingKeysException("Falta la URL o el modelo de la IA compatible con OpenAI. Revísalos en Ajustes.")
            OpenAiCompatibleAnalyst(store.openAiKey, store.openAiBaseUrl, store.openAiModel)
        }
    }

    private fun agent(mode: TradingMode = store.mode) =
        TradingAgent(broker(mode), analyst(), store.risk, mode, store.autoExecute)

    suspend fun loadPortfolio(): Portfolio = withContext(Dispatchers.IO) {
        val b = broker()
        val account = b.account()
        val positions = b.positions()
        val bars: Map<String, List<Bar>> =
            runCatching { b.dailyBars(positions.map { it.symbol }, 60) }.getOrDefault(emptyMap())
        Portfolio(
            account = account,
            positions = positions.sortedByDescending { it.marketValue },
            history = bars.mapValues { (_, v) -> v.map { it.close } },
            marketOpen = runCatching { b.isMarketOpen() }.getOrDefault(false),
            halted = RiskManager(store.risk).isHalted(account),
        )
    }

    /** Ejecuta un ciclo completo del agente y guarda el informe. */
    suspend fun runAnalysis(): CycleReport = lock.withLock {
        withContext(Dispatchers.IO) {
            val mode = store.mode
            val report = try {
                agent(mode).runCycle(store.watchlist)
            } catch (e: MissingKeysException) {
                throw e
            } catch (e: Exception) {
                CycleReport(System.currentTimeMillis(), mode, "El análisis no se pudo completar.", errors = listOf(e.message ?: e.toString()))
            }
            store.addReport(report)
            if (report.pending.isNotEmpty()) {
                val now = System.currentTimeMillis()
                val bySymbol = store.pending.associateBy { it.order.symbol }.toMutableMap()
                report.pending.forEach { bySymbol[it.symbol] = PendingOrder(it, now, mode) }
                store.pending = bySymbol.values.toList()
            }
            report
        }
    }

    /** Ejecuta una orden pendiente que el usuario ha confirmado. */
    suspend fun confirmPending(p: PendingOrder) = lock.withLock {
        withContext(Dispatchers.IO) {
            if (p.mode != store.mode) throw IllegalStateException("Esta orden se creó en otro modo; descártala.")
            agent(p.mode).execute(p.order)
            store.pending = store.pending.filterNot { it == p }
        }
    }

    fun discardPending(p: PendingOrder) {
        store.pending = store.pending.filterNot { it == p }
    }

    suspend fun sellPosition(symbol: String) = withContext(Dispatchers.IO) { broker().closePosition(symbol) }

    suspend fun emergencyStop() = withContext(Dispatchers.IO) {
        store.autoRun = false
        store.pending = emptyList()
        broker().closeAll()
    }

    suspend fun ask(question: String): String = withContext(Dispatchers.IO) {
        val a = analyst()
        val context = if (store.hasBrokerKeys()) runCatching {
            val b = broker()
            val account = b.account()
            val positions = b.positions()
            val bars = b.dailyBars(positions.map { it.symbol })
            val snaps = positions.mapNotNull { Indicators.snapshot(it.symbol, bars[it.symbol].orEmpty()) }
            AnalysisContext(account, positions, snaps, store.risk, store.mode)
        }.getOrNull() else null
        a.ask(question, context)
    }

    /** Comprueba las claves y devuelve un texto con el resultado. */
    suspend fun testConnection(): String = withContext(Dispatchers.IO) {
        val lines = mutableListOf<String>()
        lines += try {
            val acc = broker().account()
            "Alpaca: conectado ✓ (valor de la cuenta ${"%.2f".format(acc.equity)} USD)"
        } catch (e: Exception) {
            "Alpaca: ${e.message}"
        }
        lines += try {
            analyst().ask("Responde solo con la palabra OK.", null)
            "IA (${if (store.aiProvider == AiProvider.CLAUDE) "Claude" else store.openAiModel}): conectada ✓"
        } catch (e: Exception) {
            "IA: ${e.message}"
        }
        lines.joinToString("\n")
    }

    companion object {
        private val lock = Mutex()
        @Volatile private var instance: AgentRepository? = null
        fun get(context: Context): AgentRepository =
            instance ?: synchronized(this) { instance ?: AgentRepository(context).also { instance = it } }
    }
}
