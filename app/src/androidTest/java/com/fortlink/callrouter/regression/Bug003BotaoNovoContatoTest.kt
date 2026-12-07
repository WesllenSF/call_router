package com.fortlink.callrouter.regression

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fortlink.callrouter.data.Contact
import com.fortlink.callrouter.data.ContactSearchIndex
import com.fortlink.callrouter.data.PhoneEntry
import com.fortlink.callrouter.ui.contacts.ContactsListContent
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * BUG-003: o botão flutuante "+" (novo contato) ficava em cima do botão de ligar dos últimos
 * contatos da lista, mesmo rolando até o fim.
 */
@RunWith(AndroidJUnit4::class)
class Bug003BotaoNovoContatoTest {
    @get:Rule val rule = createComposeRule()

    @Test fun ultimoBotaoDeLigarNaoFicaEmbaixoDoBotaoMais() {
        val lista = (1..30).map {
            Contact(it.toLong(), "k$it", "Contato %02d".format(it), null, false, listOf(PhoneEntry("1199990000", "Celular")))
        }
        rule.setContent {
            Box(Modifier.width(360.dp).height(600.dp)) {
                ContactsListContent(ContactSearchIndex(lista), onOpen = {}, onNew = {}, onCall = { _, _ -> })
            }
        }
        val ultimo = "Ligar para Contato 30"
        rule.onNode(hasScrollAction()).performScrollToNode(hasContentDescription(ultimo))
        rule.waitForIdle()
        val ligar = rule.onNodeWithContentDescription(ultimo).getBoundsInRoot()
        val mais = rule.onNodeWithContentDescription("Novo contato").getBoundsInRoot()
        val sobrepoe = ligar.left < mais.right && mais.left < ligar.right &&
            ligar.top < mais.bottom && mais.top < ligar.bottom
        assertTrue("Botão de ligar do último contato está embaixo do botão +", !sobrepoe)
    }
}
