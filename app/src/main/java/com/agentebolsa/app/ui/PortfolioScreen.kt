package com.agentebolsa.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import com.agentebolsa.core.Position

@Composable
fun PortfolioScreen(
    state: UiState,
    settings: SettingsState,
    vm: MainViewModel,
    onGoToSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmPanic by remember { mutableStateOf(false) }
    var sellTarget by remember { mutableStateOf<Position?>(null) }
    val hasKeys = if (settings.mode == com.agentebolsa.core.TradingMode.SIMULADO) settings.hasPaperKeys else settings.hasLiveKeys

    LazyColumn(
        modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Mi cartera", style = MaterialTheme.typography.headlineMedium)
                    ModeBadge(settings.mode)
                }
                if (state.loadingPortfolio) CircularProgressIndicator(Modifier.padding(8.dp))
                else IconButton(onClick = vm::refresh) { Icon(Icons.Filled.Refresh, "Actualizar") }
            }
        }
        if (!hasKeys || !settings.hasClaudeKey) {
            item { SetupCard(onGoToSettings) }
        }
        val p = state.portfolio
        if (p != null) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Valor total", style = MaterialTheme.typography.labelLarge)
                        Text(money(p.account.equity), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Hoy: ${money(p.account.dailyPnl)} (${pct(p.account.dailyPnlPct)})",
                            color = pnlColor(p.account.dailyPnl),
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.padding(2.dp))
                        LabelValue("Efectivo", "${money(p.account.cash)} · ${pct(p.account.cashPct, signed = false)}")
                        LabelValue("Invertido", money(p.positions.sumOf { it.marketValue }))
                        LabelValue("Bolsa de EE. UU.", if (p.marketOpen) "Abierta" else "Cerrada")
                        val minCash = settings.risk.minCashPct
                        Text("Colchón de efectivo (mínimo ${minCash.toInt()} %)", style = MaterialTheme.typography.labelMedium)
                        LinearProgressIndicator(
                            progress = { (p.account.cashPct / 100.0).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            if (p.halted) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Text(
                            "🛑 Freno diario activo: hoy la cartera ha perdido más del ${settings.risk.maxDailyLossPct} %. El agente no comprará nada hasta mañana.",
                            Modifier.padding(16.dp),
                            color = Loss,
                        )
                    }
                }
            }
            item { Text("Posiciones (${p.positions.size})", style = MaterialTheme.typography.titleMedium) }
            if (p.positions.isEmpty()) {
                item { Text("Todavía no tienes acciones. Ve a la pestaña Agente y pulsa «Analizar ahora».") }
            }
            items(p.positions, key = { it.symbol }) { pos ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(pos.symbol, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("${pos.qty.toInt()} acc. · ${money(pos.marketValue)}", style = MaterialTheme.typography.bodySmall)
                            Text(
                                "${money(pos.unrealizedPl)} (${pct(pos.unrealizedPlPct)})",
                                color = pnlColor(pos.unrealizedPl),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Sparkline(p.history[pos.symbol].orEmpty())
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { sellTarget = pos }) { Text("Vender") }
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = { confirmPanic = true },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Loss),
                ) { Text("Parada de emergencia: vender todo") }
            }
        }
        item { Spacer(Modifier.padding(8.dp)) }
    }

    if (confirmPanic) {
        AlertDialog(
            onDismissRequest = { confirmPanic = false },
            title = { Text("¿Vender todo?") },
            text = { Text("Se cancelarán las órdenes abiertas, se venderán todas las posiciones a precio de mercado y se apagará el agente automático.") },
            confirmButton = {
                TextButton(onClick = { confirmPanic = false; vm.emergencyStop() }) { Text("Vender todo", color = Loss) }
            },
            dismissButton = { TextButton(onClick = { confirmPanic = false }) { Text("Cancelar") } },
        )
    }
    sellTarget?.let { pos ->
        AlertDialog(
            onDismissRequest = { sellTarget = null },
            title = { Text("¿Vender ${pos.symbol}?") },
            text = { Text("Se venderán ${pos.qty.toInt()} acciones a precio de mercado (unos ${money(pos.marketValue)}).") },
            confirmButton = { TextButton(onClick = { sellTarget = null; vm.sell(pos.symbol) }) { Text("Vender") } },
            dismissButton = { TextButton(onClick = { sellTarget = null }) { Text("Cancelar") } },
        )
    }
}
