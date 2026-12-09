package com.fortlink.callrouter.ui.dialer

import android.media.AudioManager
import android.media.ToneGenerator
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fortlink.callrouter.App
import com.fortlink.callrouter.data.CallDirection
import com.fortlink.callrouter.data.Contact
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.routing.RouteDecider
import com.fortlink.callrouter.routing.RoutingMode
import com.fortlink.callrouter.routing.SipBearer
import com.fortlink.callrouter.sip.SipRegState
import com.fortlink.callrouter.telecom.CallPlacer
import com.fortlink.callrouter.ui.common.Avatar
import com.fortlink.callrouter.ui.common.RouteChooserDialog
import com.fortlink.callrouter.ui.common.SignalBars
import com.fortlink.callrouter.ui.common.qualityToBars
import com.fortlink.callrouter.ui.common.badgeColors
import com.fortlink.callrouter.ui.common.routeLabel
import com.fortlink.callrouter.ui.theme.CallGreen
import com.fortlink.callrouter.ui.theme.ChipOrange
import com.fortlink.callrouter.ui.theme.SipBlue
import com.fortlink.callrouter.util.PhoneNumbers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val KEYS = listOf(
    "1" to "", "2" to "ABC", "3" to "DEF",
    "4" to "GHI", "5" to "JKL", "6" to "MNO",
    "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
    "*" to "", "0" to "+", "#" to "",
)

private fun toneFor(key: Char) = when (key) {
    in '0'..'9' -> ToneGenerator.TONE_DTMF_0 + (key - '0')
    '*' -> ToneGenerator.TONE_DTMF_S
    '#' -> ToneGenerator.TONE_DTMF_P
    else -> -1
}

