package com.fortlink.callrouter.data

import com.fortlink.callrouter.util.PhoneNumbers

/**
 * Índice de busca de contatos montado UMA vez (fora da thread da tela) a cada carga da agenda.
 *
 * BUG-008: antes, cada tecla digitada percorria a agenda inteira na thread da tela refazendo, para
 * cada contato, remoção de acentos, separação em palavras por expressão regular, conversão T9 e
 * comparação de todos os números — o teclado e a busca da agenda travavam a cada dígito.
 * Aqui tudo isso é pré-calculado; a busca só compara textos prontos.
 * Kotlin puro (testável na JVM).
 */
class ContactSearchIndex(contacts: List<Contact>) {

    private class Entry(
        val contact: Contact,
        /** Nome sem acentos, em minúsculas. */
        val plainName: String,
        /** Para cada palavra do nome: T9 dela e das seguintes juntas ("jose silva" → 567374582, 74582). */
        val t9Suffixes: List<String>,
        /** Só os dígitos de cada telefone. */
        val phoneDigits: List<String>,
    )

    private val entries: List<Entry> = contacts.map { c ->
        val words = PhoneNumbers.t9Words(c.name)
        Entry(
            contact = c,
            plainName = PhoneNumbers.stripAccents(c.name).lowercase(),
            t9Suffixes = words.indices.map { i -> words.subList(i, words.size).joinToString("") },
            phoneDigits = c.phones.map { p -> p.number.filter(Char::isDigit) },
        )
    }

    /** Últimos 8 dígitos (ou o número inteiro, se curto) → contato. */
    private val byNumber: Map<String, Contact> = HashMap<String, Contact>().also { map ->
        for (e in entries) for (d in e.phoneDigits) {
            if (d.isNotEmpty()) map.putIfAbsent(numberKey(d), e.contact)
        }
    }

    val size: Int get() = entries.size

    /** Sugestões do teclado: nome em T9 ou parte do número. Mesmo resultado da regra antiga. */
    fun dialerMatches(digits: String, limit: Int = 8): List<Contact> {
        if (digits.length < 2) return emptyList()
        val t9Ok = digits.all { it in '2'..'9' }
        val out = ArrayList<Contact>(limit)
        for (e in entries) {
            val hit = (t9Ok && e.t9Suffixes.any { it.startsWith(digits) }) ||
                e.phoneDigits.any { it.contains(digits) }
            if (hit) {
                out += e.contact
                if (out.size >= limit) break
            }
        }
        return out
    }

    /** Busca da aba Contatos: parte do nome (sem acento) ou, com 3+ dígitos, parte do número. */
    fun search(query: String): List<Contact> {
        val q = PhoneNumbers.stripAccents(query.trim()).lowercase()
        if (q.isEmpty()) return entries.map { it.contact }
        val qDigits = query.filter(Char::isDigit)
        return entries.filter { e ->
            e.plainName.contains(q) || (qDigits.length >= 3 && e.phoneDigits.any { it.contains(qDigits) })
        }.map { it.contact }
    }

    /** Nome do contato com esse número (ignora DDI/DDD), ou null. */
    fun nameForNumber(number: String): String? = contactForNumber(number)?.name

    /** Contato com esse número (ignora DDI/DDD), ou null. */
    fun contactForNumber(number: String): Contact? {
        val d = number.filter(Char::isDigit)
        if (d.length < 3) return null
        return byNumber[numberKey(d)]
    }

    private fun numberKey(digits: String) = if (digits.length >= 8) digits.takeLast(8) else digits

    companion object {
        val EMPTY = ContactSearchIndex(emptyList())
    }
}
