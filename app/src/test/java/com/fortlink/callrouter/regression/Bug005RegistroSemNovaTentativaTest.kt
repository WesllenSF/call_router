package com.fortlink.callrouter.regression

import com.fortlink.callrouter.sip.RegFailure
import com.fortlink.callrouter.sip.RegistrationRetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BUG-005: quando o PABX não respondia (io error), o registro SIP falhava uma vez e o app nunca
 * mais tentava — só ao trocar de Wi-Fi. Chamadas SIP deixavam de chegar até lá.
 */
class Bug005RegistroSemNovaTentativaTest {

    private val agendados = mutableListOf<Pair<Long, () -> Unit>>()
    private var cancelamentos = 0
    private var tentativas = 0
    private val retry = RegistrationRetry(
        schedule = { d, a -> agendados += d to a },
        cancelScheduled = { cancelamentos++; agendados.clear() },
        retry = { tentativas++ },
    )

    @Test fun `falha de rede agenda nova tentativa`() {
        val espera = retry.onFailed(RegFailure.NETWORK)
        assertEquals(30_000L, espera)
        assertEquals(1, agendados.size)
        agendados.single().second.invoke()
        assertEquals(1, tentativas)
    }

    @Test fun `esperas crescem e param em 5 minutos`() {
        val esperas = (1..7).map { retry.onFailed(RegFailure.NETWORK) }
        assertEquals(listOf(30_000L, 60_000L, 120_000L, 240_000L, 300_000L, 300_000L, 300_000L), esperas)
        assertEquals("só uma tentativa agendada por vez", 1, agendados.size)
    }

    @Test fun `registro ok zera a contagem e cancela`() {
        retry.onFailed(RegFailure.NETWORK)
        retry.onFailed(RegFailure.NETWORK)
        retry.onRegistered()
        assertTrue(agendados.isEmpty())
        assertEquals(30_000L, retry.onFailed(RegFailure.NETWORK))
    }

    @Test fun `senha recusada nao fica repetindo`() {
        assertNull(retry.onFailed(RegFailure.AUTH))
        assertTrue(agendados.isEmpty())
    }
}
