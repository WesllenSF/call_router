package com.fortlink.callrouter.sip

import android.content.ComponentName
import android.content.Context
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log

/**
 * Conta "self-managed" no sistema de telefonia do Android. Com ela o sistema sabe que existe uma
 * ligação SIP em andamento: coordena áudio, Bluetooth e não deixa uma ligação do chip atropelar a SIP.
 */
object SipPhoneAccount {
    private const val ID = "sip"

    fun handle(context: Context) =
        PhoneAccountHandle(ComponentName(context, SipConnectionService::class.java), ID)

    fun register(context: Context) {
        try {
            val account = PhoneAccount.builder(handle(context), "SIP")
                .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
                .addSupportedUriScheme(PhoneAccount.SCHEME_SIP)
                .addSupportedUriScheme(PhoneAccount.SCHEME_TEL)
                .setShortDescription("Ligações pela conta SIP")
                .build()
            context.getSystemService(TelecomManager::class.java).registerPhoneAccount(account)
        } catch (e: Exception) {
            Log.e("SipPhoneAccount", "Falha ao registrar conta no Telecom", e)
        }
    }

    fun isSipComponent(componentName: String?): Boolean =
        componentName?.contains(SipConnectionService::class.java.name) == true
}
