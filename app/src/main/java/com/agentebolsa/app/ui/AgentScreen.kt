package com.agentebolsa.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agentebolsa.app.data.PendingOrder
import com.agentebolsa.core.CycleReport
import com.agentebolsa.core.OrderRequest
import com.agentebolsa.core.Side
import com.agentebolsa.core.TradingMode

private fun describe(o: OrderRequest): String = when (o.side) {
    Side.BUY -> "Comprar ${o.qty} ${o.symbol} (~${money(o.estimatedValue)})" +
        (o.stopLossPrice?.let { " · stop-loss ${money(it)}" } ?: "") +
        (o.takeProfitPrice?.let { " · objetivo ${money(it)}" } ?: "")
    Side.SELL -> "Vender ${o.qty} ${o.symbol} (~${money(o.estimatedValue)})"
}

@Composable
fun AgentScreen(
    state: UiState,
    settings: SettingsState,
    vm: MainViewModel,
    onGoToSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmTarget by remember { mutableStateOf<PendingOrder?>(null) }
    val ready = settings.hasClaudeKey &&
        (if (settings.mode == TradingMode.SIMULADO) settings.hasPaperKeys else settings.hasLiveKeys)

    LazyColumn(
        modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Agente IA", style = MaterialTheme.typography.headlineMedium)
                ModeBadge(settings.mode)
                Text(
                    if (settings.autoRun) "Funciona solo cada ${settings.intervalMinutes} min mientras la bolsa está abierta."
                    else "El agente automático está apagado. Puedes activarlo en Ajustes o analizar a mano.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (!ready) item { SetupCard(onGoToSettings) }
        item {
            Button(onClick = vm::analyze, enabled = ready && !state.analyzing, modifier = Modifier.fillMaxWidth()) {
                if (state.analyzing) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Analizando el mercado…")
                } else Text("Analizar ahora")
            }
        }
        if (state.pending.isNotEmpty()) {
            item { Text("Esperan tu confirmación", style = MaterialTheme.typography.titleMedium) }
            items(state.pending, key = { it.order.symbol + it.createdAtMillis }) { p ->
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(describe(p.order), fontWeight = FontWeight.SemiBold)
                        if (p.order.reason.isNotBlank()) Text(p.order.reason, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { confirmTarget = p }) { Text("Confirmar") }
                            OutlinedButton(onClick = { vm.discard(p) }) { Text("Descartar") }
                        }
                    }
                }
            }
        }
        item { Text("Historial de análisis", style = MaterialTheme.typography.titleMedium) }
        if (state.history.isEmpty()) item { Text("Aún no hay análisis.") }
        items(state.history, key = { it.timestampMillis }) { r -> ReportCard(r) }
        item { Spacer(Modifier.padding(8.dp)) }
    }

    confirmTarget?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmTarget = null },
            title = { Text(if (p.mode == TradingMode.REAL) "Confirmar con DINERO REAL" else "Confirmar orden") },
            text = {
                Text(
                    describe(p.order) + "\n\n" +
                        (if (p.mode == TradingMode.REAL) "Esta orden usa dinero real y no se puede deshacer una vez ejecutada. " else "") +
                        "Se enviará a precio de mercado; el precio final puede variar."
                )
            },
            confirmButton = { TextButton(onClick = { confirmTarget = null; vm.confirm(p) }) { Text("Enviar orden") } },
            dismissButton = { TextButton(onClick = { confirmTarget = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun ReportCard(r: CycleReport) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(dateTime(r.timestampMillis), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                Text(if (r.mode == TradingMode.REAL) "REAL" else "SIMULADO", style = MaterialTheme.typography.labelSmall,
                    color = if (r.mode == TradingMode.REAL) Loss else Gain)
            }
            Text(r.summary)
            if (r.stopLossSells.isNotEmpty()) Text("🛡️ Stop-loss: vendidas ${r.stopLossSells.joinToString()}", color = Loss)
            if (r.decisions.isNotEmpty()) HorizontalDivider()
            r.decisions.forEach { d ->
                val verb = if (d.idea.side == Side.BUY) "Comprar" else "Vender"
                Text(
                    (if (d.approved) "✅ " else "⛔ ") + "$verb ${d.idea.symbol} · confianza ${(d.idea.confidence * 100).toInt()} %",
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (d.idea.reason.isNotBlank()) Text(d.idea.reason, style = MaterialTheme.typography.bodySmall)
                d.rejectionReason?.let { Text("Bloqueado por el gestor de riesgo: $it", style = MaterialTheme.typography.bodySmall, color = Loss) }
                d.order?.takeIf { d.approved }?.let { Text(describe(it), style = MaterialTheme.typography.bodySmall) }
            }
            if (r.executed.isNotEmpty()) Text("Ejecutadas: ${r.executed.joinToString { "${it.side.name.lowercase()} ${it.qty} ${it.symbol}" }}", color = Gain)
            if (r.pending.isNotEmpty()) Text("Pendientes de tu confirmación: ${r.pending.size}")
            r.errors.forEach { Text("⚠️ $it", color = Loss, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
