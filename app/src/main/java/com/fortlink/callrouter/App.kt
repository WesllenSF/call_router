package com.fortlink.callrouter

import android.app.Application
import com.fortlink.callrouter.data.CallLogRepository
import com.fortlink.callrouter.data.ContactsRepository
import com.fortlink.callrouter.monitor.NetworkMonitor
import com.fortlink.callrouter.routing.NetworkSnapshot
import com.fortlink.callrouter.routing.RouteDecision
import com.fortlink.callrouter.settings.SettingsRepository
import com.fortlink.callrouter.sip.SipManager
import com.fortlink.callrouter.sip.SipPhoneAccount
import com.fortlink.callrouter.telecom.CallNotifications
import com.fortlink.callrouter.telecom.CallRegistry
import com.fortlink.callrouter.telecom.Ringer
import com.fortlink.callrouter.update.UpdateCheckWorker
import com.fortlink.callrouter.update.UpdateNotifications
import com.fortlink.callrouter.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class App : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var settings: SettingsRepository
        private set
    lateinit var network: NetworkMonitor
        private set
    lateinit var sip: SipManager
        private set
    lateinit var contacts: ContactsRepository
        private set
    lateinit var callLog: CallLogRepository
        private set
    lateinit var updater: Updater
        private set

    /** Última leitura das redes (atualizada pela tela enquanto visível e antes de cada ligação). */
    val snapshot = MutableStateFlow(NetworkSnapshot())
    val lastDecision = MutableStateFlow<RouteDecision?>(null)

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = SettingsRepository(this)
        network = NetworkMonitor(this)
        contacts = ContactsRepository(this)
        callLog = CallLogRepository(this)
        sip = SipManager(this, settings)
        updater = Updater(this)
        scope.launch { updater.restore() }
        UpdateNotifications.createChannel(this)
        UpdateCheckWorker.schedule(this)
        CallNotifications.createChannels(this)
        SipPhoneAccount.register(this)

        // Notificações de chamada acompanham o estado das ligações.
        scope.launch {
            CallRegistry.calls.collect {
                CallNotifications.sync(this@App, it)
                Ringer.sync(this@App, it)
            }
        }
    }

    fun refreshSnapshot(): NetworkSnapshot {
        val s = network.snapshot(settings.value, sip.status.value)
        snapshot.value = s
        return s
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
