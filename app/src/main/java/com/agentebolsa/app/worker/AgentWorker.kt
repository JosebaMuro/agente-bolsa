package com.agentebolsa.app.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.agentebolsa.app.MainActivity
import com.agentebolsa.app.R
import com.agentebolsa.app.data.AgentRepository
import com.agentebolsa.core.AlpacaBroker
import com.agentebolsa.core.TradingMode
import java.util.concurrent.TimeUnit

/** Ejecuta el agente periódicamente mientras la bolsa de EE. UU. está abierta. */
class AgentWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val repo = AgentRepository.get(applicationContext)
        val store = repo.store
        if (!store.autoRun || !store.hasBrokerKeys() || !store.hasClaudeKey()) return Result.success()

        val open = runCatching {
            val (k, s) = store.alpacaKeys(store.mode)
            AlpacaBroker(k, s, store.mode).isMarketOpen()
        }.getOrDefault(false)
        if (!open) return Result.success()

        val report = runCatching { repo.runAnalysis() }.getOrElse { return Result.retry() }

        val text = buildString {
            if (report.stopLossSells.isNotEmpty()) append("Stop-loss: vendidas ${report.stopLossSells.joinToString()}. ")
            if (report.executed.isNotEmpty()) append("Ejecutadas ${report.executed.size} órdenes. ")
            if (report.pending.isNotEmpty()) append("${report.pending.size} órdenes esperan tu confirmación. ")
            if (report.halted) append("Freno diario activado. ")
            if (report.errors.isNotEmpty()) append("Hubo errores: ${report.errors.first()}")
        }.trim()
        val important = text.isNotEmpty()
        if (important || report.mode == TradingMode.REAL) {
            notify(applicationContext, "Agente de bolsa", text.ifEmpty { report.summary })
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "agente_bolsa_periodico"
        private const val CHANNEL_ID = "agente"

        fun schedule(context: Context, enabled: Boolean, intervalMinutes: Int) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<AgentWorker>(intervalMinutes.coerceAtLeast(15).toLong(), TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun notify(context: Context, title: String, text: String) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Agente de bolsa", NotificationManager.IMPORTANCE_DEFAULT))
            val intent = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(intent)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify((System.currentTimeMillis() % 100000).toInt(), n)
        }
    }
}
