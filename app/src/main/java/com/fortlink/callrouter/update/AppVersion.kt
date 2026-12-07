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
