package com.agentebolsa.app.data

import com.agentebolsa.core.AiProvider
import com.agentebolsa.core.ClaudeAnalyst
import com.agentebolsa.core.CycleReport
import com.agentebolsa.core.OpenAiCompatibleAnalyst
import com.agentebolsa.core.OrderRequest
import com.agentebolsa.core.RiskSettings
import com.agentebolsa.core.TradingMode
import com.github.javakeyring.Keyring
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

@Serializable
data class PendingOrder(val order: OrderRequest, val createdAtMillis: Long, val mode: TradingMode)

/**
 * Carpeta de datos del usuario: %APPDATA%\AgenteBolsa en Windows, ~/.config/agente-bolsa en Linux.
 * En la versión portable (zip) hay una carpeta «datos» junto al programa y todo se guarda ahí.
 */
object AppDirs {
    /** Carpeta «datos» junto al ejecutable, si existe (modo portable). */
    val portableDir: File? by lazy {
        System.getProperty("jpackage.app-path")?.let { File(it).absoluteFile.parentFile }
            ?.let { File(it, "datos") }
            ?.takeIf { it.isDirectory }
    }

    val config: File by lazy {
        val os = System.getProperty("os.name").lowercase()
        val dir = portableDir ?: when {
            os.contains("win") -> File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "AgenteBolsa")
            os.contains("mac") -> File(System.getProperty("user.home"), "Library/Application Support/AgenteBolsa")
            else -> File(System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: "${System.getProperty("user.home")}/.config", "agente-bolsa")
        }
        dir.mkdirs()
        restrict(dir, directory = true)
        dir
    }

    /** Deja el archivo legible solo por el usuario (en Linux; en Windows ya es privado por estar en su perfil). */
    fun restrict(f: File, directory: Boolean = false) {
        runCatching {
            Files.setPosixFilePermissions(f.toPath(), PosixFilePermissions.fromString(if (directory) "rwx------" else "rw-------"))
        }
    }
}

/** Mapa clave-valor guardado como JSON en un archivo. */
private class JsonFile(private val file: File) {
    private val json = Json { prettyPrint = true }
    private val values: MutableMap<String, String> =
        runCatching { json.decodeFromString<Map<String, String>>(file.readText()).toMutableMap() }.getOrElse { mutableMapOf() }

    @Synchronized fun get(key: String): String? = values[key]

    @Synchronized fun put(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(values.toMap()))
        AppDirs.restrict(tmp)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}

/**
 * Guarda las claves de API en el almacén de claves del sistema (Administrador de credenciales
 * de Windows o el llavero de GNOME/KDE en Linux). Si el sistema no tiene llavero, las guarda
 * en un archivo que solo puede leer tu usuario.
 */
private class SecretVault {
    private val fallback by lazy { JsonFile(File(AppDirs.config, "claves.json")) }
    // En modo portable las claves viajan con la carpeta, así que no se usa el llavero del sistema.
    private val keyring: Keyring? = if (AppDirs.portableDir != null) null else runCatching {
        Keyring.create().also { k ->
            // Comprobamos que funciona de verdad (en Linux puede no haber llavero activo).
            k.setPassword(SERVICE, "_prueba", "ok")
            check(k.getPassword(SERVICE, "_prueba") == "ok")
            k.deletePassword(SERVICE, "_prueba")
        }
    }.getOrNull()
    private val cache = mutableMapOf<String, String>()

    val usesSystemKeyring: Boolean get() = keyring != null

    @Synchronized fun get(key: String): String = cache.getOrPut(key) {
        keyring?.let { runCatching { it.getPassword(SERVICE, key) }.getOrNull() } ?: fallback.get(key).orEmpty()
    }

    @Synchronized fun set(key: String, value: String) {
        cache[key] = value
        val k = keyring
        if (k != null) {
            val ok = runCatching { if (value.isEmpty()) runCatching { k.deletePassword(SERVICE, key) } else k.setPassword(SERVICE, key, value) }.isSuccess
            if (ok) return
        }
        fallback.put(key, value.ifEmpty { null })
    }

    companion object { const val SERVICE = "AgenteBolsa" }
}

/**
 * Almacenamiento local del escritorio, con la misma interfaz que el de Android.
 * Los ajustes van en ajustes.json y las claves en el almacén de claves del sistema.
 */
class Store {
    private val prefs = JsonFile(File(AppDirs.config, "ajustes.json"))
    private val secure = SecretVault()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val keysInSystemKeyring: Boolean get() = secure.usesSystemKeyring

    // --- Claves (cifradas por el sistema) ---
    var alpacaPaperKey by SecureString("alpaca_paper_key")
    var alpacaPaperSecret by SecureString("alpaca_paper_secret")
    var alpacaLiveKey by SecureString("alpaca_live_key")
    var alpacaLiveSecret by SecureString("alpaca_live_secret")
    var claudeKey by SecureString("claude_key")
    var openAiKey by SecureString("openai_key")

