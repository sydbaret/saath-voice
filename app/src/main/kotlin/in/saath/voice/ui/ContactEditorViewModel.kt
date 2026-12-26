package `in`.saath.voice.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import `in`.saath.voice.R
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.speech.SpeechRecognizer
import `in`.saath.voice.speech.SpeechResultListener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ContactDraft(
    val exactName: String = "",
    val spokenName: String = "",
    val hindi: String = "",
    val bengali: String = "",
    val relationship: String = "",
    val nicknames: List<String> = emptyList(),
    val newNickname: String = ""
)

internal sealed interface EditorState {
    data object Loading : EditorState
    data object Error : EditorState
    data object Saved : EditorState
    data class Editing(
        val draft: ContactDraft,
        val saving: Boolean = false,
        val error: Int? = null,
        val speech: NicknameSpeech? = null
    ) : EditorState
}

internal sealed interface NicknameSpeech {
    data object Listening : NicknameSpeech
    data class Review(val text: String) : NicknameSpeech
    data class Test(val text: String, val match: Boolean) : NicknameSpeech
}

internal class ContactEditorViewModel(
    private val id: String?,
    private val repository: ContactRepository,
    private val recognizer: SpeechRecognizer
) : ViewModel() {
    private val mutableState = MutableStateFlow<EditorState>(EditorState.Loading)
    val state = mutableState.asStateFlow()
    private var people = emptyList<Contact>()
    private var request = 0
    private var testing: Boolean? = null

    init {
        load()
    }

    fun load() {
        mutableState.value = EditorState.Loading
        viewModelScope.launch {
            try {
                people = repository.contacts.first()
                val draft = if (id == null) ContactDraft() else {
                    with(people.first { it.id == id }) {
                        ContactDraft(exactName, spokenName, hindiPronunciation,
                            bengaliPronunciation, relationships, nicknamesList)
                    }
                }
                mutableState.value = EditorState.Editing(draft)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = EditorState.Error
            }
        }
    }

    private fun edit(block: EditorState.Editing.() -> EditorState.Editing) {
        mutableState.update { if (it is EditorState.Editing && !it.saving) it.block() else it }
    }

    fun change(draft: ContactDraft) = edit { copy(draft = draft, error = null) }

    fun addNickname(name: String) = edit {
        val trimmed = name.trim()
        val conflict = draft.nicknames.any { it.equals(trimmed, ignoreCase = true) } ||
            people.any { it.id != id && (it.hasNickname(trimmed) || it.exactName.equals(trimmed, true)) }
        when {
            trimmed.isBlank() -> copy(error = R.string.nickname_required)
            conflict -> copy(error = R.string.nickname_conflict, speech = null)
            else -> copy(
                draft = draft.copy(nicknames = draft.nicknames + trimmed, newNickname = ""),
                error = null,
                speech = null
            )
        }
    }

    fun requestSpeech(test: Boolean) {
        testing = test
    }

    fun permissionResult(granted: Boolean) {
        val test = testing ?: return
        testing = null
        if (!granted) {
            edit { copy(error = R.string.widget_permission_missing) }
            return
        }
        val token = ++request
        edit { copy(speech = NicknameSpeech.Listening, error = null) }
        val listener = object : SpeechResultListener {
            override fun onResult(result: String) = complete(result.trim())
            override fun onError(error: String) = complete("")

            private fun complete(text: String) {
                viewModelScope.launch {
                    if (token != request) return@launch
                    request++
                    edit {
                        when {
                            text.isBlank() -> copy(speech = null, error = R.string.speech_failed)
                            test -> copy(speech = NicknameSpeech.Test(text, draft.nicknames.any { it.equals(text, true) }))
                            else -> copy(speech = NicknameSpeech.Review(text))
                        }
                    }
                }
            }
        }
        try {
            recognizer.startListening(listener)
        } catch (_: RuntimeException) {
            listener.onError("")
        }
    }

    fun cancelSpeech() {
        request++
        testing = null
        recognizer.stop()
        edit { copy(speech = null) }
    }

    fun save() {
        var current = state.value as? EditorState.Editing ?: return
        if (current.saving || current.speech is NicknameSpeech.Listening || current.speech is NicknameSpeech.Review) return
        if (current.draft.newNickname.isNotBlank()) {
            addNickname(current.draft.newNickname)
            current = state.value as? EditorState.Editing ?: return
            if (current.error != null) return
        }
        val draft = current.draft
        if (draft.exactName.isBlank()) {
            edit { copy(error = R.string.err_exact_name_required) }
            return
        }
        val original = if (id == null) Contact(draft.exactName) else people.first { it.id == id }
        val contact = original.copy(
            exactName = draft.exactName.trim(),
            spokenName = draft.spokenName.trim(),
            hindiPronunciation = draft.hindi.trim(),
            bengaliPronunciation = draft.bengali.trim(),
            relationships = draft.relationship.trim(),
            nicknamesList = draft.nicknames
        )
        mutableState.value = current.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                repository.save(contact)
                mutableState.value = EditorState.Saved
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = current.copy(error = R.string.save_failed)
            }
        }
    }

    override fun onCleared() {
        request++
        recognizer.stop()
    }
}
