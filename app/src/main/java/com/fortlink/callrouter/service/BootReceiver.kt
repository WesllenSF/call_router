package com.fortlink.callrouter.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Religa o serviço SIP depois de reiniciar o aparelho ou atualizar o app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (RouterService.shouldRun()) RouterService.start(context)
    }
}
