package com.fortlink.callrouter.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val CallGreen = Color(0xFF1FA463)
val HangupRed = Color(0xFFE53935)
val SipBlue = Color(0xFF2F6FED)
val ChipOrange = Color(0xFFE08A00)

private val Light = lightColorScheme(
    primary = Color(0xFF0E7C66),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB8F5E4),
    onPrimaryContainer = Color(0xFF00382D),
    secondary = Color(0xFF4A635C),
    secondaryContainer = Color(0xFFCCE8DF),
    surface = Color(0xFFF8FAF9),
    surfaceVariant = Color(0xFFE5ECE9),
    background = Color(0xFFF8FAF9),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF5FD4B3),
    onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF005142),
    onPrimaryContainer = Color(0xFFB8F5E4),
    secondary = Color(0xFFB1CCC3),
    secondaryContainer = Color(0xFF334B45),
    surface = Color(0xFF111614),
    surfaceVariant = Color(0xFF29302D),
    background = Color(0xFF111614),
)

@Composable
fun CallRouterTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
