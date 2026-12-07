package com.fortlink.callrouter.data

import android.Manifest
import android.content.ContentProviderOperation
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.util.LruCache
import com.fortlink.callrouter.util.PhoneNumbers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

data class PhoneEntry(val number: String, val label: String)

data class Contact(
    val id: Long,
    val lookupKey: String,
    val name: String,
    val photoUri: String?,
    val starred: Boolean,
    val phones: List<PhoneEntry>,
)

/** Conta onde o contato novo será salvo (Google, aparelho etc.). null/null = só no aparelho. */
data class ContactAccount(val type: String?, val name: String?) {
    val label: String
        get() = when {
            type == null -> "Somente no aparelho"
            type.contains("google") -> "Google · $name"
            else -> name ?: type
        }
}

enum class PhoneType(val label: String, val androidType: Int) {
    MOBILE("Celular", Phone.TYPE_MOBILE),
    HOME("Residencial", Phone.TYPE_HOME),
    WORK("Trabalho", Phone.TYPE_WORK),
    OTHER("Outro", Phone.TYPE_OTHER),
}

class ContactsRepository(private val context: Context) {

    private val resolver = context.contentResolver
    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    val contacts: StateFlow<List<Contact>> = _contacts
    private val _index = MutableStateFlow(ContactSearchIndex.EMPTY)
    /** Índice de busca, montado fora da thread da tela a cada carga (BUG-008). */
    val index: StateFlow<ContactSearchIndex> = _index
    private val nameCache = LruCache<String, String>(200)

    fun canRead() = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    suspend fun refresh() = withContext(Dispatchers.IO) {
        if (!canRead()) return@withContext
        val byId = LinkedHashMap<Long, Contact>()
        val projection = arrayOf(
            Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME_PRIMARY, Phone.PHOTO_THUMBNAIL_URI,
            Phone.STARRED, Phone.NUMBER, Phone.TYPE, Phone.LABEL,
        )
        resolver.query(
            Phone.CONTENT_URI, projection, null, null,
            "${Phone.DISPLAY_NAME_PRIMARY} COLLATE LOCALIZED ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val number = c.getString(5) ?: continue
                val label = Phone.getTypeLabel(context.resources, c.getInt(6), c.getString(7)).toString()
                val existing = byId[id]
                val entry = PhoneEntry(number, label)
                if (existing == null) {
                    byId[id] = Contact(
                        id = id, lookupKey = c.getString(1) ?: "", name = c.getString(2) ?: number,
                        photoUri = c.getString(3), starred = c.getInt(4) == 1, phones = listOf(entry),
                    )
                } else if (existing.phones.none { PhoneNumbers.sameNumber(it.number, number) }) {
                    byId[id] = existing.copy(phones = existing.phones + entry)
                }
            }
        }
        val sorted = PhoneNumbers.sortedForIndex(byId.values.toList()) { it.name }
        _index.value = ContactSearchIndex(sorted)
        _contacts.value = sorted
    }

    fun byId(id: Long): Contact? = _contacts.value.firstOrNull { it.id == id }

    /** Nome do contato para um número (rápido, com cache). */
    fun lookupName(number: String): String? {
        if (number.isBlank() || !canRead()) return null
        nameCache.get(number)?.let { return it.ifEmpty { null } }
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        val name = try {
            resolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (e: Exception) {
            null
        }
        nameCache.put(number, name ?: "")
        return name
    }

    /** Contas existentes no aparelho onde dá para salvar contatos. */
    suspend fun accounts(): List<ContactAccount> = withContext(Dispatchers.IO) {
        val set = LinkedHashSet<ContactAccount>()
        if (canRead()) {
            resolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts.ACCOUNT_TYPE, ContactsContract.RawContacts.ACCOUNT_NAME),
                "${ContactsContract.RawContacts.DELETED}=0", null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val type = c.getString(0)
                    if (type != null && isWritableAccountType(type)) set.add(ContactAccount(type, c.getString(1)))
                }
            }
        }
        val list = set.sortedByDescending { it.type!!.contains("google") }
        list + ContactAccount(null, null)
    }

    companion object {
        /** Contas de apps de mensagem e do chip não servem para salvar contato novo. */
        private val BLOCKED = listOf("whatsapp", "telegram", "signal", "viber", "skype", "duo", "sim", "icc")

        fun isWritableAccountType(type: String): Boolean {
            val t = type.lowercase()
            return BLOCKED.none { t.contains(it) }
        }
    }

    /** Cria um contato novo. Devolve o id do contato ou null em caso de erro. */
    suspend fun create(
        name: String,
        phones: List<Pair<String, PhoneType>>,
        email: String?,
        account: ContactAccount,
    ): Boolean = withContext(Dispatchers.IO) {
        val ops = ArrayList<ContentProviderOperation>()
        ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, account.type)
            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, account.name)
            .build()
        ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(ContactsContract.Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
            .withValue(StructuredName.DISPLAY_NAME, name.trim())
            .build()
        phones.filter { it.first.isNotBlank() }.forEach { (number, type) ->
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                .withValue(Phone.NUMBER, number.trim())
                .withValue(Phone.TYPE, type.androidType)
                .build()
        }
        if (!email.isNullOrBlank()) {
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE, Email.CONTENT_ITEM_TYPE)
                .withValue(Email.ADDRESS, email.trim())
                .withValue(Email.TYPE, Email.TYPE_HOME)
                .build()
        }
        val ok = try {
            resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        } catch (e: Exception) {
            false
        }
        if (ok) {
            nameCache.evictAll()
            refresh()
        }
        ok
    }
}
