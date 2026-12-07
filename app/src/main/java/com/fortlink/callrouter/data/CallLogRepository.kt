package com.fortlink.callrouter.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import android.util.Log
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.sip.SipConnectionService
import com.fortlink.callrouter.sip.SipPhoneAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

enum class CallDirection { INCOMING, OUTGOING, MISSED, REJECTED }

data class RecentCall(
    val id: Long,
    val number: String,
    val name: String?,
    val direction: CallDirection,
    val date: Long,
    val durationSec: Long,
    val route: Route,
)

/**
 * Histórico do próprio Android. As ligações SIP também são gravadas lá (marcadas com o componente
 * do nosso serviço SIP), assim aparecem em qualquer app de histórico e não precisamos de banco próprio.
 */
class CallLogRepository(private val context: Context) {

    private val _recents = MutableStateFlow<List<RecentCall>>(emptyList())
    val recents: StateFlow<List<RecentCall>> = _recents

    private fun granted(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    suspend fun refresh(limit: Int = 300) = withContext(Dispatchers.IO) {
        if (!granted(Manifest.permission.READ_CALL_LOG)) return@withContext
        val list = ArrayList<RecentCall>()
        val projection = arrayOf(
            CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE,
            CallLog.Calls.DATE, CallLog.Calls.DURATION, CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME,
        )
        try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI.buildUpon()
                    .appendQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY, limit.toString()).build(),
                projection, null, null, "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val dir = when (c.getInt(3)) {
                        CallLog.Calls.OUTGOING_TYPE -> CallDirection.OUTGOING
                        CallLog.Calls.MISSED_TYPE -> CallDirection.MISSED
                        CallLog.Calls.REJECTED_TYPE, CallLog.Calls.BLOCKED_TYPE -> CallDirection.REJECTED
                        else -> CallDirection.INCOMING
                    }
                    list += RecentCall(
                        id = c.getLong(0),
                        number = c.getString(1).orEmpty(),
                        name = c.getString(2)?.takeIf { it.isNotBlank() },
                        direction = dir,
                        date = c.getLong(4),
                        durationSec = c.getLong(5),
                        route = if (SipPhoneAccount.isSipComponent(c.getString(6))) Route.SIP else Route.CHIP,
                    )
                }
            }
        } catch (e: Exception) {
            Log.e("CallLogRepository", "Falha ao ler histórico", e)
        }
        _recents.value = list
    }

    /** Grava uma ligação SIP no histórico do aparelho. */
    fun insertSipCall(number: String, type: Int, date: Long, durationSec: Long) {
        if (!granted(Manifest.permission.WRITE_CALL_LOG)) return
        val values = ContentValues().apply {
            put(CallLog.Calls.NUMBER, number)
            put(CallLog.Calls.TYPE, type)
            put(CallLog.Calls.DATE, date)
            put(CallLog.Calls.DURATION, durationSec)
            put(CallLog.Calls.NEW, if (type == CallLog.Calls.MISSED_TYPE) 1 else 0)
            put(
                CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME,
                "${context.packageName}/${SipConnectionService::class.java.name}",
            )
            put(CallLog.Calls.PHONE_ACCOUNT_ID, "sip")
        }
        try {
            context.contentResolver.insert(CallLog.Calls.CONTENT_URI, values)
        } catch (e: Exception) {
            Log.e("CallLogRepository", "Falha ao gravar ligação SIP no histórico", e)
        }
    }

    suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        if (!granted(Manifest.permission.WRITE_CALL_LOG)) return@withContext
        runCatching {
            context.contentResolver.delete(CallLog.Calls.CONTENT_URI, "${CallLog.Calls._ID}=?", arrayOf(id.toString()))
        }
        refresh()
    }
}
