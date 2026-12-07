package com.fortlink.callrouter.regression

import com.fortlink.callrouter.util.PhoneNumbers
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * BUG-002: contatos cujo nome começa com símbolo — ex.: "(Apelido) Nome" — iam todos para o
 * grupo "#" da lista, enquanto o avatar mostrava a letra certa.
 */
class Bug002IndiceContatosTest {

    @Test fun `nome comecando com parenteses usa a primeira letra`() {
        assertEquals('A', PhoneNumbers.indexLetter("(Apelido) Nome Sobrenome"))
        assertEquals('M', PhoneNumbers.indexLetter("\"Maria\""))
        assertEquals('E', PhoneNumbers.indexLetter("  émerson"))
    }

    @Test fun `sem nenhuma letra vai para o grupo cerquilha`() {
        assertEquals('#', PhoneNumbers.indexLetter(".."))
        assertEquals('#', PhoneNumbers.indexLetter("11 99999-0000"))
        assertEquals('#', PhoneNumbers.indexLetter(""))
    }

    @Test fun `cada letra aparece uma unica vez como cabecalho`() {
        // Ordem em que o Android entrega (pelo primeiro caractere)
        val doAndroid = listOf("..", "(Ana) Silva", "(Bruno) Souza", "Alice", "Beto", "Álvaro", "123")
        val ordenado = PhoneNumbers.sortedForIndex(doAndroid) { it }
        val cabecalhos = ordenado.map { PhoneNumbers.indexLetter(it) }
        assertEquals("Cabeçalhos repetidos em $ordenado", cabecalhos.distinct(), cabecalhos.zipWithNext()
            .filter { (a, b) -> a != b }.map { it.second }.let { listOf(cabecalhos.first()) + it })
        assertEquals('#', cabecalhos.last())
        assertEquals(listOf("Alice", "Álvaro", "(Ana) Silva"), ordenado.take(3))
    }
}
