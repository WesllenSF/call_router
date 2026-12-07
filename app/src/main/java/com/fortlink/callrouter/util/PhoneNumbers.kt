package com.fortlink.callrouter.util

import java.text.Normalizer

/** Utilidades de número de telefone sem dependência do Android (testáveis na JVM). */
object PhoneNumbers {

    /** Números de emergência e utilidade pública no Brasil + internacionais. */
    val EMERGENCY = setOf(
        "100", "112", "128", "180", "181", "188", "190", "191", "192",
        "193", "194", "197", "198", "199", "911",
    )

    /** Mantém dígitos, '*', '#' e um '+' inicial. */
    fun clean(raw: String): String {
        val sb = StringBuilder()
        raw.trim().forEachIndexed { i, c ->
            when {
                c.isDigit() || c == '*' || c == '#' -> sb.append(c)
                c == '+' && sb.isEmpty() && i == raw.trim().indexOf('+') -> sb.append(c)
            }
        }
        return sb.toString()
    }

    fun isEmergency(raw: String): Boolean = clean(raw) in EMERGENCY

    /**
     * Converte o número discado para o usuário SIP enviado ao PABX.
     * "+55" no início é trocado por [plus55Replacement] (padrão "0": +55 11 9xxxx → 011 9xxxx);
     * depois é aplicado o [prefix] (ex.: rota de saída do PABX).
     */
    fun toSipUser(raw: String, plus55Replacement: String = "0", prefix: String = ""): String {
        var n = clean(raw)
        if (n.startsWith("+55")) n = plus55Replacement + n.removePrefix("+55")
        return prefix + n
    }

    /** Compara números ignorando formatação, DDI e DDD (últimos 8 dígitos). */
    fun sameNumber(a: String, b: String): Boolean {
        val da = a.filter { it.isDigit() }
        val db = b.filter { it.isDigit() }
        if (da.isEmpty() || db.isEmpty()) return false
        if (da.length < 8 || db.length < 8) return da == db
        return da.takeLast(8) == db.takeLast(8)
    }

    private val T9 = mapOf(
        'a' to '2', 'b' to '2', 'c' to '2', 'd' to '3', 'e' to '3', 'f' to '3',
        'g' to '4', 'h' to '4', 'i' to '4', 'j' to '5', 'k' to '5', 'l' to '5',
        'm' to '6', 'n' to '6', 'o' to '6', 'p' to '7', 'q' to '7', 'r' to '7', 's' to '7',
        't' to '8', 'u' to '8', 'v' to '8', 'w' to '9', 'x' to '9', 'y' to '9', 'z' to '9',
    )

    fun stripAccents(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /**
     * Letra do índice da lista de contatos: a primeira LETRA do nome (BUG-002: antes era o primeiro
     * caractere, e "(Apelido) Nome" caía no grupo "#").
     */
    fun indexLetter(name: String): Char =
        stripAccents(name).firstOrNull { it.isLetter() }?.uppercaseChar() ?: '#'

    /**
     * Ordena para a lista com índice: pela letra do índice ("#" no fim) e depois pelo nome a partir
     * da primeira letra. Assim cada letra aparece uma única vez como cabeçalho.
     */
    fun <T> sortedForIndex(items: List<T>, name: (T) -> String): List<T> =
        items.sortedWith(
            compareBy<T>({ indexLetter(name(it)) == '#' }, { indexLetter(name(it)) }, { sortKey(name(it)) }),
        )

    private fun sortKey(name: String): String {
        val plain = stripAccents(name).lowercase()
        val first = plain.indexOfFirst { it.isLetter() }
        return if (first >= 0) plain.substring(first) else plain
    }

    /** Converte cada palavra do nome em dígitos do teclado (José → 5673). */
    fun t9Words(name: String): List<String> =
        stripAccents(name).lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            .map { w -> w.mapNotNull { c -> if (c.isDigit()) c else T9[c] }.joinToString("") }

    /** O nome casa com os dígitos se alguma palavra (ou a sequência delas) começar por eles. */
    fun matchesT9(name: String, digits: String): Boolean {
        if (digits.isEmpty() || !digits.all { it in '2'..'9' }) return false
        val words = t9Words(name)
        for (i in words.indices) {
            if (words.drop(i).joinToString("").startsWith(digits)) return true
        }
        return false
    }

    /** Formato amigável para exibição de números brasileiros. */
    fun formatBr(raw: String): String {
        val n = clean(raw)
        if (n.isEmpty() || n.contains('*') || n.contains('#')) return n
        val plus = n.startsWith("+55")
        val d = if (plus) n.removePrefix("+55") else n
        if (!d.all { it.isDigit() }) return n
        val body = when (d.length) {
            11 -> "(${d.substring(0, 2)}) ${d.substring(2, 7)}-${d.substring(7)}"
            10 -> "(${d.substring(0, 2)}) ${d.substring(2, 6)}-${d.substring(6)}"
            9 -> "${d.substring(0, 5)}-${d.substring(5)}"
            8 -> "${d.substring(0, 4)}-${d.substring(4)}"
            else -> d
        }
        return if (plus) "+55 $body" else body
    }
}
