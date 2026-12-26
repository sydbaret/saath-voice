package `in`.saath.voice.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import `in`.saath.voice.R
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.domain.DuplicateWhatsAppNumber
import `in`.saath.voice.domain.StaleContact
import `in`.saath.voice.domain.command.CommandParser
import `in`.saath.voice.domain.interaction.ElapsedClock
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ContactDraft(
    val exactName: String = "",
    val spokenName: String = "",
    val hindi: String = "",
    val bengali: String = "",
    val relationship: String = "",
    val nicknames: List<String> = emptyList(),
    val newNickname: String = "",
    val languageVariations: String = "",
    val reviewVariations: Boolean? = null,
    val whatsAppNumber: String = "",
    val portrait: String? = null
) : Serializable

private fun Contact.draft() = ContactDraft(
    exactName, spokenName, hindiPronunciation, bengaliPronunciation, relationships, nicknamesList, "", languageVariations,
    reviewVariations = false.takeIf { languageVariations.isNotBlank() && !variationsApproved },
    whatsAppNumber = whatsAppNumber.orEmpty(),
    portrait = portrait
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
        val replacementConfirmed: Boolean? = null,
        val numberToReview: String? = null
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
    private val saved: SavedStateHandle,
    private val clock: ElapsedClock = deviceClock
) : ViewModel() {
    private val mutableState = MutableStateFlow<EditorState>(EditorState.Loading)
    val state = mutableState.asStateFlow()
    private val input = MutableStateFlow(0f)
    val inputLevel = input.asStateFlow()
    private var original: Contact? = null
    private var legacy: Contact? = null
    private val repairKey = saved.get<String>(REPAIR_KEY)
    private val targetId = id ?: saved.get<String>("draftId")
        ?: UUID.randomUUID().toString().also { saved["draftId"] = it }
    private var request = 0
    private var testing: Boolean? = null
    private var permissionExpires = 0L
    private var deadline: Job? = null

    init { load() }

    private fun load(discardStale: Boolean = false) {
        mutableState.value = EditorState.Loading
        viewModelScope.launch {
            try {
                val people = repository.contacts.first()
                original = people.firstOrNull { it.id == targetId }
                val prior = saved.get<ContactDraft>("original").takeUnless { discardStale }
                val restored = saved.get<ContactDraft>("draft").takeUnless { discardStale }
                val repair = repairKey?.let { key -> repository.repairs.first().find { it.key == key } }
                legacy = repair?.draft?.copy(id = targetId)
                val initial = original?.draft() ?: legacy?.draft() ?: ContactDraft()
                // A process can die after commit and before the editor receives its completion.
                if (original != null && saved.get<ContactDraft>("pendingSave") == initial) {
                    mutableState.value = EditorState.Saved
                } else if ((id != null && original == null) || (repairKey != null && repair == null)) {
                    mutableState.value = EditorState.Error
                } else {
                    saved.remove<ContactDraft>("pendingSave")
                    if (discardStale) saved.remove<ContactDraft>("draft")
                    val stale = prior != null && prior != initial
                    mutableState.value = EditorState.Editing(restored ?: initial, repairSource = repair?.source,
                        stale = stale, error = if (stale) R.string.contact_changed else null,
                        replacementConfirmed = if (repair?.wholeDocument == true) false else null)
                    if (prior == null) saved["original"] = initial
                }
            } catch (cancelled: CancellationException) {
                mutableState.value = EditorState.Error
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = EditorState.Error
            }
        }
    }

    fun reload() {
        val current = state.value
        if (current == EditorState.Error) load()
        else if (current is EditorState.Editing && current.stale) load(discardStale = true)
    }

    private fun edit(block: EditorState.Editing.() -> EditorState.Editing) {
        mutableState.update { if (it is EditorState.Editing && !it.saving && !it.stale) it.block() else it }
    }

    private fun updateDraft(draft: ContactDraft) {
        val current = state.value as? EditorState.Editing ?: return
        if (current.saving || current.stale || current.recording) return
        saved["draft"] = draft
        edit { copy(draft = draft, error = null, speech = null, numberToReview = null) }
    }

    fun change(draft: ContactDraft) {
        // Appending to an old list must not silently approve the inherited entries.
        val prior = original ?: legacy
        val review = if (prior != null && !prior.variationsApproved && prior.languageVariations.isNotBlank()) {
            val old = Contact.splitTerms(prior.languageVariations).map(Contact::normalized)
            val retained = draft.languageVariations == prior.languageVariations ||
                Contact.splitTerms(draft.languageVariations).any { Contact.normalized(it) in old }
            if (retained) draft.reviewVariations == true else null
        } else null
        updateDraft(draft.copy(reviewVariations = review))
    }

    fun confirmDocumentReplacement(confirmed: Boolean) {
        edit { if (replacementConfirmed != null) copy(replacementConfirmed = confirmed) else this }
    }

    private fun candidate(draft: ContactDraft) = Contact(
        id = targetId,
        exactName = draft.exactName.trim(),
        spokenName = draft.spokenName.trim(),
        hindiPronunciation = draft.hindi.trim(),
        bengaliPronunciation = draft.bengali.trim(),
        relationships = draft.relationship.trim(),
        nicknamesList = draft.nicknames,
        languageVariations = draft.languageVariations,
        variationsApproved = draft.languageVariations.isNotBlank() && draft.reviewVariations != false,
        whatsAppNumber = draft.whatsAppNumber.ifEmpty { null },
        portrait = draft.portrait
    )

    private fun uniqueMatch(alias: String, draft: ContactDraft): Boolean {
        val snapshot = repository.loadAll().filterNot { it.id == targetId } + candidate(draft)
        return parser.canTeach(alias, targetId, snapshot)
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
        val draft = if (current.speech is NicknameSpeech.Review) current.draft.copy(newNickname = name)
            else current.draft
        saved["draft"] = draft
        submit(current.copy(draft = draft)) {
            val updated = withNickname(draft, name)
            if (!scan { uniqueMatch(name, updated) }) throw AliasConflict()
            saved["draft"] = updated
            current.copy(draft = updated, speech = null, error = null)
        }
    }

    // Only the operation owns the busy state. Recover from the editable snapshot, including
    // when cancellation interrupts a suspended scan or write. All state publication is on Main.
    private fun submit(current: EditorState.Editing, operation: suspend () -> EditorState) {
        val ready = current.copy(speech = null, error = null)
        mutableState.value = ready.copy(saving = true)
        viewModelScope.launch {
            val result = try {
                operation()
            } catch (cancelled: CancellationException) {
                // An interrupted operation in a live editor has no pending completion.
                // Keep the marker on owner teardown in case Room already committed.
                if (isActive) saved.remove<ContactDraft>("pendingSave")
                mutableState.value = ready.copy(error = R.string.save_failed)
                throw cancelled
            } catch (_: AliasConflict) {
                ready.copy(error = R.string.nickname_conflict)
            } catch (_: DuplicateWhatsAppNumber) {
                ready.copy(error = R.string.whatsapp_number_taken)
            } catch (_: StaleContact) {
                ready.copy(error = R.string.contact_changed, stale = true)
            } catch (_: Exception) {
                ready.copy(error = R.string.save_failed)
            }
            if (result != EditorState.Saved) saved.remove<ContactDraft>("pendingSave")
            mutableState.value = result
        }
    }

    private suspend fun <T> scan(block: () -> T): T =
        if (repository.loadAll().size < 32) block() else withContext(Dispatchers.Default) { block() }

    fun requestSpeech(test: Boolean): Boolean {
        val current = state.value as? EditorState.Editing ?: return false
        if (testing != null || current.saving || current.stale || current.recording) return false
        testing = test
        permissionExpires = clock.nowMs() + PERMISSION_WINDOW_MS
        deadline = viewModelScope.launch {
            delay(PERMISSION_WINDOW_MS)
            testing = null
            edit { copy(error = R.string.widget_permission_missing) }
        }
        return true
    }

    fun foregroundLost() {
        if (testing != null || (state.value as? EditorState.Editing)?.recording == true) cancelSpeech()
    }

    fun permissionResult(granted: Boolean) {
        val test = testing ?: return
        deadline?.cancel()
        testing = null
        if (clock.nowMs() >= permissionExpires) return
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
            private var finished = false
            override fun onReadyForSpeech() = progress(NicknameSpeech.Listening)
            override fun onSpeechStarted() = progress(NicknameSpeech.Listening)
            override fun onTranscribing() = progress(NicknameSpeech.Transcribing)
            override fun onInputLevel(level: Float) {
                if (!level.isFinite()) return
                viewModelScope.launch {
                    if (token == request && !finished && (state.value as? EditorState.Editing)?.speech == NicknameSpeech.Listening) {
                        input.value = level.coerceIn(0f, 1f)
                    }
                }
            }
            override fun onResult(result: String) = complete(result.trim(), null)
            override fun onError(error: String) = complete("", R.string.speech_failed)
            override fun onFailure(failure: SpeechFailure) = complete("", failure.message)

            private fun progress(value: NicknameSpeech.Active) {
                viewModelScope.launch {
                    if (token != request || finished) return@launch
                    if (value == NicknameSpeech.Transcribing) input.value = 0f
                    edit { if (speech == NicknameSpeech.Transcribing) this else copy(speech = value) }
                }
            }

            private fun complete(text: String, failure: Int?) {
                viewModelScope.launch {
                    if (token != request || finished) return@launch
                    finished = true
                    input.value = 0f
                    recognizer.stop()
                    deadline?.cancel()
                    val match = try {
                        test && text.isNotBlank() && scan {
                            current.draft.nicknames.any { Contact.normalized(it) == Contact.normalized(text) } &&
                                uniqueMatch(text, current.draft)
                        }
                    } catch (cancelled: CancellationException) {
                        if (token == request) cancelSpeech()
                        throw cancelled
                    } catch (_: Exception) {
                        if (token == request) {
                            request++
                            edit { copy(speech = null, error = R.string.load_failed) }
                        }
                        return@launch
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
        input.value = 0f
        deadline?.cancel()
        testing = null
        recognizer.stop()
        edit { copy(speech = null) }
    }

    fun save() {
        val current = state.value as? EditorState.Editing ?: return
        if (current.saving || current.stale || current.recording || current.speech is NicknameSpeech.Review) return
        if (current.replacementConfirmed == false || current.numberToReview != null) return
        if (!Contact.hasDisplayName(current.draft.exactName)) {
            mutableState.value = current.copy(error = R.string.err_exact_name_required, saving = false)
            return
        }
        val draft = current.draft
        if (draft.reviewVariations == false && draft.languageVariations != (original ?: legacy)?.languageVariations) {
            return edit { copy(error = R.string.review_required) }
        }
        val number = draft.whatsAppNumber.ifEmpty { null }
        if (number != null && !Contact.isValidWhatsAppNumber(number)) {
            return edit { copy(error = R.string.whatsapp_number_invalid) }
        }
        val previous = original?.whatsAppNumber
        if (number != previous || (number != null && draft.exactName.trim() != original?.exactName)) {
            return edit { copy(numberToReview = number ?: previous, error = null) }
        }
        persist(current)
    }

    // Approval is single-use and belongs to the exact dialog shown. Restoring a draft never saves it.
    fun reviewNumber(shown: EditorState.Editing, accepted: Boolean) {
        if (shown !== state.value || shown.numberToReview == null) return
        val reviewed = shown.copy(numberToReview = null)
        if (accepted) persist(reviewed) else mutableState.value = reviewed
    }

    private fun persist(current: EditorState.Editing) {
        val draft = current.draft
        submit(current) {
            val contact = candidate(if (draft.newNickname.isBlank()) draft else withNickname(draft, draft.newNickname))
            val variations = contact.pronunciations.map(Contact::normalized)
            if (contact.variationsApproved && (variations.isEmpty() || variations.distinct().size != variations.size)) {
                throw AliasConflict()
            }
            saved["pendingSave"] = contact.draft()
            val before = original
            repository.saveEdit(before, contact, repairKey) { proposed ->
                // An existing conflict on the other form must remain ambiguous but repairable.
                // Validate each new association, including an explicit review of unchanged text.
                val taught = buildList {
                    addAll(contact.nicknamesList - before?.nicknamesList.orEmpty())
                    addAll(contact.relationTerms - before?.relationTerms.orEmpty())
                    fun changed(value: String, previous: String?) {
                        if (value.isNotEmpty() && value != previous) add(value)
                    }
                    changed(contact.spokenName, before?.spokenName)
                    changed(contact.hindiPronunciation, before?.hindiPronunciation)
                    changed(contact.bengaliPronunciation, before?.bengaliPronunciation)
                    if (contact.pronunciations != before?.pronunciations) addAll(variations)
                }
                // A nonempty list entry can normalize to nothing after stripping joiners.
                for (alias in taught.distinct()) {
                    if (!parser.canTeach(alias, targetId, proposed)) throw AliasConflict()
                }
                if (contact.exactName != before?.exactName) {
                    val exact = Contact.normalized(contact.exactName)
                    // Two people can share a display name when each has a separately
                    // reviewed number. Alias conflicts and unlinked duplicates still
                    // require correction. The repository enforces number uniqueness.
                    val namesakes = proposed.filter { it.id != targetId && Contact.normalized(it.exactName) == exact }
                    if (namesakes.any { it.whatsAppNumber == null || contact.whatsAppNumber == null } ||
                        parser.resolveAlias(contact.exactName, proposed).matches.any {
                            it.id != targetId && Contact.normalized(it.exactName) != exact
                        }
                    ) throw AliasConflict()
                }
            }
            EditorState.Saved
        }
    }

    override fun onCleared() = cancelSpeech()

    companion object {
        const val REPAIR_KEY = "repairKey"
    }
}
