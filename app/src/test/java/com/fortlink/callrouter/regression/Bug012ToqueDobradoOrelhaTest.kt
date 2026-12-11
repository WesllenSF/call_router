package com.fortlink.callrouter.regression

import com.fortlink.callrouter.sip.LinphoneRinging
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.linphone.core.Core
import java.lang.reflect.Proxy

/**
 * BUG-012: chamada SIP recebida com o app fora da tela tocava no alto-falante e também no de
 * orelha (toque do próprio Linphone, que `ring = null` não desligava); o aparelho priorizava o de
 * orelha e o toque ficava baixo. O Linphone precisa ficar totalmente mudo.
 */
class Bug012ToqueDobradoOrelhaTest {

    private val chamadas = mutableListOf<Pair<String, List<Any?>>>()
    private var toqueDesligado = false

    private val core: Core = Proxy.newProxyInstance(
        Core::class.java.classLoader, arrayOf(Core::class.java),
    ) { _, m, args ->
        val a = args?.toList().orEmpty()
        chamadas += m.name to a
        if (m.name == "disableCallRinging") toqueDesligado = a[0] as Boolean
        when {
            m.name == "callRingingDisabled" -> toqueDesligado
            m.returnType == java.lang.Boolean.TYPE -> false
            m.returnType == Integer.TYPE -> 0
            else -> null
        }
    } as Core

    private fun chamou(nome: String, vararg args: Any?) = chamadas.any { it.first == nome && it.second == args.toList() }

    @Test fun `ao criar o motor o toque do Linphone fica desligado de verdade`() {
        LinphoneRinging.silence(core)
        assertTrue(chamou("disableCallRinging", true))
        assertTrue(chamou("setNativeRingingEnabled", false))
        assertTrue(chamou("setRingDuringIncomingEarlyMedia", false))
        // ring = null não desliga nada (volta ao toque padrão): não pode ser a solução
        assertFalse(chamadas.any { it.first == "setRing" })
    }

    @Test fun `a cada chamada recebida garante silencio e para qualquer toque`() {
        LinphoneRinging.onIncoming(core)
        assertTrue(chamou("disableCallRinging", true))
        assertTrue(chamou("stopRinging"))
    }
}
