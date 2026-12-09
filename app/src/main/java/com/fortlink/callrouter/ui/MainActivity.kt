package com.fortlink.callrouter.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fortlink.callrouter.App
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.service.RouterService
import com.fortlink.callrouter.telecom.CallPlacer
import com.fortlink.callrouter.ui.contacts.ContactDetailScreen
import com.fortlink.callrouter.ui.contacts.ContactsScreen
import com.fortlink.callrouter.ui.contacts.NewContactScreen
import com.fortlink.callrouter.ui.dialer.DialerScreen
import com.fortlink.callrouter.ui.incall.InCallActivity
import com.fortlink.callrouter.ui.recents.RecentsScreen
import com.fortlink.callrouter.ui.settings.SettingsScreen
import com.fortlink.callrouter.ui.theme.CallRouterTheme
import com.fortlink.callrouter.ui.update.UpdateDialog
import com.fortlink.callrouter.update.UpdateNotifications
import com.fortlink.callrouter.update.UpdatePrompt
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.SignalCellularAlt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val pendingNumber = mutableStateOf<String?>(null)
    private val pendingUpdate = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent { CallRouterTheme { AppRoot(pendingNumber, pendingUpdate) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Iniciar o serviço com a tela aberta garante o microfone nas ligações SIP em segundo plano.
        if (RouterService.shouldRun()) RouterService.start(this)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == UpdateNotifications.ACTION_UPDATE_NOW) {
            pendingUpdate.value = true
            return
        }
        val data = intent?.data ?: return
        if ((intent.action == Intent.ACTION_DIAL || intent.action == Intent.ACTION_VIEW) && data.scheme == "tel") {
            pendingNumber.value = data.schemeSpecificPart.orEmpty()
        }
    }
}

/** Permissões pedidas ao usuário na primeira abertura. */
fun requiredPermissions(): Array<String> = buildList {
    add(Manifest.permission.CALL_PHONE)
    add(Manifest.permission.READ_PHONE_STATE)
    add(Manifest.permission.READ_CONTACTS)
    add(Manifest.permission.WRITE_CONTACTS)
    add(Manifest.permission.READ_CALL_LOG)
    add(Manifest.permission.WRITE_CALL_LOG)
    add(Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
}.toTypedArray()

fun missingPermissions(context: Context) =
    requiredPermissions().filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

fun isDefaultDialer(context: Context): Boolean =
    context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_DIALER)

fun defaultDialerIntent(context: Context): Intent =
    context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_DIALER)

/**
 * Liga com a rota automática (ou a escolhida) e abre a tela de chamada quando for SIP.
 * Ramal sem Wi-Fi bom: [onAskMobileData] mostra a pergunta; ao confirmar, chama de novo com
 * mobileDataConfirmed = true.
 */
