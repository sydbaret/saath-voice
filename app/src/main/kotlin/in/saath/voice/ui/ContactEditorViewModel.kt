package `in`.saath.voice.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import `in`.saath.voice.R
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.domain.StaleContact
import `in`.saath.voice.domain.command.CommandParser
import `in`.saath.voice.speech.SpeechFailure
import `in`.saath.voice.speech.SpeechRecognizer
import `in`.saath.voice.speech.SpeechResultListener
import java.io.Serializable
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ContactDraft(
    val exactName: String = "",
    val spokenName: String = "",
    val hindi: String = "",
    val bengali: String = "",
    val relationship: String = "",
    val nicknames: List<String> = emptyList(),
    val newNickname: String = ""
) : Serializable

private fun Contact.draft() = ContactDraft(
    exactName, spokenName, hindiPronunciation, bengaliPronunciation, relationships, nicknamesList
)

internal sealed interface EditorState {
    data object Loading : EditorState
    data object Error : EditorState
    data object Saved : EditorState
    data class Editing(
        val draft: ContactDraft,
        val saving: Boolean = false,
        val error: Int? = null,
        val speech: NicknameSpeech? = null,
        val repairSource: String? = null,
        val stale: Boolean = false,
        val replacementConfirmed: Boolean? = null
    ) : EditorState {
        val recording get() = speech is NicknameSpeech.Active
    }
}

internal sealed interface NicknameSpeech {
    sealed interface Active : NicknameSpeech
    data object Starting : Active
    data object Listening : Active
    data object Transcribing : Active
    data class Review(val text: String) : NicknameSpeech
    data class Test(val text: String, val match: Boolean) : NicknameSpeech
}

private class AliasConflict : IllegalArgumentException()

