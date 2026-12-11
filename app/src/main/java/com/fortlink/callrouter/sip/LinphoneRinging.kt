package com.fortlink.callrouter.sip

import org.linphone.core.Core

/**
 * O Linphone nunca toca: quem toca é o app (telecom/Ringer.kt), pelo alto-falante.
 *
 * BUG-012: com o app fora da tela, a chamada SIP recebida tocava no alto-falante E no de orelha.
 * O `ring = null` usado antes não desligava o toque do Linphone (ele volta ao toque padrão), que
 * sai pelo áudio de chamada — o de orelha — e ainda faz o aparelho priorizar esse falante, deixando
 * o toque do app baixo. `disableCallRinging(true)` desliga o toque dele de verdade.
 */
object LinphoneRinging {

    /** Ao criar o motor SIP. Não mexe em [Core.setRing]: com null o Linphone volta ao padrão. */
    fun silence(core: Core) {
        core.disableCallRinging(true)
        core.isNativeRingingEnabled = false
        core.ringDuringIncomingEarlyMedia = false
    }

    /** A cada chamada recebida: garante que nada do Linphone esteja tocando. */
    fun onIncoming(core: Core) {
        if (!core.callRingingDisabled()) silence(core)
        core.stopRinging()
    }
}
