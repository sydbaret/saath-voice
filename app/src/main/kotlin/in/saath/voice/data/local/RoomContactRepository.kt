package `in`.saath.voice.data.local

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.room.withTransaction
import com.google.gson.Gson
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import java.util.Collections
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class RoomContactRepository(
    private val database: ContactDatabase,
    private val legacy: SharedPreferences
) : ContactRepository {
    private val dao = database.contacts()
    private val snapshots = MutableStateFlow<List<Contact>?>(null)
    private val lock = Mutex()

    override val contacts: Flow<List<Contact>> = flow {
        if (snapshots.value == null) update { Unit }
        emitAll(snapshots.filterNotNull())
    }

    override fun loadAll(): List<Contact> = snapshots.value.orEmpty()

    override suspend fun save(contact: Contact) {
        update { dao.save(contact.toRow()) }
    }

    override suspend fun delete(contactId: String) = update { dao.delete(contactId) }
    override suspend fun clear() = update { dao.clear() }

    // This is the only writer. Publish an immutable snapshot only after the commit succeeds.
    private suspend fun <T> update(change: suspend () -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            if (snapshots.value == null) importLegacy()
            val (result, rows) = database.withTransaction {
                change() to dao.all().map(ContactRow::toContact)
            }
            snapshots.value = Collections.unmodifiableList(rows)
            result
        }
    }

    private suspend fun importLegacy() {
        database.withTransaction {
            if (dao.imported()) return@withTransaction
            val rows = mutableListOf<ContactRow>()
            val json = legacy.getString("contacts_json", null)
            if (!json.isNullOrBlank()) {
                // Fail the transaction on malformed data. Never replace unreadable contacts with [].
                val people = requireNotNull(Gson().fromJson(json, Array<LegacyContact>::class.java))
                people.mapTo(rows) { it.toRow() }
            }
            legacy.getString("exact_name", null)?.takeIf { it.isNotBlank() }?.let { exact ->
                rows += Contact(exact, legacy.getString("spoken_name", "").orEmpty(),
                    legacy.getString("hindi_pron", "").orEmpty(),
                    legacy.getString("bengali_pron", "").orEmpty()).toRow()
            }
            rows.forEach { it.toContact() } // Validate nickname data before removing the source.
            dao.importRows(rows)
            dao.markImported(CompletedImport("contact_prefs"))
        }
        legacy.edit {
            remove("contacts_json").remove("exact_name").remove("spoken_name")
                .remove("hindi_pron").remove("bengali_pron")
        }
    }
}
