package com.fortlink.callrouter.monitor

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import com.fortlink.callrouter.routing.NetworkSnapshot
import com.fortlink.callrouter.settings.AppSettings
import com.fortlink.callrouter.sip.SipRegState
import com.fortlink.callrouter.sip.SipStatus

/** Informações de um chip ativo, para a tela de ajustes. */
data class SimInfo(val subscriptionId: Int, val slot: Int, val label: String)

/**
 * Lê o estado das redes sob demanda (sem ficar escutando em segundo plano: economiza bateria).
 * A tela chama [snapshot] a cada poucos segundos só enquanto está visível; na hora da ligação
 * é feita uma leitura nova.
 */
class NetworkMonitor(private val context: Context) {

    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val baseTm = context.getSystemService(TelephonyManager::class.java)
    private val subs = context.getSystemService(SubscriptionManager::class.java)
    private val telecom = context.getSystemService(TelecomManager::class.java)

    @SuppressLint("MissingPermission")
    fun activeSims(): List<SimInfo> = try {
        subs.activeSubscriptionInfoList.orEmpty().map {
            SimInfo(it.subscriptionId, it.simSlotIndex, "Chip ${it.simSlotIndex + 1} · ${it.carrierName}")
        }
    } catch (e: SecurityException) {
        emptyList()
    }

    /** Chip usado para ligar e para medir o sinal. */
    fun voiceSubId(settings: AppSettings): Int {
        val sims = activeSims()
        if (settings.subscriptionId != -1 && sims.any { it.subscriptionId == settings.subscriptionId }) {
            return settings.subscriptionId
        }
        val def = SubscriptionManager.getDefaultVoiceSubscriptionId()
        if (def != SubscriptionManager.INVALID_SUBSCRIPTION_ID) return def
        return sims.firstOrNull()?.subscriptionId ?: SubscriptionManager.INVALID_SUBSCRIPTION_ID
    }

    private fun telephonyFor(subId: Int): TelephonyManager =
        if (subId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) baseTm
        else baseTm.createForSubscriptionId(subId)

    /** Conta de telefonia (do sistema) correspondente ao chip escolhido. */
    @SuppressLint("MissingPermission")
    fun phoneAccountForSub(subId: Int): PhoneAccountHandle? {
        if (subId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) return null
        return try {
            telecom.callCapablePhoneAccounts.firstOrNull { handle ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    baseTm.getSubscriptionId(handle) == subId
                } else {
                    handle.id == subId.toString() || handle.id.contains(subId.toString())
                }
            }
        } catch (e: SecurityException) {
            null
        }
    }

    data class CellReading(val inService: Boolean, val level: Int, val dbm: Int?, val operator: String)

    @SuppressLint("MissingPermission")
    fun readCell(subId: Int): CellReading {
        val tm = telephonyFor(subId)
        val strength = tm.signalStrength
        val level = strength?.level ?: 0
        val dbm = strength?.cellSignalStrengths?.firstOrNull()?.dbm
            ?.takeIf { it != Int.MAX_VALUE && it != Int.MIN_VALUE }
        val inService = try {
            tm.serviceState?.state == ServiceState.STATE_IN_SERVICE
        } catch (e: SecurityException) {
            level > 0
        }
        return CellReading(inService, if (inService) level else 0, dbm, tm.networkOperatorName.orEmpty())
    }

    data class DataReading(
        val wifiConnected: Boolean, val wifiValidated: Boolean, val wifiRssi: Int?,
        val mobileConnected: Boolean, val mobileValidated: Boolean,
    )

    @Suppress("DEPRECATION")
    fun readData(): DataReading {
        var wifi = false; var wifiOk = false; var rssi: Int? = null
        var mobile = false; var mobileOk = false
        for (n in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(n) ?: continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                    wifi = true
                    wifiOk = wifiOk || validated
                    val s = caps.signalStrength
                    if (s != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED) rssi = s
                }
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                    mobile = true
                    mobileOk = mobileOk || validated
                }
            }
        }
        if (wifi && rssi == null) {
            val wm = context.applicationContext.getSystemService(WifiManager::class.java)
            rssi = wm.connectionInfo?.rssi?.takeIf { it in -127..0 }
        }
        return DataReading(wifi, wifiOk, rssi, mobile, mobileOk)
    }

    fun snapshot(settings: AppSettings, sip: SipStatus): NetworkSnapshot {
        val cell = readCell(voiceSubId(settings))
        val data = readData()
        return NetworkSnapshot(
            cellInService = cell.inService,
            cellLevel = cell.level,
            cellDbm = cell.dbm,
            wifiConnected = data.wifiConnected,
            wifiValidated = data.wifiValidated,
            wifiRssi = data.wifiRssi,
            mobileDataConnected = data.mobileConnected,
            mobileDataValidated = data.mobileValidated,
            sipConfigured = settings.sip.isComplete,
            sipRegistered = sip.state == SipRegState.REGISTERED,
            sipAuthFailed = sip.state == SipRegState.AUTH_FAILED,
        )
    }
}
