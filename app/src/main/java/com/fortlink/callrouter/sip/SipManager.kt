package com.fortlink.callrouter.sip

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import android.util.Log
import com.fortlink.callrouter.BuildConfig
import com.fortlink.callrouter.settings.SettingsRepository
import com.fortlink.callrouter.settings.SipAccount
import com.fortlink.callrouter.settings.SipTransport
import com.fortlink.callrouter.util.PhoneNumbers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.linphone.core.Account
import org.linphone.core.AudioDevice
import org.linphone.core.Core
import org.linphone.core.CoreListenerStub
import org.linphone.core.Factory
import org.linphone.core.GlobalState
import org.linphone.core.Reason
import org.linphone.core.RegistrationState
import org.linphone.core.TransportType
import org.linphone.core.Call as LCall

enum class SipRegState { OFF, CONNECTING, REGISTERED, FAILED, AUTH_FAILED }

data class SipStatus(val state: SipRegState = SipRegState.OFF, val message: String = "Desligado")

/**
 * Controla o Linphone. Regras de economia de bateria:
 * - o motor SIP só fica ligado enquanto há Wi-Fi (registrado, para receber chamadas) ou enquanto
 *   existe uma ligação SIP em andamento (ex.: ligação pelos dados móveis);
 * - fora disso o motor é desligado por completo.
 * Tudo aqui roda na thread principal (o Linphone exige a mesma thread que o criou).
 */
class SipManager(private val context: Context, private val settings: SettingsRepository) {

    private val tag = "SipManager"
    private val main = Handler(Looper.getMainLooper())
    private var core: Core? = null
    private var appliedAccount: SipAccount? = null
    private var appliedRegister: Boolean? = null
    private var wifiAvailable = false

    private val _status = MutableStateFlow(SipStatus())
    val status: StateFlow<SipStatus> = _status

    /** Ligações SIP aguardando o Telecom criar a Connection (entrada). */
    private val pendingIncoming = HashMap<String, LCall>()
    /** Ligação Linphone -> Connection do Telecom. Chave: Call-ID SIP. */
    private val connections = HashMap<String, SipConnection>()

    private val listener = object : CoreListenerStub() {
        override fun onAccountRegistrationStateChanged(
            core: Core, account: Account, state: RegistrationState?, message: String,
        ) {
            Log.i(tag, "Registro SIP: $state ($message) erro=${account.error}")
            _status.value = when (state) {
                RegistrationState.Ok -> {
                    retry.onRegistered()
                    SipStatus(SipRegState.REGISTERED, "Registrado")
                }
                RegistrationState.Progress, RegistrationState.Refreshing ->
                    SipStatus(SipRegState.CONNECTING, "Conectando…")
                RegistrationState.Failed -> {
                    val reason = account.error
                    if (reason == Reason.Unauthorized || reason == Reason.Forbidden) {
                        retry.onFailed(RegFailure.AUTH)
                        SipStatus(SipRegState.AUTH_FAILED, "Usuário ou senha recusados pelo PABX")
                    } else {
                        val wait = retry.onFailed(RegFailure.NETWORK)
                        SipStatus(SipRegState.FAILED, "${describeRegFailure(reason, message)} — nova tentativa em ${formatWait(wait)}")
                    }
                }
                else -> SipStatus(SipRegState.OFF, if (wifiAvailable) "Não registrado" else "Aguardando Wi-Fi")
            }
        }

        override fun onCallStateChanged(core: Core, call: LCall, state: LCall.State?, message: String) {
            onLinphoneCallState(call, state, message)
        }
    }

    private val retryRunnable = Runnable { pendingRetry?.invoke() }
    private var pendingRetry: (() -> Unit)? = null

    /** BUG-005: novas tentativas de registro depois de falha de rede. */
    private val retry = RegistrationRetry(
        schedule = { delay, action ->
            pendingRetry = action
            main.postDelayed(retryRunnable, delay)
        },
        cancelScheduled = {
            main.removeCallbacks(retryRunnable)
            pendingRetry = null
        },
        retry = {
            val c = core
            if (c != null && wifiAvailable && settings.value.sip.isComplete) {
                Log.i(tag, "Nova tentativa de registro SIP")
                c.refreshRegisters()
            }
        },
    )

    private fun describeRegFailure(reason: Reason?, message: String): String = when (reason) {
        Reason.IOError, Reason.NoResponse, Reason.ServerTimeout -> "Servidor SIP não responde"
        Reason.NotFound -> "Ramal não encontrado no PABX"
        Reason.TemporarilyUnavailable -> "PABX temporariamente indisponível"
        else -> "Falha no registro (${message.ifBlank { reason?.name ?: "sem resposta" }})"
    }

    private fun formatWait(ms: Long?): String {
        val s = (ms ?: 0) / 1000
        return if (s < 60) "${s}s" else "${s / 60} min"
    }

