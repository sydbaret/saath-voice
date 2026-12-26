package `in`.saath.voice.data.local

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.room.withTransaction
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepair
import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.domain.DuplicateWhatsAppNumber
import `in`.saath.voice.domain.StaleContact
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class RoomContactRepository(
    private val database: ContactDatabase,
    private val legacy: SharedPreferences
) : ContactRepository {
    private val dao = database.contacts()
    private val snapshots = MutableStateFlow<List<Contact>?>(null)
    private val pending = MutableStateFlow<List<ContactRepair>>(emptyList())
    private val lock = Mutex()

    override val contacts: Flow<List<Contact>> = flow {
        initialize()
        emitAll(snapshots.filterNotNull())
    }
    override val repairs = pending.asStateFlow()
    override fun loadAll(): List<Contact> = snapshots.value.orEmpty()
    override suspend fun startRecovery() = initialize(allowUnreadable = true)

    private suspend fun initialize(allowUnreadable: Boolean = false) {
        if (snapshots.value != null) return
        withContext(Dispatchers.IO) {
            lock.withLock {
                if (snapshots.value != null) return@withLock
                val imported = dao.imported()
                val priorKeys = dao.pendingRepairs().toSet()
                if (!imported || priorKeys.isNotEmpty()) {
                    val source = LegacyImport(
                        legacy, imported || allowUnreadable,
                        if (imported) emptyList() else dao.existingIds(), priorKeys
                    )
                    if (!imported) database.withTransaction {
                        dao.importRows(source.valid)
                        source.repairs.forEach { dao.markImported(CompletedImport(it.key)) }
                        dao.markImported(CompletedImport("contact_prefs"))
                    }
                    pending.value = source.repairs.filter { !imported || it.key in priorKeys }
                }
                if (pending.value.isEmpty() && priorKeys.isEmpty()) clearLegacy()
                snapshots.value = Collections.unmodifiableList(dao.all().map(ContactRow::toContact))
            }
        }
    }

    override suspend fun save(contact: Contact) {
        write(contact, null, null, null)
    }

    override suspend fun saveEdit(
        original: Contact?, replacement: Contact, repairKey: String?, validate: (List<Contact>) -> Unit
    ) {
        write(replacement, original, repairKey, validate)
    }

    private suspend fun write(
        replacement: Contact, original: Contact?, repairKey: String?, validate: ((List<Contact>) -> Unit)?
    ) {
        update { current ->
            val row = replacement.toRow()
            val persisted = row.toContact()
            val next = current.toMutableList()
            val index = next.indexOfFirst { it.id == persisted.id }
            if (index < 0) next.add(persisted) else next[index] = persisted
            database.withTransaction {
                if (validate != null) {
                    if (dao.find(row.id)?.toContact() != original ||
                        (original != null && original.id != row.id)) throw StaleContact()
                    validate(next)
                }
                if (row.whatsAppNumber != null && dao.numberInUse(row.whatsAppNumber, row.id)) {
                    throw DuplicateWhatsAppNumber()
                }
                if (repairKey != null) {
                    if (!repairKey.startsWith("repair:") || dao.finishRepair(repairKey) != 1) throw StaleContact()
                }
                dao.save(row)
            }
            if (repairKey != null) {
                pending.value = pending.value.filterNot { it.key == repairKey }
                if (pending.value.isEmpty()) clearLegacy()
            }
            Unit to next
        }
    }

    override suspend fun delete(contactId: String) = update { current ->
        dao.delete(contactId) to current.filterNot { it.id == contactId }
    }

    override suspend fun clear() = update {
        dao.clear() to emptyList<Contact>()
    }

    // Once a write starts, publish the committed state even if its Activity was closed.
    // The singleton repository is the sole writer. Reuse unchanged normalized contacts.
    private suspend fun <T> update(change: suspend (List<Contact>) -> Pair<T, List<Contact>>): T {
        initialize()
        return withContext(Dispatchers.IO) {
            lock.withLock {
                withContext(NonCancellable) {
                    val (result, next) = change(checkNotNull(snapshots.value))
                    snapshots.value = Collections.unmodifiableList(next)
                    result
                }
            }
        }
    }

    private fun clearLegacy() {
        legacy.edit {
            remove("contacts_json").remove("exact_name").remove("spoken_name")
                .remove("hindi_pron").remove("bengali_pron")
        }
    }
}
