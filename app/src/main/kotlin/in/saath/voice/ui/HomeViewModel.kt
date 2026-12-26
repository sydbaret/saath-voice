package `in`.saath.voice.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import `in`.saath.voice.R
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.adapter.ContactHint
import `in`.saath.voice.adapter.contactHints
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.interaction.PromptOptions
import `in`.saath.voice.domain.interaction.ElapsedClock
import `in`.saath.voice.domain.interaction.VoiceInteractionManager
import `in`.saath.voice.domain.interaction.Recovery
import kotlinx.coroutines.flow.catch
import `in`.saath.voice.language.Language
import `in`.saath.voice.language.LanguageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The main action must not switch from Add to Speak under the user's finger during startup.
internal enum class HomeDirectory { Loading, Empty, Saved, Failed }

internal data class PhotoPreview(
    val person: Contact,
    val uri: Uri? = null,
    val error: Int? = null
)

internal data class HomeState(
    val language: Language,
    val backend: BackendState,
    val voice: VoicePanel? = null,
    val directory: HomeDirectory = HomeDirectory.Loading,
    val selectedPerson: Contact? = null,
    val photoPreview: PhotoPreview? = null,
    val contactHints: Map<String, ContactHint> = emptyMap()
)

internal sealed interface VoicePanel {
    data object Loading : VoicePanel
    data object Listening : VoicePanel
    data object Transcribing : VoicePanel
    data object Acting : VoicePanel
    data object PermissionDenied : VoicePanel
    data object Unavailable : VoicePanel
    data object ContactChanged : VoicePanel
    data class Understanding(val transcript: String) : VoicePanel
    sealed interface Question : VoicePanel {
        val prompt: String
        val cue: Cue
        val tapReason: String?
        val options: PromptOptions
    }
    data class Clarify(
        override val prompt: String, override val cue: Cue = Cue.PROMPT,
        override val tapReason: String? = null, override val options: PromptOptions = PromptOptions()
    ) : Question
    data class Confirm(
        override val prompt: String, override val cue: Cue = Cue.PROMPT,
        override val tapReason: String? = null, override val options: PromptOptions = PromptOptions()
    ) : Question
    enum class Cue { PROMPT, LISTENING, TRANSCRIBING }
    data class Success(val result: String) : VoicePanel
    data class Error(val reason: String, val recovery: Recovery = Recovery.RETRY) : VoicePanel

    val finished: Boolean
        get() = this is Success || this is Error || this == PermissionDenied || this == Unavailable || this == ContactChanged
}

internal sealed interface Reply {
    data object Confirm : Reply
    data object Repeat : Reply
    data object UseTouch : Reply
    data object ChangePerson : Reply
    data class Choose(val type: CommandType) : Reply
    data class Select(val id: String) : Reply
}

// Coroutine delays pause in deep sleep. Check elapsed time again before either microphone starts.
internal const val PERMISSION_WINDOW_MS = 30_000L
internal val deviceClock = ElapsedClock(android.os.SystemClock::elapsedRealtime)

