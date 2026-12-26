package `in`.saath.voice.ui

import `in`.saath.voice.R
import androidx.lifecycle.SavedStateHandle
import `in`.saath.voice.domain.StaleContact
import `in`.saath.voice.domain.ContactRepair
import `in`.saath.voice.domain.command.CommandParser
import `in`.saath.voice.domain.command.CommandVocabulary
import `in`.saath.voice.domain.interaction.Recovery
import `in`.saath.voice.speech.SpeechFailure
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.domain.interaction.VoiceInteractionManager
import `in`.saath.voice.language.Language
import `in`.saath.voice.language.LanguageManager
import `in`.saath.voice.speech.SpeechRecognizer
import `in`.saath.voice.speech.SpeechResultListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.*

@OptIn(ExperimentalCoroutinesApi::class)
class UiViewModelTest {
    private val people = FakeContacts()
    private val parser = CommandParser(people, object : CommandVocabulary {
        override val defaultPlatform = "whatsapp"
        override val stopWords = setOf("the", "my")
        override val findKeywords = setOf("find")
        override val callKeywords = setOf("call")
        override val openChatKeywords = setOf("open")
        override val voiceCallKeywords = setOf("কল")
        override val videoCallKeywords = setOf("video call")
        override val cancelKeywords = setOf("cancel")
        override val relationshipKeywords = setOf("মা", "mother")
        override val negationKeywords = setOf("no")
    })
    private val speech = mock(SpeechRecognizer::class.java)
    private val voice = mock(VoiceInteractionManager::class.java)
    private val backend = mock(BackendConnectionManager::class.java)
    private val language = mock(LanguageManager::class.java)
    private val connection = MutableStateFlow(BackendState())

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        `when`(backend.state).thenReturn(connection)
        `when`(language.current).thenReturn(Language.HINDI)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun voiceWaitsForPermissionAndPersistedDataAndAllowsOnlyConfirmedAction() = runTest {
        people.snapshots.value = null
        val vm = HomeViewModel(language, people, backend, voice)
        val states = mutableListOf<HomeState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.toList(states) }
        vm.start(false)
        assertEquals(VoicePanel.PermissionDenied, states.last().voice)
        vm.dismiss()
        vm.start(true)
        assertEquals(VoicePanel.Loading, states.last().voice)
        verify(voice, never()).start()
        people.snapshots.value = emptyList()
        verify(voice).start()
        vm.onListening()
        vm.confirm()
        verify(voice, never()).confirm()
        vm.onConfirmation("Open Maya?")
        assertEquals(VoicePanel.Confirm("Open Maya?"), states.last().voice)
        vm.confirm()
        verify(voice).confirm()
        vm.onPerformingAction()
        vm.foregroundLost()
        assertEquals(VoicePanel.Acting, states.last().voice)
        vm.onSuccess("Done")
        assertEquals(VoicePanel.Success("Done"), states.last().voice)
        connection.value = BackendState(connected = true, provider = "saaras")
        assertEquals("saaras", states.last().backend.provider)
    }

    @Test
    fun backingOutDuringLoadNeverStartsSpeech() = runTest {
        people.snapshots.value = null
        val vm = HomeViewModel(language, people, backend, voice)
        vm.start(true)
        vm.foregroundLost()
        people.snapshots.value = emptyList()
        verify(voice, never()).start()
        assertNull(vm.state.value.voice)
    }

    @Test
    fun editsRequireValidNameAndKeepNicknamesAndPronunciations() = runTest {
        val maya = Contact("Maya", "Ma", "माया", "মায়া").copy(
            id = "1", relationships = "mother", languageVariations = "variation", nicknamesList = listOf("Mimi")
        )
        people.save(maya)
        val vm = ContactEditorViewModel("1", people, speech, parser, SavedStateHandle())
        val initial = (vm.state.value as EditorState.Editing).draft
        vm.change(initial.copy(exactName = "   "))
        vm.save()
        assertEquals(R.string.err_exact_name_required, (vm.state.value as EditorState.Editing).error)
        assertEquals(false, (vm.state.value as EditorState.Editing).saving)
        assertEquals("Maya", people.loadAll().single().exactName)
        vm.change(initial.copy(exactName = "  Maya Patel  "))
        vm.save()
        assertEquals(EditorState.Saved, vm.state.value)
        with(people.loadAll().single()) {
            assertEquals("Maya Patel", exactName)
            assertEquals("Mimi", nicknamesList.single())
            assertEquals("माया", hindiPronunciation)
            assertEquals("মায়া", bengaliPronunciation)
            assertEquals("mother", relationships)
            assertEquals("variation", languageVariations)
        }
    }

    @Test
    fun nicknameRecognitionRequiresReviewAndRejectsCancelledCallbacks() = runTest {
        people.save(Contact("Maya", "", "", "", id = "1"))
        val vm = ContactEditorViewModel("1", people, speech, parser, SavedStateHandle(), clock = { testScheduler.currentTime })
        fun editing() = vm.state.value as EditorState.Editing
        val captor = ArgumentCaptor.forClass(SpeechResultListener::class.java)
        vm.requestSpeech(false)
        vm.permissionResult(true)
        verify(speech).startListening(captor.capture())
        vm.cancelSpeech()
        captor.value.onResult("Stale")
        assertNull(editing().speech)
        vm.requestSpeech(false)
        vm.permissionResult(true)
        verify(speech, times(2)).startListening(captor.capture())
        captor.value.onResult("Mimi")
        assertEquals(NicknameSpeech.Review("Mimi"), editing().speech)
        vm.save()
        assertTrue(people.loadAll().single().nicknamesList.isEmpty())
        vm.addNickname("Mimi")
        vm.addNickname("mimi")
        assertEquals(R.string.nickname_conflict, editing().error)
        vm.save()
        assertEquals(listOf("Mimi"), people.loadAll().single().nicknamesList)
    }

    @Test fun numberSearchIsForTouchOnly() = runTest {
        val vm = ContactsViewModel(people)
        val first = Contact("Maya", whatsAppNumber = "+12025550123")
        val second = Contact("Maya", whatsAppNumber = "+13105550123")
        people.save(first)
        people.save(second)
        vm.search("310 555")
        assertEquals(listOf(second), (vm.state.value as ContactsState.Ready).filtered)
        vm.search("0123")
        assertEquals(listOf(first, second), (vm.state.value as ContactsState.Ready).filtered)
        assertTrue(parser.resolve("call 310555").matches.isEmpty())
    }

    @Test
    fun searchUpdatesOnRepositoryChangesAndDestructiveActionsNeedConfirmation() = runTest {
        val vm = ContactsViewModel(people)
        fun ready() = vm.state.value as ContactsState.Ready
        vm.search("mimi")
        val maya = Contact("Maya", "", "", "", id = "a", nicknamesList = listOf("Mimi"))
        people.save(maya)
        people.save(Contact("Vijay", "", "", "", id = "b"))
        assertEquals(maya, ready().filtered.single())
        vm.requestRemoval(Removal.Person(maya))
        vm.requestRemoval(null)
        vm.confirmRemoval()
        assertEquals(2, ready().contacts.size)
        vm.requestRemoval(Removal.Person(maya))
        vm.confirmRemoval()
        assertTrue(ready().filtered.isEmpty())
        assertEquals("Vijay", ready().contacts.single().exactName)
        vm.requestRemoval(Removal.All)
        assertEquals(1, ready().contacts.size)
        vm.confirmRemoval()
        assertTrue(ready().contacts.isEmpty())
    }

    @Test
    fun preferencesDispatchLanguageAndBackendChoices() = runTest {
        val locale = LanguageViewModel(language)
        locale.choose(Language.ENGLISH)
        verify(language).setLanguage(Language.ENGLISH)
        assertEquals(Language.ENGLISH, locale.state.value)
        locale.choose(Language.HINDI)
        verify(language).setLanguage(Language.HINDI)
        assertEquals(Language.HINDI, locale.state.value)
        val settings = SettingsViewModel(backend)
        val certificate = byteArrayOf(1, 2, 3)
        settings.connect(certificate, "123456")
        verify(backend).connect(certificate, "123456")
        settings.disconnect()
        verify(backend).disconnect()
        settings.unpair()
        verify(backend).unpair()
    }

    @Test fun oldDeletionDialogCannotRemoveRenamedPeopleOrNewAdditions() = runTest {
        val target = Contact("First")
        people.save(target)
        val contacts = ContactsViewModel(people)
        val renamed = target.copy(exactName = "Second")
        contacts.requestRemoval(Removal.Person(target))
        people.save(renamed)
        contacts.confirmRemoval()
        assertEquals(listOf(renamed), people.loadAll())

        contacts.requestRemoval(Removal.All)
        val added = Contact("Third")
        people.save(added)
        contacts.confirmRemoval()
        assertEquals(listOf(renamed, added), people.loadAll())
        contacts.requestRemoval(Removal.All)
        contacts.confirmRemoval()
        assertTrue(people.loadAll().isEmpty())
    }

    @Test fun cancelledDeletionLeavesTheConfirmationUsable() = runTest {
        val target = Contact("First")
        people.save(target)
        val contacts = ContactsViewModel(people)
        contacts.requestRemoval(Removal.Person(target))
        people.deleteFailure = CancellationException()
        contacts.confirmRemoval()
        assertEquals(listOf(target), people.loadAll())
        val failed = contacts.state.value as ContactsState.Ready
        assertFalse(failed.deleting)
        assertTrue(failed.deleteFailed)
        people.deleteFailure = null
        contacts.confirmRemoval()
        assertTrue(people.loadAll().isEmpty())
    }

    @Test fun deletionOfLastFilteredPersonResetsHiddenQueryForNextCreation() = runTest {
        val target = Contact("First")
        people.save(target)
        val contacts = ContactsViewModel(people)
        contacts.search("First")
        contacts.requestRemoval(Removal.Person(target))
        contacts.confirmRemoval()
        val created = Contact("Second")
        people.save(created)
        assertEquals(listOf(created), (contacts.state.value as ContactsState.Ready).filtered)
    }

    @Test fun teachingUsesTheCallResolverOnProbeAndSave() = runTest {
        val owner = Contact("A", id = "1")
        people.save(owner)
        val vm = ContactEditorViewModel(owner.id, people, speech, parser, SavedStateHandle(), clock = { testScheduler.currentTime })
        fun editing() = vm.state.value as EditorState.Editing
        vm.addNickname("মা")
        assertEquals(listOf("মা"), editing().draft.nicknames)
        // Another editor can save an alias between teaching, testing and committing.
        people.save(Contact("B", id = "2", relationships = "mother", hindiPronunciation = "माया"))
        vm.requestSpeech(true)
        vm.permissionResult(true)
        val captor = ArgumentCaptor.forClass(SpeechResultListener::class.java)
        verify(speech).startListening(captor.capture())
        captor.value.onResult("মা")
        assertEquals(NicknameSpeech.Test("মা", false), editing().speech)
        vm.save()
        assertEquals(R.string.nickname_conflict, editing().error)
        assertTrue(people.loadAll().first { it.id == "1" }.nicknamesList.isEmpty())
        vm.change(editing().draft.copy(newNickname = "माया"))
        assertNull(editing().error)
        vm.addNickname("माया")
        assertEquals(R.string.nickname_conflict, editing().error)
        assertEquals(listOf("মা"), editing().draft.nicknames)
        vm.change(editing().draft.copy(newNickname = "the"))
        assertNull(editing().error)
        vm.addNickname("the")
        assertEquals(R.string.nickname_conflict, editing().error)
        assertEquals(listOf("মা"), editing().draft.nicknames)
    }

    @Test fun newDisplayNameCannotStealAnotherPersonsSpokenNameOrRelationship() = runTest {
        people.save(Contact("A", id = "1", relationships = "mother", spokenName = "Mi  Ni"))
        val vm = ContactEditorViewModel(null, people, speech, parser, SavedStateHandle())
        for (name in listOf("মা", "mi ni")) {
            vm.change(ContactDraft(exactName = name))
            vm.save()
            assertEquals(R.string.nickname_conflict, (vm.state.value as EditorState.Editing).error)
            assertEquals("1", people.loadAll().single().id)
        }
    }

    @Test fun savedDraftSurvivesRecreationWithoutResumingSpeechOrOverwritingDeletedRecord() = runTest {
        people.save(Contact("A", id = "1"))
        val saved = SavedStateHandle()
        val vm = ContactEditorViewModel("1", people, speech, parser, saved, clock = { testScheduler.currentTime })
        vm.change(ContactDraft(exactName = "Edited", newNickname = "Mini"))
        vm.requestSpeech(false)
        vm.permissionResult(true)
        val restored = ContactEditorViewModel("1", people, speech, parser, saved)
        val draft = restored.state.value as EditorState.Editing
        assertEquals("Edited", draft.draft.exactName)
        assertEquals("Mini", draft.draft.newNickname)
        assertNull(draft.speech)
        verify(speech, times(1)).startListening(any())
        vm.cancelSpeech()
        people.delete("1")
        restored.save()
        assertTrue((restored.state.value as EditorState.Editing).stale)
        assertTrue(people.loadAll().isEmpty())
    }

    @Test fun nicknamePermissionLossAndTimeoutNeverTeachALateResult() = runTest {
        people.save(Contact("A", id = "1"))
        val vm = ContactEditorViewModel("1", people, speech, parser, SavedStateHandle(), clock = { testScheduler.currentTime })
        fun editing() = vm.state.value as EditorState.Editing
        vm.requestSpeech(false)
        vm.permissionResult(false)
        verify(speech, never()).startListening(any())
        assertEquals(R.string.widget_permission_missing, editing().error)
        vm.requestSpeech(false)
        vm.permissionResult(true)
        val captor = ArgumentCaptor.forClass(SpeechResultListener::class.java)
        verify(speech).startListening(captor.capture())
        assertEquals(NicknameSpeech.Starting, editing().speech)
        captor.value.onInputLevel(.4f)
        assertEquals(0f, vm.inputLevel.value)
        captor.value.onSpeechStarted()
        assertEquals(NicknameSpeech.Listening, editing().speech)
        captor.value.onInputLevel(.7f)
        assertEquals(.7f, vm.inputLevel.value)
        captor.value.onTranscribing()
        captor.value.onReadyForSpeech()
        captor.value.onInputLevel(.9f)
        assertEquals(0f, vm.inputLevel.value)
        assertEquals(NicknameSpeech.Transcribing, editing().speech)
        advanceTimeBy(60_000)
        runCurrent()
        verify(speech).stop()
        captor.value.onResult("Late")
        assertNull(editing().speech)
        assertEquals(SpeechFailure.TIMEOUT.message, editing().error)
        assertTrue(editing().draft.nicknames.isEmpty())
    }

    @Test fun latePermissionLoadAndNicknameCallbacksCannotStartAfterAbandonment() = runTest {
        val vm = HomeViewModel(language, people, backend, voice, clock = { testScheduler.currentTime })
        assertTrue(vm.requestPermission())
        vm.foregroundLost()
        vm.permissionResult(true, false)
        assertTrue(vm.requestPermission())
        advanceTimeBy(30_001)
        vm.permissionResult(true, false)
        assertEquals(VoicePanel.PermissionDenied, vm.state.value.voice)
        people.snapshots.value = null
        vm.start(true)
        advanceTimeBy(10_001)
        assertEquals(VoicePanel.Unavailable, vm.state.value.voice)
        people.snapshots.value = emptyList()
        verify(voice, never()).start()

        val editor = ContactEditorViewModel(null, people, speech, parser, SavedStateHandle(), clock = { testScheduler.currentTime })
        assertTrue(editor.requestSpeech(false))
        assertFalse(editor.requestSpeech(true))
        editor.foregroundLost()
        editor.permissionResult(true)
        assertTrue(editor.requestSpeech(false))
        advanceTimeBy(30_001)
        editor.permissionResult(true)
        verify(speech, never()).startListening(any())
    }

    @Test fun returningToSaathEndsObservationAndNeverReplaysIt() = runTest {
        val vm = HomeViewModel(language, people, backend, voice)
        vm.onPerformingAction()
        vm.foregroundLost()
        assertEquals(VoicePanel.Acting, vm.state.value.voice)
        vm.returned()
        vm.returned()
        verify(voice).cancel()
        verify(voice, never()).start()
        assertNull(vm.state.value.voice)
    }

    @Test fun restoredLockedOrDuplicatePermissionResultsNeverStartASecondCapture() = runTest {
        val model = HomeViewModel(language, people, backend, voice, clock = { testScheduler.currentTime })
        model.permissionResult(granted = true, locked = false)
        assertTrue(model.requestPermission())
        assertFalse(model.requestPermission())
        model.permissionResult(granted = true, locked = true)
        verify(voice, never()).start()
        assertTrue(model.requestPermission())
        model.permissionResult(granted = true, locked = false)
        model.permissionResult(granted = true, locked = false)
        verify(voice, times(1)).start()
    }

    @Test fun multiContactSourceNeedsDeliberateReplacementEvenAfterRestore() = runTest {
        val key = "repair:document"
        val repair = ContactRepair(key, Contact(""), "Unreadable document", wholeDocument = true)
        people.repairs.value = listOf(repair)
        val saved = SavedStateHandle(mapOf(ContactEditorViewModel.REPAIR_KEY to key))
        val model = ContactEditorViewModel(null, people, speech, parser, saved)
        model.change(ContactDraft(exactName = "Recovered"))
        model.save()
        assertTrue(people.loadAll().isEmpty())
        model.confirmDocumentReplacement(true)
        val restored = ContactEditorViewModel(null, people, speech, parser, saved)
        restored.save()
        assertTrue(people.loadAll().isEmpty())
        restored.confirmDocumentReplacement(true)
        restored.save()
        assertEquals("Recovered", people.loadAll().single().exactName)
    }

    @Test fun homeWaitsForTheDirectoryBeforeOfferingSetupAndCanRecoverAfterReadFailure() = runTest {
        val repository = mock(ContactRepository::class.java)
        `when`(repository.contacts).thenReturn(kotlinx.coroutines.flow.flow { throw java.io.IOException() })
        val vm = HomeViewModel(language, repository, backend, voice)
        assertEquals(HomeDirectory.Loading, vm.state.value.directory)
        vm.refreshLanguage()
        assertEquals(HomeDirectory.Failed, vm.state.value.directory)
        people.snapshots.value = listOf(Contact("Synthetic"))
        `when`(repository.contacts).thenReturn(people.contacts)
        vm.refreshLanguage()
        assertEquals(HomeDirectory.Saved, vm.state.value.directory)
        people.snapshots.value = emptyList()
        assertEquals(HomeDirectory.Empty, vm.state.value.directory)
    }

    @Test fun replyCaptureAndExplicitRecoveryAreDistinctFromApproval() = runTest {
        val vm = HomeViewModel(language, people, backend, voice)
        vm.refreshLanguage()
        assertEquals(HomeDirectory.Empty, vm.state.value.directory)
        people.save(Contact("A"))
        assertEquals(HomeDirectory.Saved, vm.state.value.directory)
        vm.start(true)
        vm.onConfirmation("Open?")
        vm.onReplyListening()
        assertEquals(VoicePanel.Cue.LISTENING, (vm.state.value.voice as VoicePanel.Confirm).cue)
        vm.onTranscribing()
        assertEquals(VoicePanel.Cue.TRANSCRIBING, (vm.state.value.voice as VoicePanel.Confirm).cue)
        vm.onTapRequired("Tap to confirm")
        assertEquals("Tap to confirm", (vm.state.value.voice as VoicePanel.Confirm).tapReason)
        vm.repeatPrompt()
        verify(voice).repeatPrompt()
        vm.onRecovery("Choose", Recovery.CHOOSE_CONTACT)
        assertTrue(vm.state.value.voice is VoicePanel.Clarify)
        assertFalse((vm.state.value.voice as VoicePanel.Clarify).finished)
        vm.confirm()
        vm.start(true)
        verify(voice, times(1)).start()
    }

    @Test fun rejectedPendingNicknameCanBeCorrectedAndSavedImmediately() = runTest {
        people.save(Contact("First", nicknamesList = listOf("Shared")))
        val person = Contact("Second")
        people.save(person)
        val saved = SavedStateHandle()
        val vm = ContactEditorViewModel(person.id, people, speech, parser, saved)
        val attempt = ContactDraft("Updated", hindi = "नया", newNickname = "shared")
        vm.change(attempt)
        vm.save()
        assertEquals(EditorState.Editing(attempt, error = R.string.nickname_conflict), vm.state.value)
        assertEquals(person, people.loadAll().last())
        vm.change(attempt.copy(newNickname = "Unique"))
        vm.save()
        assertEquals(EditorState.Saved, vm.state.value)
        assertEquals("नया", people.loadAll().last().hindiPronunciation)
        assertEquals(person.id, parser.resolve("call Unique").matches.single().id)
        assertEquals(EditorState.Saved, ContactEditorViewModel(person.id, people, speech, parser, saved).state.value)
    }

    @Test fun duplicateDisplayNameRequiresCorrectionEvenWhenCaseAndSpacingDiffer() = runTest {
        people.save(Contact("First Person"))
        val vm = ContactEditorViewModel(null, people, speech, parser, SavedStateHandle())
        val draft = ContactDraft(" FIRST   person ", spokenName = "Two")
        vm.change(draft)
        vm.save()
        assertEquals(EditorState.Editing(draft, error = R.string.nickname_conflict), vm.state.value)
        vm.change(draft.copy(exactName = "Second Person"))
        vm.save()
        assertEquals(EditorState.Saved, vm.state.value)
        assertEquals("Second Person", parser.resolve("call Two").matches.single().exactName)
    }

    @Test fun storageFailureDuringTeachingOrSaveKeepsAnEditableDraft() = runTest {
        val vm = ContactEditorViewModel(null, people, speech, parser, SavedStateHandle())
        val draft = ContactDraft("Person", newNickname = "Short")
        vm.change(draft)
        people.readFailure = java.io.IOException()
        vm.addNickname("Short")
        assertEquals(EditorState.Editing(draft, error = R.string.save_failed), vm.state.value)
        people.readFailure = null
        people.saveFailure = java.io.IOException()
        vm.save()
        assertEquals(EditorState.Editing(draft, error = R.string.save_failed), vm.state.value)
        people.saveFailure = null
        vm.save()
        assertEquals(EditorState.Saved, vm.state.value)
        assertEquals(listOf("Short"), people.loadAll().single().nicknamesList)
    }

    @Test fun interruptedSaveReleasesTheEditorForRetry() = runTest {
        val vm = ContactEditorViewModel(null, people, speech, parser, SavedStateHandle())
        val draft = ContactDraft("Original")
        vm.change(draft)
        people.saveFailure = CancellationException()
        vm.save()
        val state = vm.state.value as EditorState.Editing
        assertFalse(state.saving)
        assertEquals(draft, state.draft)
        people.saveFailure = null
        vm.change(draft.copy(exactName = "Corrected"))
        vm.save()
        assertEquals("Corrected", people.loadAll().single().exactName)
    }

    @Test fun staleDraftIsRetainedAndCannotOverwriteTheLatestVersion() = runTest {
        val original = Contact("Original")
        people.save(original)
        val vm = ContactEditorViewModel(original.id, people, speech, parser, SavedStateHandle())
        val draft = ContactDraft("My changes")
        vm.change(draft)
        people.save(original.copy(exactName = "Newer"))
        vm.save()
        assertEquals(EditorState.Editing(draft, error = R.string.contact_changed, stale = true), vm.state.value)
        vm.save()
        assertEquals("Newer", people.loadAll().single().exactName)
        vm.reload()
        assertEquals(EditorState.Editing(ContactDraft("Newer")), vm.state.value)
    }

    @Test fun unusableAndConflictingVariationsCannotBeApprovedOrStealAnExistingName() = runTest {
        val parent = Contact("Parent", relationships = "mother", spokenName = "Old Name")
        people.save(parent)
        val vm = ContactEditorViewModel(null, people, speech, parser, SavedStateHandle())
        for (alias in listOf("the", "cancel", "no", "call", "!!!", "New, old   NAME", "New, মা", "New, new")) {
            vm.change(ContactDraft("Second", languageVariations = alias))
            vm.save()
            val rejected = vm.state.value as EditorState.Editing
            assertEquals(alias, R.string.nickname_conflict, rejected.error)
            assertFalse(rejected.saving)
            assertEquals(listOf(parent), people.loadAll())
        }
        vm.change(ContactDraft("Second", languageVariations = "Sun, Moon"))
        vm.save()
        assertEquals(EditorState.Saved, vm.state.value)
        val other = ContactEditorViewModel(parent.id, people, speech, parser, SavedStateHandle())
        other.change(ContactDraft("Parent", relationship = "Moon"))
        other.save()
        assertEquals(R.string.nickname_conflict, (other.state.value as EditorState.Editing).error)
        assertEquals(parent, people.loadAll().first())
    }

    @Test fun searchUsesOnlyVerifiedAliasesIncludingEachNewPronunciation() = runTest {
        val legacy = Contact("First", languageVariations = "Unreviewed")
        people.save(legacy)
        val list = ContactsViewModel(people)
        fun search(term: String): List<Contact> {
            list.search(term)
            return (list.state.value as ContactsState.Ready).filtered
        }
        assertTrue(search("Unreviewed").isEmpty())
        val vm = ContactEditorViewModel(null, people, speech, parser, SavedStateHandle())
        vm.change(ContactDraft("Second", languageVariations = "Sun,  Moon"))
        vm.save()
        assertEquals("Second", search("moon").single().exactName)
        assertTrue(search("sun, moon").isEmpty())
    }

    @Test fun directorySearchFindsEquivalentRelationshipSpellings() = runTest {
        val first = Contact("One", relationships = "father")
        val second = Contact("Two", nicknamesList = listOf("বাবা"))
        people.save(first)
        people.save(second)
        val vm = ContactsViewModel(people)
        for (term in listOf("बाबा", "বাবাকে", "বাবার", "father")) {
            vm.search(term)
            assertEquals(term, listOf(first, second), (vm.state.value as ContactsState.Ready).filtered)
        }
    }

    @Test fun preexistingAmbiguityCanBeRepairedOneFormAtATime() = runTest {
        // The name and teaching forms expose different fields. A legacy collision in a
        // hidden field must not prevent either form from repairing the other one.
        val first = Contact("Same", relationships = "mother")
        val second = Contact("Same", relationships = "মা")
        people.save(first)
        people.save(second)
        val edit = ContactEditorViewModel(second.id, people, speech, parser, SavedStateHandle())
        val initial = (edit.state.value as EditorState.Editing).draft
        edit.change(initial.copy(exactName = "Distinct"))
        edit.save()
        assertEquals(EditorState.Saved, edit.state.value)
        assertTrue(parser.resolve("call mother").needsUserSelection())
        val teach = ContactEditorViewModel(second.id, people, speech, parser, SavedStateHandle())
        val updated = (teach.state.value as EditorState.Editing).draft
        teach.change(updated.copy(relationship = "Coach"))
        teach.save()
        assertEquals(EditorState.Saved, teach.state.value)
        assertEquals(first, parser.resolve("call mother").matches.single())
        assertEquals(second.id, parser.resolve("call Coach").matches.single().id)
    }

    @Test fun cancelledUnchangedSaveDoesNotDiscardLaterCorrectionsOnRecreation() = runTest {
        val contact = Contact("First")
        people.save(contact)
        val saved = SavedStateHandle()
        val edit = ContactEditorViewModel(contact.id, people, speech, parser, saved)
        people.saveFailure = CancellationException()
        edit.save()
        val corrected = ContactDraft("Corrected")
        edit.change(corrected)
        val restored = ContactEditorViewModel(contact.id, people, speech, parser, saved)
        assertEquals(EditorState.Editing(corrected), restored.state.value)
    }

    private class FakeContacts : ContactRepository {
        var saveFailure: Exception? = null
        var deleteFailure: Exception? = null
        var readFailure: Exception? = null
        val snapshots = MutableStateFlow<List<Contact>?>(emptyList())
        override val contacts = snapshots.filterNotNull()
        override val repairs = MutableStateFlow<List<ContactRepair>>(emptyList())
        override fun loadAll(): List<Contact> {
            readFailure?.let { throw it }
            return snapshots.value.orEmpty()
        }
        override suspend fun save(contact: Contact) {
            snapshots.value = loadAll().filterNot { it.id == contact.id } + contact
        }
        override suspend fun startRecovery() = Unit
        override suspend fun saveEdit(original: Contact?, replacement: Contact, repairKey: String?,
                                    validate: (List<Contact>) -> Unit) {
            saveFailure?.let { throw it }
            if (loadAll().find { it.id == replacement.id } != original) throw StaleContact()
            validate(loadAll().filterNot { it.id == replacement.id } + replacement)
            save(replacement)
        }
        override suspend fun delete(contactId: String, expected: Contact?): Int {
            deleteFailure?.let { throw it }
            if (expected != null && loadAll().find { it.id == contactId } != expected) throw StaleContact()
            val count = loadAll().size
            snapshots.value = loadAll().filterNot { it.id == contactId }
            return count - loadAll().size
        }
        override suspend fun clear(expected: List<Contact>?) {
            if (expected != null && loadAll() != expected) throw StaleContact()
            snapshots.value = emptyList()
        }
    }
}
