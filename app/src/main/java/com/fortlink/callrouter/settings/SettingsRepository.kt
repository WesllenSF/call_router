package com.fortlink.callrouter.settings

import android.content.Context
import com.fortlink.callrouter.routing.RoutingMode
import com.fortlink.callrouter.routing.RoutingPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class SipTransport { UDP, TCP, TLS }

data class SipAccount(
    val enabled: Boolean = false,
    val username: String = "",
    val password: String = "",
    val domain: String = "",
    val port: Int = 5060,
    val transport: SipTransport = SipTransport.UDP,
    /** Usuário de autenticação, quando diferente do ramal. */
    val authUser: String = "",
    val displayName: String = "",
) {
    val isComplete: Boolean get() = enabled && username.isNotBlank() && domain.isNotBlank()
}

data class AppSettings(
    val sip: SipAccount = SipAccount(),
    val routing: RoutingPrefs = RoutingPrefs(),
    /** O que colocar no lugar de "+55" ao discar pelo SIP. */
    val plus55Replacement: String = "0",
    /** Prefixo de saída do PABX (opcional). */
    val sipPrefix: String = "",
    /** Chip usado nas ligações; -1 = o padrão do sistema. */
    val subscriptionId: Int = -1,
    val keypadTones: Boolean = true,
    val onboardingDone: Boolean = false,
)

/**
 * Configurações em SharedPreferences privadas do app.
 * A senha SIP fica só no armazenamento interno do app (não vai para backup: allowBackup=false).
 */
class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state

    val value: AppSettings get() = _state.value

    @Synchronized
    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value).withDefaults()
        save(next)
        _state.value = next
    }

    private fun load(): AppSettings = with(prefs) {
        AppSettings(
            sip = SipAccount(
                enabled = getBoolean("sip_enabled", false),
                username = getString("sip_user", "")!!,
                password = getString("sip_pass", "")!!,
                domain = getString("sip_domain", "")!!,
                port = getInt("sip_port", 5060),
                transport = enumOr(getString("sip_transport", null), SipTransport.UDP),
                authUser = getString("sip_auth_user", "")!!,
                displayName = getString("sip_display", "")!!,
            ),
            routing = RoutingPrefs(
                mode = enumOr(getString("route_mode", null), RoutingMode.AUTO),
                minCellLevel = getInt("min_cell_level", 2),
                minSipQuality = getInt("min_sip_quality", 40),
                allowSipOnMobileData = getBoolean("sip_mobile_data", false),
                extensionEnabled = getBoolean("ext_enabled", false),
                extensionDigits = getInt("ext_digits", RoutingPrefs.DEFAULT_EXTENSION_DIGITS),
                extensionUserSet = getBoolean("ext_user_set", false),
            ),
            plus55Replacement = getString("plus55", "0")!!,
            sipPrefix = getString("sip_prefix", "")!!,
            subscriptionId = getInt("sub_id", -1),
            keypadTones = getBoolean("keypad_tones", true),
            onboardingDone = getBoolean("onboarding_done", false),
        ).withDefaults()
    }

    /** Padrões que dependem de outras opções (ramais acompanham a conta SIP). */
    private fun AppSettings.withDefaults(): AppSettings =
        copy(routing = routing.withExtensionDefaults(sip.isComplete))

    private fun save(s: AppSettings) {
        prefs.edit()
            .putBoolean("sip_enabled", s.sip.enabled)
            .putString("sip_user", s.sip.username.trim())
            .putString("sip_pass", s.sip.password)
            .putString("sip_domain", s.sip.domain.trim())
            .putInt("sip_port", s.sip.port)
            .putString("sip_transport", s.sip.transport.name)
            .putString("sip_auth_user", s.sip.authUser.trim())
            .putString("sip_display", s.sip.displayName)
            .putString("route_mode", s.routing.mode.name)
            .putInt("min_cell_level", s.routing.minCellLevel)
            .putInt("min_sip_quality", s.routing.minSipQuality)
            .putBoolean("sip_mobile_data", s.routing.allowSipOnMobileData)
            .putBoolean("ext_enabled", s.routing.extensionEnabled)
            .putInt("ext_digits", s.routing.extensionDigits)
            .putBoolean("ext_user_set", s.routing.extensionUserSet)
            .putString("plus55", s.plus55Replacement)
            .putString("sip_prefix", s.sipPrefix)
            .putInt("sub_id", s.subscriptionId)
            .putBoolean("keypad_tones", s.keypadTones)
            .putBoolean("onboarding_done", s.onboardingDone)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        name?.let { n -> enumValues<T>().firstOrNull { it.name == n } } ?: default
}