    // ---------------------------------------------------------------- ciclo de vida

    /** Chamado pelo RouterService quando o Wi-Fi com internet aparece ou some. */
    fun onWifiChanged(available: Boolean) {
        if (wifiAvailable == available) return
        wifiAvailable = available
        Log.i(tag, "Wi-Fi disponível: $available")
        refresh()
    }

    fun onSettingsChanged() = refresh()

    fun hasCalls(): Boolean = (core?.callsNb ?: 0) > 0 || connections.isNotEmpty()

    /** Liga/desliga o motor conforme Wi-Fi, conta configurada e ligações em andamento. */
    fun refresh() {
        val acc = settings.value.sip
        when {
            !acc.isComplete -> {
                if (!hasCalls()) shutdown()
                _status.value = SipStatus(SipRegState.OFF, if (acc.enabled) "Conta incompleta" else "SIP desativado")
            }
            wifiAvailable -> {
                val c = ensureCore()
                applyAccount(c, acc, register = true)
            }
            hasCalls() -> core?.let { applyAccount(it, acc, register = false) }
            else -> {
                shutdown()
                _status.value = SipStatus(SipRegState.OFF, "Aguardando Wi-Fi")
            }
        }
    }

    private fun ensureCore(): Core {
        core?.let {
            if (it.globalState == GlobalState.Off || it.globalState == GlobalState.Shutdown) it.start()
            return it
        }
        val factory = Factory.instance()
        factory.setDebugMode(BuildConfig.DEBUG, "CallRouterSip")
        val c = factory.createCore(null, null, context)
        c.setUserAgent("RoteadorChamadas", BuildConfig.VERSION_NAME)
        // Sem toque do Linphone: com a conta "self-managed" quem toca é o app (telecom/Ringer.kt,
        // BUG-010); deixar os dois ligados poderia tocar em dobro.
        c.isNativeRingingEnabled = false
        c.ring = null
        Log.w(tag, "Toque do Linphone: nativo=${c.isNativeRingingEnabled}, arquivo=${c.ring}")
        c.setKeepAliveEnabled(true)
        c.setMaxCalls(1) // uma ligação SIP por vez: a segunda recebe "ocupado"
        c.setIncTimeout(45)
        c.isVideoCaptureEnabled = false
        c.addListener(listener)
        c.start()
        core = c
        appliedAccount = null
        appliedRegister = null
        return c
    }

    private fun shutdown() {
        retry.stop()
        val c = core ?: return
        Log.i(tag, "Desligando motor SIP")
        c.stop()
        appliedAccount = null
        appliedRegister = null
    }

    private fun applyAccount(c: Core, acc: SipAccount, register: Boolean) {
        if (appliedAccount == acc && appliedRegister == register && c.defaultAccount != null) {
            if (register) c.refreshRegisters()
            return
        }
        // Mesma conta: só liga/desliga o registro.
        val existing = c.defaultAccount
        if (appliedAccount == acc && existing != null) {
            val p = existing.params.clone()
            p.isRegisterEnabled = register
            existing.params = p
            appliedRegister = register
            return
        }
        c.clearAccounts()
        c.clearAllAuthInfo()
        val f = Factory.instance()
        val identity = f.createAddress("sip:${acc.username}@${acc.domain}")
        val server = f.createAddress("sip:${acc.domain}:${acc.port}")
        if (identity == null || server == null) {
            _status.value = SipStatus(SipRegState.FAILED, "Servidor ou ramal inválido")
            return
        }
        if (acc.displayName.isNotBlank()) identity.setDisplayName(acc.displayName)
        server.setTransport(acc.transport.toLinphone())
        val params = c.createAccountParams()
        params.setIdentityAddress(identity)
        params.setServerAddress(server)
        params.isOutboundProxyEnabled = true // tudo passa pelo PABX (respeita porta/transporte)
        params.isRegisterEnabled = register
        params.expires = 600
        val auth = f.createAuthInfo(
            acc.username, acc.authUser.ifBlank { null }, acc.password, null, null, acc.domain, null,
        )
        c.addAuthInfo(auth)
        val account = c.createAccount(params)
        c.addAccount(account)
        c.defaultAccount = account
        appliedAccount = acc
        appliedRegister = register
        if (register) _status.value = SipStatus(SipRegState.CONNECTING, "Conectando…")
    }

    private fun SipTransport.toLinphone() = when (this) {
        SipTransport.UDP -> TransportType.Udp
        SipTransport.TCP -> TransportType.Tcp
        SipTransport.TLS -> TransportType.Tls
    }

    // ---------------------------------------------------------------- ligações

