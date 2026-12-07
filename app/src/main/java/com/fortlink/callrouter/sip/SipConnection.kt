package com.fortlink.callrouter.sip

import android.net.Uri
import android.provider.CallLog
import android.telecom.CallAudioState
import android.telecom.Connection
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import com.fortlink.callrouter.App
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.routing.SipBearer
import com.fortlink.callrouter.telecom.CallControl
import com.fortlink.callrouter.telecom.CallRegistry
import com.fortlink.callrouter.telecom.UiCall
import com.fortlink.callrouter.telecom.UiCallState
import java.util.UUID
import org.linphone.core.Call as LCall

/** Uma ligação SIP vista pelo sistema de telefonia do Android (self-managed). */
class SipConnection(
    val number: String,
    val incoming: Boolean,
    bearer: SipBearer?,
) : Connection(), CallControl {

    val id = "sip-" + UUID.randomUUID().toString()
    var call: LCall? = null
        private set
    private var connectedAt: Long? = null
    private val createdAt = System.currentTimeMillis()
    private var finished = false
    private var userRejected = false

    init {
        connectionProperties = PROPERTY_SELF_MANAGED
        audioModeIsVoip = true
        connectionCapabilities = CAPABILITY_MUTE or CAPABILITY_SUPPORT_HOLD or CAPABILITY_HOLD
        setAddress(Uri.fromParts("tel", number, null), TelecomManager.PRESENTATION_ALLOWED)
        val name = App.instance.contacts.lookupName(number)
        if (name != null) setCallerDisplayName(name, TelecomManager.PRESENTATION_ALLOWED)
        CallRegistry.put(
            UiCall(
                id = id, number = number, name = name, route = Route.SIP, sipBearer = bearer,
                state = if (incoming) UiCallState.INCOMING else UiCallState.DIALING, incoming = incoming,
            ),
            this,
        )
    }

    fun attach(c: LCall) {
        call = c
    }

    // ------------------------------------------------ eventos vindos do Linphone

    fun onLinphoneRinging() {
        CallRegistry.update(id) { it.copy(state = UiCallState.RINGING) }
    }

    fun onLinphoneActive() {
        if (finished) return
        setActive()
        if (connectedAt == null) connectedAt = System.currentTimeMillis()
        CallRegistry.update(id) { it.copy(state = UiCallState.ACTIVE, connectedAt = connectedAt) }
    }

    fun onLinphoneHeld() {
        if (finished) return
        setOnHold()
        CallRegistry.update(id) { it.copy(state = UiCallState.HOLDING) }
    }

    fun onLinphoneEnded(reason: String?, error: Boolean) {
        if (finished) return
        finished = true
        val cause = when {
            error -> DisconnectCause.ERROR
            userRejected -> DisconnectCause.REJECTED
            incoming && connectedAt == null -> DisconnectCause.MISSED
            else -> DisconnectCause.LOCAL
        }
        setDisconnected(DisconnectCause(cause, reason))
        destroy()
        CallRegistry.ended(id, reason)
        logCall()
    }

    private fun logCall() {
        val type = when {
            !incoming -> CallLog.Calls.OUTGOING_TYPE
            userRejected -> CallLog.Calls.REJECTED_TYPE
            connectedAt == null -> CallLog.Calls.MISSED_TYPE
            else -> CallLog.Calls.INCOMING_TYPE
        }
        val duration = connectedAt?.let { (System.currentTimeMillis() - it) / 1000 } ?: 0
        App.instance.callLog.insertSipCall(number, type, createdAt, duration)
    }

    // ------------------------------------------------ pedidos do sistema (Telecom)

    override fun onAnswer() = answer()
    override fun onAnswer(videoState: Int) = answer()
    override fun onReject() = reject()
    override fun onDisconnect() = hangup()
    override fun onAbort() = hangup()
    override fun onHold() = setHold(true)
    override fun onUnhold() = setHold(false)
    override fun onPlayDtmfTone(c: Char) = dtmf(c)

    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(state: CallAudioState) {
        CallRegistry.update(id) {
            it.copy(muted = state.isMuted, speaker = state.route == CallAudioState.ROUTE_SPEAKER)
        }
    }

    // ------------------------------------------------ pedidos da tela

    override fun answer() {
        App.instance.sip.accept(this)
    }

    override fun reject() {
        userRejected = true
        val c = call
        if (c != null) App.instance.sip.decline(this) else onLinphoneEnded("Recusada", error = false)
    }

    override fun hangup() {
        val c = call
        if (c != null && c.state != LCall.State.Released && c.state != LCall.State.End) {
            c.terminate()
        } else {
            onLinphoneEnded("Chamada encerrada", error = false)
        }
    }

    override fun setMuted(muted: Boolean) {
        call?.microphoneMuted = muted
        CallRegistry.update(id) { it.copy(muted = muted) }
    }

    override fun setSpeaker(on: Boolean) {
        setAudioRoute(if (on) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE)
        App.instance.sip.setSpeaker(call, on)
        CallRegistry.update(id) { it.copy(speaker = on) }
    }

    override fun setHold(hold: Boolean) {
        val c = call ?: return
        if (hold) c.pause() else c.resume()
        if (!hold) CallRegistry.update(id) { it.copy(state = UiCallState.ACTIVE) }
    }

    override fun dtmf(c: Char) {
        call?.sendDtmf(c)
    }
}