@Composable
fun DialerScreen(
    number: String,
    onNumberChange: (String) -> Unit,
    onCall: (String, Route?) -> Unit,
    onAddContact: (String) -> Unit,
    onOpenContact: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val app = App.instance
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val snapshot by app.snapshot.collectAsStateWithLifecycle()
    val sipStatus by app.sip.status.collectAsStateWithLifecycle()
    val index by app.contacts.index.collectAsStateWithLifecycle()
    val recents by app.callLog.recents.collectAsStateWithLifecycle()
    var chooser by remember { mutableStateOf(false) }
    val view = LocalView.current

    val tone = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 60) }.getOrNull()
    }
    DisposableEffect(Unit) { onDispose { tone?.release() } }

    val emergency = PhoneNumbers.isEmergency(number)
    val decision = RouteDecider.decide(
        snapshot, settings.routing, null, emergency, settings.routing.isExtension(PhoneNumbers.clean(number)),
    )

    fun press(k: String) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (settings.keypadTones) {
            val t = toneFor(k[0])
            if (t >= 0) tone?.startTone(t, 120)
        }
        onNumberChange(number + k)
    }

    fun callNow(forced: Route?) {
        if (number.isBlank()) {
            // Botão de ligar com campo vazio traz o último número discado (como nos discadores comuns).
            recents.firstOrNull { it.direction == CallDirection.OUTGOING }?.let { onNumberChange(it.number) }
            return
        }
        onCall(number, forced)
    }

    // BUG-008: a busca usa o índice pronto e roda fora da thread da tela; uma tecla nova cancela
    // a busca anterior (produceState reinicia), então digitar nunca espera pela agenda.
    val digits = number.filter { it.isDigit() }
    val matches by produceState(emptyList<Contact>(), digits, index) {
        value = if (digits.length < 2) emptyList() else withContext(Dispatchers.Default) { index.dialerMatches(digits) }
    }
    val knownName by produceState<String?>(null, number, index) {
        value = withContext(Dispatchers.Default) { index.nameForNumber(number) }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        RoutePanel(
            chipQuality = decision.chipQuality,
            sipQuality = decision.sipQuality,
            cellDbm = snapshot.cellDbm,
            cellInService = snapshot.cellInService,
            sipText = when {
                !settings.sip.isComplete -> "Não configurado"
                sipStatus.state == SipRegState.REGISTERED -> "Registrado"
                decision.sipBearer == SipBearer.MOBILE_DATA -> "Pelos dados móveis"
                else -> sipStatus.message
            },
            chosen = decision.route,
            mode = settings.routing.mode,
            onMode = { m -> app.settings.update { it.copy(routing = it.routing.copy(mode = m)) } },
        )

        // Sugestões de contatos (T9) enquanto digita
        SuggestionList(
            matches = matches,
            onPick = { onNumberChange(it.phones.first().number) },
            onOpen = { onOpenContact(it.id) },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )

        // Número digitado
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val shown = PhoneNumbers.formatBr(number).ifEmpty { number }
            Text(
                shown,
                fontSize = when {
                    shown.length > 18 -> 26.sp
                    shown.length > 13 -> 32.sp
                    else -> 38.sp
                },
                fontWeight = FontWeight.Light,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            )
            when {
                emergency -> Text("Emergência: sempre pelo chip", color = Color(0xFFE53935), fontSize = 13.sp)
                knownName != null -> Text(knownName.orEmpty(), color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                number.length >= 3 -> TextButton(onClick = { onAddContact(number) }) {
                    Icon(Icons.Filled.PersonAdd, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Adicionar aos contatos")
                }
                else -> Spacer(Modifier.height(40.dp))
            }
        }

        Keypad(onKey = ::press, onLongZero = { onNumberChange(number + "+") })

        // Linha inferior: escolher rota | ligar | apagar
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            IconButton(onClick = { if (number.isNotBlank()) chooser = true }, Modifier.size(56.dp)) {
                Icon(Icons.Filled.SwapHoriz, "Escolher por onde ligar", tint = MaterialTheme.colorScheme.primary)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(68.dp).clip(CircleShape).background(CallGreen)
                        .clickable { callNow(null) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Call, "Ligar", tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "via ${routeLabel(decision.route, decision.sipBearer)}",
                    color = badgeColors(decision.route, isSystemInDarkTheme()).first, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            BackspaceButton(
                enabled = number.isNotEmpty(),
                onClick = { onNumberChange(number.dropLast(1)) },
                onLong = { onNumberChange("") },
            )
        }
    }

    if (chooser) {
        RouteChooserDialog(
            number = number,
            preview = { CallPlacer.preview(number, it) },
            onDismiss = { chooser = false },
            onChoose = { r -> chooser = false; onCall(number, r) },
        )
    }
}

/** Contatos que casam com o que foi digitado (T9 ou parte do número). */
@Composable
fun SuggestionList(
    matches: List<Contact>,
    onPick: (Contact) -> Unit,
    onOpen: (Contact) -> Unit,
    modifier: Modifier = Modifier,
) {
    // BUG-001: lista rolável de baixo para cima (a melhor sugestão fica junto do número digitado);
    // antes era uma Column fixa que cortava as sugestões quando faltava espaço.
    LazyColumn(modifier, reverseLayout = true) {
        items(matches, key = { it.id }) { c -> SuggestionRow(c, onPick, onOpen) }
    }
}

@Composable
private fun SuggestionRow(c: Contact, onPick: (Contact) -> Unit, onOpen: (Contact) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable { onPick(c) }
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(c.name, 34.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Text(PhoneNumbers.formatBr(c.phones.first().number), style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { onOpen(c) }) { Text("Ver") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutePanel(
    chipQuality: Int,
    sipQuality: Int,
    cellDbm: Int?,
    cellInService: Boolean,
    sipText: String,
    chosen: Route,
    mode: RoutingMode,
    onMode: (RoutingMode) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RouteCard(
                title = "Chip",
                subtitle = when {
                    !cellInService -> "Sem serviço"
                    cellDbm != null -> "${qualityToBars(chipQuality)}/4 · $cellDbm dBm"
                    else -> "${qualityToBars(chipQuality)}/4"
                },
                quality = chipQuality,
                color = ChipOrange,
                selected = chosen == Route.CHIP,
                isSip = false,
                modifier = Modifier.weight(1f),
            )
            RouteCard(
                title = "SIP",
                subtitle = sipText,
                quality = sipQuality,
                color = SipBlue,
                selected = chosen == Route.SIP,
                isSip = true,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Prioridade", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 8.dp))
            val options = listOf(RoutingMode.AUTO to "Automático", RoutingMode.PREFER_CHIP to "Chip", RoutingMode.PREFER_SIP to "SIP")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().height(36.dp)) {
                options.forEachIndexed { i, (m, label) ->
                    SegmentedButton(
                        selected = mode == m,
                        onClick = { onMode(m) },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                        icon = {},
                    ) { Text(label, fontSize = 12.sp, maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun RouteCard(
    title: String,
    subtitle: String,
    quality: Int,
    color: Color,
    selected: Boolean,
    isSip: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) color.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = if (selected) BorderStroke(2.dp, color) else null,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (isSip) Icons.Filled.Wifi else Icons.Filled.SimCard, null,
                tint = if (selected) color else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(subtitle, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            SignalBars(qualityToBars(quality), color)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Keypad(onKey: (String) -> Unit, onLongZero: () -> Unit) {
    Column(Modifier.fillMaxWidth().widthIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KEYS.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { (digit, letters) ->
                    Box(
                        Modifier.weight(1f).aspectRatio(1.9f).clip(RoundedCornerShape(40.dp))
                            .combinedClickable(
                                onClick = { onKey(digit) },
                                onLongClick = if (digit == "0") onLongZero else null,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(digit, fontSize = 30.sp, fontWeight = FontWeight.Normal)
                            Text(
                                letters, fontSize = 10.sp, letterSpacing = 1.5.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BackspaceButton(enabled: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    Box(
        Modifier.size(56.dp).clip(CircleShape)
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLong),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.AutoMirrored.Filled.Backspace, "Apagar",
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.8f else 0.25f),
        )
    }
}
