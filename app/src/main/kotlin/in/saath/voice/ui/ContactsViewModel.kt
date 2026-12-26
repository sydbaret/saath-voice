package `in`.saath.voice.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface ContactsState {
    data object Loading : ContactsState
    data object Error : ContactsState
    data class Ready(
        val contacts: List<Contact>,
        val query: String = "",
        val pending: Removal? = null,
        val deleting: Boolean = false,
        val deleteFailed: Boolean = false
    ) : ContactsState {
        val filtered: List<Contact>
            get() {
                val term = query.trim().takeIf { it.isNotEmpty() } ?: return contacts
                return contacts.filter { contact ->
                    with(contact) {
                        listOf(exactName, spokenName, relationships, hindiPronunciation, bengaliPronunciation)
                            .any { it.contains(term, ignoreCase = true) } ||
                            nicknamesList.any { it.contains(term, ignoreCase = true) }
                    }
                }
            }
    }
}

internal sealed interface Removal {
    data object All : Removal
    data class Person(val contact: Contact) : Removal
}

internal class ContactsViewModel(private val repository: ContactRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<ContactsState>(ContactsState.Loading)
    val state = mutableState.asStateFlow()
    private var loading: Job? = null

    init {
        load()
    }

    fun load() {
        loading?.cancel()
        mutableState.value = ContactsState.Loading
        loading = viewModelScope.launch {
            repository.contacts
                .catch { mutableState.value = ContactsState.Error }
                .collect { contacts ->
                    mutableState.update { previous ->
                        (previous as? ContactsState.Ready)?.copy(contacts = contacts)
                            ?: ContactsState.Ready(contacts)
                    }
                }
        }
    }

    private fun change(block: ContactsState.Ready.() -> ContactsState.Ready) {
        mutableState.update { if (it is ContactsState.Ready) it.block() else it }
    }

    fun search(query: String) = change { copy(query = query) }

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
                    Removal.All -> repository.clear()
                    is Removal.Person -> repository.delete(request.contact.id)
                }
                change { copy(deleting = false, pending = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                change { copy(deleting = false, deleteFailed = true) }
            }
        }
    }
}
