package `in`.saath.voice.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import `in`.saath.voice.domain.Contact
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContactRepositoryTest {
    private lateinit var database: ContactDatabase
    private lateinit var prefs: SharedPreferences
    private lateinit var repository: RoomContactRepository

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ContactDatabase::class.java).build()
        prefs = context.getSharedPreferences("contact_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        repository = RoomContactRepository(database, prefs)
    }

    @After fun close() = database.close()

    private fun person() = Contact("Rishu Majumdar", "Rishu", "रिशु", "রিশু")

    @Test fun load_whenEmpty_returnsNull() = runTest {
        assertNull(repository.contacts.first().firstOrNull())
    }

    @Test fun loadAll_whenEmpty_returnsEmptyList() = runTest {
        assertEquals(0, repository.contacts.first().size)
        assertEquals(0, repository.loadAll().size)
    }

    @Test fun saveAndLoad_contactPersists() = runTest {
        val contact = person().copy(nicknamesList = listOf("Rishi"))
        repository.save(contact)
        val loaded = RoomContactRepository(database, prefs).contacts.first().single()
        assertNotNull(loaded)
        assertEquals("Rishu Majumdar", loaded.exactName)
        assertEquals(contact.id, loaded.id)
        assertEquals(listOf("Rishi"), loaded.nicknamesList)
    }

    @Test fun saveMultiple_andLoadAll() = runTest {
        repository.save(person())
        repository.save(Contact("Alice", "Ali", "", ""))
        assertEquals(2, repository.loadAll().size)
        assertEquals(listOf("Rishu Majumdar", "Alice"), repository.contacts.first().map { it.exactName })
    }

    @Test fun updateContact_byId() = runTest {
        val contact = person()
        repository.save(contact)
        val updated = contact.copy(exactName = "Rishu Updated")
        assertEquals("Rishu Majumdar", repository.loadAll().single().exactName)
        repository.save(updated)
        val loaded = repository.loadAll().single { it.id == contact.id }
        assertNotNull(loaded)
        assertEquals("Rishu Updated", loaded.exactName)
        assertEquals(loaded.exactName, database.contacts().all().single().exactName)
    }

    @Test fun deleteContact() = runTest {
        val contact = person()
        repository.save(contact)
        assertEquals(1, repository.delete(contact.id))
        assertNull(repository.loadAll().find { it.id == contact.id })
        assertEquals(0, repository.delete(contact.id))
    }

    @Test fun clear_removesAll() = runTest {
        repository.save(person())
        repository.clear()
        assertNull(repository.contacts.first().firstOrNull())
        assertEquals(0, repository.loadAll().size)
        assertTrue(database.contacts().all().isEmpty())
    }

    @Test fun duplicateHandling_replacesExisting() = runTest {
        val contact = person()
        repository.save(contact)
        repository.save(contact)
        assertEquals(1, repository.loadAll().size)
        assertEquals(1, database.contacts().all().size)
    }

    @Test fun concurrentSavesKeepBothContacts() = runTest {
        listOf(person(), Contact("Alice", "Ali", "", "")).map {
            async { repository.save(it) }
        }.awaitAll()
        assertEquals(setOf("Alice", "Rishu Majumdar"), repository.loadAll().map { it.exactName }.toSet())
    }

    @Test fun importBothFormatsAndNeverReplayAfterDeletion() = runTest {
        val old = """[{"id":"42","exactName":"Mina","nicknames":"Min,Mimi","relationships":"sister"}]"""
        prefs.edit().putString("contacts_json", old).putString("exact_name", "Devi")
            .putString("spoken_name", "Ma").putString("hindi_pron", "माँ").commit()
        val people = repository.contacts.first()
        assertEquals(2, people.size)
        assertEquals("42", people.first().id)
        assertEquals("sister", people.first().relationships)
        assertEquals(listOf("Min","Mimi"), people.first().nicknamesList)
        assertEquals("माँ", people.last().hindiPronunciation)
        assertFalse(prefs.contains("exact_name"))
        repository.clear()
        // Simulate interruption after committing the import but before cleaning preferences.
        prefs.edit().putString("contacts_json", old).commit()
        assertTrue(RoomContactRepository(database, prefs).contacts.first().isEmpty())
    }

    @Test fun brokenImportPreservesSourceAndCanRetry() = runTest {
        prefs.edit().putString("contacts_json", "[{").commit()
        val failure = runCatching { repository.contacts.first() }.exceptionOrNull()
        assertNotNull(failure)
        assertEquals("[{", prefs.getString("contacts_json", null))
        assertFalse(database.contacts().imported())
        prefs.edit().putString("contacts_json", """[{"exactName":"Devi"}]""").commit()
        assertEquals("Devi", repository.contacts.first().single().exactName)
    }
}
