package com.agentebolsa.core

data class AnalysisContext(
    val account: Account,
    val positions: List<Position>,
    val snapshots: List<MarketSnapshot>,
    val settings: RiskSettings,
    val mode: TradingMode,
)

/** Cerebro del agente: estudia el mercado y propone operaciones. */
interface Analyst {
    fun analyze(context: AnalysisContext): AnalysisResult
    /** Responde en español a una pregunta libre del usuario sobre su cartera o el mercado. */
    fun ask(question: String, context: AnalysisContext?): String
}

class AnalystException(message: String, cause: Throwable? = null) : Exception(message, cause)
