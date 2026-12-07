package com.fortlink.callrouter.telecom

import android.os.Handler
import android.os.Looper
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.routing.SipBearer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap

enum class UiCallState { DIALING, RINGING, INCOMING, ACTIVE, HOLDING, ENDED }

/** Ligação como a tela enxerga, venha ela do chip ou do SIP. */
data class UiCall(
    val id: String,
    val number: String,
    val name: String?,
    val route: Route,
    val sipBearer: SipBearer?,
    val state: UiCallState,
    val incoming: Boolean,
    val connectedAt: Long? = null,
    val muted: Boolean = false,
    val speaker: Boolean = false,
    val canHold: Boolean = true,
    val endReason: String? = null,
)

/** Ações que a tela pode pedir a uma ligação. */
interface CallControl {
    fun answer()
    fun reject()
    fun hangup()
    fun setMuted(muted: Boolean)
    fun setSpeaker(on: Boolean)
    fun setHold(hold: Boolean)
    fun dtmf(c: Char)
}

/** Lista única de ligações (chip + SIP) observada pela tela de chamada e pelas notificações. */
object CallRegistry {
    private val main = Handler(Looper.getMainLooper())
    private val _calls = MutableStateFlow<List<UiCall>>(emptyList())
    val calls: StateFlow<List<UiCall>> = _calls
    private val controls = ConcurrentHashMap<String, CallControl>()

    /** Tempo que a tela mostra "Chamada encerrada" antes de sumir. */
    const val ENDED_LINGER_MS = 1500L

    @Synchronized
    fun put(call: UiCall, control: CallControl) {
        controls[call.id] = control
        _calls.value = _calls.value.filterNot { it.id == call.id } + call
    }

    @Synchronized
    fun update(id: String, transform: (UiCall) -> UiCall) {
        _calls.value = _calls.value.map { if (it.id == id) transform(it) else it }
    }

    fun ended(id: String, reason: String?) {
        update(id) { it.copy(state = UiCallState.ENDED, endReason = reason) }
        controls.remove(id)
        main.postDelayed({ remove(id) }, ENDED_LINGER_MS)
    }

    @Synchronized
    fun remove(id: String) {
        controls.remove(id)
        _calls.value = _calls.value.filterNot { it.id == id }
    }

    fun control(id: String): CallControl? = controls[id]

    fun get(id: String): UiCall? = _calls.value.firstOrNull { it.id == id }

    /** Ligação que a tela deve mostrar em destaque. */
    fun primary(list: List<UiCall> = _calls.value): UiCall? =
        list.firstOrNull { it.state == UiCallState.INCOMING }
            ?: list.firstOrNull { it.state == UiCallState.ACTIVE }
            ?: list.firstOrNull { it.state == UiCallState.DIALING || it.state == UiCallState.RINGING }
            ?: list.firstOrNull { it.state == UiCallState.HOLDING }
            ?: list.firstOrNull()

    fun hasLiveCalls(list: List<UiCall> = _calls.value): Boolean =
        list.any { it.state != UiCallState.ENDED }
}