    fun alpacaKeys(mode: TradingMode): Pair<String, String> = when (mode) {
        TradingMode.SIMULADO -> alpacaPaperKey to alpacaPaperSecret
        TradingMode.REAL -> alpacaLiveKey to alpacaLiveSecret
    }

    fun hasBrokerKeys(mode: TradingMode = this.mode): Boolean =
        alpacaKeys(mode).let { it.first.isNotBlank() && it.second.isNotBlank() }

    fun hasClaudeKey(): Boolean = claudeKey.isNotBlank()
    fun hasOpenAiKey(): Boolean = openAiKey.isNotBlank()

    /** true si la IA elegida tiene lo necesario para funcionar. */
    fun hasAiConfig(): Boolean = when (aiProvider) {
        AiProvider.CLAUDE -> hasClaudeKey()
        // La clave es opcional para servidores locales (Ollama, LM Studio).
        AiProvider.OPENAI_COMPATIBLE -> openAiBaseUrl.isNotBlank() && openAiModel.isNotBlank()
    }

    // --- Ajustes ---
    var mode: TradingMode
        get() = runCatching { TradingMode.valueOf(prefs.get("mode") ?: "") }.getOrDefault(TradingMode.SIMULADO)
        set(v) = prefs.put("mode", v.name)

    var autoExecute: Boolean
        get() = prefs.get("auto_execute")?.toBoolean() ?: true
        set(v) = prefs.put("auto_execute", v.toString())

    var autoRun: Boolean
        get() = prefs.get("auto_run")?.toBoolean() ?: false
        set(v) = prefs.put("auto_run", v.toString())

    var intervalMinutes: Int
        get() = prefs.get("interval_minutes")?.toIntOrNull() ?: 60
        set(v) = prefs.put("interval_minutes", v.toString())

    var model: String
        get() = prefs.get("model") ?: ClaudeAnalyst.DEFAULT_MODEL
        set(v) = prefs.put("model", v)

    var aiProvider: AiProvider
        get() = runCatching { AiProvider.valueOf(prefs.get("ai_provider") ?: "") }.getOrDefault(AiProvider.CLAUDE)
        set(v) = prefs.put("ai_provider", v.name)

    var openAiBaseUrl: String
        get() = prefs.get("openai_base_url") ?: OpenAiCompatibleAnalyst.DEFAULT_BASE_URL
        set(v) = prefs.put("openai_base_url", v.trim())

    var openAiModel: String
        get() = prefs.get("openai_model") ?: "gpt-4o"
        set(v) = prefs.put("openai_model", v.trim())

    var useNews: Boolean
        get() = prefs.get("use_news")?.toBoolean() ?: true
        set(v) = prefs.put("use_news", v.toString())

    var watchlist: List<String>
        get() = (prefs.get("watchlist") ?: DEFAULT_WATCHLIST)
            .split(',', ' ', ';', '\n').map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        set(v) = prefs.put("watchlist", v.joinToString(", "))

    var risk: RiskSettings
        get() = prefs.get("risk")?.let { runCatching { json.decodeFromString<RiskSettings>(it) }.getOrNull() } ?: RiskSettings()
        set(v) = prefs.put("risk", json.encodeToString(v))

    // --- Historial y órdenes pendientes ---
    var history: List<CycleReport>
        get() = prefs.get("history")?.let { runCatching { json.decodeFromString<List<CycleReport>>(it) }.getOrNull() } ?: emptyList()
        private set(v) = prefs.put("history", json.encodeToString(v.take(MAX_HISTORY)))

    fun addReport(report: CycleReport) {
        history = listOf(report) + history
    }

    var pending: List<PendingOrder>
        get() {
            val all = prefs.get("pending")?.let { runCatching { json.decodeFromString<List<PendingOrder>>(it) }.getOrNull() } ?: emptyList()
            // Las órdenes pendientes caducan: el precio cambia y la idea deja de ser válida.
            val now = System.currentTimeMillis()
            return all.filter { now - it.createdAtMillis < PENDING_TTL_MS }
        }
        set(v) = prefs.put("pending", json.encodeToString(v))

    private inner class SecureString(private val key: String) {
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): String = secure.get(key)
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: String) = secure.set(key, value.trim())
    }

    companion object {
        const val DEFAULT_WATCHLIST = "SPY, QQQ, AAPL, MSFT, GOOGL, AMZN, JNJ, PG, KO, JPM, XOM, UNH"
        const val MAX_HISTORY = 40
        const val PENDING_TTL_MS = 2 * 60 * 60 * 1000L
    }
}
