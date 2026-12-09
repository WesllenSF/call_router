package com.fortlink.callrouter

import com.fortlink.callrouter.update.UpdatePrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePromptTest {

    @Test fun `sem versao nova nao ha pop-up nem notificacao`() {
        assertNull(UpdatePrompt.newerVersion("0.2.2", "v0.2.2"))
        assertNull(UpdatePrompt.newerVersion("0.2.2", "v0.2.1"))
        assertNull(UpdatePrompt.newerVersion("0.2.2", null))
        assertNull(UpdatePrompt.newerVersion("0.2.2", "lixo"))
        assertFalse(UpdatePrompt.shouldShowPopup("0.2.2", "v0.2.2", null))
        assertFalse(UpdatePrompt.shouldNotify("0.2.2", null, null))
    }

    @Test fun `versao nova aparece normalizada`() {
        assertEquals("0.3.0", UpdatePrompt.newerVersion("0.2.2", "v0.3.0"))
        assertTrue(UpdatePrompt.shouldShowPopup("0.2.2", "v0.3.0", null))
    }

    @Test fun `nao mostrar novamente vale so para aquela versao`() {
        assertFalse(UpdatePrompt.shouldShowPopup("0.2.2", "v0.3.0", "0.3.0"))
        assertFalse(UpdatePrompt.shouldShowPopup("0.2.2", "0.3.0", "v0.3.0"))
        // saiu outra versão: o pop-up volta
        assertTrue(UpdatePrompt.shouldShowPopup("0.2.2", "v0.3.1", "0.3.0"))
    }

    @Test fun `notifica uma vez por versao`() {
        assertTrue(UpdatePrompt.shouldNotify("0.2.2", "v0.3.0", null))
        assertFalse(UpdatePrompt.shouldNotify("0.2.2", "v0.3.0", "0.3.0"))
        assertTrue(UpdatePrompt.shouldNotify("0.2.2", "v0.3.1", "0.3.0"))
    }
}
