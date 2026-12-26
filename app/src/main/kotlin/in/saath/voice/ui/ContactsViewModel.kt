package `in`.saath.voice.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.domain.ContactRepair
import `in`.saath.voice.domain.StaleContact
import `in`.saath.voice.domain.UnreadableContacts
import `in`.saath.voice.domain.command.VoiceVocabulary
import `in`.saath.voice.domain.command.matchesRelationship
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface ContactsState {
    data object Loading : ContactsState
    data class Error(val mayRecover: Boolean) : ContactsState
    data class Ready(
        val contacts: List<Contact>,
        val query: String = "",
        val filtered: List<Contact> = contacts,
        val repairs: List<ContactRepair> = emptyList(),
        val pending: Removal? = null,
        val deleting: Boolean = false,
        val deleteFailed: Boolean = false
    ) : ContactsState
}

internal sealed interface Removal {
    data object All : Removal
    data class Person(val contact: Contact) : Removal
}

internal class ContactsViewModel(private val repository: ContactRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<ContactsState>(ContactsState.Loading)
    val state = mutableState.asStateFlow()
    private var loading: Job? = null
    private var filtering: Job? = null

    init {
        load()
    }

    fun load() = load(recover = false)
    fun recover() = load(recover = true)

    private fun load(recover: Boolean) {
        loading?.cancel()
        filtering?.cancel()
        mutableState.value = ContactsState.Loading
        loading = viewModelScope.launch {
            try {
                if (recover) repository.startRecovery()
                repository.contacts.combine(repository.repairs) { people, repairs -> people to repairs }
                    .collect { (contacts, repairs) ->
                        val current = state.value as? ContactsState.Ready
                        mutableState.value = current?.copy(
                            contacts = contacts, repairs = repairs, filtered = emptyList(),
                            pending = current.pending.takeIf { current.deleting || contacts == current.contacts }
                        )
                            ?: ContactsState.Ready(contacts, repairs = repairs)
                        search(if (contacts.isEmpty()) "" else current?.query.orEmpty())
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = ContactsState.Error(error is UnreadableContacts)
            }
        }
    }

    private fun change(block: ContactsState.Ready.() -> ContactsState.Ready) {
        mutableState.update { if (it is ContactsState.Ready) it.block() else it }
    }

    fun search(query: String) {
        val current = state.value as? ContactsState.Ready ?: return
        filtering?.cancel()
        val people = current.contacts
        val term = Contact.normalized(query)
        change { copy(query = query) }
        filtering = viewModelScope.launch {
            val matches = when {
                term.isEmpty() -> people
                people.size < 32 -> matching(people, term)
                else -> withContext(Dispatchers.Default) { matching(people, term) }
            }
            change { copy(filtered = matches) }
        }
    }

    private suspend fun matching(people: List<Contact>, term: String): List<Contact> {
        val context = currentCoroutineContext()
        val key = VoiceVocabulary.relation(term)
        // Number search is local to the touch directory. Digits never become
        // spoken aliases or change the resolver's matching rules.
        val digits = term.removePrefix("+").filterNot { it == ' ' || it == '-' || it == '(' || it == ')' }
            .takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }
        return people.filter { contact ->
            context.ensureActive()
            (digits != null && contact.whatsAppNumber?.contains(digits) == true) ||
                contact.searchTerms.any { it.contains(term) } || contact.relationTerms.any { it.contains(term) } ||
                contact.matchesRelationship(key, includeNames = true)
        }
    }

    fun requestRemoval(pending: Removal?) {
        change { if (deleting) this else copy(pending = pending, deleteFailed = false) }
    }

    fun confirmRemoval() {
        val current = state.value as? ContactsState.Ready ?: return
        val request = current.pending ?: return
        if (current.deleting) return
        change { copy(deleting = true, deleteFailed = false) }
        viewModelScope.launch {
            try {
                when (request) {
                    Removal.All -> repository.clear(current.contacts)
                    is Removal.Person -> repository.delete(request.contact.id, request.contact)
                }
                change { copy(deleting = false, pending = null) }
            } catch (cancelled: CancellationException) {
                change { copy(deleting = false, deleteFailed = true) }
                throw cancelled
            } catch (_: StaleContact) {
                change { copy(deleting = false, pending = null) }
            } catch (_: Exception) {
                change { copy(deleting = false, deleteFailed = true) }
            }
        }
    }
}
