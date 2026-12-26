package `in`.saath.voice.domain

import kotlinx.coroutines.flow.Flow

interface ContactRepository {
    /** Emits the first persisted snapshot after any pending migration, then each change. */
    val contacts: Flow<List<Contact>>
    /** Synchronous snapshot for voice callbacks. Never reads storage on the main thread. */
    fun loadAll(): List<Contact>
    suspend fun save(contact: Contact)
    suspend fun delete(contactId: String): Int
    suspend fun clear()
}
