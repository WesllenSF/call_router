package com.fortlink.callrouter.routing

/** Por onde a ligação sai. */
enum class Route { CHIP, SIP }

/** Por qual rede o SIP vai trafegar. */
enum class SipBearer { WIFI, MOBILE_DATA }

/**
 * Prioridade escolhida pelo usuário.
 * - AUTO: usa o chip quando o sinal é minimamente bom; se não, usa o que estiver melhor.
 * - PREFER_CHIP: chip sempre que houver serviço; SIP só se o chip estiver sem serviço.
 * - PREFER_SIP: SIP sempre que a rede estiver boa; se não, o melhor dos dois.
 */
enum class RoutingMode { AUTO, PREFER_CHIP, PREFER_SIP }

/** Foto do estado das redes no momento da ligação. Sem dependência do Android (testável). */
data class NetworkSnapshot(
    val cellInService: Boolean = false,
    /** Nível de sinal calculado pelo sistema, 0..4 barras. */
    val cellLevel: Int = 0,
    val cellDbm: Int? = null,
    val wifiConnected: Boolean = false,
    /** O sistema confirmou que a rede Wi-Fi tem internet. */
    val wifiValidated: Boolean = false,
    val wifiRssi: Int? = null,
    val mobileDataConnected: Boolean = false,
    val mobileDataValidated: Boolean = false,
    /** Conta SIP preenchida e habilitada. */
    val sipConfigured: Boolean = false,
    val sipRegistered: Boolean = false,
    /** Servidor recusou usuário/senha. */
    val sipAuthFailed: Boolean = false,
)

data class RoutingPrefs(
    val mode: RoutingMode = RoutingMode.AUTO,
    /** Barras mínimas (1..4) para considerar o chip "minimamente bom". */
    val minCellLevel: Int = 2,
    /** Qualidade mínima (0..100) da rede de dados para considerar o SIP bom. */
    val minSipQuality: Int = 40,
    val allowSipOnMobileData: Boolean = false,
    /** Ramais do PABX: números com exatamente [extensionDigits] dígitos saem pelo SIP. */
    val extensionEnabled: Boolean = false,
    val extensionDigits: Int = DEFAULT_EXTENSION_DIGITS,
    /** O usuário já mexeu na opção de ramais: a partir daí vale a escolha dele. */
    val extensionUserSet: Boolean = false,
) {
    /**
     * Enquanto o usuário não escolher, os ramais acompanham a conta SIP: ligados, com
     * [DEFAULT_EXTENSION_DIGITS] dígitos, quando a conta está habilitada e preenchida.
     */
    fun withExtensionDefaults(sipReady: Boolean): RoutingPrefs =
        if (extensionUserSet) this
        else copy(extensionEnabled = sipReady, extensionDigits = DEFAULT_EXTENSION_DIGITS)

    /** É um ramal? Só dígitos e exatamente a quantidade configurada (*144, 1052… não contam). */
    fun isExtension(number: String): Boolean {
        val n = number.filterNot { it == ' ' || it == '-' || it == '(' || it == ')' || it == '.' }
        return extensionEnabled && extensionDigits in EXTENSION_DIGITS &&
            n.length == extensionDigits && n.all(Char::isDigit)
    }

    companion object {
        val EXTENSION_DIGITS = 2..8
        const val DEFAULT_EXTENSION_DIGITS = 3
    }
}

data class RouteDecision(
    val route: Route,
    val reason: String,
    val chipQuality: Int,
    val sipQuality: Int,
    /** Rede usada pelo SIP (null quando o SIP não está disponível). */
    val sipBearer: SipBearer?,
    val forced: Boolean = false,
    /** Ramal sem Wi-Fi bom: perguntar antes de ligar pelos dados móveis. */
    val confirmMobileData: Boolean = false,
    /** Ramal sem nenhuma rede para o SIP: não ligar, mostrar este motivo. */
    val blockedReason: String? = null,
)

object Quality {
    /** Chip: 0, 25, 50, 75 ou 100 conforme as barras. Sem serviço = 0. */
    fun chip(s: NetworkSnapshot): Int =
        if (!s.cellInService) 0 else s.cellLevel.coerceIn(0, 4) * 25

    /**
     * Qualidade 0..100 em barras 0..4 para a tela, arredondando para cima: 1–25 = 1 barra,
     * 26–50 = 2, 51–75 = 3, 76–100 = 4. Assim o nível do chip (n × 25) volta exatamente a n.
     * BUG-006: a regra antiga (q < 50 → 2…) mostrava uma barra a mais.
     */
    fun bars(q: Int): Int = ((q.coerceIn(0, 100) + 24) / 25)

    /** RSSI do Wi-Fi para 0..100: -90 dBm ou pior = 0, -50 dBm ou melhor = 100. */
    fun rssiToQuality(rssi: Int): Int = ((rssi + 90) * 100 / 40).coerceIn(0, 100)

    fun wifi(s: NetworkSnapshot): Int {
        if (!s.wifiConnected || !s.wifiValidated) return 0
        val rssi = s.wifiRssi ?: return 50 // conectado e com internet, mas sem medição
        return rssiToQuality(rssi)
    }

    /** Dados móveis: acompanha as barras, com piso de 25 quando a internet foi validada. */
    fun mobileData(s: NetworkSnapshot): Int {
        if (!s.mobileDataConnected || !s.mobileDataValidated) return 0
        return maxOf(25, s.cellLevel.coerceIn(0, 4) * 25)
    }

