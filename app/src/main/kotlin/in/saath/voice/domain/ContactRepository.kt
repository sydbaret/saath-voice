package `in`.saath.voice.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class StaleContact : IllegalStateException()
class UnreadableContacts : IllegalStateException()

/** Local-only, untrusted legacy data. Never use a repair as a voice target until reviewed. */
data class ContactRepair(
    val key: String,
    val draft: Contact,
    val source: String,
    val wholeDocument: Boolean = false
)

interface ContactRepository {
    /** Emits the first persisted snapshot after any pending migration, then each change. */
    val contacts: Flow<List<Contact>>
    /** Synchronous snapshot for voice callbacks. Never reads storage on the main thread. */
    fun loadAll(): List<Contact>
    suspend fun save(contact: Contact)

    /** Compare the original snapshot and validate the replacement against the current directory. */
    suspend fun saveEdit(
        original: Contact?, replacement: Contact, repairKey: String?,
        validate: (List<Contact>) -> Unit
    )
    val repairs: Flow<List<ContactRepair>> get() = flowOf(emptyList())
    suspend fun startRecovery()

    /** A confirmation must still describe the record(s) when the writer acquires the lock. */
    suspend fun delete(contactId: String, expected: Contact? = null): Int
    suspend fun clear(expected: List<Contact>? = null)
}
