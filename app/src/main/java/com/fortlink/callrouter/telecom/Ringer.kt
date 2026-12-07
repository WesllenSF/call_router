package com.fortlink.callrouter.telecom

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import com.fortlink.callrouter.App

/** Modo de som do aparelho, como o AudioManager informa. */
enum class RingerMode { NORMAL, VIBRATE, SILENT }

/** O que o "Não perturbe" deixa passar de ligações. */
enum class DndCalls { OFF, ANYONE, CONTACTS, STARRED, NOBODY }

data class RingPlan(val sound: Boolean, val vibrate: Boolean, val waitingBeep: Boolean) {
    companion object {
        val QUIET = RingPlan(sound = false, vibrate = false, waitingBeep = false)
    }
}

/**
 * Decide como avisar uma chamada recebida (Kotlin puro, testável na JVM).
 *
 * BUG-010: o app não tocava nada — a conta SIP é "self-managed" (o Android não toca por ela) e,
 * como discador padrão, o app declara que ele mesmo toca as chamadas do chip.
 */
object RingPolicy {
    fun decide(
        mode: RingerMode,
        dnd: DndCalls,
        isContact: Boolean,
        isStarred: Boolean,
        vibrateWhenRinging: Boolean,
        inAnotherCall: Boolean,
    ): RingPlan {
        val dndAllows = when (dnd) {
            DndCalls.OFF, DndCalls.ANYONE -> true
            DndCalls.CONTACTS -> isContact
            DndCalls.STARRED -> isStarred
            DndCalls.NOBODY -> false
        }
        if (!dndAllows) return RingPlan.QUIET
        // Já em ligação: só um bipe de "chamada em espera" no fone, sem tocar alto.
        if (inAnotherCall) return RingPlan(sound = false, vibrate = false, waitingBeep = true)
        return when (mode) {
            RingerMode.NORMAL -> RingPlan(sound = true, vibrate = vibrateWhenRinging, waitingBeep = false)
            RingerMode.VIBRATE -> RingPlan(sound = false, vibrate = true, waitingBeep = false)
            RingerMode.SILENT -> RingPlan.QUIET
        }
    }
}

/** Toca o toque do aparelho (e vibra) enquanto houver chamada recebida aguardando. */
object Ringer {
    private const val TAG = "Ringer"
    private var ringingFor: String? = null
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var beeper: ToneGenerator? = null

    fun sync(context: Context, calls: List<UiCall>) {
        val incoming = calls.firstOrNull { it.state == UiCallState.INCOMING }
        if (incoming == null) {
            stop()
            return
        }
        if (ringingFor == incoming.id) return
        stop()
        ringingFor = incoming.id
        val inAnother = calls.any { it.id != incoming.id && it.state != UiCallState.ENDED && it.state != UiCallState.INCOMING }
        val contacts = App.instance.contacts
        val contact = contacts.index.value.contactForNumber(incoming.number)
        // App aberto pela própria chamada: o índice pode ainda não ter carregado.
        val known = contact != null || runCatching { contacts.lookupName(incoming.number) }.getOrNull() != null
        val plan = RingPolicy.decide(
            mode = ringerMode(context),
            dnd = dndCalls(context),
            isContact = known,
            isStarred = contact?.starred == true,
            vibrateWhenRinging = Settings.System.getInt(context.contentResolver, "vibrate_when_ringing", 0) == 1,
            inAnotherCall = inAnother,
        )
        Log.w(TAG, "Chamada recebida: $plan")
        if (plan.sound) startSound(context)
        if (plan.vibrate) startVibration(context)
        if (plan.waitingBeep) beep()
    }

    private fun ringerMode(context: Context): RingerMode =
        when (context.getSystemService(AudioManager::class.java).ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> RingerMode.SILENT
            AudioManager.RINGER_MODE_VIBRATE -> RingerMode.VIBRATE
            else -> RingerMode.NORMAL
        }

    private fun dndCalls(context: Context): DndCalls {
        val nm = context.getSystemService(NotificationManager::class.java)
        return when (nm.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_ALL, NotificationManager.INTERRUPTION_FILTER_UNKNOWN -> DndCalls.OFF
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> {
                val policy = runCatching { nm.notificationPolicy }.getOrNull() ?: return DndCalls.CONTACTS
                if (policy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_CALLS == 0) {
                    DndCalls.NOBODY
                } else {
                    when (policy.priorityCallSenders) {
                        NotificationManager.Policy.PRIORITY_SENDERS_ANY -> DndCalls.ANYONE
                        NotificationManager.Policy.PRIORITY_SENDERS_STARRED -> DndCalls.STARRED
                        else -> DndCalls.CONTACTS
                    }
                }
            }
            else -> DndCalls.NOBODY // só alarmes / silêncio total
        }
    }

    private val ringAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /** Fones com fio, USB ou Bluetooth: aí o toque segue o roteamento normal do Android. */
    private val HEADSET_TYPES = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    )

    /**
     * Toque pelo alto-falante (o de música/notificações). BUG-011: durante a chamada recebida o
     * áudio fica em modo de telefonia e o toque saía baixo pelo alto-falante de ouvido; por isso o
     * alto-falante é pedido explicitamente, a menos que haja fone conectado.
     */
    private fun startSound(context: Context) {
        runCatching {
            val am = context.getSystemService(AudioManager::class.java)
            val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val speaker = if (outputs.any { it.type in HEADSET_TYPES }) null
            else outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
                ?: Settings.System.DEFAULT_RINGTONE_URI
            player = MediaPlayer().apply {
                setAudioAttributes(ringAttributes)
                setDataSource(context, uri)
                isLooping = true
                if (speaker != null) setPreferredDevice(speaker)
                setOnPreparedListener { it.start() }
                prepareAsync()
            }
            Log.w(TAG, "Tocando (modo de áudio ${am.mode}, alto-falante forçado: ${speaker != null})")
        }.onFailure { Log.w(TAG, "Falha ao tocar", it) }
    }

    @Suppress("DEPRECATION")
    private fun startVibration(context: Context) {
        val v = context.getSystemService(Vibrator::class.java) ?: return
        if (!v.hasVibrator()) return
        vibrator = v
        v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 1000, 1000), 0), ringAttributes)
    }

    private fun beep() {
        runCatching {
            beeper = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 80).apply {
                startTone(ToneGenerator.TONE_SUP_CALL_WAITING, 2000)
            }
        }
    }

    fun stop() {
        ringingFor = null
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        vibrator?.cancel()
        vibrator = null
        beeper?.release()
        beeper = null
    }
}
