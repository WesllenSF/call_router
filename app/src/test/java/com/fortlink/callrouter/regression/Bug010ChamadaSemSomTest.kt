package com.fortlink.callrouter.regression

import com.fortlink.callrouter.telecom.DndCalls
import com.fortlink.callrouter.telecom.RingPlan
import com.fortlink.callrouter.telecom.RingPolicy
import com.fortlink.callrouter.telecom.RingerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BUG-010: a chamada recebida aparecia em tela cheia, mas sem som. Ninguém tocava: a conta SIP é
 * "self-managed" e, como discador padrão, o app avisa o Android que ele mesmo toca.
 * Agora o app toca, respeitando modo silencioso, vibrar e "Não perturbe".
 */
class Bug010ChamadaSemSomTest {

    private fun plano(
        modo: RingerMode = RingerMode.NORMAL,
        dnd: DndCalls = DndCalls.OFF,
        contato: Boolean = false,
        favorito: Boolean = false,
        vibrar: Boolean = false,
        emLigacao: Boolean = false,
    ) = RingPolicy.decide(modo, dnd, contato, favorito, vibrar, emLigacao)

    @Test fun `som normal toca`() {
        assertTrue(plano().sound)
        assertEquals(RingPlan(sound = true, vibrate = true, waitingBeep = false), plano(vibrar = true))
    }

    @Test fun `modo vibrar so vibra e silencioso fica quieto`() {
        assertEquals(RingPlan(sound = false, vibrate = true, waitingBeep = false), plano(RingerMode.VIBRATE))
        assertEquals(RingPlan.QUIET, plano(RingerMode.SILENT))
    }

    @Test fun `nao perturbe segue quem pode ligar`() {
        assertEquals(RingPlan.QUIET, plano(dnd = DndCalls.NOBODY))
        assertTrue(plano(dnd = DndCalls.ANYONE).sound)
        assertFalse(plano(dnd = DndCalls.CONTACTS).sound)
        assertTrue(plano(dnd = DndCalls.CONTACTS, contato = true).sound)
        assertFalse(plano(dnd = DndCalls.STARRED, contato = true).sound)
        assertTrue(plano(dnd = DndCalls.STARRED, contato = true, favorito = true).sound)
    }

    @Test fun `em outra ligacao so bipa`() {
        assertEquals(RingPlan(sound = false, vibrate = false, waitingBeep = true), plano(emLigacao = true))
    }
}
