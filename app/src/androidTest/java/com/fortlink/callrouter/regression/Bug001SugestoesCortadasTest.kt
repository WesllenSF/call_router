package com.fortlink.callrouter.regression

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fortlink.callrouter.data.Contact
import com.fortlink.callrouter.data.PhoneEntry
import com.fortlink.callrouter.ui.dialer.SuggestionList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * BUG-001: no teclado, com pouco espaço, as sugestões de contato ficavam cortadas pela metade
 * e não dava para rolar até elas.
 */
@RunWith(AndroidJUnit4::class)
class Bug001SugestoesCortadasTest {
    @get:Rule val rule = createComposeRule()

    private fun contato(i: Int) = Contact(i.toLong(), "k$i", "Contato $i", null, false, listOf(PhoneEntry("1199990000$i", "Celular")))

    @Test fun todasAsSugestoesPodemSerAlcancadas() {
        val lista = (1..4).map(::contato)
        rule.setContent {
            Box(Modifier.fillMaxWidth().height(110.dp)) {
                SuggestionList(lista, onPick = {}, onOpen = {}, modifier = Modifier.fillMaxWidth().height(110.dp))
            }
        }
        lista.forEach { c ->
            rule.onNode(hasScrollAction()).performScrollToNode(hasText(c.name))
            rule.onNodeWithText(c.name).assertIsDisplayed()
        }
    }
}
