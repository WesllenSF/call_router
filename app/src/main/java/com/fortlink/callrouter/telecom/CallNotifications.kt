package com.fortlink.callrouter.telecom

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.fortlink.callrouter.R
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.service.RouterService
import com.fortlink.callrouter.ui.incall.InCallActivity
import com.fortlink.callrouter.util.PhoneNumbers

object CallNotifications {
    const val CH_INCOMING = "calls_incoming"
    const val CH_ONGOING = "calls_ongoing"
    const val CH_SERVICE = "sip_service"
    private const val ID_INCOMING = 2
    private const val ID_ONGOING = 3

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_INCOMING, "Chamadas recebidas", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // quem toca é o Ringer (BUG-010); som aqui tocaria só uma vez
                enableVibration(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ONGOING, "Chamada em andamento", NotificationManager.IMPORTANCE_LOW),
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, "Conexão SIP", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
            },
        )
    }

    private fun inCallIntent(context: Context, action: String? = null, callId: String? = null): PendingIntent {
        val i = Intent(context, InCallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .setAction(action ?: "open")
            .putExtra(InCallActivity.EXTRA_CALL_ID, callId)
        return PendingIntent.getActivity(
            context, (action ?: "open").hashCode(), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun actionIntent(context: Context, action: String, callId: String): PendingIntent {
        val i = Intent(context, CallActionReceiver::class.java).setAction(action)
            .putExtra(CallActionReceiver.EXTRA_CALL_ID, callId)
        return PendingIntent.getBroadcast(
            context, action.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun title(c: UiCall) = c.name ?: PhoneNumbers.formatBr(c.number).ifBlank { "Número desconhecido" }
    private fun via(c: UiCall) = if (c.route == Route.SIP) "SIP" else "chip"

    fun sync(context: Context, calls: List<UiCall>) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val incoming = calls.firstOrNull { it.state == UiCallState.INCOMING }
        if (incoming != null) {
            val n = NotificationCompat.Builder(context, CH_INCOMING)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(title(incoming))
                .setContentText("Chamada recebida pelo ${via(incoming)}")
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setOngoing(true)
                .setFullScreenIntent(inCallIntent(context), true)
                .setContentIntent(inCallIntent(context))
                .addAction(0, "Recusar", actionIntent(context, CallActionReceiver.ACTION_REJECT, incoming.id))
                .addAction(0, "Atender", inCallIntent(context, InCallActivity.ACTION_ANSWER, incoming.id))
                .build()
            nm.notify(ID_INCOMING, n)
        } else {
            nm.cancel(ID_INCOMING)
        }

        val live = calls.firstOrNull {
            it.state != UiCallState.ENDED && it.state != UiCallState.INCOMING
        }
        if (live != null) {
            val b = NotificationCompat.Builder(context, CH_ONGOING)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(title(live))
                .setContentText(
                    when (live.state) {
                        UiCallState.ACTIVE -> "Em ligação pelo ${via(live)}"
                        UiCallState.HOLDING -> "Em espera"
                        else -> "Chamando pelo ${via(live)}…"
                    },
                )
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setOngoing(true)
                .setContentIntent(inCallIntent(context))
                .addAction(0, "Desligar", actionIntent(context, CallActionReceiver.ACTION_HANGUP, live.id))
            live.connectedAt?.let { b.setWhen(it).setUsesChronometer(true).setShowWhen(true) }
            nm.notify(ID_ONGOING, b.build())
        } else {
            nm.cancel(ID_ONGOING)
        }
        RouterService.onCallsChanged(context, CallRegistry.hasLiveCalls(calls))
    }
}
