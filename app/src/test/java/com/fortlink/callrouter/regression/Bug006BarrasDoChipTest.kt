package com.fortlink.callrouter.regression

import com.fortlink.callrouter.routing.NetworkSnapshot
import com.fortlink.callrouter.routing.Quality
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * BUG-006: o cartão "Chip" no teclado mostrava uma barra a mais que o sinal real
 * (2 de 4 aparecia como "3/4"), contradizendo o motivo da rota ("Sinal do chip bom (2/4)").
 */
class Bug006BarrasDoChipTest {

    @Test fun `barras exibidas sao as mesmas do sistema`() {
        for (level in 0..4) {
            val q = Quality.chip(NetworkSnapshot(cellInService = true, cellLevel = level))
            assertEquals("nível $level (qualidade $q)", level, Quality.bars(q))
        }
    }

    @Test fun `limites da conversao`() {
        assertEquals(0, Quality.bars(0))
        assertEquals(1, Quality.bars(1))
        assertEquals(1, Quality.bars(25))
        assertEquals(2, Quality.bars(26))
        assertEquals(3, Quality.bars(75))
        assertEquals(4, Quality.bars(76))
        assertEquals(4, Quality.bars(100))
    }
}
