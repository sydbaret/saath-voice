package `in`.saath.voice.ui
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.language.LanguageManager
import `in`.saath.voice.language.Language
import `in`.saath.voice.domain.interaction.VoiceInteractionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import android.net.Uri
import `in`.saath.voice.backend.BackendState
class PhotoViewModelTest {
    private lateinit var vm: HomeViewModel
    private val people = object : `in`.saath.voice.domain.ContactRepository {
        private val _list = listOf(Contact("Synthetic Person", whatsAppNumber = "+12025550123"), Contact("Other"))
        override val contacts = flowOf(_list)
        override fun loadAll() = _list
        override suspend fun save(contact: Contact) {}
        override suspend fun delete(contactId: String, expected: Contact?) = 0
        override suspend fun clear(expected: List<Contact>?) {}
        override suspend fun startRecovery() {}
        override suspend fun saveEdit(original: Contact?, replacement: Contact, repairKey: String?, validate: (List<Contact>) -> Unit) {}
    }
    @Before
    fun setUp() {
        val backend = mock(BackendConnectionManager::class.java) as BackendConnectionManager
        val connection = MutableStateFlow(BackendState())
        `when`(backend.state).thenReturn(connection)
        val language = mock(LanguageManager::class.java)
        `when`(language.getCurrent()).thenReturn(Language.ENGLISH)
        val voice = mock(VoiceInteractionManager::class.java) as VoiceInteractionManager
        vm = HomeViewModel(
            language,
            people,
            backend,
            voice
        )
    }
    @Test fun touchSelectPhotoSetsPreview() = runTest {
        val person = people.loadAll().first()
        vm.touchSelectPerson(person.id)
        assertTrue(vm.touchSelectPhoto(person))
        val state = vm.state.value
        assertNotNull(state.photoPreview)
        assertEquals(person, state.photoPreview!!.person)
        assertNull(state.photoPreview!!.uri)
    }
    @Test fun onPhotoPickedUpdatesUri() = runTest {
        val person = people.loadAll().first()
        vm.touchSelectPerson(person.id)
        assertTrue(vm.touchSelectPhoto(person))
        val mockUri = mock(Uri::class.java)
        `when`(mockUri.toString()).thenReturn("content://photos/1")
        vm.onPhotoPicked(mockUri)
        val state = vm.state.value
        assertNotNull(state.photoPreview)
        assertEquals("content://photos/1", state.photoPreview!!.uri.toString())
    }
    @Test fun changingPhotoOrRecipientRequiresFreshReview() = runTest {
        val (first, second) = people.loadAll()
        vm.touchSelectPerson(first.id)
        assertTrue(vm.touchSelectPhoto(first))
        assertFalse(vm.currentPhoto(vm.state.value.photoPreview!!))
        val uri = mock(Uri::class.java)
        vm.onPhotoPicked(uri)
        val initial = vm.state.value.photoPreview!!
        assertTrue(vm.currentPhoto(initial))
        vm.changePhotoRecipient(second.id)
        val changed = vm.state.value.photoPreview!!
        assertEquals(second, changed.person)
        assertSame(uri, changed.uri)
        assertFalse(vm.currentPhoto(initial))
        assertTrue(vm.currentPhoto(changed))
        vm.onPhotoPicked(mock(Uri::class.java))
        assertFalse(vm.currentPhoto(changed))
        vm.dismissPhotoPreview()
        vm.onPhotoPicked(uri)
        assertNull(vm.state.value.photoPreview)
    }

    @Test fun interruptedPhotoReviewCannotResurfaceOrSendFromALatePickerResult() = runTest {
        val (person, other) = people.loadAll()
        vm.touchSelectPerson(person.id)
        assertFalse(vm.touchSelectPhoto(other))
        assertTrue(vm.touchSelectPhoto(person))
        vm.foregroundLost(choosingPhoto = true)
        vm.onPhotoPicked(mock(Uri::class.java))
        val review = vm.state.value.photoPreview!!
        assertTrue(vm.currentPhoto(review))
        vm.foregroundLost()
        vm.onPhotoPicked(mock(Uri::class.java))
        assertFalse(vm.currentPhoto(review))
        assertNull(vm.state.value.photoPreview)
        assertNull(vm.state.value.selectedPerson)
    }

    @Test fun dismissPhotoPreviewClearsState() = runTest {
        val person = people.loadAll().first()
        vm.touchSelectPerson(person.id)
        assertTrue(vm.touchSelectPhoto(person))
        vm.dismissPhotoPreview()
        val state = vm.state.value
        assertNull(state.photoPreview)
        assertNull(state.selectedPerson)
    }
}