    /** Qualidade do SIP e a rede que ele usaria. */
    fun sip(s: NetworkSnapshot, p: RoutingPrefs): Pair<Int, SipBearer?> {
        if (!s.sipConfigured || s.sipAuthFailed) return 0 to null
        val wifiQ = if (s.sipRegistered) wifi(s) else 0
        val mobileQ = if (p.allowSipOnMobileData) mobileData(s) else 0
        return when {
            wifiQ == 0 && mobileQ == 0 -> 0 to null
            wifiQ >= mobileQ -> wifiQ to SipBearer.WIFI
            else -> mobileQ to SipBearer.MOBILE_DATA
        }
    }
}

object RouteDecider {

    fun decide(
        s: NetworkSnapshot,
        p: RoutingPrefs,
        forced: Route? = null,
        emergency: Boolean = false,
        extension: Boolean = false,
    ): RouteDecision {
        val chipQ = Quality.chip(s)
        val (sipQ, bearer) = Quality.sip(s, p)

        fun result(route: Route, reason: String, isForced: Boolean = false) =
            RouteDecision(route, reason, chipQ, sipQ, if (route == Route.SIP) bearer else null, isForced)

        // Emergência sempre pela operadora: é o único caminho com localização e prioridade.
        if (emergency) return result(Route.CHIP, "Número de emergência: sempre pelo chip")

        if (forced != null) {
            val note = when {
                forced == Route.SIP && sipQ == 0 -> " (SIP indisponível agora)"
                forced == Route.CHIP && chipQ == 0 -> " (chip sem serviço agora)"
                else -> ""
            }
            return result(forced, "Escolhido manualmente$note", isForced = true)
        }

        if (extension) return extensionDecision(s, p, chipQ)

        val chipUsable = chipQ > 0
        val sipUsable = sipQ > 0
        val chipGood = s.cellInService && s.cellLevel >= p.minCellLevel
        val sipGood = sipQ >= p.minSipQuality
        val bars = "${s.cellLevel.coerceIn(0, 4)}/4"
        val sipNet = if (bearer == SipBearer.MOBILE_DATA) "dados móveis" else "Wi-Fi"

        return when (p.mode) {
            RoutingMode.AUTO -> when {
                chipGood -> result(Route.CHIP, "Sinal do chip bom ($bars)")
                sipUsable && sipQ > chipQ -> result(Route.SIP, "Chip fraco ($bars); $sipNet melhor")
                chipUsable -> result(Route.CHIP, "Chip fraco ($bars), mas é a melhor opção")
                sipUsable -> result(Route.SIP, "Chip sem serviço; usando $sipNet")
                else -> result(Route.CHIP, "Nenhuma rede boa; tentando pelo chip")
            }

            RoutingMode.PREFER_CHIP -> when {
                chipUsable -> result(Route.CHIP, "Prioridade chip ($bars)")
                sipUsable -> result(Route.SIP, "Chip sem serviço; usando $sipNet")
                else -> result(Route.CHIP, "Nenhuma rede boa; tentando pelo chip")
            }

            RoutingMode.PREFER_SIP -> when {
                sipGood -> result(Route.SIP, "Prioridade SIP ($sipNet bom)")
                chipGood -> result(Route.CHIP, "SIP fraco/indisponível; chip bom ($bars)")
                sipUsable && sipQ > chipQ -> result(Route.SIP, "SIP fraco, mas melhor que o chip")
                chipUsable -> result(Route.CHIP, "SIP indisponível; usando chip ($bars)")
                sipUsable -> result(Route.SIP, "Chip sem serviço; usando $sipNet")
                else -> result(Route.CHIP, "Nenhuma rede boa; tentando pelo chip")
            }
        }
    }

    /**
     * Ramal do PABX: sempre SIP. Wi-Fi bom → direto pelo Wi-Fi; Wi-Fi fraco/ausente e dados móveis
     * melhores → perguntar antes (vale mesmo com "SIP pelos dados móveis" desligado, porque o usuário
     * confirma na hora); nenhuma rede → não liga.
     */
    private fun extensionDecision(s: NetworkSnapshot, p: RoutingPrefs, chipQ: Int): RouteDecision {
        val label = "Ramal (${p.extensionDigits} dígitos)"
        val wifiQ = if (s.sipRegistered) Quality.wifi(s) else 0
        val mobileQ = Quality.mobileData(s)
        fun sip(bearer: SipBearer?, q: Int, reason: String, confirm: Boolean = false, blocked: String? = null) =
            RouteDecision(Route.SIP, reason, chipQ, q, bearer, confirmMobileData = confirm, blockedReason = blocked)
        return when {
            !s.sipConfigured -> sip(null, 0, "$label: conta SIP não configurada",
                blocked = "Ramais saem pelo SIP: configure a conta SIP em Ajustes")
            s.sipAuthFailed -> sip(null, 0, "$label: senha SIP recusada",
                blocked = "O PABX recusou o usuário/senha SIP. Confira em Ajustes")
            wifiQ >= p.minSipQuality -> sip(SipBearer.WIFI, wifiQ, "$label: SIP pelo Wi-Fi")
            mobileQ > wifiQ -> sip(SipBearer.MOBILE_DATA, mobileQ, "$label: SIP pelos dados móveis?", confirm = true)
            wifiQ > 0 -> sip(SipBearer.WIFI, wifiQ, "$label: SIP pelo Wi-Fi (sinal fraco)")
            else -> sip(null, 0, "$label: sem internet",
                blocked = "Sem Wi-Fi nem dados móveis para ligar para o ramal")
        }
    }
}
