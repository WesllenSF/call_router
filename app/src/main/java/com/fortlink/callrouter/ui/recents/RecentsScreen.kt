package com.fortlink.callrouter.ui.recents

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fortlink.callrouter.App
import com.fortlink.callrouter.data.CallDirection
import com.fortlink.callrouter.data.RecentCall
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.ui.common.Avatar
import com.fortlink.callrouter.ui.common.RouteBadge
import com.fortlink.callrouter.ui.theme.CallGreen
import com.fortlink.callrouter.ui.theme.HangupRed
import com.fortlink.callrouter.util.PhoneNumbers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** "Hoje", "Ontem" ou a data. */
fun dayLabel(millis: Long, now: Long = System.currentTimeMillis()): String {
    val c = Calendar.getInstance().apply { timeInMillis = now }
    val today = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    c.timeInMillis = millis
    val day = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    c.timeInMillis = now
    c.add(Calendar.DAY_OF_YEAR, -1)
    val yesterday = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    return when (day) {
        today -> "Hoje"
        yesterday -> "Ontem"
        else -> SimpleDateFormat("dd 'de' MMMM", Locale("pt", "BR")).format(Date(millis))
    }
}

@Composable
fun RecentsScreen(
    onCall: (String, Route?) -> Unit,
    onAddContact: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val app = App.instance
    val recents by app.callLog.recents.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale("pt", "BR")) }

    if (recents.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Nenhuma ligação recente", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
        return
    }

    val grouped = recents.groupBy { dayLabel(it.date) }
    LazyColumn(modifier.fillMaxSize()) {
        item {
            Text(
                "Recentes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
            )
        }
        grouped.forEach { (day, calls) ->
            item(key = "h-$day") {
                Text(
                    day, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                )
            }
            items(calls, key = { it.id }) { call ->
                RecentRow(
                    call = call,
                    time = timeFmt.format(Date(call.date)),
                    expanded = expanded == call.id,
                    onToggle = { expanded = if (expanded == call.id) null else call.id },
                    onCall = onCall,
                    onAddContact = onAddContact,
                    onDelete = { scope.launch { app.callLog.delete(call.id) } },
                )
            }
        }
    }
}

@Composable
private fun RecentRow(
    call: RecentCall,
    time: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCall: (String, Route?) -> Unit,
    onAddContact: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val (icon, color) = when (call.direction) {
        CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade to CallGreen
        CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived to Color(0xFF2F6FED)
        CallDirection.MISSED -> Icons.AutoMirrored.Filled.CallMissed to HangupRed
        CallDirection.REJECTED -> Icons.Filled.CallEnd to HangupRed
    }
    val title = call.name ?: PhoneNumbers.formatBr(call.number).ifBlank { "Número privado" }
    Column(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(call.name ?: "")
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium,
                    color = if (call.direction == CallDirection.MISSED) HangupRed else MaterialTheme.colorScheme.onSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        buildString {
                            append(time)
                            if (call.durationSec > 0) append(" · ").append(DateUtils.formatElapsedTime(call.durationSec))
                        },
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.width(6.dp))
                    RouteBadge(call.route)
                }
            }
            if (call.number.isNotBlank()) {
                IconButton(onClick = { onCall(call.number, null) }) {
                    Icon(Icons.Filled.Call, "Ligar", tint = CallGreen)
                }
            }
        }
        AnimatedVisibility(expanded && call.number.isNotBlank()) {
            Row(
                Modifier.padding(start = 56.dp, top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(
                    onClick = { onCall(call.number, Route.CHIP) },
                    label = { Text("Chip") },
                    leadingIcon = { Icon(Icons.Filled.SimCard, null, Modifier.size(16.dp)) },
                )
                AssistChip(
                    onClick = { onCall(call.number, Route.SIP) },
                    label = { Text("SIP") },
                    leadingIcon = { Icon(Icons.Filled.Wifi, null, Modifier.size(16.dp)) },
                )
                if (call.name == null) {
                    AssistChip(
                        onClick = { onAddContact(call.number) },
                        label = { Text("Salvar") },
                        leadingIcon = { Icon(Icons.Filled.PersonAdd, null, Modifier.size(16.dp)) },
                    )
                }
                AssistChip(
                    onClick = onDelete,
                    label = { Text("Apagar") },
                    leadingIcon = { Icon(Icons.Filled.Delete, null, Modifier.size(16.dp)) },
                )
            }
        }
    }
}
