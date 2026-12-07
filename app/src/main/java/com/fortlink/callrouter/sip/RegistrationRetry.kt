package com.fortlink.callrouter.sip

import kotlin.math.min

enum class RegFailure { AUTH, NETWORK }

/**
 * Novas tentativas de registro SIP depois de uma falha de rede (BUG-005: antes o app desistia
 * na primeira falha e só tentava de novo quando o Wi-Fi caía e voltava).
 *
 * Espera crescente para gastar pouca bateria: 30 s, 1 min, 2 min, 4 min e depois a cada 5 min.
 * Senha recusada não é repetida (só adiantaria trocar a senha).
 * Sem dependência do Android: o agendamento é injetado (testável na JVM).
 */
class RegistrationRetry(
    private val schedule: (delayMs: Long, action: () -> Unit) -> Unit,
    private val cancelScheduled: () -> Unit,
    private val retry: () -> Unit,
) {
    var attempt = 0
        private set

    /** Devolve a espera até a próxima tentativa, ou null se não vai tentar de novo. */
    fun onFailed(kind: RegFailure): Long? {
        cancelScheduled()
        if (kind == RegFailure.AUTH) {
            attempt = 0
            return null
        }
        val delay = delayFor(attempt)
        attempt++
        schedule(delay) { retry() }
        return delay
    }

    fun onRegistered() = stop()

    fun stop() {
        attempt = 0
        cancelScheduled()
    }

    companion object {
        const val FIRST_MS = 30_000L
        const val MAX_MS = 300_000L
        fun delayFor(attempt: Int): Long = min(FIRST_MS shl min(attempt, 10), MAX_MS)
    }
}
