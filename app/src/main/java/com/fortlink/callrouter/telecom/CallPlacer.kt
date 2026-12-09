package com.fortlink.callrouter.telecom

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log
import com.fortlink.callrouter.App
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.routing.RouteDecider
import com.fortlink.callrouter.routing.RouteDecision
import com.fortlink.callrouter.service.RouterService
import com.fortlink.callrouter.sip.SipConnectionService
import com.fortlink.callrouter.sip.SipPhoneAccount
import com.fortlink.callrouter.util.PhoneNumbers

/** Decide a rota (chip ou SIP) e inicia a ligação. */
object CallPlacer {

    sealed class Result {
        data class Placed(val decision: RouteDecision) : Result()
        data class Failed(val message: String) : Result()
        /** Ramal sem Wi-Fi bom: a tela pergunta se pode usar os dados móveis e chama de novo. */
        data class NeedsMobileDataConfirmation(val number: String, val decision: RouteDecision) : Result()
    }

    fun preview(number: String, forced: Route? = null): RouteDecision {
        val app = App.instance
        val snap = app.snapshot.value
        val routing = app.settings.value.routing
        return RouteDecider.decide(snap, routing, forced, isEmergency(app, number), routing.isExtension(PhoneNumbers.clean(number)))
    }

    @SuppressLint("MissingPermission")
    fun place(
        context: Context,
        rawNumber: String,
        forced: Route? = null,
        mobileDataConfirmed: Boolean = false,
    ): Result {
        val number = PhoneNumbers.clean(rawNumber)
        if (number.isEmpty()) return Result.Failed("Digite um número")
        val app = App.instance
        val snap = app.refreshSnapshot() // leitura nova na hora da ligação
        val settings = app.settings.value
        val decision = RouteDecider.decide(
            snap, settings.routing, forced, isEmergency(app, number), settings.routing.isExtension(number),
        )
        decision.blockedReason?.let { return Result.Failed(it) }
        if (decision.confirmMobileData && !mobileDataConfirmed) {
            return Result.NeedsMobileDataConfirmation(number, decision)
        }
        val telecom = context.getSystemService(TelecomManager::class.java)
        return try {
            when (decision.route) {
                Route.CHIP -> {
                    val extras = Bundle()
                    app.network.phoneAccountForSub(app.network.voiceSubId(settings))?.let {
                        extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it)
                    }
                    telecom.placeCall(Uri.fromParts("tel", number, null), extras)
                }
                Route.SIP -> {
                    if (!settings.sip.isComplete) return Result.Failed("Configure a conta SIP em Ajustes")
                    RouterService.start(context) // garante microfone com o app em segundo plano
                    val inner = Bundle().apply {
                        putString(SipConnectionService.EXTRA_BEARER, decision.sipBearer?.name)
                    }
                    val extras = Bundle().apply {
                        putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, SipPhoneAccount.handle(context))
                        putBundle(TelecomManager.EXTRA_OUTGOING_CALL_EXTRAS, inner)
                    }
                    telecom.placeCall(Uri.fromParts("sip", number, null), extras)
                }
            }
            app.lastDecision.value = decision
            Log.i("CallPlacer", "Rota ${decision.route}: ${decision.reason}")
            Result.Placed(decision)
        } catch (e: SecurityException) {
            Result.Failed("Permissão de ligação negada")
        } catch (e: Exception) {
            Log.e("CallPlacer", "Falha ao ligar", e)
            Result.Failed("Falha ao iniciar a ligação: ${e.message}")
        }
    }

    private fun isEmergency(app: App, number: String): Boolean {
        if (PhoneNumbers.isEmergency(number)) return true
        return try {
            app.getSystemService(TelephonyManager::class.java).isEmergencyNumber(PhoneNumbers.clean(number))
        } catch (e: Exception) {
            false
        }
    }
}