internal class HomeViewModel(
    private val languages: LanguageManager,
    private val contacts: ContactRepository,
    backend: BackendConnectionManager,
    private val voice: VoiceInteractionManager,
    private val clock: ElapsedClock = deviceClock
) : ViewModel(), VoiceInteractionManager.InteractionCallback {
    private val mutableState = MutableStateFlow(HomeState(languages.current, backend.state.value))
    val state = mutableState.asStateFlow()
    private val input = MutableStateFlow(0f)
    val inputLevel = input.asStateFlow()

    override fun onInputLevel(level: Float) {
        input.value = level
    }

    private var permissionDeadline: Job? = null
    private var permissionExpires = 0L
    private var starting: Job? = null
    private var directory: Job? = null

    init {
        voice.setCallback(this)
        viewModelScope.launch {
            backend.state.collect { backendState ->
                if (backendState != state.value.backend) {
                    clearPermission()
                    if (state.value.voice == VoicePanel.Loading) {
                        starting?.cancel()
                        voice.cancel()
                        show(VoicePanel.Unavailable)
                    } else voice.providerChanged()
                    mutableState.update { it.copy(backend = backendState) }
                }
            }
        }
    }

    fun refreshLanguage() {
        languages.reconcile()
        val newLanguage = languages.current
        if (newLanguage != state.value.language && state.value.voice != null) dismiss()
        mutableState.update { it.copy(language = newLanguage) }
        if (!voice.isIdle()) {
            voice.cancel()
        }
        if (directory?.isActive != true) directory = viewModelScope.launch {
            contacts.contacts.catch { mutableState.update { it.copy(directory = HomeDirectory.Failed) } }
                .collect { people ->
                    val status = if (people.isEmpty()) HomeDirectory.Empty else HomeDirectory.Saved
                    val hints = people.contactHints()
                    mutableState.update { it.copy(directory = status, contactHints = hints) }
                }
        }
    }

    private fun canStart() = permissionDeadline == null && state.value.run {
        voice?.finished != false && selectedPerson == null && photoPreview == null
    }

    // This gate deliberately stays out of SavedStateHandle. A result redelivered after process
    // death must never open the microphone without a fresh user request.
    fun requestPermission(): Boolean {
        if (!canStart()) return false
        permissionExpires = clock.nowMs() + PERMISSION_WINDOW_MS
        permissionDeadline = viewModelScope.launch {
            delay(PERMISSION_WINDOW_MS)
            permissionDeadline = null
            show(VoicePanel.PermissionDenied)
        }
        return true
    }

    fun clearPermission() {
        permissionDeadline?.cancel()
        permissionDeadline = null
    }

    fun permissionResult(granted: Boolean, locked: Boolean) {
        if (permissionDeadline == null) return
        clearPermission()
        if (!locked && clock.nowMs() < permissionExpires) start(granted)
    }

    fun start(granted: Boolean) {
        if (!canStart()) return
        if (!granted) {
            show(VoicePanel.PermissionDenied)
            return
        }
        show(VoicePanel.Loading)
        starting = viewModelScope.launch {
            try {
                // Wait for the first persisted snapshot, including any legacy data migration.
                val loaded = withTimeoutOrNull(10_000) { contacts.contacts.first() }
                if (loaded == null) show(VoicePanel.Unavailable) else voice.start()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                show(VoicePanel.Unavailable)
            }
        }
    }

    fun confirm() {
        if (state.value.voice is VoicePanel.Confirm) voice.confirm()
    }

    // Ignore touch events queued by a question that has already been replaced.
    fun answer(revision: Long, action: Reply) {
        val panel = state.value.voice as? VoicePanel.Question ?: return
        if (panel.options.revision != revision) return
        when (action) {
            Reply.Confirm -> confirm()
            Reply.Repeat -> repeatPrompt()
            Reply.UseTouch -> voice.useTouch()
            Reply.ChangePerson -> voice.changeRecipient()
            is Reply.Choose -> voice.chooseAction(action.type)
            is Reply.Select -> selectContact(action.id)
        }
    }

    fun selectContact(contactId: String) {
        if (state.value.voice !is VoicePanel.Clarify) return
        voice.selectContact(contactId)
    }

    fun cancelSelection() {
        if (state.value.voice !is VoicePanel.Clarify) return
        voice.cancelSelection()
    }

    fun repeatPrompt() {
        if (state.value.voice is VoicePanel.Question) voice.repeatPrompt()
    }

    fun dismiss() {
        clearPermission()
        starting?.cancel()
        voice.cancel()
        show(null)
    }

    fun foregroundLost(choosingPhoto: Boolean = false) {
        clearPermission()
        if (!choosingPhoto && state.value.selectedPerson != null) dismissPhotoPreview()
        when (state.value.voice) {
            VoicePanel.Loading, VoicePanel.Listening, VoicePanel.Transcribing,
            is VoicePanel.Understanding, is VoicePanel.Clarify, is VoicePanel.Confirm -> dismiss()
            // Opening WhatsApp takes this activity to the background.
            else -> Unit
        }
    }

    fun touchSelectPerson(personId: String) {
        if (!canStart()) return
        val person = contacts.loadAll().singleOrNull { it.id == personId }
            ?: return onRecoveryChangedContact()
        mutableState.update { it.copy(selectedPerson = person, voice = null) }
    }

    private fun onRecoveryChangedContact() {
        mutableState.update { it.copy(selectedPerson = null, voice = VoicePanel.ContactChanged) }
    }

    fun touchSelectAction(person: Contact, action: CommandType) {
        val current = state.value
        if (person !== current.selectedPerson || current.photoPreview != null || current.voice != null) return
        mutableState.update { it.copy(selectedPerson = null) }
        voice.review(person, action)
    }

    override fun onPhotoRecipient(person: Contact) {
        input.value = 0f
        mutableState.update { it.copy(selectedPerson = person, voice = null) }
    }

    fun touchSelectPhoto(person: Contact): Boolean {
        val current = state.value
        if (person !== current.selectedPerson || current.photoPreview != null || current.voice != null) return false
        if (contacts.loadAll().singleOrNull { it.id == person.id } != person) {
            onRecoveryChangedContact()
            return false
        }
        mutableState.update { it.copy(photoPreview = PhotoPreview(person)) }
        return true
    }

    fun onPhotoPicked(uri: Uri) {
        mutableState.update {
            it.copy(photoPreview = it.photoPreview?.copy(uri = uri, error = null))
        }
    }

    fun changePhotoRecipient(id: String) {
        val person = contacts.loadAll().singleOrNull { it.id == id } ?: return photoError(R.string.nav_changed)
        mutableState.update {
            val preview = it.photoPreview ?: return@update it
            it.copy(selectedPerson = person, photoPreview = preview.copy(person = person, error = null))
        }
    }

    fun photoError(message: Int) {
        mutableState.update { it.copy(photoPreview = it.photoPreview?.copy(error = message)) }
    }

    fun currentPhoto(preview: PhotoPreview): Boolean =
        state.value.photoPreview === preview && preview.uri != null &&
            preview.error != R.string.photo_revoked && preview.error != R.string.nav_changed &&
            contacts.loadAll().singleOrNull { it.id == preview.person.id } == preview.person

    fun dismissPhotoPreview() {
        mutableState.update {
            it.copy(photoPreview = null, selectedPerson = null)
        }
    }

    fun touchCancel() {
        if (state.value.photoPreview == null) mutableState.update { it.copy(selectedPerson = null) }
    }

    fun returned() {
        if (state.value.voice == VoicePanel.Acting) dismiss()
    }

    private fun show(panel: VoicePanel?) {
        input.value = 0f
        mutableState.update { it.copy(voice = panel) }
    }

    override fun onQuestion(text: String, confirming: Boolean, options: PromptOptions) {
        show(if (confirming) VoicePanel.Confirm(text, options = options) else VoicePanel.Clarify(text, options = options))
    }

    override fun onListening() = show(VoicePanel.Listening)
    override fun onUnderstanding(raw: String) = show(VoicePanel.Understanding(raw))
    override fun onIdentifyingContact(contactName: String) = show(VoicePanel.Clarify(contactName))
    override fun onReplyListening() = updateCue(VoicePanel.Cue.LISTENING)
    override fun onTranscribing() = updateCue(VoicePanel.Cue.TRANSCRIBING)

    private fun updateCue(cue: VoicePanel.Cue) {
        when (val panel = state.value.voice) {
            is VoicePanel.Clarify -> show(panel.copy(cue = cue))
            is VoicePanel.Confirm -> if (panel.tapReason == null) show(panel.copy(cue = cue))
            VoicePanel.Listening, VoicePanel.Loading -> show(VoicePanel.Transcribing)
            else -> Unit
        }
    }

    override fun onTapRequired(reason: String) {
        when (val panel = state.value.voice) {
            is VoicePanel.Confirm -> show(panel.copy(cue = VoicePanel.Cue.PROMPT, tapReason = reason))
            is VoicePanel.Clarify -> show(panel.copy(cue = VoicePanel.Cue.PROMPT, tapReason = reason))
            else -> Unit
        }
    }

    override fun onRecovery(reason: String, recovery: Recovery) = when (recovery) {
        Recovery.CHOOSE_CONTACT -> show(VoicePanel.Clarify(reason))
        else -> show(VoicePanel.Error(reason, recovery))
    }
    override fun onConfirmation(prompt: String) = show(VoicePanel.Confirm(prompt))
    override fun onPerformingAction() = show(VoicePanel.Acting)
    override fun onSuccess(result: String) = show(VoicePanel.Success(result))
    override fun onFailure(error: String) = show(VoicePanel.Error(error))
    override fun onCancelled() = show(null)

    override fun onCleared() {
        voice.release()
    }
}
