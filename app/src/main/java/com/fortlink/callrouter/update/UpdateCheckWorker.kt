package com.fortlink.callrouter.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fortlink.callrouter.App
import com.fortlink.callrouter.R
import com.fortlink.callrouter.ui.MainActivity
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Verificação diária de versão nova no GitHub (uma requisição HEAD, só com internet). O Android
 * agrupa a execução com outras tarefas, então o gasto de bateria é desprezível.
 */
class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val updater = App.instance.updater
        return try {
            updater.checkLatest()
            val version = updater.available.value
            if (version != null && updater.shouldNotify()) {
                UpdateNotifications.show(applicationContext, version)
                updater.markNotified(version)
            }
            Result.success()
        } catch (e: IOException) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK = "verificar-atualizacao"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

object UpdateNotifications {
    const val CHANNEL = "app_updates"
    private const val ID = 10

    /** Ação do toque na notificação e do botão "Atualizar agora": abre Ajustes e já baixa. */
    const val ACTION_UPDATE_NOW = "com.fortlink.callrouter.UPDATE_NOW"

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Atualizações do app", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avisa quando sai uma versão nova do Roteador de Chamadas"
            },
        )
    }

    fun show(context: Context, version: String) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).setAction(ACTION_UPDATE_NOW)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Nova versão $version disponível")
            .setContentText("Toque para atualizar o Roteador de Chamadas.")
            .setContentIntent(open)
            .addAction(0, "Atualizar agora", open)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(ID, n)
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID)
    }
}