internal class ContactEditorViewModel(
    private val id: String?,
    private val repository: ContactRepository,
    private val recognizer: SpeechRecognizer,
    private val parser: CommandParser,
    private val saved: SavedStateHandle
) : ViewModel() {
    private val mutableState = MutableStateFlow<EditorState>(EditorState.Loading)
    val state = mutableState.asStateFlow()
    private var original: Contact? = null
    private var legacy: Contact? = null
    private val repairKey = saved.get<String>(REPAIR_KEY)
    private val targetId = id ?: saved.get<String>("draftId")
        ?: UUID.randomUUID().toString().also { saved["draftId"] = it }
    private var request = 0
    private var testing: Boolean? = null
    private var deadline: Job? = null

    init { load() }

    fun load() {
        mutableState.value = EditorState.Loading
        viewModelScope.launch {
            try {
                val people = repository.contacts.first()
                original = people.firstOrNull { it.id == targetId }
                val prior = saved.get<ContactDraft>("original")
                val restored = saved.get<ContactDraft>("draft")
                val repair = repairKey?.let { key -> repository.repairs.first().find { it.key == key } }
                legacy = repair?.draft?.copy(id = targetId)
                val initial = original?.draft() ?: legacy?.draft() ?: ContactDraft()
                // A process can die after commit and before the editor receives its completion.
                if (saved.get<Boolean>("committing") == true && original != null && restored == initial) {
                    mutableState.value = EditorState.Saved
                } else if ((id != null && original == null) || (repairKey != null && repair == null)) {
                    mutableState.value = EditorState.Error
                } else {
                    val stale = prior != null && prior != initial
                    mutableState.value = EditorState.Editing(restored ?: initial, repairSource = repair?.source,
                        stale = stale, error = if (stale) R.string.contact_changed else null,
                        replacementConfirmed = if (repair?.wholeDocument == true) false else null)
                    if (prior == null) saved["original"] = initial
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = EditorState.Error
            }
        }
    }

    fun reload() {
        saved.remove<Boolean>("committing")
        saved.remove<ContactDraft>("original")
        saved.remove<ContactDraft>("draft")
        load()
    }

    private fun edit(block: EditorState.Editing.() -> EditorState.Editing) {
        mutableState.update { if (it is EditorState.Editing && !it.saving && !it.stale) it.block() else it }
    }

    private fun updateDraft(draft: ContactDraft) {
        val current = state.value as? EditorState.Editing ?: return
        if (current.saving || current.stale || current.recording) return
        saved["draft"] = draft
        edit { copy(draft = draft, error = null, speech = null) }
    }

    fun change(draft: ContactDraft) = updateDraft(draft)

    fun confirmDocumentReplacement(confirmed: Boolean) {
        edit { if (replacementConfirmed != null) copy(replacementConfirmed = confirmed) else this }
    }

    private fun candidate(draft: ContactDraft) =
        (original ?: legacy ?: Contact(draft.exactName, id = targetId)).copy(
            exactName = draft.exactName.trim(),
            spokenName = draft.spokenName.trim(),
            hindiPronunciation = draft.hindi.trim(),
            bengaliPronunciation = draft.bengali.trim(),
            relationships = draft.relationship.trim(),
            nicknamesList = draft.nicknames
        )

    private fun uniqueMatch(alias: String, draft: ContactDraft): Boolean {
        val snapshot = repository.loadAll().filterNot { it.id == targetId } + candidate(draft)
        return parser.resolveAlias(alias, snapshot).matches.singleOrNull()?.id == targetId
    }

    private fun withNickname(draft: ContactDraft, name: String): ContactDraft {
        val trimmed = name.trim()
        if (draft.nicknames.any { Contact.normalized(it) == Contact.normalized(trimmed) }) throw AliasConflict()
        return draft.copy(nicknames = draft.nicknames + trimmed, newNickname = "")
    }

    fun addNickname(name: String) {
        val current = state.value as? EditorState.Editing ?: return
        if (current.saving || current.stale || current.recording) return
        if (name.isBlank()) return edit { copy(error = R.string.nickname_required) }
        mutableState.value = current.copy(saving = true, speech = null)
        viewModelScope.launch {
            val draft = try { withNickname(current.draft, name) } catch (_: AliasConflict) { null }
            val accepted = draft != null && scan { uniqueMatch(name, draft) }
            mutableState.value = current.copy(speech = null,
                error = if (accepted) null else R.string.nickname_conflict)
            if (accepted) updateDraft(checkNotNull(draft))
        }
    }

    private suspend fun <T> scan(block: () -> T): T =
        if (repository.loadAll().size < 32) block() else withContext(Dispatchers.Default) { block() }

    fun requestSpeech(test: Boolean) {
        testing = test
    }

    fun permissionResult(granted: Boolean) {
        val test = testing ?: return
        testing = null
        if (!granted) return edit { copy(error = R.string.widget_permission_missing) }
        val current = state.value as? EditorState.Editing ?: return
        if (current.saving || current.stale || current.recording) return
        val token = ++request
        edit { copy(speech = NicknameSpeech.Starting, error = null) }
        deadline = viewModelScope.launch {
            delay(60_000)
            if (request == token) {
                cancelSpeech()
                edit { copy(error = SpeechFailure.TIMEOUT.message) }
            }
        }
        val listener = object : SpeechResultListener {
            override fun onSpeechStarted() = progress(NicknameSpeech.Listening)
            override fun onTranscribing() = progress(NicknameSpeech.Transcribing)
            override fun onResult(result: String) = complete(result.trim(), null)
            override fun onError(error: String) = complete("", R.string.speech_failed)
            override fun onFailure(failure: SpeechFailure) = complete("", failure.message)

            private fun progress(value: NicknameSpeech.Active) {
                viewModelScope.launch {
                    if (token == request) edit { copy(speech = value) }
                }
            }

            private fun complete(text: String, failure: Int?) {
                viewModelScope.launch {
                    if (token != request) return@launch
                    deadline?.cancel()
                    val match = test && text.isNotBlank() && scan {
                        current.draft.nicknames.any { Contact.normalized(it) == Contact.normalized(text) } &&
                            uniqueMatch(text, current.draft)
                    }
                    if (token != request) return@launch
                    request++
                    edit {
                        when {
                            text.isBlank() -> copy(speech = null, error = failure ?: R.string.speech_failed)
                            test -> copy(speech = NicknameSpeech.Test(text, match))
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
        deadline?.cancel()
        testing = null
        recognizer.stop()
        edit { copy(speech = null) }
    }

    fun save() {
        val current = state.value as? EditorState.Editing ?: return
        if (current.saving || current.stale || current.recording || current.speech is NicknameSpeech.Review) return
        if (current.replacementConfirmed == false) return
        if (current.draft.exactName.isBlank()) return edit { copy(error = R.string.err_exact_name_required) }
        mutableState.value = current.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                val draft = current.draft
                val contact = candidate(if (draft.newNickname.isBlank()) draft else withNickname(draft, draft.newNickname))
                saved["draft"] = contact.draft()
                saved["committing"] = true
                repository.saveEdit(original, contact, repairKey) { proposed ->
                    // Validate against the updated directory under the same lock as the write.
                    val taught = contact.nicknamesList + contact.relationTerms +
                        listOf(contact.spokenName, contact.hindiPronunciation, contact.bengaliPronunciation)
                    if (taught.filter(String::isNotBlank).any {
                            parser.resolveAlias(it, proposed).matches.singleOrNull()?.id != targetId
                        }) throw AliasConflict()
                    // Exact display names may repeat, but adding one must not steal another
                    // person's spoken name, pronunciation, family term or taught nickname.
                    val exact = Contact.normalized(contact.exactName)
                    if (parser.resolveAlias(contact.exactName, proposed).matches.any { other ->
                            other.id != targetId && (Contact.normalized(other.exactName) != exact ||
                                other.hasNickname(contact.exactName))
                        }) throw AliasConflict()
                }
                mutableState.value = EditorState.Saved
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: AliasConflict) {
                mutableState.value = current.copy(error = R.string.nickname_conflict)
            } catch (_: StaleContact) {
                mutableState.value = current.copy(error = R.string.contact_changed, stale = true)
            } catch (_: Exception) {
                mutableState.value = current.copy(error = R.string.save_failed)
            } finally {
                if (state.value != EditorState.Saved) {
                    saved.remove<Boolean>("committing")
                    saved["draft"] = current.draft
                }
            }
        }
    }

    override fun onCleared() = cancelSpeech()

    companion object {
        const val REPAIR_KEY = "repairKey"
    }
}
