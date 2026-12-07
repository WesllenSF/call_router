package com.fortlink.callrouter.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.fortlink.callrouter.App
import com.fortlink.callrouter.R
import com.fortlink.callrouter.sip.SipRegState
import com.fortlink.callrouter.telecom.CallNotifications
import com.fortlink.callrouter.telecom.CallRegistry
import com.fortlink.callrouter.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Serviço leve em primeiro plano. Não faz nenhuma consulta periódica: só recebe do sistema o aviso
 * de "Wi-Fi conectou / caiu" e liga ou desliga o motor SIP. Também segura o processo vivo durante
 * ligações SIP (necessário para o microfone com a tela desligada).
 */
class RouterService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val wifiNetworks = HashSet<Network>()
    private var inCall = false

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            main.post {
                wifiNetworks.add(network)
                App.instance.sip.onWifiChanged(true)
            }
        }

        override fun onLost(network: Network) {
            main.post {
                wifiNetworks.remove(network)
                App.instance.sip.onWifiChanged(wifiNetworks.isNotEmpty())
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = this
        goForeground()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        getSystemService(ConnectivityManager::class.java).registerNetworkCallback(request, wifiCallback)
        scope.launch { App.instance.sip.status.collect { refreshNotification() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        inCall = CallRegistry.hasLiveCalls()
        goForeground()
        if (!shouldRun() && !inCall) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        running = null
        scope.cancel()
        runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(wifiCallback) }
        wifiNetworks.clear()
        App.instance.sip.onWifiChanged(false)
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val st = App.instance.sip.status.value
        val text = when {
            inCall -> "Ligação em andamento"
            st.state == SipRegState.REGISTERED -> "SIP registrado no Wi-Fi: recebendo chamadas"
            wifiNetworks.isEmpty() -> "Sem Wi-Fi: SIP desligado para economizar bateria"
            else -> "SIP: ${st.message}"
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CallNotifications.CH_SERVICE)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Roteador de Chamadas")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    private fun goForeground() {
        val n = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val type = if (inCall) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                }
                startForeground(NOTIF_ID, n, type)
            } else {
                startForeground(NOTIF_ID, n)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Não foi possível entrar em primeiro plano", e)
        }
    }

    private fun refreshNotification() {
        getSystemService(android.app.NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
    }

    companion object {
        private const val TAG = "RouterService"
        private const val NOTIF_ID = 1

        @Volatile
        private var running: RouterService? = null

        fun shouldRun(): Boolean = App.instance.settings.value.sip.isComplete

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, RouterService::class.java))
            } catch (e: Exception) {
                // Android 12+ pode bloquear o início vindo de segundo plano; tentamos de novo ao abrir o app.
                Log.w(TAG, "Início do serviço bloqueado: ${e.message}")
            }
        }

        fun stop(context: Context) {
            if (CallRegistry.hasLiveCalls()) return
            context.stopService(Intent(context, RouterService::class.java))
        }

        fun onCallsChanged(context: Context, live: Boolean) {
            val s = running ?: return
            if (s.inCall == live) return
            s.inCall = live
            s.goForeground()
            if (!live && !shouldRun()) s.stopSelf()
        }
    }
}
