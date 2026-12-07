package com.fortlink.callrouter.sip

import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.util.Log
import android.widget.Toast
import com.fortlink.callrouter.App
import com.fortlink.callrouter.routing.SipBearer
import com.fortlink.callrouter.service.RouterService

/** Ponte entre o sistema de telefonia do Android e o Linphone. */
class SipConnectionService : ConnectionService() {

    override fun onCreateOutgoingConnection(
        handle: PhoneAccountHandle?, request: ConnectionRequest,
    ): Connection {
        val number = request.address?.schemeSpecificPart.orEmpty()
        val bearer = request.extras?.getString(EXTRA_BEARER)?.let { runCatching { SipBearer.valueOf(it) }.getOrNull() }
        val conn = SipConnection(number, incoming = false, bearer = bearer)
        conn.setInitializing()
        conn.setDialing()
        RouterService.start(this)
        App.instance.sip.startOutgoing(conn)
        return conn
    }

    override fun onCreateOutgoingConnectionFailed(handle: PhoneAccountHandle?, request: ConnectionRequest?) {
        Log.w(TAG, "Telecom não permitiu a ligação SIP de saída")
        Toast.makeText(this, "Não foi possível ligar pelo SIP agora (há outra ligação em andamento?)", Toast.LENGTH_LONG).show()
    }

    override fun onCreateIncomingConnection(
        handle: PhoneAccountHandle?, request: ConnectionRequest,
    ): Connection {
        val extras = request.extras
        val callId = extras?.getString(EXTRA_SIP_CALL_ID)
        val number = extras?.getString(EXTRA_NUMBER) ?: request.address?.schemeSpecificPart.orEmpty()
        if (callId == null) return Connection.createFailedConnection(DisconnectCause(DisconnectCause.ERROR))
        val conn = SipConnection(number, incoming = true, bearer = SipBearer.WIFI)
        if (!App.instance.sip.bindIncoming(callId, conn)) {
            conn.onLinphoneEnded("Chamada já encerrada", error = false)
            return conn
        }
        conn.setRinging()
        return conn
    }

    override fun onCreateIncomingConnectionFailed(handle: PhoneAccountHandle?, request: ConnectionRequest?) {
        val callId = request?.extras?.getString(EXTRA_SIP_CALL_ID) ?: return
        Log.w(TAG, "Telecom recusou chamada SIP recebida (ocupado)")
        App.instance.sip.declinePending(callId)
    }

    companion object {
        private const val TAG = "SipConnectionService"
        const val EXTRA_SIP_CALL_ID = "com.fortlink.callrouter.SIP_CALL_ID"
        const val EXTRA_NUMBER = "com.fortlink.callrouter.NUMBER"
        const val EXTRA_BEARER = "com.fortlink.callrouter.BEARER"
    }
}
