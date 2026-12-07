package com.fortlink.callrouter.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fortlink.callrouter.ui.theme.CallGreen

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    var missing by remember { mutableStateOf(missingPermissions(context)) }
    var isDefault by remember { mutableStateOf(isDefaultDialer(context)) }
    var tick by remember { mutableIntStateOf(0) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        missing = missingPermissions(context)
        tick++
    }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = isDefaultDialer(context)
    }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text("Roteador de Chamadas", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Suas ligações saem pelo chip quando o sinal está bom. Se o sinal da operadora estiver " +
                    "fraco e o Wi-Fi melhor, a ligação sai pela sua conta SIP — automaticamente.",
                style = MaterialTheme.typography.bodyLarge,
            )

            Feature(Icons.Filled.Phone, "Ligações", "Fazer ligações pelo chip e medir o sinal da operadora")
            Feature(Icons.Filled.Contacts, "Contatos e histórico", "Mostrar e salvar contatos, ver ligações recentes")
            Feature(Icons.Filled.Mic, "Microfone", "Necessário para ligações SIP")

            if (missing.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = CallGreen)
                    Spacer(Modifier.width(8.dp))
                    Text("Permissões concedidas")
                }
            } else {
                Button(onClick = { permLauncher.launch(missing.toTypedArray()) }, Modifier.fillMaxWidth()) {
                    Text(if (tick == 0) "Conceder permissões" else "Conceder permissões que faltam (${missing.size})")
                }
            }

            Spacer(Modifier.height(4.dp))
            Feature(
                Icons.Filled.Dialpad, "Discador padrão (opcional)",
                "Substitui o teclado do aparelho: recebe e mostra também as ligações do chip aqui. " +
                    "Pode ser desfeito a qualquer momento em Ajustes.",
            )
            if (isDefault) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = CallGreen)
                    Spacer(Modifier.width(8.dp))
                    Text("Este app é o discador padrão")
                }
            } else {
                OutlinedButton(onClick = { roleLauncher.launch(defaultDialerIntent(context)) }, Modifier.fillMaxWidth()) {
                    Text("Usar como discador padrão")
                }
            }

            Spacer(Modifier.height(8.dp))
            Button(onClick = onDone, Modifier.fillMaxWidth()) { Text("Começar") }
            if (missing.isNotEmpty()) {
                TextButton(onClick = onDone, Modifier.fillMaxWidth()) { Text("Pular por enquanto") }
            }
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    Row {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
