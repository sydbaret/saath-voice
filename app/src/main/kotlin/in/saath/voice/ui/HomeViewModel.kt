package `in`.saath.voice.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.domain.interaction.VoiceInteractionManager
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
    val voice: VoicePanel? = null
)

internal sealed interface VoicePanel {
    data object Loading : VoicePanel
    data object Listening : VoicePanel
    data object Acting : VoicePanel
    data object PermissionDenied : VoicePanel
    data object Unavailable : VoicePanel
    data class Understanding(val transcript: String) : VoicePanel
    data class Identifying(val name: String) : VoicePanel
    data class Confirm(val prompt: String) : VoicePanel
    data class Success(val result: String) : VoicePanel
    data class Error(val reason: String) : VoicePanel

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
    private var starting: Job? = null

    init {
        voice.setCallback(this)
        viewModelScope.launch {
            backend.state.collect { backendState -> mutableState.update { it.copy(backend = backendState) } }
        }
    }

    fun refreshLanguage() {
        mutableState.update { it.copy(language = languages.current) }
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

    fun dismiss() {
        starting?.cancel()
        voice.cancel()
        show(null)
    }

    fun foregroundLost() {
        when (state.value.voice) {
            VoicePanel.Loading, VoicePanel.Listening,
            is VoicePanel.Understanding, is VoicePanel.Identifying, is VoicePanel.Confirm -> dismiss()
            // Opening WhatsApp takes this activity to the background.
            else -> Unit
        }
    }

    private fun show(panel: VoicePanel?) = mutableState.update { it.copy(voice = panel) }

    override fun onListening() = show(VoicePanel.Listening)
    override fun onUnderstanding(raw: String) = show(VoicePanel.Understanding(raw))
    override fun onIdentifyingContact(contactName: String) = show(VoicePanel.Identifying(contactName))
    override fun onConfirmation(prompt: String) = show(VoicePanel.Confirm(prompt))
    override fun onPerformingAction() = show(VoicePanel.Acting)
    override fun onSuccess(result: String) = show(VoicePanel.Success(result))
    override fun onFailure(error: String) = show(VoicePanel.Error(error))
    override fun onCancelled() = show(null)

    override fun onCleared() {
        voice.release()
    }
}
