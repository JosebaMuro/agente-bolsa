package com.agentebolsa.core

/** Operaciones que el agente necesita de un broker. Todas son bloqueantes: llámalas fuera del hilo principal. */
interface Broker {
    fun account(): Account
    fun positions(): List<Position>
    fun isMarketOpen(): Boolean
    /** Velas diarias de los últimos [days] días naturales. */
    fun dailyBars(symbols: List<String>, days: Int = 120): Map<String, List<Bar>>
    /** Envía la orden y devuelve su id. */
    fun submit(order: OrderRequest): String
    /** Cancela las órdenes abiertas de [symbol] y vende la posición entera. */
    fun closePosition(symbol: String)
    /** Parada de emergencia: cancela todas las órdenes y vende todo. */
    fun closeAll()
}

class BrokerException(message: String, cause: Throwable? = null) : Exception(message, cause)
