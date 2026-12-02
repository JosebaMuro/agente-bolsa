package com.agentebolsa.core

/**
 * Orquesta un ciclo completo: protección (stop-loss), freno diario, análisis de la IA,
 * filtro de riesgo y ejecución.
 *
 * - En modo SIMULADO con [autoExecute] = true, las órdenes aprobadas se envían solas.
 * - En modo REAL nunca se envía una compra o venta nueva sin tu confirmación: quedan en "pending".
 *   Solo las ventas de protección por stop-loss se ejecutan sin preguntar, porque reducen riesgo.
 */
class TradingAgent(
    private val broker: Broker,
    private val analyst: Analyst,
    private val settings: RiskSettings,
    private val mode: TradingMode,
    private val autoExecute: Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val risk = RiskManager(settings)

    fun runCycle(watchlist: List<String>): CycleReport {
        val errors = mutableListOf<String>()
        val now = clock()

        var account = broker.account()
        var positions = broker.positions()

        // 1. Red de seguridad: vende lo que haya caído por debajo del stop-loss.
        val stopped = mutableListOf<String>()
        for (p in risk.positionsToStopOut(positions)) {
            try {
                broker.closePosition(p.symbol)
                stopped += "${p.symbol} (${String.format(java.util.Locale.ROOT, "%.1f", p.unrealizedPlPct)} %)"
            } catch (e: Exception) {
                errors += "No se pudo vender ${p.symbol} por stop-loss: ${e.message}"
            }
        }
        if (stopped.isNotEmpty()) {
            account = broker.account()
            positions = broker.positions()
        }

        // 2. Freno diario.
        val halted = risk.isHalted(account)

        // 3. Datos de mercado.
        val symbols = (watchlist.map { it.trim().uppercase() } + positions.map { it.symbol })
            .filter { it.isNotEmpty() }.distinct()
        val bars = broker.dailyBars(symbols)
        val snapshots = symbols.mapNotNull { Indicators.snapshot(it, bars[it].orEmpty()) }
        val prices = snapshots.associate { it.symbol to it.lastPrice } +
            positions.associate { it.symbol to it.currentPrice }

        // 4. Análisis de la IA.
        val analysis = analyst.analyze(AnalysisContext(account, positions, snapshots, settings, mode))
        val allowed = symbols.toSet()
        val ideas = analysis.ideas.filter { it.symbol.uppercase() in allowed }

        // 5. Filtro de riesgo.
        val decisions = risk.evaluate(ideas, account, positions, prices)
        val approved = decisions.mapNotNull { d -> d.order.takeIf { d.approved } }

        // 6. Ejecución.
        val executed = mutableListOf<OrderRequest>()
        val pending = mutableListOf<OrderRequest>()
        if (mode == TradingMode.SIMULADO && autoExecute) {
            for (o in approved) {
                try {
                    execute(o); executed += o
                } catch (e: Exception) {
                    errors += "Orden ${o.side} ${o.symbol} rechazada: ${e.message}"
                }
            }
        } else {
            pending += approved
        }

        val summary = buildString {
            append(analysis.summary.ifBlank { "Análisis completado." })
            if (halted) append(" Hoy se ha superado el límite de pérdida diaria: no se abren posiciones nuevas.")
        }
        return CycleReport(now, mode, summary, decisions, executed, pending, stopped, halted, errors)
    }

    /** Ejecuta una orden ya aprobada (por ejemplo, tras confirmarla el usuario). */
    fun execute(order: OrderRequest): String = when (order.side) {
        Side.BUY -> broker.submit(order)
        Side.SELL -> { broker.closePosition(order.symbol); "close-${order.symbol}" }
    }
}
