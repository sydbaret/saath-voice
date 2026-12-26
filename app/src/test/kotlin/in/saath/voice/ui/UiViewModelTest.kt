package `in`.saath.voice.ui

import `in`.saath.voice.R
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
        val vm = ContactEditorViewModel("1", people, speech)
        val initial = (vm.state.value as EditorState.Editing).draft
        vm.change(initial.copy(exactName = "   "))
        vm.save()
        assertEquals(R.string.err_exact_name_required, (vm.state.value as EditorState.Editing).error)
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
        val vm = ContactEditorViewModel("1", people, speech)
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
        locale.choose(Language.BENGALI)
        verify(language).setLanguage(Language.BENGALI)
        assertEquals(Language.BENGALI, locale.state.value)
        val settings = SettingsViewModel(backend)
        settings.connect()
        verify(backend).connect()
        settings.disconnect()
        verify(backend).disconnect()
        settings.unpair()
        verify(backend).unpair()
    }

    private class FakeContacts : ContactRepository {
        val snapshots = MutableStateFlow<List<Contact>?>(emptyList())
        override val contacts = snapshots.filterNotNull()
        override fun loadAll() = snapshots.value.orEmpty()
        override suspend fun save(contact: Contact) {
            snapshots.value = loadAll().filterNot { it.id == contact.id } + contact
        }
        override suspend fun delete(contactId: String): Int {
            val count = loadAll().size
            snapshots.value = loadAll().filterNot { it.id == contactId }
            return count - loadAll().size
        }
        override suspend fun clear() {
            snapshots.value = emptyList()
        }
    }
}
