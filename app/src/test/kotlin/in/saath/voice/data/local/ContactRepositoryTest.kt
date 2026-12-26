package `in`.saath.voice.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.DuplicateWhatsAppNumber
import `in`.saath.voice.domain.StaleContact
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

    @Test fun legacyFieldsAndMalformedRowsCannotActivateNumberLinks() = runTest {
        val stored = Contact("Stored")
        database.contacts().save(stored.toRow().copy(whatsAppNumber = "+12025550112?text=hi"))
        prefs.edit().putString("contacts_json", """[
            {"id":"old","exactName":"Imported","whatsAppNumber":"+12025550113"}
        ]""").commit()
        val rows = repository.contacts.first()
        assertEquals(listOf(stored, Contact("Imported", id = "old")), rows)
        val invalid = stored.copy(whatsAppNumber = "12025550112")
        assertTrue(runCatching { repository.save(invalid) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(rows, repository.loadAll())
    }

    @Test fun onlyOneConcurrentWriterCanClaimANumberAndDeletionReleasesIt() = runTest {
        val first = Contact("First", whatsAppNumber = "+12025550114")
        val second = Contact("Second", whatsAppNumber = first.whatsAppNumber)
        val results = listOf(first, second).map { contact ->
            async { runCatching { repository.save(contact) } }
        }.awaitAll()
        assertTrue(results.single { it.isFailure }.exceptionOrNull() is DuplicateWhatsAppNumber)
        val owner = repository.loadAll().single()
        assertEquals(owner, database.contacts().all().single().toContact())
        val other = if (owner == first) second else first
        repository.delete(owner.id)
        repository.save(other)
        assertEquals(other, RoomContactRepository(database, prefs).contacts.first().single())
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

    @Test fun mixedLegacyImportAndReviewedRepairsSurviveReopeningTheFile() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val filename = "migration-${java.util.UUID.randomUUID()}.db"
        fun reopen() {
            database.close()
            database = Room.databaseBuilder(context, ContactDatabase::class.java, filename).build()
            repository = RoomContactRepository(database, prefs)
        }
        val source = """[
            {"id":"first","exactName":"Primary","nicknames":"First"},
            {"id":"first","exactName":"Duplicate"},
            {"exactName":"   ","spokenName":"Only voice"},
            {"exactName":"Broken","nicknames":"[{"},
            {"id":"last","exactName":"Last"}
        ]"""
        prefs.edit().putString("contacts_json", source).putString("spoken_name", "Fragment").commit()
        try {
            reopen()
            assertEquals(listOf("Primary", "Last"), repository.contacts.first().map { it.exactName })
            val repairs = repository.repairs.first()
            assertEquals(4, repairs.size)
            assertEquals("Fragment", repairs.last().draft.spokenName)
            assertEquals("Only voice", repairs[1].draft.spokenName)
            assertTrue(repairs[2].source.contains("[{"))
            assertEquals(source, prefs.getString("contacts_json", null))
            assertNotEquals("first", repairs.first().draft.id)
            repository.delete("first")
            repository.saveEdit(null, repairs.first().draft, repairs.first().key) {}
            reopen()
            assertEquals(listOf("Last", "Duplicate"), repository.contacts.first().map { it.exactName })
            assertEquals(repairs.drop(1).map { it.key }, repository.repairs.first().map { it.key })
            assertEquals(source, prefs.getString("contacts_json", null))
            repository.repairs.first().forEachIndexed { i, repair ->
                repository.saveEdit(null, repair.draft.copy(exactName = "Reviewed $i"), repair.key) {}
            }
            assertFalse(prefs.contains("contacts_json"))
            assertFalse(prefs.contains("spoken_name"))
            reopen()
            assertEquals(5, repository.contacts.first().size)
            assertTrue(repository.repairs.first().isEmpty())
            assertNull(repository.loadAll().find { it.id == "first" })
        } finally {
            database.close()
            context.deleteDatabase(filename)
        }
    }

    @Test fun existingRoomIdWinsOverImportedIdEvenAfterReopening() = runTest {
        val existing = Contact("Existing", id = "same")
        database.contacts().save(existing.toRow())
        prefs.edit().putString("contacts_json", """[{"exactName":"Incoming","id":"same"}]""").commit()
        assertEquals(existing, repository.contacts.first().single())
        assertEquals("Incoming", repository.repairs.first().single().draft.exactName)
        repository = RoomContactRepository(database, prefs)
        assertEquals(existing, repository.contacts.first().single())
        val collision = repository.repairs.first().single()
        assertNotEquals(existing.id, collision.draft.id)
        repository.saveEdit(null, collision.draft, collision.key) {}
        assertEquals(listOf("Existing", "Incoming"), repository.loadAll().map { it.exactName })
    }

    @Test fun olderLenientRoomRowsStayReadableWhileMalformedIncomingArraysRequireReview() = runTest {
        val existing = Contact("Existing").toRow().copy(nicknames = "[nickname,42]")
        database.contacts().save(existing)
        prefs.edit().putString("contacts_json", """[{"exactName":"Damaged","nicknames":"[nickname,42]"}]""").commit()
        assertEquals(listOf("nickname", "42"), repository.contacts.first().single().nicknamesList)
        assertEquals("Damaged", repository.repairs.first().single().draft.exactName)
        assertTrue(prefs.contains("contacts_json"))
    }

    @Test fun unreadableDocumentRequiresExplicitRecoveryAndSurvivesRejection() = runTest {
        prefs.edit().putString("contacts_json", "[{").commit()
        repository.startRecovery()
        assertTrue(repository.contacts.first().isEmpty())
        val damaged = repository.repairs.first().single()
        assertEquals("[{", damaged.source)
        val replacement = Contact("Repaired")
        val failed = runCatching {
            repository.saveEdit(null, replacement, damaged.key) { error("Validation failed") }
        }
        assertTrue(failed.isFailure)
        assertEquals("[{", prefs.getString("contacts_json", null))
        assertTrue(database.contacts().all().isEmpty())
        assertEquals(listOf(damaged.key), database.contacts().pendingRepairs())
        repository = RoomContactRepository(database, prefs)
        repository.save(Contact("Separate"))
        assertEquals("[{", repository.repairs.first().single().source)
        repository.saveEdit(null, replacement, damaged.key) {}
        assertEquals(listOf("Separate", "Repaired"), repository.loadAll().map { it.exactName })
        assertTrue(repository.repairs.first().isEmpty())
    }

    @Test fun concurrentChangesCannotOverwriteOrResurrectAnEditedRecord() = runTest {
        val initial = Contact("A")
        repository.save(initial)
        val writes = listOf("First", "Second").map { name ->
            async {
                runCatching { repository.saveEdit(initial, initial.copy(exactName = name), null) {} }
            }
        }.awaitAll()
        assertEquals(1, writes.count { it.isSuccess })
        assertTrue(writes.single { it.isFailure }.exceptionOrNull() is StaleContact)
        val current = repository.loadAll().single()
        assertEquals(current, database.contacts().all().single().toContact())
        repository.delete(current.id)
        val stale = runCatching { repository.saveEdit(current, initial, null) {} }
        assertTrue(stale.exceptionOrNull() is StaleContact)
        assertTrue(database.contacts().all().isEmpty())
        assertTrue(repository.loadAll().isEmpty())
    }

    @Test fun staleDeletionIsRejectedEvenIfTheListObserverHasNotRefreshed() = runTest {
        val first = person()
        repository.save(first)
        val atConfirmation = repository.loadAll()
        val replacement = first.copy(exactName = "New")
        repository.save(replacement)
        assertTrue(runCatching { repository.delete(first.id, first) }.exceptionOrNull() is StaleContact)
        val added = Contact("Added")
        repository.save(added)
        assertTrue(runCatching { repository.clear(atConfirmation) }.exceptionOrNull() is StaleContact)
        assertEquals(listOf(replacement, added), RoomContactRepository(database, prefs).contacts.first())
        repository.clear(repository.loadAll())
        assertTrue(database.contacts().all().isEmpty())
    }

    @Test fun directoryChangesReuseExistingNormalizedTermsAtThreeAddressBookSizes() = runTest {
        for (size in listOf(10, 100, 1000)) {
            database.close()
            val app = ApplicationProvider.getApplicationContext<Context>()
            database = Room.inMemoryDatabaseBuilder(app, ContactDatabase::class.java).build()
            val rows = (1..size).joinToString(prefix = "[", postfix = "]") {
                """{"id":"$it","exactName":"Person  $it","spokenName":"Alias $it"}"""
            }
            prefs.edit().putString("contacts_json", rows).commit()
            repository = RoomContactRepository(database, prefs)
            val before = repository.contacts.first()
            assertEquals(size, before.size)
            assertEquals("person $size", before.last().searchTerms.first())
            repository.save(before.first().copy(exactName = "Changed"))
            val after = repository.loadAll()
            assertSame(before.last(), after.last())
            assertEquals("Changed", after.first().exactName)
        }
    }
}
