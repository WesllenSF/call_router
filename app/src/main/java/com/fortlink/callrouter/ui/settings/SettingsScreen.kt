package com.fortlink.callrouter.ui.settings

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.rememberCoroutineScope
import com.fortlink.callrouter.update.UpdateState
import kotlinx.coroutines.launch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fortlink.callrouter.App
import com.fortlink.callrouter.BuildConfig
import com.fortlink.callrouter.routing.RoutingMode
import com.fortlink.callrouter.routing.RoutingPrefs
import com.fortlink.callrouter.service.RouterService
import com.fortlink.callrouter.settings.SipAccount
import com.fortlink.callrouter.settings.SipTransport
import com.fortlink.callrouter.sip.SipRegState
import com.fortlink.callrouter.ui.defaultDialerIntent
import com.fortlink.callrouter.ui.isDefaultDialer
import com.fortlink.callrouter.ui.missingPermissions
import com.fortlink.callrouter.ui.theme.CallGreen
import com.fortlink.callrouter.ui.theme.HangupRed

/** Converte o limite de qualidade (0..100) no RSSI aproximado, para mostrar ao usuário. */
fun qualityToRssi(q: Int) = -90 + q * 40 / 100

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    scrollToUpdates: Boolean = false,
    onScrolledToUpdates: () -> Unit = {},
) {
    val scroll = rememberScrollState()
    // "Atualizar agora" (pop-up/notificação): desce até a seção Atualizações para ver o download.
    LaunchedEffect(scrollToUpdates, scroll.maxValue) {
        if (scrollToUpdates && scroll.maxValue > 0) {
            scroll.animateScrollTo(scroll.maxValue)
            onScrolledToUpdates()
        }
    }
    val app = App.instance
    val context = LocalContext.current
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val sipStatus by app.sip.status.collectAsStateWithLifecycle()

    // Rascunho da conta SIP: só vale ao tocar em "Salvar e conectar".
    var draft by remember { mutableStateOf(settings.sip) }
    var showPass by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }
    val sims = remember { app.network.activeSims() }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refreshTick++ }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refreshTick++ }

    Column(
        modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Ajustes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        // ------------------------------------------------------------ conta SIP
        Section("Conta SIP") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Usar conta SIP", Modifier.weight(1f))
                Switch(checked = draft.enabled, onCheckedChange = { draft = draft.copy(enabled = it) })
            }
            StatusLine(
                text = sipStatus.message,
                color = when (sipStatus.state) {
                    SipRegState.REGISTERED -> CallGreen
                    SipRegState.FAILED, SipRegState.AUTH_FAILED -> HangupRed
                    SipRegState.CONNECTING -> Color(0xFFE08A00)
                    SipRegState.OFF -> Color.Gray
                },
            )
            Field("Ramal / usuário", draft.username) { draft = draft.copy(username = it) }
            OutlinedTextField(
                value = draft.password,
                onValueChange = { draft = draft.copy(password = it) },
                label = { Text("Senha") },
                singleLine = true,
                visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showPass = !showPass }) {
                        Icon(if (showPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Mostrar senha")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Field("Servidor (domínio ou IP do PABX)", draft.domain, KeyboardType.Uri) { draft = draft.copy(domain = it) }
            Field("Porta", draft.port.toString(), KeyboardType.Number) {
                draft = draft.copy(port = it.filter(Char::isDigit).take(5).toIntOrNull() ?: 0)
            }
            Text("Transporte", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SipTransport.entries.forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = draft.transport == t,
                        onClick = { draft = draft.copy(transport = t) },
                        shape = SegmentedButtonDefaults.itemShape(i, SipTransport.entries.size),
                    ) { Text(t.name) }
                }
            }
            Field("Usuário de autenticação (opcional)", draft.authUser) { draft = draft.copy(authUser = it) }
            Field("Nome de exibição (opcional)", draft.displayName) { draft = draft.copy(displayName = it) }
            Button(
                onClick = {
                    val acc = draft.copy(
                        username = draft.username.trim(), domain = draft.domain.trim(),
                        port = if (draft.port in 1..65535) draft.port else 5060,
                    )
                    draft = acc
                    app.settings.update { it.copy(sip = acc) }
                    app.sip.onSettingsChanged()
                    if (acc.isComplete) RouterService.start(context) else RouterService.stop(context)
                    Toast.makeText(context, "Conta SIP salva", Toast.LENGTH_SHORT).show()
                },
                enabled = draft != settings.sip,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Salvar e conectar") }
            Hint("O registro SIP só fica ativo com Wi-Fi conectado, para economizar bateria.")
        }

        // ------------------------------------------------------------ roteamento
        Section("Roteamento") {
            Text("Prioridade", style = MaterialTheme.typography.labelLarge)
            listOf(
                RoutingMode.AUTO to ("Automático" to "Chip quando o sinal está bom; senão, o que estiver melhor."),
                RoutingMode.PREFER_CHIP to ("Prioridade chip" to "Sempre o chip; SIP só se o chip estiver sem serviço."),
                RoutingMode.PREFER_SIP to ("Prioridade SIP" to "Sempre o SIP quando a rede estiver boa; senão o chip."),
            ).forEach { (mode, texts) ->
                Row(
                    Modifier.fillMaxWidth().selectable(
                        selected = settings.routing.mode == mode,
                        onClick = { app.settings.update { it.copy(routing = it.routing.copy(mode = mode)) } },
                    ).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = settings.routing.mode == mode, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(texts.first, fontWeight = FontWeight.Medium)
                        Text(texts.second, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            HorizontalDivider()
            Text("Sinal mínimo do chip: ${settings.routing.minCellLevel} de 4 barras", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = settings.routing.minCellLevel.toFloat(),
                onValueChange = { v -> app.settings.update { it.copy(routing = it.routing.copy(minCellLevel = v.toInt())) } },
                valueRange = 1f..4f, steps = 2,
            )
            Hint("Abaixo disso o chip é considerado ruim e o SIP pode ser usado.")

            val q = settings.routing.minSipQuality
            Text("Qualidade mínima do SIP: $q% (≈ ${qualityToRssi(q)} dBm no Wi-Fi)", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = q.toFloat(),
                onValueChange = { v -> app.settings.update { it.copy(routing = it.routing.copy(minSipQuality = v.toInt())) } },
                valueRange = 10f..90f,
            )
            Hint("Usada no modo \"Prioridade SIP\" para decidir se o Wi-Fi está bom o bastante.")

            SwitchRow(
                title = "SIP pelos dados móveis (4G/5G)",
                subtitle = "Sem Wi-Fi e com o chip ruim, liga pelo SIP usando a internet do chip.",
                checked = settings.routing.allowSipOnMobileData,
                onChange = { v -> app.settings.update { it.copy(routing = it.routing.copy(allowSipOnMobileData = v)) } },
            )

            HorizontalDivider()
            SwitchRow(
                title = "Ramais sempre pelo SIP (opcional)",
                subtitle = "Números com a quantidade de dígitos abaixo saem pela conta SIP. Com Wi-Fi " +
                    "bom vai direto; sem Wi-Fi bom, pergunta antes se pode usar os dados móveis.",
                checked = settings.routing.extensionEnabled,
                onChange = { v -> app.settings.update { it.copy(routing = it.routing.copy(extensionEnabled = v, extensionUserSet = true)) } },
            )
            if (settings.routing.extensionEnabled) {
                var digitsText by remember { mutableStateOf(settings.routing.extensionDigits.toString()) }
                val range = RoutingPrefs.EXTENSION_DIGITS
                val parsed = digitsText.toIntOrNull()
                val valid = parsed != null && parsed in range
                OutlinedTextField(
                    value = digitsText,
                    onValueChange = { v ->
                        digitsText = v.filter(Char::isDigit).take(1)
                        digitsText.toIntOrNull()?.takeIf { it in range }?.let { n ->
                            app.settings.update { it.copy(routing = it.routing.copy(extensionDigits = n, extensionUserSet = true)) }
                        }
                    },
                    label = { Text("Dígitos do ramal") },
                    singleLine = true,
                    isError = !valid,
                    supportingText = {
                        Text(
                            if (valid) "Ex.: com $parsed, o número ${"2" + "0".repeat(parsed!! - 2) + "1"} sai pelo SIP; " +
                                "números de outro tamanho seguem a regra normal."
                            else "Digite de ${range.first} a ${range.last}, conforme os ramais do seu PABX.",
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (sims.size > 1) {
                HorizontalDivider()
                Text("Chip usado nas ligações", style = MaterialTheme.typography.labelLarge)
                (listOf(-1 to "Padrão do sistema") + sims.map { it.subscriptionId to it.label }).forEach { (id, label) ->
                    Row(
                        Modifier.fillMaxWidth().selectable(
                            selected = settings.subscriptionId == id,
                            onClick = { app.settings.update { it.copy(subscriptionId = id) } },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = settings.subscriptionId == id, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(label)
                    }
                }
            }
        }

        // ------------------------------------------------------------ discagem SIP
        Section("Números enviados ao PABX") {
            Field("Trocar \"+55\" por", settings.plus55Replacement) { v -> app.settings.update { it.copy(plus55Replacement = v.filter { c -> c.isDigit() }) } }
            Field("Prefixo de saída (opcional)", settings.sipPrefix, KeyboardType.Phone) { v -> app.settings.update { it.copy(sipPrefix = v.filter { c -> c.isDigit() || c == '*' || c == '#' }) } }
            Hint("Exemplo: +55 11 91234-5678 vira ${settings.sipPrefix}${settings.plus55Replacement}11912345678")
        }

        // ------------------------------------------------------------ aparelho
        Section("Aparelho") {
            val tick = refreshTick // força releitura ao voltar das telas do sistema
            val isDefault = remember(tick) { isDefaultDialer(context) }
            val missing = remember(tick) { missingPermissions(context) }
            val ignoringBattery = remember(tick) {
                context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
            }
            LaunchedEffect(Unit) { refreshTick++ }

            SettingRow(
                "Discador padrão",
                if (isDefault) "Este app recebe e mostra as ligações do chip" else "Usando o discador do aparelho",
                if (isDefault) "Alterar" else "Tornar padrão",
            ) {
                if (isDefault) context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                else roleLauncher.launch(defaultDialerIntent(context))
            }
            SettingRow(
                "Permissões",
                if (missing.isEmpty()) "Todas concedidas" else "Faltam ${missing.size} permissões",
                if (missing.isEmpty()) "Ver" else "Conceder",
            ) {
                if (missing.isEmpty()) {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                } else {
                    permLauncher.launch(missing.toTypedArray())
                }
            }
            @SuppressLint("BatteryLife")
            val batteryAction = {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                )
            }
            SettingRow(
                "Chamadas SIP com tela desligada",
                if (ignoringBattery) "Liberado: o Android não vai pausar o registro SIP"
                else "O Android pode pausar o SIP com a tela desligada e você perder chamadas SIP",
                if (ignoringBattery) "Ok" else "Liberar",
                onClick = { if (!ignoringBattery) batteryAction() },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sons do teclado", Modifier.weight(1f))
                Switch(checked = settings.keypadTones, onCheckedChange = { v -> app.settings.update { it.copy(keypadTones = v) } })
            }
        }

        // ------------------------------------------------------------ atualizações
        UpdateSection()

        Text(
            "Roteador de Chamadas ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp),
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun Field(label: String, value: String, type: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
}

@Composable
private fun StatusLine(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(onClick = onClick) { Text(action) }
    }
    Spacer(Modifier.height(2.dp))
}

/** Linha com título, explicação e chave liga/desliga. */
@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp)) // BUG-004: folga entre o texto e a chave
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Buscar atualizações no GitHub: baixa a versão nova e já abre o instalador. */
@Composable
private fun UpdateSection() {
    val context = LocalContext.current
    val updater = App.instance.updater
    val state by updater.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    // Evita abrir o instalador duas vezes para o mesmo download.
    var openedFor by remember { mutableStateOf<String?>(null) }

    fun install(ready: UpdateState.ReadyToInstall) {
        openedFor = ready.file.path
        context.startActivity(updater.installIntent(ready.file))
    }

    val unknownSources = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val ready = updater.state.value as? UpdateState.ReadyToInstall
        if (ready != null && updater.canInstall()) install(ready)
    }

    fun askPermission(ready: UpdateState.ReadyToInstall) {
        openedFor = ready.file.path
        // Ao liberar, o Android reinicia o app; a marca faz o instalador abrir na volta (BUG-009).
        updater.awaitingPermission(ready.file)
        Toast.makeText(context, "Permita instalar atualizações deste app e volte", Toast.LENGTH_LONG).show()
        unknownSources.launch(updater.unknownSourcesSettingsIntent())
    }

    LaunchedEffect(state) {
        val ready = state as? UpdateState.ReadyToInstall ?: return@LaunchedEffect
        if (openedFor == ready.file.path) return@LaunchedEffect
        if (!updater.takeAutoOpen()) return@LaunchedEffect
        if (updater.canInstall()) install(ready) else askPermission(ready)
    }

    Section("Atualizações") {
        Text("Versão instalada: ${updater.currentVersion}", style = MaterialTheme.typography.bodyMedium)
        when (val st = state) {
            UpdateState.Idle -> {
                val available by updater.available.collectAsStateWithLifecycle()
                val v = available
                if (v != null) StatusLine("Versão $v disponível", MaterialTheme.colorScheme.primary)
                else Hint("Procura a versão mais nova publicada no GitHub.")
            }
            UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Procurando…")
            }
            is UpdateState.UpToDate -> StatusLine("Você já está na versão mais nova", CallGreen)
            is UpdateState.Downloading -> Column {
                Text("Baixando a versão ${st.version}…")
                Spacer(Modifier.height(6.dp))
                if (st.progress != null) {
                    LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            is UpdateState.ReadyToInstall -> Column {
                StatusLine("Versão ${st.version} baixada", CallGreen)
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        if (updater.canInstall()) install(st) else askPermission(st)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Instalar versão ${st.version}") }
            }
            is UpdateState.Error -> StatusLine(st.message, HangupRed)
        }
        val busy = state is UpdateState.Checking || state is UpdateState.Downloading
        if (state !is UpdateState.ReadyToInstall) {
            OutlinedButton(
                onClick = { scope.launch { updater.checkAndDownload() } },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Buscar atualizações") }
        }
    }
}
