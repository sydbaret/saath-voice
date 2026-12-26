package `in`.saath.voice.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.domain.interaction.VoiceInteractionManager
import `in`.saath.voice.domain.interaction.Recovery
import kotlinx.coroutines.flow.catch
import `in`.saath.voice.language.Language
import `in`.saath.voice.language.LanguageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class HomeState(
    val language: Language,
    val backend: BackendState,
    val voice: VoicePanel? = null,
    val hasContacts: Boolean = false
)

internal sealed interface VoicePanel {
    data object Loading : VoicePanel
    data object Listening : VoicePanel
    data object Transcribing : VoicePanel
    data object Acting : VoicePanel
    data object PermissionDenied : VoicePanel
    data object Unavailable : VoicePanel
    data class Understanding(val transcript: String) : VoicePanel
    data class Clarify(val prompt: String, val cue: Cue = Cue.PROMPT) : VoicePanel
    data class Confirm(val prompt: String, val cue: Cue = Cue.PROMPT, val tapReason: String? = null) : VoicePanel
    enum class Cue { PROMPT, LISTENING, TRANSCRIBING }
    data class Success(val result: String) : VoicePanel
    data class Error(val reason: String, val recovery: Recovery = Recovery.RETRY) : VoicePanel

    val finished: Boolean
        get() = this is Success || this is Error || this == PermissionDenied || this == Unavailable
}

internal class HomeViewModel(
    private val languages: LanguageManager,
    private val contacts: ContactRepository,
    backend: BackendConnectionManager,
    private val voice: VoiceInteractionManager
) : ViewModel(), VoiceInteractionManager.InteractionCallback {
    private val mutableState = MutableStateFlow(HomeState(languages.current, backend.state.value))
    val state = mutableState.asStateFlow()
    private var waitingForPermission = false
    private var starting: Job? = null
    private var directory: Job? = null

    init {
        voice.setCallback(this)
        viewModelScope.launch {
            backend.state.collect { backendState -> mutableState.update { it.copy(backend = backendState) } }
        }
    }

    fun refreshLanguage() {
        mutableState.update { it.copy(language = languages.current) }
        if (directory?.isActive != true) directory = viewModelScope.launch {
            contacts.contacts.catch { mutableState.update { it.copy(hasContacts = false) } }
                .collect { people -> mutableState.update { it.copy(hasContacts = people.isNotEmpty()) } }
        }
    }

    // This gate deliberately stays out of SavedStateHandle. A result redelivered after process
    // death must never open the microphone without a fresh user request.
    fun requestPermission(): Boolean {
        if (waitingForPermission || state.value.voice?.finished == false) return false
        waitingForPermission = true
        return true
    }

    fun permissionResult(granted: Boolean, locked: Boolean) {
        if (!waitingForPermission) return
        waitingForPermission = false
        if (!locked) start(granted)
    }

    fun start(granted: Boolean) {
        if (state.value.voice?.finished == false) return
        if (!granted) {
            show(VoicePanel.PermissionDenied)
            return
        }
        show(VoicePanel.Loading)
        starting = viewModelScope.launch {
            try {
                // Wait for the first persisted snapshot, including any legacy data migration.
                contacts.contacts.first()
                voice.start()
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

    fun selectContact(contactId: String) {
        if (state.value.voice !is VoicePanel.Clarify) return
        voice.selectContact(contactId)
    }

    fun cancelSelection() {
        if (state.value.voice !is VoicePanel.Clarify) return
        voice.cancelSelection()
    }

    fun repeatPrompt() {
        if (state.value.voice is VoicePanel.Confirm) voice.repeatPrompt()
    }

    fun dismiss() {
        waitingForPermission = false
        starting?.cancel()
        voice.cancel()
        show(null)
    }

    fun foregroundLost() {
        when (state.value.voice) {
            VoicePanel.Loading, VoicePanel.Listening, VoicePanel.Transcribing,
            is VoicePanel.Understanding, is VoicePanel.Clarify, is VoicePanel.Confirm -> dismiss()
            // Opening WhatsApp takes this activity to the background.
            else -> Unit
        }
    }

    private fun show(panel: VoicePanel?) = mutableState.update { it.copy(voice = panel) }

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
        val panel = state.value.voice as? VoicePanel.Confirm ?: return
        show(panel.copy(cue = VoicePanel.Cue.PROMPT, tapReason = reason))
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