fun startCall(
    context: Context,
    number: String,
    forced: Route? = null,
    mobileDataConfirmed: Boolean = false,
    onAskMobileData: (number: String, forced: Route?) -> Unit = { _, _ -> },
) {
    if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
        Toast.makeText(context, "Conceda a permissão de ligações em Ajustes", Toast.LENGTH_LONG).show()
        return
    }
    when (val r = CallPlacer.place(context, number, forced, mobileDataConfirmed)) {
        is CallPlacer.Result.Failed -> Toast.makeText(context, r.message, Toast.LENGTH_LONG).show()
        is CallPlacer.Result.NeedsMobileDataConfirmation -> onAskMobileData(number, forced)
        is CallPlacer.Result.Placed -> {
            if (r.decision.route == Route.SIP) {
                context.startActivity(Intent(context, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

private sealed interface Overlay {
    data class ContactDetail(val id: Long) : Overlay
    data class NewContact(val number: String) : Overlay
}

@Composable
private fun AppRoot(pendingNumber: MutableState<String?>, pendingUpdate: MutableState<Boolean>) {
    val app = App.instance
    val context = LocalContext.current
    val settings by app.settings.state.collectAsStateWithLifecycle()

    if (!settings.onboardingDone) {
        OnboardingScreen(onDone = { app.settings.update { it.copy(onboardingDone = true) } })
        return
    }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var dialNumber by rememberSaveable { mutableStateOf("") }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    val scope = rememberCoroutineScope()

    // Atualização: pop-up no teclado e atalho "Atualizar agora" (pop-up ou notificação).
    val availableUpdate by app.updater.available.collectAsStateWithLifecycle()
    val dismissedUpdate by app.updater.dismissedPopup.collectAsStateWithLifecycle()
    var popupClosed by rememberSaveable { mutableStateOf(false) }
    var focusUpdates by remember { mutableStateOf(false) }

    fun updateNow() {
        popupClosed = true
        tab = 3
        overlay = null
        focusUpdates = true
        UpdateNotifications.cancel(context)
        scope.launch { app.updater.checkAndDownload() }
    }

    LaunchedEffect(pendingUpdate.value) {
        if (pendingUpdate.value) {
            pendingUpdate.value = false
            updateNow()
        }
    }

    LaunchedEffect(pendingNumber.value) {
        pendingNumber.value?.let {
            dialNumber = it
            tab = 0
            overlay = null
            pendingNumber.value = null
        }
    }

    // Leitura de sinal só enquanto a tela está visível (economia de bateria).
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            launch { app.updater.checkIfStale(UPDATE_CHECK_ON_OPEN_MS) }
            app.contacts.refresh()
            app.callLog.refresh()
            while (true) {
                app.refreshSnapshot()
                delay(3000)
            }
        }
    }

    // Ramal sem Wi-Fi bom: pergunta antes de discar pelos dados móveis.
    var askMobileData by remember { mutableStateOf<Pair<String, Route?>?>(null) }
    val call: (String, Route?) -> Unit = { n, forced ->
        startCall(context, n, forced, onAskMobileData = { num, f -> askMobileData = num to f })
    }
    askMobileData?.let { (num, f) ->
        MobileDataDialog(
            number = num,
            onConfirm = {
                askMobileData = null
                startCall(context, num, f, mobileDataConfirmed = true)
            },
            onCancel = { askMobileData = null },
        )
    }

    when (val o = overlay) {
        is Overlay.ContactDetail -> {
            BackHandler { overlay = null }
            ContactDetailScreen(contactId = o.id, onBack = { overlay = null }, onCall = call)
            return
        }
        is Overlay.NewContact -> {
            BackHandler { overlay = null }
            NewContactScreen(prefillNumber = o.number, onBack = { overlay = null }, onSaved = { overlay = null })
            return
        }
        null -> Unit
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                listOf(
                    Triple("Teclado", Icons.Filled.Dialpad, 0),
                    Triple("Recentes", Icons.Filled.History, 1),
                    Triple("Contatos", Icons.Filled.Contacts, 2),
                    Triple("Ajustes", Icons.Filled.Settings, 3),
                ).forEach { (label, icon, idx) ->
                    NavigationBarItem(
                        selected = tab == idx,
                        onClick = { tab = idx },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { padding ->
        val m = Modifier.padding(padding)
        when (tab) {
            0 -> DialerScreen(
                number = dialNumber,
                onNumberChange = { dialNumber = it },
                onCall = call,
                onAddContact = { overlay = Overlay.NewContact(it) },
                onOpenContact = { overlay = Overlay.ContactDetail(it) },
                modifier = m,
            )
            1 -> RecentsScreen(
                onCall = call,
                onAddContact = { overlay = Overlay.NewContact(it) },
                modifier = m,
            )
            2 -> ContactsScreen(
                onOpen = { overlay = Overlay.ContactDetail(it) },
                onNew = { overlay = Overlay.NewContact("") },
                onCall = call,
                modifier = m,
            )
            else -> SettingsScreen(
                modifier = m,
                scrollToUpdates = focusUpdates,
                onScrolledToUpdates = { focusUpdates = false },
            )
        }
    }

    val newVersion = availableUpdate
    if (tab == 0 && !popupClosed && newVersion != null &&
        UpdatePrompt.shouldShowPopup(app.updater.currentVersion, newVersion, dismissedUpdate)
    ) {
        // Já viu o aviso no app: a notificação diária não repete esta versão.
        LaunchedEffect(newVersion) { app.updater.markNotified(newVersion) }
        UpdateDialog(
            newVersion = newVersion,
            currentVersion = app.updater.currentVersion,
            onUpdateNow = { updateNow() },
            onClose = { dontShow ->
                if (dontShow) app.updater.dismissPopup(newVersion)
                popupClosed = true
            },
        )
    }
}

/** Ao abrir o app, consulta o GitHub no máximo a cada 6 h (a verificação diária cobre o resto). */
private const val UPDATE_CHECK_ON_OPEN_MS = 6L * 60 * 60 * 1000

/** Pergunta antes de ligar para um ramal pelos dados móveis (Wi-Fi ausente ou fraco). */
@Composable
private fun MobileDataDialog(number: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(Icons.Filled.SignalCellularAlt, contentDescription = null) },
        title = { Text("Ligar pelos dados móveis?") },
        text = {
            Text(
                "O Wi-Fi não está bom para ligar para o ramal $number. Ligar pelo SIP usando a " +
                    "internet do chip (dados móveis)?",
            )
        },
        confirmButton = { Button(onClick = onConfirm) { Text("Ligar pelos dados") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancelar") } },
    )
}
