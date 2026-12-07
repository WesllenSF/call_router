package com.fortlink.callrouter.regression

import com.fortlink.callrouter.data.Contact
import com.fortlink.callrouter.data.ContactSearchIndex
import com.fortlink.callrouter.data.PhoneEntry
import com.fortlink.callrouter.util.PhoneNumbers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * BUG-008: ao digitar no teclado (e ao buscar na agenda) havia atraso a cada dígito, porque cada
 * tecla refazia acentos/expressão regular/T9 de TODOS os contatos na thread da tela.
 * O índice precisa dar o mesmo resultado da regra antiga e ser bem mais rápido por tecla.
 */
class Bug008BuscaLentaTest {

    private val nomes = listOf("José", "Maria", "Ana", "João", "Antônio", "Carlos", "(Apelido)", "Luíza", "Pedro", "Sebastião")
    private val sobrenomes = listOf("Silva", "Souza", "Oliveira", "Pereira", "Lima", "Gonçalves", "Rodrigues", "Almeida")

    private fun agenda(n: Int): List<Contact> {
        val r = Random(42)
        return (1..n).map { i ->
            val nome = "${nomes[r.nextInt(nomes.size)]} ${sobrenomes[r.nextInt(sobrenomes.size)]} ${sobrenomes[r.nextInt(sobrenomes.size)]}"
            val tel = "+55 11 9${r.nextInt(1000, 9999)}-${r.nextInt(1000, 9999)}"
            Contact(i.toLong(), "k$i", nome, null, false, listOf(PhoneEntry(tel, "Celular")))
        }
    }

    /** Regra antiga, exatamente como era feita a cada tecla. */
    private fun antigo(contacts: List<Contact>, digits: String) = if (digits.length < 2) emptyList() else contacts.filter { c ->
        PhoneNumbers.matchesT9(c.name, digits) || c.phones.any { it.number.filter(Char::isDigit).contains(digits) }
    }.take(8)

    private val digitacao = listOf("5", "56", "567", "5673", "56737", "567374", "9", "99", "998", "62", "627", "26")

    /** Dígitos que quase ninguém tem: obrigam a varrer a agenda inteira (o caso que travava). */
    private val digitacaoRara = listOf("44", "444", "4444", "44444", "333", "3333", "88888", "222222", "000000", "0000000")

    @Test fun `mesmo resultado da regra antiga`() {
        val contatos = agenda(3000)
        val idx = ContactSearchIndex(contatos)
        for (d in digitacao + digitacaoRara) assertEquals("digitando $d", antigo(contatos, d), idx.dialerMatches(d))
    }

    @Test fun `cada tecla e muito mais rapida que antes`() {
        val contatos = agenda(5000)
        val idx = ContactSearchIndex(contatos)
        repeat(3) { digitacaoRara.forEach { d -> antigo(contatos, d); idx.dialerMatches(d) } } // aquecimento da JVM
        val tAntigo = medir { digitacaoRara.forEach { d -> antigo(contatos, d) } }
        val tNovo = medir { digitacaoRara.forEach { d -> idx.dialerMatches(d) } }
        assertTrue("antigo=${tAntigo / 1_000_000}ms novo=${tNovo / 1_000_000}ms", tNovo * 5 < tAntigo)
    }

    @Test fun `nome pelo numero ignora DDI e formatacao`() {
        val c = Contact(1, "k", "Fulano", null, false, listOf(PhoneEntry("+55 (11) 99999-0000", "Celular")))
        val idx = ContactSearchIndex(listOf(c))
        assertEquals("Fulano", idx.nameForNumber("11999990000"))
        assertEquals("Fulano", idx.nameForNumber("99999-0000"))
        assertEquals(null, idx.nameForNumber("12"))
    }

    @Test fun `busca da agenda por nome sem acento e por numero`() {
        val contatos = agenda(500)
        val idx = ContactSearchIndex(contatos)
        assertTrue(idx.search("joao").all { PhoneNumbers.stripAccents(it.name).lowercase().contains("joao") })
        assertTrue(idx.search("joao").isNotEmpty())
        assertEquals(contatos.size, idx.search("").size)
    }

    private inline fun medir(bloco: () -> Unit): Long {
        val t = System.nanoTime(); bloco(); return System.nanoTime() - t
    }
}
