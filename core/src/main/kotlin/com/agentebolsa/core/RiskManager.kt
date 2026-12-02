package com.agentebolsa.core

import kotlin.math.floor
import kotlin.math.round

/**
 * Filtro de prudencia entre la IA y el broker. Ninguna orden llega al broker sin pasar por aquí.
 */
class RiskManager(private val settings: RiskSettings) {

    /** true si hoy se ha perdido más del límite diario: el agente no abre posiciones nuevas. */
    fun isHalted(account: Account): Boolean =
        account.lastEquity > 0 && account.dailyPnlPct <= -settings.maxDailyLossPct

    /** Posiciones que han caído por debajo del stop-loss y deben venderse ya. */
    fun positionsToStopOut(positions: List<Position>): List<Position> =
        positions.filter { it.qty > 0 && it.unrealizedPlPct <= -settings.stopLossPct }

    fun evaluate(
        ideas: List<TradeIdea>,
        account: Account,
        positions: List<Position>,
        prices: Map<String, Double>,
    ): List<Decision> {
        val halted = isHalted(account)
        val held = positions.associateBy { it.symbol.uppercase() }.toMutableMap()
        var cash = account.cash
        var openCount = positions.count { it.qty > 0 }
        var accepted = 0
        val minCash = account.equity * settings.minCashPct / 100.0
        val maxPerPosition = account.equity * settings.maxPositionPct / 100.0
        val seen = mutableSetOf<String>()

        // Las ventas van primero: reducen riesgo y liberan efectivo.
        val ordered = ideas.sortedWith(compareBy<TradeIdea> { if (it.side == Side.SELL) 0 else 1 }
            .thenByDescending { it.confidence })

        return ordered.map { rawIdea ->
            val idea = rawIdea.copy(symbol = rawIdea.symbol.trim().uppercase())
            fun reject(reason: String) = Decision(idea, rejectionReason = reason)

            if (!seen.add(idea.symbol)) return@map reject("Idea duplicada para ${idea.symbol}.")
            if (accepted >= settings.maxTradesPerCycle) {
                return@map reject("Ya se han aprobado ${settings.maxTradesPerCycle} órdenes en este análisis.")
            }
            val price = prices[idea.symbol] ?: held[idea.symbol]?.currentPrice
            if (price == null || price <= 0.0) return@map reject("No hay precio fiable para ${idea.symbol}.")

            when (idea.side) {
                Side.SELL -> {
                    val pos = held[idea.symbol]
                    if (pos == null || pos.qty < 1) return@map reject("No tienes ${idea.symbol} en cartera.")
                    val qty = floor(pos.qty).toInt()
                    held.remove(idea.symbol)
                    cash += qty * price
                    openCount--
                    accepted++
                    Decision(idea, OrderRequest(idea.symbol, Side.SELL, qty, price, reason = idea.reason))
                }
                Side.BUY -> {
                    if (halted) return@map reject(
                        "Pérdida diaria superior al ${fmt(settings.maxDailyLossPct)} %: compras bloqueadas hasta mañana."
                    )
                    if (idea.confidence < settings.minConfidence) return@map reject(
                        "Confianza ${fmt(idea.confidence * 100)} % por debajo del mínimo ${fmt(settings.minConfidence * 100)} %."
                    )
                    val existing = held[idea.symbol]?.marketValue ?: 0.0
                    if (existing <= 0.0 && openCount >= settings.maxOpenPositions) return@map reject(
                        "Ya tienes el máximo de ${settings.maxOpenPositions} posiciones distintas."
                    )
                    val wanted = account.equity * idea.allocationPct.coerceIn(0.0, 100.0) / 100.0
                    val roomInPosition = maxPerPosition - existing
                    val roomInCash = cash - minCash
                    val budget = minOf(wanted, roomInPosition, roomInCash)
                    if (roomInPosition <= 0) return@map reject(
                        "${idea.symbol} ya ocupa el máximo del ${fmt(settings.maxPositionPct)} % de la cartera."
                    )
                    if (roomInCash <= 0) return@map reject(
                        "Hay que mantener al menos un ${fmt(settings.minCashPct)} % en efectivo."
                    )
                    val qty = floor(budget / price).toInt()
                    if (qty < 1) return@map reject("El importe permitido no alcanza para 1 acción de ${idea.symbol}.")
                    val stop = round2(price * (1 - settings.stopLossPct / 100.0))
                    val take = round2(price * (1 + settings.takeProfitPct / 100.0))
                    cash -= qty * price
                    if (existing <= 0.0) openCount++
                    accepted++
                    Decision(idea, OrderRequest(idea.symbol, Side.BUY, qty, price, stop, take, idea.reason))
                }
            }
        }
    }

    companion object {
        fun round2(v: Double): Double = round(v * 100.0) / 100.0
        fun fmt(v: Double): String = if (v == floor(v)) v.toInt().toString() else String.format(java.util.Locale.ROOT, "%.1f", v)
    }
}
