package com.fortlink.callrouter.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fortlink.callrouter.routing.Quality
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.routing.RouteDecision
import com.fortlink.callrouter.routing.SipBearer
import com.fortlink.callrouter.ui.theme.ChipOrange
import com.fortlink.callrouter.ui.theme.SipBlue
import com.fortlink.callrouter.util.PhoneNumbers
import kotlin.math.abs

fun routeColor(route: Route) = if (route == Route.SIP) SipBlue else ChipOrange

fun routeLabel(route: Route, bearer: SipBearer? = null) = when (route) {
    Route.CHIP -> "Chip"
    Route.SIP -> when (bearer) {
        SipBearer.MOBILE_DATA -> "SIP · dados móveis"
        SipBearer.WIFI -> "SIP · Wi-Fi"
        null -> "SIP"
    }
}

/** 0..100 → 0..4 barras (regra em [Quality.bars]). */
fun qualityToBars(q: Int) = Quality.bars(q)

/** Barrinhas de sinal desenhadas (0..4). */
@Composable
fun SignalBars(bars: Int, color: Color, modifier: Modifier = Modifier, height: Dp = 16.dp) {
    val off = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    Canvas(modifier.size(width = height * 1.2f, height = height)) {
        val gap = size.width * 0.08f
        val w = (size.width - gap * 3) / 4
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4f
            drawRoundRect(
                color = if (i < bars) color else off,
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 3, w / 3),
            )
        }
    }
}

/**
 * Cores (texto, fundo) do selo de rota conforme o fundo da tela. BUG-007: a cor "pura" da rota
 * não tinha contraste suficiente; agora usa um tom claro no escuro e um tom escuro no claro.
 */
fun badgeColors(route: Route, onDark: Boolean): Pair<Color, Color> {
    val fg = when (route) {
        Route.CHIP -> if (onDark) Color(0xFFFFC46B) else Color(0xFF7A4A00)
        Route.SIP -> if (onDark) Color(0xFFA9C4FF) else Color(0xFF1A47B8)
    }
    return fg to routeColor(route).copy(alpha = if (onDark) 0.22f else 0.12f)
}

@Composable
fun RouteBadge(
    route: Route,
    bearer: SipBearer? = null,
    modifier: Modifier = Modifier,
    onDark: Boolean = isSystemInDarkTheme(),
) {
    val (fg, bg) = badgeColors(route, onDark)
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (route == Route.SIP) Icons.Filled.Wifi else Icons.Filled.SimCard,
            contentDescription = null, tint = fg, modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(routeLabel(route, bearer), color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

private val avatarColors = listOf(
    Color(0xFF0E7C66), Color(0xFF2F6FED), Color(0xFF8E44AD), Color(0xFFD35400),
    Color(0xFF16A085), Color(0xFFC0392B), Color(0xFF2C3E50), Color(0xFF7F8C2D),
)

@Composable
fun Avatar(name: String?, size: Dp = 44.dp) {
    val text = name?.trim().orEmpty()
    val initial = PhoneNumbers.stripAccents(text).firstOrNull { it.isLetter() }?.uppercaseChar()
    val color = avatarColors[abs(text.hashCode()) % avatarColors.size]
    Box(
        Modifier.size(size).clip(CircleShape).background(if (initial != null) color else Color(0xFF8A9A95)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initial?.toString() ?: "#",
            color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Escolha manual da rota para uma ligação. */
@Composable
fun RouteChooserDialog(
    number: String,
    preview: (Route?) -> RouteDecision,
    onDismiss: () -> Unit,
    onChoose: (Route?) -> Unit,
) {
    val auto = preview(null)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ligar para ${PhoneNumbers.formatBr(number)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RouteOption(
                    Icons.Filled.AutoMode, "Automático",
                    "Vai pelo ${routeLabel(auto.route, auto.sipBearer)} — ${auto.reason}",
                    MaterialTheme.colorScheme.primary,
                ) { onChoose(null) }
                RouteOption(
                    Icons.Filled.SimCard, "Pelo chip",
                    "Qualidade ${auto.chipQuality}%", ChipOrange,
                ) { onChoose(Route.CHIP) }
                RouteOption(
                    Icons.Filled.Wifi, "Pelo SIP",
                    if (auto.sipQuality > 0) "Qualidade ${auto.sipQuality}%" else "Indisponível agora",
                    SipBlue,
                ) { onChoose(Route.SIP) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun RouteOption(icon: ImageVector, title: String, subtitle: String, color: Color, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = color.copy(alpha = 0.10f),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = color)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
