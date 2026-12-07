package com.fortlink.callrouter.ui.contacts

import android.content.Intent
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fortlink.callrouter.App
import com.fortlink.callrouter.data.Contact
import com.fortlink.callrouter.data.ContactAccount
import com.fortlink.callrouter.data.PhoneType
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.ui.common.Avatar
import com.fortlink.callrouter.ui.theme.CallGreen
import com.fortlink.callrouter.ui.theme.ChipOrange
import com.fortlink.callrouter.ui.theme.SipBlue
import com.fortlink.callrouter.util.PhoneNumbers
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ lista

@Composable
fun ContactsScreen(
    onOpen: (Long) -> Unit,
    onNew: () -> Unit,
    onCall: (String, Route?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val contacts by App.instance.contacts.contacts.collectAsStateWithLifecycle()
    ContactsListContent(contacts, onOpen, onNew, onCall, modifier)
}

/** Lista de contatos com busca e botão de novo contato (separada para os testes de interface). */
@Composable
fun ContactsListContent(
    contacts: List<Contact>,
    onOpen: (Long) -> Unit,
    onNew: () -> Unit,
    onCall: (String, Route?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    val sorted = remember(contacts) { PhoneNumbers.sortedForIndex(contacts) { it.name } }
    val filtered = remember(query, sorted) {
        val q = PhoneNumbers.stripAccents(query.trim()).lowercase()
        val qDigits = query.filter { it.isDigit() }
        if (q.isEmpty()) sorted
        else sorted.filter { c ->
            PhoneNumbers.stripAccents(c.name).lowercase().contains(q) ||
                (qDigits.length >= 3 && c.phones.any { it.number.filter(Char::isDigit).contains(qDigits) })
        }
    }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Buscar contatos") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Limpar") }
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (contacts.isEmpty()) "Nenhum contato (verifique a permissão de contatos)" else "Nada encontrado",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
            } else {
                // BUG-003: espaço no fim da lista para o botão "+" não cobrir o último contato.
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                    var lastLetter: Char? = null
                    filtered.forEach { c ->
                        val letter = PhoneNumbers.indexLetter(c.name)
                        if (letter != lastLetter) {
                            lastLetter = letter
                            item(key = "h-$letter-${c.id}") {
                                Text(
                                    letter.toString(), color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 2.dp),
                                )
                            }
                        }
                        item(key = c.id) {
                            Row(
                                Modifier.fillMaxWidth().clickable { onOpen(c.id) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Avatar(c.name)
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    c.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.Medium,
                                )
                                IconButton(onClick = { onCall(c.phones.first().number, null) }) {
                                    Icon(Icons.Filled.Call, "Ligar para ${c.name}", tint = CallGreen)
                                }
                            }
                        }
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = onNew,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) { Icon(Icons.Filled.Add, "Novo contato") }
    }
}

// ------------------------------------------------------------------ detalhe

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactDetailScreen(contactId: Long, onBack: () -> Unit, onCall: (String, Route?) -> Unit) {
    val context = LocalContext.current
    val contacts by App.instance.contacts.contacts.collectAsStateWithLifecycle()
    val contact = contacts.firstOrNull { it.id == contactId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                },
                actions = {
                    if (contact != null) {
                        IconButton(onClick = {
                            val uri = ContactsContract.Contacts.getLookupUri(contact.id, contact.lookupKey)
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_EDIT).setDataAndType(uri, ContactsContract.Contacts.CONTENT_ITEM_TYPE))
                            }
                        }) { Icon(Icons.Filled.Edit, "Editar no app de contatos") }
                    }
                },
            )
        },
    ) { padding ->
        if (contact == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("Contato não encontrado") }
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Avatar(contact.name, 96.dp)
            Spacer(Modifier.height(12.dp))
            Text(contact.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(24.dp))
            contact.phones.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(PhoneNumbers.formatBr(p.number), style = MaterialTheme.typography.titleMedium)
                        Text(p.label, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { onCall(p.number, Route.CHIP) }) {
                        Icon(Icons.Filled.SimCard, "Ligar pelo chip", tint = ChipOrange)
                    }
                    IconButton(onClick = { onCall(p.number, Route.SIP) }) {
                        Icon(Icons.Filled.Wifi, "Ligar pelo SIP", tint = SipBlue)
                    }
                    Button(onClick = { onCall(p.number, null) }) {
                        Icon(Icons.Filled.Call, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ligar")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "\"Ligar\" escolhe a melhor rota sozinho. Os ícones de chip e Wi-Fi forçam a rota.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
    }
}

// ------------------------------------------------------------------ novo contato

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewContactScreen(prefillNumber: String, onBack: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val repo = App.instance.contacts
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    val phones = remember { mutableStateListOf(prefillNumber to PhoneType.MOBILE) }
    var email by remember { mutableStateOf("") }
    var accounts by remember { mutableStateOf(listOf(ContactAccount(null, null))) }
    var account by remember { mutableStateOf<ContactAccount?>(null) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        accounts = repo.accounts()
        account = accounts.first()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Novo contato") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.Close, "Cancelar") } },
                actions = {
                    TextButton(
                        enabled = !saving && name.isNotBlank() && phones.any { it.first.isNotBlank() },
                        onClick = {
                            saving = true
                            scope.launch {
                                val ok = repo.create(name, phones.toList(), email, account ?: ContactAccount(null, null))
                                saving = false
                                Toast.makeText(context, if (ok) "Contato salvo" else "Não foi possível salvar", Toast.LENGTH_SHORT).show()
                                if (ok) onSaved()
                            }
                        },
                    ) { Text("Salvar") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Avatar(name, 80.dp) }
            OutlinedTextField(
                value = name, onValueChange = { name = it }, label = { Text("Nome") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            phones.forEachIndexed { i, (number, type) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = number, onValueChange = { phones[i] = it to type },
                        label = { Text("Telefone") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    PickerButton(
                        label = type.label,
                        options = PhoneType.entries.map { it.label },
                        onPick = { idx -> phones[i] = number to PhoneType.entries[idx] },
                    )
                }
            }
            TextButton(onClick = { phones.add("" to PhoneType.MOBILE) }) {
                Icon(Icons.Filled.Add, null)
                Spacer(Modifier.width(6.dp))
                Text("Adicionar outro telefone")
            }
            OutlinedTextField(
                value = email, onValueChange = { email = it }, label = { Text("E-mail (opcional)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Salvar em", style = MaterialTheme.typography.labelLarge)
            PickerButton(
                label = account?.label ?: "…",
                options = accounts.map { it.label },
                onPick = { account = accounts[it] },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PickerButton(label: String, options: List<String>, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.then(modifier)) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Filled.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, o ->
                DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onPick(i) })
            }
        }
    }
}