    /** Inicia a ligação SIP de saída para a [conn] já criada pelo Telecom. */
    fun startOutgoing(conn: SipConnection): Boolean {
        val s = settings.value
        val acc = s.sip
        if (!acc.isComplete) {
            conn.onLinphoneEnded("Conta SIP não configurada", error = true)
            return false
        }
        val c = ensureCore()
        applyAccount(c, acc, register = wifiAvailable)
        // Ramal do PABX vai como foi digitado: o prefixo de saída é só para números externos.
        val user = if (s.routing.isExtension(conn.number)) PhoneNumbers.clean(conn.number)
        else PhoneNumbers.toSipUser(conn.number, s.plus55Replacement, s.sipPrefix)
        val address = c.createAddress("sip:$user@${acc.domain}")
        if (address == null) {
            conn.onLinphoneEnded("Número inválido para SIP", error = true)
            return false
        }
        val params = c.createCallParams(null)
        val call = params?.let { c.inviteAddressWithParams(address, it) }
        if (call == null) {
            conn.onLinphoneEnded("O motor SIP recusou a ligação", error = true)
            refresh()
            return false
        }
        conn.attach(call)
        call.callLog.callId?.let { connections[it] = conn }
        call.userData = conn
        return true
    }

    /** Liga a ligação de entrada pendente à Connection criada pelo Telecom. */
    fun bindIncoming(callId: String, conn: SipConnection): Boolean {
        val call = pendingIncoming.remove(callId) ?: return false
        conn.attach(call)
        connections[callId] = conn
        call.userData = conn
        return true
    }

    fun declinePending(callId: String, reason: Reason = Reason.Busy) {
        pendingIncoming.remove(callId)?.decline(reason)
    }

    fun accept(conn: SipConnection) {
        conn.call?.accept()
    }

    fun decline(conn: SipConnection) {
        conn.call?.decline(Reason.Declined)
    }

    /** Alto-falante / fone do ouvido pelo próprio Linphone. */
    fun setSpeaker(call: LCall?, on: Boolean) {
        val c = core ?: return
        val wanted = if (on) AudioDevice.Type.Speaker else AudioDevice.Type.Earpiece
        val device = c.audioDevices.firstOrNull { it.type == wanted } ?: return
        if (call != null) call.outputAudioDevice = device else c.outputAudioDevice = device
    }

    private fun connectionFor(call: LCall): SipConnection? =
        (call.userData as? SipConnection) ?: call.callLog.callId?.let { connections[it] }

    private fun onLinphoneCallState(call: LCall, state: LCall.State?, message: String) {
        Log.i(tag, "Chamada SIP: $state ($message)")
        val conn = connectionFor(call)
        when (state) {
            LCall.State.IncomingReceived -> if (conn == null) announceIncoming(call)
            LCall.State.OutgoingRinging, LCall.State.OutgoingEarlyMedia -> conn?.onLinphoneRinging()
            LCall.State.Connected, LCall.State.StreamsRunning -> conn?.onLinphoneActive()
            LCall.State.Paused -> conn?.onLinphoneHeld()
            LCall.State.Error -> conn?.onLinphoneEnded(describe(call, message), error = true)
            LCall.State.End -> conn?.onLinphoneEnded(describe(call, message), error = false)
            LCall.State.Released -> {
                call.callLog.callId?.let {
                    connections.remove(it)
                    pendingIncoming.remove(it)
                }
                conn?.onLinphoneEnded(null, error = false)
                // Sem Wi-Fi e sem ligação: desliga o motor de novo (economia de bateria).
                main.post { refresh() }
            }
            else -> Unit
        }
    }

    private fun describe(call: LCall, message: String): String {
        val info = call.errorInfo
        return when (call.reason) {
            Reason.Busy -> "Ocupado"
            Reason.Declined -> "Recusada"
            Reason.NotFound -> "Número não encontrado no PABX"
            Reason.Unauthorized, Reason.Forbidden -> "Ligação não autorizada pelo PABX"
            Reason.NotAnswered -> "Não atendida"
            Reason.IOError -> "Sem conexão com o servidor SIP"
            Reason.None, null -> "Chamada encerrada"
            else -> info?.phrase?.takeIf { it.isNotBlank() } ?: message.ifBlank { "Chamada encerrada" }
        }
    }

    /** Avisa o sistema de telefonia sobre uma ligação SIP recebida. */
    private fun announceIncoming(call: LCall) {
        val callId = call.callLog.callId ?: return
        val number = call.remoteAddress.username ?: call.remoteAddressAsString ?: "Desconhecido"
        pendingIncoming[callId] = call
        val extras = Bundle().apply {
            putString(SipConnectionService.EXTRA_SIP_CALL_ID, callId)
            putString(SipConnectionService.EXTRA_NUMBER, number)
            putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, Uri.fromParts("tel", number, null))
        }
        try {
            context.getSystemService(TelecomManager::class.java)
                .addNewIncomingCall(SipPhoneAccount.handle(context), extras)
        } catch (e: Exception) {
            Log.e(tag, "Telecom recusou a chamada SIP recebida", e)
            declinePending(callId)
        }
    }
}
