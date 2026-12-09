package com.fortlink.callrouter.update

/** Versão no formato MAIOR.MENOR.CORREÇÃO (aceita "v" na frente, como nas tags do GitHub). */
data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {

    override fun compareTo(other: AppVersion): Int =
        compareValuesBy(this, other, AppVersion::major, AppVersion::minor, AppVersion::patch)

    override fun toString() = "$major.$minor.$patch"

    companion object {
        private val REGEX = Regex("""^[vV]?(\d+)\.(\d+)(?:\.(\d+))?$""")

        fun parse(text: String): AppVersion? {
            val m = REGEX.find(text.trim()) ?: return null
            return AppVersion(
                m.groupValues[1].toInt(),
                m.groupValues[2].toInt(),
                m.groupValues[3].ifEmpty { "0" }.toInt(),
            )
        }
    }
}

/**
 * Regras da pasta de downloads (cache/updates). O Android mata o processo quando o usuário libera
 * "instalar apps desconhecidos" (BUG-009): o download já conferido precisa ser reencontrado ao
 * reabrir o app, em vez de pedir para buscar de novo.
 */
object UpdateFiles {
    private const val PREFIX = "RoteadorChamadas-"
    private const val SUFFIX = ".apk"

    fun fileName(version: AppVersion) = "$PREFIX$version$SUFFIX"

    /** Versão de um APK baixado, ou null para qualquer outro arquivo (ex. ".apk.part" interrompido). */
    fun versionOf(name: String): AppVersion? {
        if (!name.startsWith(PREFIX) || !name.endsWith(SUFFIX)) return null
        return AppVersion.parse(name.removePrefix(PREFIX).removeSuffix(SUFFIX))
    }

    /** Arquivos a apagar: downloads incompletos, desconhecidos ou de versões já instaladas. */
    fun toDelete(names: List<String>, current: AppVersion): List<String> =
        names.filter { n -> versionOf(n).let { it == null || it <= current } }

    /** Download mais novo que a versão instalada, que ainda falta instalar. */
    fun pending(names: List<String>, current: AppVersion): String? =
        names.mapNotNull { n -> versionOf(n)?.takeIf { it > current }?.let { n to it } }
            .maxByOrNull { it.second }?.first
}

/**
 * Quando avisar o usuário de uma versão nova (Kotlin puro, testável na JVM).
 * - Pop-up no teclado: enquanto houver versão nova, exceto a que o usuário marcou
 *   "Não mostrar novamente" (vale só para aquela versão; a seguinte aparece de novo).
 * - Notificação: uma vez por versão nova.
 */
object UpdatePrompt {
    /** Versão publicada mais nova que a instalada, normalizada ("v0.2.3" → "0.2.3"), ou null. */
    fun newerVersion(current: String, latest: String?): String? {
        val c = AppVersion.parse(current) ?: return null
        val l = latest?.let { AppVersion.parse(it) } ?: return null
        return if (l > c) l.toString() else null
    }

    fun shouldShowPopup(current: String, latest: String?, dismissed: String?): Boolean {
        val v = newerVersion(current, latest) ?: return false
        return dismissed?.let { AppVersion.parse(it)?.toString() } != v
    }

    fun shouldNotify(current: String, latest: String?, notified: String?): Boolean {
        val v = newerVersion(current, latest) ?: return false
        return notified?.let { AppVersion.parse(it)?.toString() } != v
    }
}

/** Regras de onde as versões ficam no GitHub (sem usar a API, que tem limite por IP). */
object GithubReleases {
    const val REPO = "WesllenSF/call_router"
    /** Nome fixo do APK anexado a cada Release. */
    const val ASSET = "RoteadorChamadas.apk"

    const val LATEST_URL = "https://github.com/$REPO/releases/latest"

    fun downloadUrl(tag: String) = "https://github.com/$REPO/releases/download/$tag/$ASSET"

    /**
     * O endereço "releases/latest" redireciona para ".../releases/tag/v1.2.3".
     * Devolve a tag ("v1.2.3") a partir do cabeçalho Location, ou null se não houver release.
     */
    fun tagFromLocation(location: String?): String? {
        if (location.isNullOrBlank()) return null
        val marker = "/releases/tag/"
        val i = location.indexOf(marker)
        if (i < 0) return null
        return location.substring(i + marker.length).substringBefore('?').substringBefore('#')
            .trimEnd('/').takeIf { it.isNotEmpty() }
    }
}
