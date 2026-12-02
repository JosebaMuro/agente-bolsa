package com.agentebolsa.core

import kotlinx.serialization.Serializable

@Serializable
enum class Side { BUY, SELL }

/** Modo de operación: SIMULADO usa la cuenta de prueba (paper) de Alpaca; REAL usa dinero real. */
@Serializable
enum class TradingMode { SIMULADO, REAL }

@Serializable
data class Account(
    val equity: Double,
    val cash: Double,
    val buyingPower: Double,
    /** Valor de la cuenta al cierre de la sesión anterior; sirve para calcular el resultado del día. */
    val lastEquity: Double,
) {
    val dailyPnl: Double get() = equity - lastEquity
    val dailyPnlPct: Double get() = if (lastEquity > 0) dailyPnl / lastEquity * 100.0 else 0.0
    val cashPct: Double get() = if (equity > 0) cash / equity * 100.0 else 0.0
}

@Serializable
data class Position(
    val symbol: String,
    val qty: Double,
    val avgEntryPrice: Double,
    val currentPrice: Double,
) {
    val marketValue: Double get() = qty * currentPrice
    val unrealizedPl: Double get() = (currentPrice - avgEntryPrice) * qty
    val unrealizedPlPct: Double
        get() = if (avgEntryPrice > 0) (currentPrice - avgEntryPrice) / avgEntryPrice * 100.0 else 0.0
}

@Serializable
data class Bar(
    val time: String,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
)

/** Resumen técnico de una acción que se le pasa a la IA. */
@Serializable
data class MarketSnapshot(
    val symbol: String,
    val lastPrice: Double,
    val sma20: Double?,
    val sma50: Double?,
    val rsi14: Double?,
    val change5dPct: Double?,
    val change20dPct: Double?,
    val volatility20dPct: Double?,
)

/** Propuesta de la IA, todavía sin validar por el gestor de riesgo. */
@Serializable
data class TradeIdea(
    val symbol: String,
    val side: Side,
    /** Porcentaje del valor total de la cartera que la IA quiere invertir (solo compras). */
    val allocationPct: Double,
    /** Confianza de 0 a 1. */
    val confidence: Double,
    val reason: String,
)

@Serializable
data class OrderRequest(
    val symbol: String,
    val side: Side,
    val qty: Int,
    val estimatedPrice: Double,
    val stopLossPrice: Double? = null,
    val takeProfitPrice: Double? = null,
    val reason: String = "",
) {
    val estimatedValue: Double get() = qty * estimatedPrice
}

@Serializable
data class Decision(
    val idea: TradeIdea,
    val order: OrderRequest? = null,
    val rejectionReason: String? = null,
) {
    val approved: Boolean get() = order != null && rejectionReason == null
}

/** Reglas de prudencia. El gestor de riesgo las aplica SIEMPRE, diga lo que diga la IA. */
@Serializable
data class RiskSettings(
    /** Máximo % de la cartera en una sola acción. */
    val maxPositionPct: Double = 10.0,
    /** Venta automática si una posición pierde este %. */
    val stopLossPct: Double = 5.0,
    /** Recogida de beneficios automática si una posición gana este %. */
    val takeProfitPct: Double = 15.0,
    /** Si la cartera pierde este % en el día, el agente deja de comprar hasta mañana. */
    val maxDailyLossPct: Double = 2.0,
    /** % mínimo de la cartera que se mantiene siempre en efectivo. */
    val minCashPct: Double = 20.0,
    /** Número máximo de acciones distintas en cartera. */
    val maxOpenPositions: Int = 8,
    /** Confianza mínima de la IA para aceptar una compra. */
    val minConfidence: Double = 0.65,
    /** Número máximo de órdenes nuevas por análisis. */
    val maxTradesPerCycle: Int = 3,
)

@Serializable
data class AnalysisResult(
    val summary: String,
    val ideas: List<TradeIdea>,
)

@Serializable
data class CycleReport(
    val timestampMillis: Long,
    val mode: TradingMode,
    val summary: String,
    val decisions: List<Decision> = emptyList(),
    /** Órdenes enviadas al broker. */
    val executed: List<OrderRequest> = emptyList(),
    /** Órdenes aprobadas que esperan tu confirmación (modo real o ejecución manual). */
    val pending: List<OrderRequest> = emptyList(),
    /** Ventas de protección por stop-loss. */
    val stopLossSells: List<String> = emptyList(),
    val halted: Boolean = false,
    val errors: List<String> = emptyList(),
)

/** Proveedor de IA que hace de analista. */
@Serializable
enum class AiProvider { CLAUDE, OPENAI_COMPATIBLE }
