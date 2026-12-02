package com.agentebolsa.core

import kotlin.math.sqrt

object Indicators {
    fun sma(values: List<Double>, period: Int): Double? =
        if (values.size < period || period <= 0) null else values.takeLast(period).average()

    /** RSI de Wilder. Por encima de 70 = sobrecomprado, por debajo de 30 = sobrevendido. */
    fun rsi(values: List<Double>, period: Int = 14): Double? {
        if (values.size <= period) return null
        var gain = 0.0
        var loss = 0.0
        for (i in 1..period) {
            val d = values[i] - values[i - 1]
            if (d >= 0) gain += d else loss -= d
        }
        var avgGain = gain / period
        var avgLoss = loss / period
        for (i in period + 1 until values.size) {
            val d = values[i] - values[i - 1]
            avgGain = (avgGain * (period - 1) + maxOf(d, 0.0)) / period
            avgLoss = (avgLoss * (period - 1) + maxOf(-d, 0.0)) / period
        }
        if (avgLoss == 0.0) return 100.0
        val rs = avgGain / avgLoss
        return 100.0 - 100.0 / (1.0 + rs)
    }

    fun changePct(values: List<Double>, lookback: Int): Double? {
        if (values.size <= lookback) return null
        val past = values[values.size - 1 - lookback]
        return if (past == 0.0) null else (values.last() - past) / past * 100.0
    }

    /** Desviación típica de los rendimientos diarios (en %) de los últimos [period] días. */
    fun volatilityPct(values: List<Double>, period: Int = 20): Double? {
        if (values.size <= period) return null
        val recent = values.takeLast(period + 1)
        val returns = recent.zipWithNext { a, b -> if (a == 0.0) 0.0 else (b - a) / a * 100.0 }
        val mean = returns.average()
        return sqrt(returns.sumOf { (it - mean) * (it - mean) } / returns.size)
    }

    fun snapshot(symbol: String, bars: List<Bar>): MarketSnapshot? {
        if (bars.isEmpty()) return null
        val closes = bars.map { it.close }
        return MarketSnapshot(
            symbol = symbol,
            lastPrice = closes.last(),
            sma20 = sma(closes, 20),
            sma50 = sma(closes, 50),
            rsi14 = rsi(closes, 14),
            change5dPct = changePct(closes, 5),
            change20dPct = changePct(closes, 20),
            volatility20dPct = volatilityPct(closes, 20),
        )
    }
}
