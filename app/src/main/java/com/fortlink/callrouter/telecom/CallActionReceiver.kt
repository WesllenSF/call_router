package com.fortlink.callrouter.telecom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Botões "Recusar" e "Desligar" das notificações. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_CALL_ID) ?: return
        val control = CallRegistry.control(id) ?: return
        when (intent.action) {
            ACTION_REJECT -> control.reject()
            ACTION_HANGUP -> control.hangup()
        }
    }

    companion object {
        const val ACTION_REJECT = "com.fortlink.callrouter.REJECT"
        const val ACTION_HANGUP = "com.fortlink.callrouter.HANGUP"
        const val EXTRA_CALL_ID = "call_id"
    }
}
