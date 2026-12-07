package com.fortlink.callrouter.regression

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fortlink.callrouter.ui.settings.SwitchRow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** BUG-004: em Ajustes, o texto explicativo encostava na chave liga/desliga. */
@RunWith(AndroidJUnit4::class)
class Bug004TextoEncostaNaChaveTest {
    @get:Rule val rule = createComposeRule()

    @Test fun textoTemFolgaAntesDaChave() {
        val texto = "Sem Wi-Fi e com o chip ruim, liga pelo SIP usando a internet do chip."
        rule.setContent {
            Box(Modifier.width(320.dp)) { SwitchRow("Título", texto, checked = false, onChange = {}) }
        }
        val t = rule.onNodeWithText(texto).getBoundsInRoot()
        val chave = rule.onNode(isToggleable()).getBoundsInRoot()
        assertTrue("Folga entre texto e chave: ${chave.left - t.right}", chave.left - t.right >= 8.dp)
    }
}
