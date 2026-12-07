package com.fortlink.callrouter.ui.incall

import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.text.format.DateUtils
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fortlink.callrouter.service.RouterService
import com.fortlink.callrouter.telecom.CallRegistry
import com.fortlink.callrouter.telecom.UiCall
import com.fortlink.callrouter.telecom.UiCallState
import com.fortlink.callrouter.ui.common.Avatar
import com.fortlink.callrouter.ui.common.RouteBadge
import com.fortlink.callrouter.ui.theme.CallGreen
import com.fortlink.callrouter.ui.theme.CallRouterTheme
import com.fortlink.callrouter.ui.theme.HangupRed
import com.fortlink.callrouter.util.PhoneNumbers
import kotlinx.coroutines.delay

/** Tela de ligação (chip ou SIP). Aparece sobre a tela de bloqueio. */
class InCallActivity : ComponentActivity() {

    private var proximityLock: PowerManager.WakeLock? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            CallRouterTheme {
                InCallScreen(
                    onNoCalls = { finish() },
                    onEarpieceCall = ::setProximity,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onDestroy() {
        setProximity(false)
        super.onDestroy()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_ANSWER) {
            val id = intent.getStringExtra(EXTRA_CALL_ID)
                ?: CallRegistry.calls.value.firstOrNull { it.state == UiCallState.INCOMING }?.id
            if (id != null) answer(id)
        }
    }

    fun answer(id: String) {
        // Com a tela em primeiro plano, (re)iniciar o serviço libera o microfone em segundo plano.
        if (id.startsWith("sip-")) RouterService.start(this)
        CallRegistry.control(id)?.answer()
    }

    /** Apaga a tela quando o aparelho encosta no rosto (só no fone do ouvido). */
    private fun setProximity(on: Boolean) {
        val pm = getSystemService(PowerManager::class.java)
        if (on) {
            if (proximityLock == null && pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                proximityLock = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "callrouter:proximity")
                    .also { it.acquire(4 * 60 * 60 * 1000L) }
            }
        } else {
            proximityLock?.let { if (it.isHeld) it.release() }
            proximityLock = null
        }
    }

    companion object {
        const val ACTION_ANSWER = "com.fortlink.callrouter.ANSWER"
        const val EXTRA_CALL_ID = "call_id"
    }
}

@Composable
private fun InCallScreen(onNoCalls: () -> Unit, onEarpieceCall: (Boolean) -> Unit) {
    val calls by CallRegistry.calls.collectAsStateWithLifecycle()
    val call = CallRegistry.primary(calls)

    LaunchedEffect(calls.isEmpty()) {
        if (calls.isEmpty()) {
            delay(300)
            if (CallRegistry.calls.value.isEmpty()) onNoCalls()
        }
    }
    val earpiece = call != null && !call.speaker &&
        (call.state == UiCallState.ACTIVE || call.state == UiCallState.DIALING || call.state == UiCallState.RINGING)
    LaunchedEffect(earpiece) { onEarpieceCall(earpiece) }

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF0B3D33), Color(0xFF0D1513))),
        ),
    ) {
        if (call != null) CallContent(call)
    }
}

@Composable
private fun CallContent(call: UiCall) {
    var keypad by remember { mutableStateOf(false) }
    var dtmfTyped by remember(call.id) { mutableStateOf("") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(call.connectedAt, call.state) {
        while (call.connectedAt != null && call.state != UiCallState.ENDED) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val control = CallRegistry.control(call.id)
    val activity = androidx.compose.ui.platform.LocalContext.current as? InCallActivity

    val status = when (call.state) {
        UiCallState.INCOMING -> "Chamada recebida"
        UiCallState.DIALING -> "Chamando…"
        UiCallState.RINGING -> "Tocando…"
        UiCallState.HOLDING -> "Em espera"
        UiCallState.ENDED -> call.endReason ?: "Chamada encerrada"
        UiCallState.ACTIVE -> call.connectedAt?.let { DateUtils.formatElapsedTime((now - it).coerceAtLeast(0) / 1000) } ?: "Em ligação"
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        RouteBadge(call.route, call.sipBearer, onDark = true)
        Spacer(Modifier.height(24.dp))
        Avatar(call.name ?: "", 104.dp)
        Spacer(Modifier.height(16.dp))
        Text(
            call.name ?: PhoneNumbers.formatBr(call.number).ifBlank { "Número desconhecido" },
            color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        )
        if (call.name != null) {
            Text(PhoneNumbers.formatBr(call.number), color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(status, color = Color.White.copy(alpha = 0.85f), fontSize = 18.sp)
        if (keypad && dtmfTyped.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(dtmfTyped, color = Color.White, fontSize = 24.sp, letterSpacing = 2.sp)
        }

        Spacer(Modifier.weight(1f))

        when {
            call.state == UiCallState.INCOMING -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    BigButton(Icons.Filled.CallEnd, "Recusar", HangupRed) { control?.reject() }
                    BigButton(Icons.Filled.Call, "Atender", CallGreen) { activity?.answer(call.id) ?: control?.answer() }
                }
            }
            call.state == UiCallState.ENDED -> Unit
            keypad -> {
                InCallKeypad { c ->
                    dtmfTyped += c
                    control?.dtmf(c)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    ToggleButton(Icons.Filled.Dialpad, "Ocultar", true) { keypad = false }
                    BigButton(Icons.Filled.CallEnd, "Desligar", HangupRed) { control?.hangup() }
                    Spacer(Modifier.width(72.dp))
                }
            }
            else -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ToggleButton(Icons.Filled.MicOff, "Mudo", call.muted) { control?.setMuted(!call.muted) }
                    ToggleButton(Icons.Filled.Dialpad, "Teclado", false) { keypad = true }
                    ToggleButton(Icons.AutoMirrored.Filled.VolumeUp, "Viva-voz", call.speaker) { control?.setSpeaker(!call.speaker) }
                    if (call.canHold) {
                        ToggleButton(Icons.Filled.Pause, "Espera", call.state == UiCallState.HOLDING) {
                            control?.setHold(call.state != UiCallState.HOLDING)
                        }
                    }
                }
                Spacer(Modifier.height(36.dp))
                BigButton(Icons.Filled.CallEnd, "Desligar", HangupRed) { control?.hangup() }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BigButton(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(color).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(34.dp)) }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

@Composable
private fun ToggleButton(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(60.dp).clip(CircleShape)
                .background(if (on) Color.White else Color.White.copy(alpha = 0.12f))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = if (on) Color(0xFF0B3D33) else Color.White) }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
    }
}

@Composable
private fun InCallKeypad(onKey: (Char) -> Unit) {
    val keys = "123456789*0#".toList()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { k ->
                    Box(
                        Modifier.size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f))
                            .clickable { onKey(k) },
                        contentAlignment = Alignment.Center,
                    ) { Text(k.toString(), color = Color.White, fontSize = 26.sp) }
                }
            }
        }
    }
}
