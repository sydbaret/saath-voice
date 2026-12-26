package `in`.saath.voice.ui

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.gson.JsonParser
import java.io.File
import `in`.saath.voice.R
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.data.local.ContactDatabase
import `in`.saath.voice.data.local.RoomContactRepository
import `in`.saath.voice.data.local.toRow
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.command.CommandParser
import `in`.saath.voice.domain.command.Resolution
import `in`.saath.voice.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContactEditorPersistenceTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val file = "editor-test.db"
    private lateinit var database: ContactDatabase
    private lateinit var people: RoomContactRepository
    private lateinit var parser: CommandParser

    @Before fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        open()
    }

    private fun open() {
        database = Room.databaseBuilder(context, ContactDatabase::class.java, file).build()
        people = RoomContactRepository(database, context.getSharedPreferences("editor-test", Context.MODE_PRIVATE))
        parser = CommandParser(people, SpeechConfiguration(context))
    }

    private suspend fun reopen() {
        database.close()
        open()
        people.contacts.first()
    }

    @After fun tearDown() {
        database.close()
        context.deleteDatabase(file)
        Dispatchers.resetMain()
    }

    private suspend fun editor(id: String? = null, saved: SavedStateHandle = SavedStateHandle()): ContactEditorViewModel {
        val vm = ContactEditorViewModel(id, people, mock(SpeechRecognizer::class.java), parser, saved)
        assertTrue(vm.state.first { it != EditorState.Loading } is EditorState.Editing)
        return vm
    }

    private suspend fun ContactEditorViewModel.submit(draft: ContactDraft): EditorState {
        change(draft)
        save()
        return state.first { it !is EditorState.Editing || !it.saving || it.error != null }
    }

    @Test fun correctedCreationSurvivesDatabaseAndEditorReopen() = runTest {
        val existing = Contact("Existing", nicknamesList = listOf("Taken"))
        people.save(existing)
        val vm = editor()
        val draft = ContactDraft("Taken", spokenName = "Short")
        assertEquals(EditorState.Editing(draft, error = R.string.nickname_conflict), vm.submit(draft))
        assertEquals(listOf(existing), people.loadAll())
        val corrected = draft.copy(exactName = "Corrected")
        assertEquals(EditorState.Saved, vm.submit(corrected))
        val id = people.loadAll().last().id
        reopen()
        assertEquals(2, people.loadAll().size)
        assertEquals(EditorState.Editing(corrected), editor(id).state.value)
        assertEquals(id, parser.resolve("call Short").matches.single().id)
    }

    @Test fun nicknameEditsPreserveThePortraitUntilExplicitRemoval() = runTest {
        val portrait = "dGh1bWJuYWls" // Opaque synthetic thumbnail payload.
        val draft = ContactDraft("Maya", portrait = portrait)
        assertEquals(EditorState.Saved, editor().submit(draft))
        reopen()
        val person = people.loadAll().single()
        assertEquals(portrait, person.portrait)
        val teaching = editor(person.id)
        val loaded = (teaching.state.value as EditorState.Editing).draft
        assertEquals(draft, loaded)
        assertEquals(EditorState.Saved, teaching.submit(loaded.copy(newNickname = "Mimi")))
        reopen()
        assertEquals(portrait, people.loadAll().single().portrait)
        val editing = editor(person.id)
        val latest = (editing.state.value as EditorState.Editing).draft
        assertEquals(EditorState.Saved, editing.submit(latest.copy(portrait = null)))
        reopen()
        assertNull(people.loadAll().single().portrait)
        assertEquals(listOf("Mimi"), people.loadAll().single().nicknamesList)
    }

    @Test fun taughtPronunciationWorksAfterRestartRenameReplacementAndDeletion() = runTest {
        val person = Contact("First")
        people.save(person)
        val taught = ContactDraft("First", languageVariations = "Nilu")
        assertEquals(EditorState.Saved, editor(person.id).submit(taught))
        reopen()
        val result = parser.resolve("call Nilu")
        assertEquals(Resolution.UNIQUE, result.outcome)
        assertEquals(person.id, result.matches.single().id)
        val rename = editor(person.id)
        val loaded = (rename.state.value as EditorState.Editing).draft
        assertEquals(EditorState.Saved, rename.submit(loaded.copy(exactName = "Renamed")))
        reopen()
        assertEquals("Renamed", parser.resolve("open chat Nilu").matches.single().exactName)
        assertTrue(parser.resolve("call First").matches.isEmpty())
        val replacement = taught.copy(exactName = "Renamed", languageVariations = "নীলু, नीलू, Neel   Blue")
        assertEquals(EditorState.Saved, editor(person.id).submit(replacement))
        reopen()
        assertTrue(parser.resolve("call Nilu").matches.isEmpty())
        for (utterance in listOf("নীলুকে কল করো", "नीलू को वीडियो कॉल करो", "find neel blue")) {
            assertEquals(utterance, person.id, parser.resolve(utterance).matches.single().id)
        }
        people.delete(person.id)
        reopen()
        assertTrue(parser.resolve("call Neel Blue").matches.isEmpty())
    }

    @Test fun twoEditorsCannotApproveTheSamePronunciation() = runTest {
        val first = editor()
        val second = editor()
        assertEquals(EditorState.Saved, first.submit(ContactDraft("First", languageVariations = "Bright Star")))
        val other = ContactDraft("Second", languageVariations = "bright   star")
        val conflict = second.submit(other) as EditorState.Editing
        assertEquals(R.string.nickname_conflict, conflict.error)
        assertFalse(conflict.saving)
        assertEquals(EditorState.Saved, second.submit(other.copy(languageVariations = "Moon")))
        reopen()
        assertEquals("First", parser.resolve("call bright star").matches.single().exactName)
        assertEquals("Second", parser.resolve("call Moon").matches.single().exactName)
    }

    @Test fun importedMetadataNeverActsAsARelationshipOrMasksARealAlias() = runTest {
        val prefs = context.getSharedPreferences("editor-test", Context.MODE_PRIVATE)
        prefs.edit().putString("contacts_json", """[
            {"id":"one","exactName":"First","languageVariations":"mother"},
            {"id":"two","exactName":"Second","languageVariations":"Mini","nicknames":"Mini"}
        ]""").commit()
        reopen()
        assertTrue(parser.resolve("call mother").matches.isEmpty())
        assertEquals("two", parser.resolve("call Mini").matches.single().id)
        val vm = editor("one")
        val draft = (vm.state.value as EditorState.Editing).draft
        assertEquals(EditorState.Saved, vm.submit(draft.copy(exactName = "Edited")))
        reopen()
        assertEquals("mother", people.loadAll().first().languageVariations)
        assertTrue(parser.resolve("কল মা").matches.isEmpty())
    }

    private fun upgrade(version: Int, row: String) {
        database.close()
        val schema = File("schemas/${ContactDatabase::class.java.name}/$version.json")
        val entities = JsonParser.parseString(schema.readText()).asJsonObject
            .getAsJsonObject("database").getAsJsonArray("entities")
        context.openOrCreateDatabase(file, Context.MODE_PRIVATE, null).use { db ->
            for (item in entities) {
                val table = item.asJsonObject
                fun create(sql: String) = db.execSQL(sql.replace("${'$'}{TABLE_NAME}", table["tableName"].asString))
                create(table["createSql"].asString)
                table.getAsJsonArray("indices")?.forEach { create(it.asJsonObject["createSql"].asString) }
            }
            db.execSQL("INSERT INTO completed_imports VALUES ('contact_prefs')")
            db.execSQL("INSERT INTO contacts VALUES ($row)")
            db.version = version
        }
        context.getSharedPreferences("editor-test", Context.MODE_PRIVATE).edit()
            .putString("contacts_json", """[{"exactName":"Deleted"}]""").commit()
        open()
    }

    @Test fun versionOneUpgradeKeepsOpaqueTextAndImportMarkersThenAllowsFreshTeaching() = runTest {
        upgrade(1, "'id', 'First', 'Short', 'एक', 'এক', 'Mini', 'friend', 'Old Text'")
        val original = people.contacts.first().single()
        assertEquals(Contact("First", "Short", "एक", "এক", "id", "friend", listOf("Mini"), "Old Text"), original)
        assertTrue(parser.resolve("call Old Text").matches.isEmpty())
        assertEquals("id", parser.resolve("call Mini").matches.single().id)
        val vm = editor("id")
        val draft = (vm.state.value as EditorState.Editing).draft
        assertEquals(EditorState.Saved, vm.submit(draft.copy(spokenName = "Shorter")))
        reopen()
        assertEquals(original.copy(spokenName = "Shorter"), people.loadAll().single())
        assertTrue(parser.resolve("call Old Text").matches.isEmpty())
        val edit = editor("id")
        val latest = (edit.state.value as EditorState.Editing).draft
        assertEquals(EditorState.Saved, edit.submit(latest.copy(languageVariations = "Fresh")))
        reopen()
        assertEquals(Resolution.UNIQUE, parser.resolve("call Fresh").outcome)
        assertEquals("id", parser.resolve("call Fresh").matches.single().id)
    }

    @Test fun versionTwoKeepsApprovedPronunciationsAndNeverInfersANumber() = runTest {
        upgrade(2, "'id', 'First', '+12025550112', 'एक', 'এক', 'Mini', 'friend', 'Fresh', 1")
        val expected = Contact("First", "+12025550112", "एक", "এক", "id", "friend", listOf("Mini"), "Fresh", true)
        assertEquals(expected, people.contacts.first().single())
        assertEquals("id", parser.resolve("call Fresh").matches.single().id)
        val vm = editor("id")
        val draft = (vm.state.value as EditorState.Editing).draft
        val linked = draft.copy(whatsAppNumber = "+12025550113")
        val review = vm.submit(linked) as EditorState.Editing
        assertEquals(linked.whatsAppNumber, review.numberToReview)
        assertNull(people.loadAll().single().whatsAppNumber)
        vm.reviewNumber(review, true)
        assertEquals(EditorState.Saved, vm.state.first { it !is EditorState.Editing || !it.saving })
        reopen()
        assertEquals(expected.copy(whatsAppNumber = linked.whatsAppNumber), people.loadAll().single())
        assertFalse(linked.whatsAppNumber in people.loadAll().single().searchTerms)
    }

    @Test fun versionThreePreservesReviewedNumbersWhenAddingPortraits() = runTest {
        upgrade(3, "'id', 'Maya', '', 'माया', 'মায়া', 'Mini', 'friend', '', 0, '+12025550112'")
        val person = people.contacts.first().single()
        assertEquals("+12025550112", person.whatsAppNumber)
        assertNull(person.portrait)
        val vm = editor(person.id)
        val draft = (vm.state.value as EditorState.Editing).draft
        val thumbnail = "dGh1bWJuYWls"
        assertEquals(EditorState.Saved, vm.submit(draft.copy(portrait = thumbnail)))
        reopen()
        assertEquals(person.copy(portrait = thumbnail), people.contacts.first().single())
        assertEquals("id", parser.resolve("call Mini").matches.single().id)
    }

    @Test fun malformedRoomNicknameDoesNotBlockOtherPeopleAndNeedsReviewBeforeUse() = runTest {
        upgrade(1, "'id', 'First', 'Short', 'एक', 'এক', '[{', 'friend', 'Old Text'")
        val good = Contact("Second")
        database.contacts().save(good.toRow())
        assertEquals(listOf(good), people.contacts.first())
        assertTrue(parser.resolve("call Short").matches.isEmpty())
        val repair = people.repairs.first().single()
        assertTrue(repair.source.contains("[{"))
        people.clear()
        reopen()
        assertEquals("[{", database.contacts().find("id")?.nicknames)
        assertEquals(repair.key, people.repairs.first().single().key)
        val vm = editor(saved = SavedStateHandle(mapOf(ContactEditorViewModel.REPAIR_KEY to repair.key)))
        val draft = (vm.state.value as EditorState.Editing).draft
        assertEquals("Short", draft.spokenName)
        assertEquals(EditorState.Saved, vm.submit(draft.copy(newNickname = "New")))
        reopen()
        assertTrue(people.repairs.first().isEmpty())
        assertEquals(1, database.contacts().all().size)
        assertEquals("First", parser.resolve("call New").matches.single().exactName)
        assertTrue(parser.resolve("call Old Text").matches.isEmpty())
    }

    @Test fun incompleteRoomIdentitiesStayOutOfVoiceAndCanBeCorrected() = runTest {
        val incomplete = Contact("One", spokenName = "Ghost").toRow().copy(exactName = "   ")
        val noId = Contact("Two", spokenName = "Missing").toRow().copy(id = "")
        database.contacts().importRows(listOf(incomplete, noId))
        assertTrue(people.contacts.first().isEmpty())
        assertEquals(2, people.repairs.first().size)
        assertTrue(parser.resolve("call Ghost").matches.isEmpty())
        for (repair in people.repairs.first()) {
            val vm = editor(saved = SavedStateHandle(mapOf(ContactEditorViewModel.REPAIR_KEY to repair.key)))
            val draft = (vm.state.value as EditorState.Editing).draft
            assertEquals(EditorState.Saved, vm.submit(draft.copy(exactName = draft.exactName.ifBlank { "Fixed" })))
        }
        reopen()
        assertTrue(people.repairs.first().isEmpty())
        assertEquals("Fixed", parser.resolve("call Ghost").matches.single().exactName)
        assertTrue(parser.resolve("call Missing").matches.single().id.isNotBlank())
    }

    @Test fun duplicateNumberOnRepairRollsBackAndOriginalNumberNeedsFreshReview() = runTest {
        val oldNumber = "+12025550113"
        val reserved = "+12025550114"
        val damaged = Contact("One", whatsAppNumber = oldNumber).toRow().copy(nicknames = "[{")
        val existing = Contact("Two", whatsAppNumber = reserved)
        database.contacts().importRows(listOf(damaged, existing.toRow()))
        assertEquals(listOf(existing), people.contacts.first())
        val repair = people.repairs.first().single()
        val vm = editor(saved = SavedStateHandle(mapOf(ContactEditorViewModel.REPAIR_KEY to repair.key)))
        val original = (vm.state.value as EditorState.Editing).draft
        assertEquals(oldNumber, original.whatsAppNumber)
        val conflict = vm.submit(original.copy(whatsAppNumber = reserved)) as EditorState.Editing
        vm.reviewNumber(conflict, true)
        val rejected = vm.state.first { it !is EditorState.Editing || !it.saving } as EditorState.Editing
        assertEquals(R.string.whatsapp_number_taken, rejected.error)
        assertEquals(damaged, database.contacts().find(damaged.id))
        assertEquals(repair, people.repairs.first().single())
        val review = vm.submit(original) as EditorState.Editing
        assertEquals(oldNumber, review.numberToReview)
        vm.reviewNumber(review, true)
        assertEquals(EditorState.Saved, vm.state.first { it !is EditorState.Editing || !it.saving })
        reopen()
        assertTrue(people.repairs.first().isEmpty())
        assertEquals(2, people.loadAll().size)
        assertEquals(oldNumber, people.loadAll().single { it.exactName == "One" }.whatsAppNumber)
    }

    @Test fun invisibleContactNameCannotAuthorizeANumber() = runTest {
        val vm = editor()
        val draft = ContactDraft(" \u200d \u200c ", whatsAppNumber = "+12025550115")
        assertEquals(EditorState.Editing(draft, error = R.string.err_exact_name_required), vm.submit(draft))
        assertTrue(people.loadAll().isEmpty())
    }

    @Test fun anInvisibleMemberOfAnAliasListCannotPassValidation() = runTest {
        for (draft in listOf(ContactDraft("First", languageVariations = "Visible, \u200d"),
            ContactDraft("Second", relationship = "friend, \u200c"))) {
            val vm = editor()
            assertEquals(EditorState.Editing(draft, error = R.string.nickname_conflict), vm.submit(draft))
            assertTrue(people.loadAll().isEmpty())
        }
    }

    @Test fun aPronunciationCannotBorrowAnUnrelatedMatchFromTheSameDraft() = runTest {
        val owner = Contact("Nila")
        people.save(owner)
        val vm = editor(owner.id)
        val draft = ContactDraft("Nila", languageVariations = "my Nila")
        assertEquals(EditorState.Editing(draft, error = R.string.nickname_conflict), vm.submit(draft))
        assertEquals(EditorState.Saved, vm.submit(draft.copy(languageVariations = "Nilu")))
        assertEquals(EditorState.Saved, editor(owner.id).submit(ContactDraft("New", languageVariations = "Nilu")))
        reopen()
        assertEquals(owner.id, parser.resolve("call Nilu").matches.single().id)
    }

    @Test fun malformedNumbersStayEditableAndNeverBecomeDestinations() = runTest {
        val vm = editor()
        assertFalse(Contact.isValidWhatsAppNumber(null))
        assertFalse(Contact.isValidWhatsAppNumber(""))
        for (number in listOf(" ", "+", "12025550114", "+012025550114", "+1234567", "+1234567890123456",
                "+१२३४५६७८९", "+১২০২৫৫৫০১১৪", "+1 2025550114", "+12025550114\n", "+12025550114?text=hi")) {
            assertFalse(Contact.isValidWhatsAppNumber(number))
            val draft = ContactDraft("First", whatsAppNumber = number)
            assertEquals(EditorState.Editing(draft, error = R.string.whatsapp_number_invalid), vm.submit(draft))
            assertTrue(people.loadAll().isEmpty())
        }
        assertTrue(Contact.isValidWhatsAppNumber("+12345678"))
        assertTrue(Contact.isValidWhatsAppNumber("+123456789012345"))
    }

    @Test fun numberReviewBindsOneDraftAndDoesNotSurviveRecreationOrCancellation() = runTest {
        val saved = SavedStateHandle()
        val vm = editor(saved = saved)
        val first = ContactDraft("First", whatsAppNumber = "+12025550115")
        val shown = vm.submit(first) as EditorState.Editing
        vm.save()
        assertSame(shown, vm.state.value)
        vm.reviewNumber(shown, false)
        vm.reviewNumber(shown, true)
        assertEquals(EditorState.Editing(first), vm.state.value)
        val pending = vm.submit(first) as EditorState.Editing
        val corrected = first.copy(whatsAppNumber = "+12025550116")
        vm.change(corrected)
        vm.reviewNumber(pending, true)
        assertEquals(EditorState.Editing(corrected), vm.state.value)
        vm.save()
        val beforeRecreation = vm.state.value as EditorState.Editing
        val restored = editor(saved = saved)
        assertEquals(EditorState.Editing(corrected), restored.state.value)
        restored.reviewNumber(beforeRecreation, true)
        assertTrue(people.loadAll().isEmpty())
        val fresh = restored.submit(corrected) as EditorState.Editing
        assertEquals(corrected.whatsAppNumber, fresh.numberToReview)
        restored.reviewNumber(fresh, true)
        restored.reviewNumber(fresh, true)
        assertEquals(EditorState.Saved, restored.state.first { it !is EditorState.Editing || !it.saving })
        reopen()
        val id = people.loadAll().single().id
        assertEquals(EditorState.Editing(corrected), editor(id).state.value)
    }

    @Test fun renameReassignmentAndRemovalRequireReviewAndRejectStaleChanges() = runTest {
        val first = Contact("First", whatsAppNumber = "+12025550117")
        people.save(first)
        val rename = editor(first.id)
        val changed = ContactDraft("Changed", whatsAppNumber = first.whatsAppNumber!!)
        val dialog = rename.submit(changed) as EditorState.Editing
        assertEquals(first.whatsAppNumber, dialog.numberToReview)
        val other = editor(first.id)
        val newNumber = "+12025550118"
        val reassigned = other.submit(ContactDraft("First", whatsAppNumber = newNumber)) as EditorState.Editing
        assertEquals(newNumber, reassigned.numberToReview)
        other.reviewNumber(reassigned, true)
        assertEquals(EditorState.Saved, other.state.first { it !is EditorState.Editing || !it.saving })
        rename.reviewNumber(dialog, true)
        assertTrue((rename.state.first { it is EditorState.Editing && !it.saving } as EditorState.Editing).stale)
        val unlink = editor(first.id)
        val removal = unlink.submit(ContactDraft("First")) as EditorState.Editing
        assertEquals(newNumber, removal.numberToReview)
        assertEquals(first.copy(whatsAppNumber = newNumber), people.loadAll().single())
        unlink.reviewNumber(removal, true)
        assertEquals(EditorState.Saved, unlink.state.first { it !is EditorState.Editing || !it.saving })
        reopen()
        assertEquals(first.copy(whatsAppNumber = null), people.loadAll().single())
    }

    @Test fun namesakesNeedDistinctReviewedNumbersAndVoiceMustPresentBoth() = runTest {
        val first = Contact("Maya", whatsAppNumber = "+12025550123")
        people.save(first)
        val vm = editor()
        val draft = ContactDraft("Maya", whatsAppNumber = "+13105550123")
        val review = vm.submit(draft) as EditorState.Editing
        assertEquals(draft.whatsAppNumber, review.numberToReview)
        assertEquals(listOf(first), people.loadAll())
        vm.reviewNumber(review, true)
        assertEquals(EditorState.Saved, vm.state.first { it !is EditorState.Editing || !it.saving })
        reopen()
        val matches = parser.resolve("video call Maya")
        assertEquals(Resolution.MULTIPLE, matches.outcome)
        assertEquals(listOf(first.whatsAppNumber, draft.whatsAppNumber), matches.matches.map { it.whatsAppNumber })
        val third = editor()
        val duplicate = third.submit(draft) as EditorState.Editing
        third.reviewNumber(duplicate, true)
        val rejected = third.state.first { it !is EditorState.Editing || !it.saving } as EditorState.Editing
        assertEquals(R.string.whatsapp_number_taken, rejected.error)
        assertEquals(2, people.loadAll().size)
    }

    @Test fun concurrentEditorsCannotLinkTheSameNumberEvenAfterExplicitReview() = runTest {
        val first = editor()
        val second = editor()
        val draft = ContactDraft("First", whatsAppNumber = "+12025550119")
        val one = first.submit(draft) as EditorState.Editing
        val two = second.submit(draft.copy(exactName = "Second")) as EditorState.Editing
        first.reviewNumber(one, true)
        assertEquals(EditorState.Saved, first.state.first { it !is EditorState.Editing || !it.saving })
        second.reviewNumber(two, true)
        val conflict = second.state.first { it !is EditorState.Editing || !it.saving }
        assertEquals(two.copy(error = R.string.whatsapp_number_taken, numberToReview = null), conflict)
        assertEquals(EditorState.Saved, second.submit(ContactDraft("Second")))
        reopen()
        assertEquals(listOf(draft.whatsAppNumber, null), people.loadAll().map { it.whatsAppNumber })
    }

    @Test fun retainedLegacyEntriesNeedExplicitReviewAndStillCheckForConflicts() = runTest {
        val old = Contact("Original", languageVariations = "Old Sound")
        val owner = Contact("Owner", spokenName = "Old Sound")
        people.save(old)
        people.save(owner)
        val vm = editor(old.id)
        val draft = (vm.state.value as EditorState.Editing).draft
        assertEquals(false, draft.reviewVariations)
        val mixed = draft.copy(languageVariations = "old   sound, Fresh")
        val unreviewed = vm.submit(mixed) as EditorState.Editing
        assertNotNull(unreviewed.error)
        assertEquals(old, people.loadAll().first())
        val approved = mixed.copy(reviewVariations = true)
        assertEquals(R.string.nickname_conflict, (vm.submit(approved) as EditorState.Editing).error)
        people.delete(owner.id)
        assertEquals(EditorState.Saved, vm.submit(approved))
        reopen()
        assertEquals(old.id, parser.resolve("call Old Sound").matches.single().id)
        assertEquals(old.id, parser.resolve("call Fresh").matches.single().id)
        assertNull((editor(old.id).state.value as EditorState.Editing).draft.reviewVariations)
    }

    @Test fun equivalentFamilyRolesCannotBeTaughtToAnotherPersonInAnotherScript() = runTest {
        val first = ContactDraft("One", relationship = "father")
        assertEquals(EditorState.Saved, editor().submit(first))
        reopen()
        val other = editor()
        for (draft in listOf(ContactDraft("Two", relationship = "বাবা"), ContactDraft("Two", newNickname = "বাবা"),
            ContactDraft("Two", languageVariations = "বাবা"), ContactDraft("Two", spokenName = "बाप"))) {
            assertEquals(EditorState.Editing(draft, error = R.string.nickname_conflict), other.submit(draft))
        }
        assertEquals(EditorState.Saved, other.submit(ContactDraft("Two", relationship = "mother")))
        reopen()
        assertEquals("One", parser.resolve("বাবাকে কল করো").matches.single().exactName)
        assertEquals("Two", parser.resolve("মায়ের চ্যাট খোলো").matches.single().exactName)
    }
}
