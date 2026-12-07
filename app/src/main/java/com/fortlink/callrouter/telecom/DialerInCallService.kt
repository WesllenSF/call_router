package com.fortlink.callrouter.telecom

import android.content.Intent
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import com.fortlink.callrouter.App
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.ui.incall.InCallActivity

/**
 * Recebe do sistema as ligações do chip quando este app é o discador padrão
 * (entrada e saída, inclusive as iniciadas por outros apps).
 */
class DialerInCallService : InCallService() {

    private val adapters = HashMap<Call, TelecomCallAdapter>()

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        val adapter = TelecomCallAdapter(this, call)
        adapters[call] = adapter
        adapter.start()
        // Ligações de saída abrem a tela direto. As recebidas aparecem pela notificação de tela cheia
        // (assim o sistema decide se mostra em tela cheia ou como aviso, conforme o uso do aparelho).
        @Suppress("DEPRECATION")
        if (call.state != Call.STATE_RINGING) {
            startActivity(
                Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    override fun onCallRemoved(call: Call) {
        adapters.remove(call)?.stop()
    }

    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        adapters.values.forEach { a ->
            CallRegistry.update(a.id) {
                it.copy(muted = audioState.isMuted, speaker = audioState.route == CallAudioState.ROUTE_SPEAKER)
            }
        }
    }

    companion object {
        @Volatile
        var instance: DialerInCallService? = null
            private set
    }
}

/** Adapta uma ligação do chip (android.telecom.Call) para a tela comum. */
class TelecomCallAdapter(private val service: InCallService, private val call: Call) : CallControl {

    val id = "tel-" + System.identityHashCode(call)
    private var ended = false

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = publish()
        override fun onDetailsChanged(call: Call, details: Call.Details) = publish()
    }

    fun start() {
        val number = call.details.handle?.schemeSpecificPart.orEmpty()
        @Suppress("DEPRECATION")
        val incoming = call.state == Call.STATE_RINGING
        CallRegistry.put(
            UiCall(
                id = id, number = number,
                name = call.details.contactDisplayName ?: App.instance.contacts.lookupName(number),
                route = Route.CHIP, sipBearer = null, state = map(), incoming = incoming,
            ),
            this,
        )
        call.registerCallback(callback)
        publish()
    }

    fun stop() {
        call.unregisterCallback(callback)
        if (!ended) {
            ended = true
            CallRegistry.ended(id, call.details.disconnectCause?.label?.toString())
        }
    }

    @Suppress("DEPRECATION")
    private fun map(): UiCallState = when (call.state) {
        Call.STATE_RINGING -> UiCallState.INCOMING
        Call.STATE_ACTIVE -> UiCallState.ACTIVE
        Call.STATE_HOLDING -> UiCallState.HOLDING
        Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING -> UiCallState.ENDED
        else -> UiCallState.DIALING
    }

    private fun publish() {
        @Suppress("DEPRECATION")
        if (call.state == Call.STATE_SELECT_PHONE_ACCOUNT) {
            // Dual chip em "perguntar sempre": usa o chip escolhido no app.
            val settings = App.instance.settings.value
            val handle = App.instance.network.phoneAccountForSub(App.instance.network.voiceSubId(settings))
            if (handle != null) call.phoneAccountSelected(handle, false)
        }
        val state = map()
        if (state == UiCallState.ENDED) {
            if (!ended) {
                ended = true
                CallRegistry.ended(id, call.details.disconnectCause?.label?.toString())
            }
            return
        }
        val connectTime = call.details.connectTimeMillis.takeIf { it > 0 }
        CallRegistry.update(id) {
            it.copy(
                state = state,
                connectedAt = connectTime ?: it.connectedAt,
                canHold = call.details.can(Call.Details.CAPABILITY_HOLD),
            )
        }
    }

    override fun answer() = call.answer(VideoProfile.STATE_AUDIO_ONLY)
    override fun reject() = call.reject(false, null)
    override fun hangup() = call.disconnect()
    override fun setMuted(muted: Boolean) = service.setMuted(muted)
    override fun setSpeaker(on: Boolean) =
        service.setAudioRoute(if (on) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE)

    override fun setHold(hold: Boolean) = if (hold) call.hold() else call.unhold()
    override fun dtmf(c: Char) {
        call.playDtmfTone(c)
        call.stopDtmfTone()
    }
}
