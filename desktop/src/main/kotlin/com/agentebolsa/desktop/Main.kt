package com.agentebolsa.desktop

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import com.agentebolsa.app.ui.AgentScreen
import com.agentebolsa.app.ui.AppTheme
import com.agentebolsa.app.ui.AskScreen
import com.agentebolsa.app.ui.MainViewModel
import com.agentebolsa.app.ui.PortfolioScreen
import com.agentebolsa.app.ui.SettingsScreen
import java.awt.SystemTray

private data class Tab(val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("Cartera", Icons.Filled.Home),
    Tab("Agente", Icons.Filled.PlayArrow),
    Tab("Preguntar", Icons.Filled.Face),
    Tab("Ajustes", Icons.Filled.Settings),
)

fun main() = application {
    val vm = remember { MainViewModel() }
    val settings by vm.settings.collectAsState()
    var visible by remember { mutableStateOf(true) }
    val trayState = rememberTrayState()
    val icon = painterResource("icon.png")
    // Con el agente automático activo, cerrar la ventana la deja en la bandeja del sistema
    // para que siga analizando. Si el escritorio no tiene bandeja, cerrar sale de la app.
    val hasTray = remember { runCatching { SystemTray.isSupported() }.getOrDefault(false) }

    if (hasTray) {
        Tray(
            icon = icon,
            state = trayState,
            tooltip = "Agente Bolsa",
            onAction = { visible = true },
            menu = {
                Item("Abrir Agente Bolsa", onClick = { visible = true })
                Item("Analizar ahora", onClick = { vm.analyze() })
                Separator()
                Item("Salir", onClick = ::exitApplication)
            },
        )
    }

    LaunchedEffect(Unit) {
        vm.notifications.collect { text ->
            if (hasTray) trayState.sendNotification(Notification("Agente de bolsa", text, Notification.Type.Info))
        }
    }

    Window(
        onCloseRequest = { if (hasTray && settings.autoRun) visible = false else exitApplication() },
        visible = visible,
        title = "Agente Bolsa",
        icon = icon,
        state = rememberWindowState(size = DpSize(1100.dp, 780.dp), position = WindowPosition(Alignment.Center)),
    ) {
        window.minimumSize = java.awt.Dimension(640, 520)
        AppTheme { App(vm) }
    }
}

@Composable
private fun App(vm: MainViewModel) {
    val state by vm.state.collectAsState()
    val settings by vm.settings.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Row(Modifier.fillMaxSize()) {
            NavigationRail(Modifier.fillMaxHeight()) {
                tabs.forEachIndexed { i, t ->
                    NavigationRailItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                    )
                }
            }
            VerticalDivider()
            // Ancho máximo cómodo de lectura en pantallas grandes.
            val mod = Modifier.widthIn(max = 900.dp)
            when (tab) {
                0 -> PortfolioScreen(state, settings, vm, onGoToSettings = { tab = 3 }, modifier = mod)
                1 -> AgentScreen(state, settings, vm, onGoToSettings = { tab = 3 }, modifier = mod)
                2 -> AskScreen(state, vm, modifier = mod)
                else -> SettingsScreen(state, settings, vm, modifier = mod)
            }
        }
    }
}
