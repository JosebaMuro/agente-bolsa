package com.agentebolsa.app.ui

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agentebolsa.core.TradingMode
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val Gain = Color(0xFF1B9E5A)
val Loss = Color(0xFFD64545)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme) {
        Surface(color = MaterialTheme.colorScheme.background, content = content)
    }
}

private val usd: NumberFormat = NumberFormat.getCurrencyInstance(Locale.US)
fun money(v: Double): String = usd.format(v)
fun pct(v: Double, signed: Boolean = true): String =
    (if (signed && v > 0) "+" else "") + String.format(Locale("es", "ES"), "%.2f %%", v)
fun dateTime(millis: Long): String = SimpleDateFormat("d MMM, HH:mm", Locale("es", "ES")).format(Date(millis))
fun pnlColor(v: Double): Color = if (v >= 0) Gain else Loss

@Composable
fun ModeBadge(mode: TradingMode) {
    val (text, color) = when (mode) {
        TradingMode.SIMULADO -> "MODO SIMULADO · dinero ficticio" to Gain
        TradingMode.REAL -> "MODO REAL · dinero de verdad" to Loss
    }
    Surface(color = color.copy(alpha = 0.15f), shape = RoundedCornerShape(50)) {
        Text(
            text,
            color = color,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun Sparkline(values: List<Double>, modifier: Modifier = Modifier) {
    if (values.size < 2) return
    val color = pnlColor(values.last() - values.first())
    Canvas(modifier.size(width = 72.dp, height = 28.dp)) {
        val min = values.min()
        val max = values.max()
        val range = (max - min).takeIf { it > 0 } ?: 1.0
        val stepX = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val p = Offset(i * stepX, (size.height - ((v - min) / range * size.height)).toFloat())
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
    }
}

@Composable
fun SetupCard(onGoToSettings: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Empieza aquí", style = MaterialTheme.typography.titleLarge)
            Text("1. Crea una cuenta gratuita en alpaca.markets y, en la sección Paper Trading, genera tus claves de API (dinero ficticio).")
            Text("2. Crea una clave de API de Claude en console.anthropic.com, o usa cualquier IA compatible con OpenAI (OpenAI, OpenRouter, Groq, DeepSeek, Ollama…).")
            Text("3. Pégalas en Ajustes. Se guardan cifradas solo en este móvil.")
            Spacer(Modifier.height(4.dp))
            Button(onClick = onGoToSettings) { Text("Ir a Ajustes") }
        }
    }
}

@Composable
fun LabelValue(label: String, value: String, valueColor: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor, fontWeight = FontWeight.SemiBold)
    }
}
