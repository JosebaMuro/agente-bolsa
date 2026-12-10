package com.agentebolsa.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.agentebolsa.core.AiProvider
import com.agentebolsa.core.ClaudeAnalyst
import com.agentebolsa.core.RiskSettings
import com.agentebolsa.core.TradingMode
import kotlin.math.roundToInt

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SecretField(label: String, saved: Boolean, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(if (saved) "Guardada ✓ (escribe para cambiarla)" else "Pégala aquí") },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun RiskSlider(label: String, value: Double, range: ClosedFloatingPointRange<Float>, steps: Int, unit: String, onChange: (Double) -> Unit) {
    var v by remember(value) { mutableStateOf(value.toFloat()) }
    Column {
        Text("$label: ${if (unit == "%") "${(v * 10).roundToInt() / 10.0} %" else v.roundToInt().toString()}")
        Slider(value = v, onValueChange = { v = it }, valueRange = range, steps = steps, onValueChangeFinished = { onChange(v.toDouble()) })
    }
}

@Composable
fun SettingsScreen(state: UiState, s: SettingsState, vm: MainViewModel, modifier: Modifier = Modifier) {
    var paperKey by rememberSaveable { mutableStateOf("") }
    var paperSecret by rememberSaveable { mutableStateOf("") }
    var liveKey by rememberSaveable { mutableStateOf("") }
    var liveSecret by rememberSaveable { mutableStateOf("") }
    var claude by rememberSaveable { mutableStateOf("") }
    var watchlist by rememberSaveable(s.watchlist) { mutableStateOf(s.watchlist) }
    var askReal by remember { mutableStateOf(false) }
    var oaUrl by rememberSaveable(s.openAiBaseUrl) { mutableStateOf(s.openAiBaseUrl) }
    var oaModel by rememberSaveable(s.openAiModel) { mutableStateOf(s.openAiModel) }
    var oaKey by rememberSaveable { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Ajustes", style = MaterialTheme.typography.headlineMedium)

        Section("Claves de API") {
            Text(
                "Se guardan cifradas solo en este dispositivo. Nunca se envían a ningún sitio salvo a Alpaca y Anthropic.",
                style = MaterialTheme.typography.bodySmall,
            )
            Text("Alpaca · cuenta simulada (Paper Trading)", style = MaterialTheme.typography.labelLarge)
            SecretField("API Key ID", s.hasPaperKeys, paperKey) { paperKey = it }
            SecretField("Secret Key", s.hasPaperKeys, paperSecret) { paperSecret = it }
            Text("Alpaca · cuenta real (opcional)", style = MaterialTheme.typography.labelLarge)
            SecretField("API Key ID real", s.hasLiveKeys, liveKey) { liveKey = it }
            SecretField("Secret Key real", s.hasLiveKeys, liveSecret) { liveSecret = it }
            Text("Claude (Anthropic)", style = MaterialTheme.typography.labelLarge)
            SecretField("Clave de API de Claude", s.hasClaudeKey, claude) { claude = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    vm.saveKeys(paperKey, paperSecret, liveKey, liveSecret, claude)
                    paperKey = ""; paperSecret = ""; liveKey = ""; liveSecret = ""; claude = ""
                }) { Text("Guardar") }
                OutlinedButton(onClick = vm::testConnection, enabled = !state.testingConnection) {
                    if (state.testingConnection) CircularProgressIndicator(Modifier.height(18.dp)) else Text("Probar conexión")
                }
            }
            state.connectionResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            TextButton(onClick = { confirmDelete = true }) { Text("Borrar todas las claves", color = Loss) }
        }

        Section("Modo de operación") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = s.mode == TradingMode.SIMULADO, onClick = { vm.setMode(TradingMode.SIMULADO) }, label = { Text("Simulado") })
                FilterChip(selected = s.mode == TradingMode.REAL, onClick = { if (s.mode != TradingMode.REAL) askReal = true }, label = { Text("Dinero real") })
            }
            Text(
                if (s.mode == TradingMode.SIMULADO) "Operas con dinero ficticio. Ideal para comprobar durante semanas cómo se comporta el agente."
                else "Operas con dinero real. Cada compra o venta del agente necesita tu confirmación.",
                style = MaterialTheme.typography.bodySmall,
            )
            SwitchRow(
                "Ejecutar solo las órdenes aprobadas",
                "Solo en modo simulado. En modo real siempre se te pregunta.",
                s.autoExecute,
                vm::setAutoExecute,
            )
        }

        Section("Agente automático") {
            SwitchRow(
                "Analizar en segundo plano",
                "Revisa la cartera periódicamente mientras la bolsa de EE. UU. está abierta (15:30 a 22:00 en España).",
                s.autoRun,
                vm::setAutoRun,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 60, 120, 240).forEach { m ->
                    FilterChip(selected = s.intervalMinutes == m, onClick = { vm.setInterval(m) }, label = { Text(if (m < 60) "$m min" else "${m / 60} h") })
                }
            }
        }

        Section("Inteligencia artificial") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = s.aiProvider == AiProvider.CLAUDE, onClick = { vm.setAiProvider(AiProvider.CLAUDE) }, label = { Text("Claude") })
                FilterChip(
                    selected = s.aiProvider == AiProvider.OPENAI_COMPATIBLE,
                    onClick = { vm.setAiProvider(AiProvider.OPENAI_COMPATIBLE) },
                    label = { Text("Compatible con OpenAI") },
                )
            }
            if (s.aiProvider == AiProvider.OPENAI_COMPATIBLE) {
                Text(
                    "Funciona con OpenAI, OpenRouter, Groq, DeepSeek, Mistral, Together, o Ollama y LM Studio en tu red. " +
                        "Ejemplos de URL: https://api.openai.com/v1 · https://openrouter.ai/api/v1 · https://api.groq.com/openai/v1 · http://192.168.1.10:11434/v1",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(value = oaUrl, onValueChange = { oaUrl = it }, label = { Text("URL base de la API") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = oaModel, onValueChange = { oaModel = it }, label = { Text("Modelo (p. ej. gpt-4o)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                SecretField("Clave de API (vacía si es local)", s.hasOpenAiKey, oaKey) { oaKey = it }
                Button(onClick = { vm.saveOpenAi(oaUrl, oaModel, oaKey); oaKey = "" }) { Text("Guardar IA") }
                Text("La búsqueda de noticias en la web solo está disponible con Claude.", style = MaterialTheme.typography.bodySmall)
            } else ClaudeAnalyst.MODELS.forEach { (id, label) ->
                Row(
                    Modifier.fillMaxWidth().selectable(selected = s.model == id, onClick = { vm.setModel(id) }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = s.model == id, onClick = { vm.setModel(id) })
                    Text(label)
                }
            }
            if (s.aiProvider == AiProvider.CLAUDE) {
                SwitchRow("Consultar noticias en la web", "Más informado, pero cada análisis tarda y cuesta algo más.", s.useNews, vm::setUseNews)
            }
        }

        Section("Acciones que vigila") {
            OutlinedTextField(
                value = watchlist,
                onValueChange = { watchlist = it },
                label = { Text("Símbolos separados por comas") },
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Incluye fondos amplios (SPY, QQQ) y empresas de sectores distintos para diversificar.", style = MaterialTheme.typography.bodySmall)
            Button(onClick = { vm.setWatchlist(watchlist) }) { Text("Guardar lista") }
        }

        Section("Reglas de prudencia") {
            Text("El gestor de riesgo aplica estas reglas siempre, por encima de la IA.", style = MaterialTheme.typography.bodySmall)
            val r = s.risk
            RiskSlider("Máximo por acción", r.maxPositionPct, 2f..25f, 22, "%") { vm.setRisk(r.copy(maxPositionPct = it)) }
            RiskSlider("Stop-loss (venta si pierde)", r.stopLossPct, 2f..15f, 25, "%") { vm.setRisk(r.copy(stopLossPct = it)) }
            RiskSlider("Recoger beneficios al ganar", r.takeProfitPct, 5f..50f, 44, "%") { vm.setRisk(r.copy(takeProfitPct = it)) }
            RiskSlider("Pérdida diaria máxima", r.maxDailyLossPct, 0.5f..10f, 18, "%") { vm.setRisk(r.copy(maxDailyLossPct = it)) }
            RiskSlider("Efectivo mínimo", r.minCashPct, 5f..80f, 14, "%") { vm.setRisk(r.copy(minCashPct = it)) }
            RiskSlider("Máximo de posiciones", r.maxOpenPositions.toDouble(), 1f..20f, 18, "") { vm.setRisk(r.copy(maxOpenPositions = it.roundToInt())) }
            RiskSlider("Confianza mínima de la IA", r.minConfidence * 100, 50f..95f, 8, "%") { vm.setRisk(r.copy(minConfidence = it / 100.0)) }
            RiskSlider("Órdenes por análisis", r.maxTradesPerCycle.toDouble(), 1f..10f, 8, "") { vm.setRisk(r.copy(maxTradesPerCycle = it.roundToInt())) }
            OutlinedButton(onClick = { vm.setRisk(RiskSettings()) }) { Text("Restablecer valores prudentes") }
        }

        Text(
            "Aviso: invertir en bolsa conlleva riesgo de pérdida. Esta app no es asesoramiento financiero y ningún agente puede garantizar beneficios. Prueba primero en modo simulado.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
    }

    if (askReal) {
        var typed by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askReal = false },
            title = { Text("Activar dinero real") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("A partir de ahora el agente trabajará con tu cuenta real de Alpaca. Cada orden necesitará tu confirmación, pero puedes perder dinero.")
                    if (!s.hasLiveKeys) Text("Antes añade tus claves de la cuenta real.", color = Loss)
                    Text("Escribe REAL para confirmar:")
                    OutlinedTextField(value = typed, onValueChange = { typed = it }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { askReal = false; vm.setMode(TradingMode.REAL) },
                    enabled = typed.trim().equals("REAL", ignoreCase = false) && s.hasLiveKeys,
                ) { Text("Activar", color = Loss) }
            },
            dismissButton = { TextButton(onClick = { askReal = false }) { Text("Cancelar") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Borrar las claves?") },
            text = { Text("Se borrarán todas las claves de este dispositivo y se apagará el agente automático.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteKeys() }) { Text("Borrar", color = Loss) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}
