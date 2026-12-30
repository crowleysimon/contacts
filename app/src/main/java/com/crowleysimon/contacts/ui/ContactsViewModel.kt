package com.crowleysimon.contacts.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.contacts.data.Contact
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.data.ContactSearch
import com.crowleysimon.contacts.data.ContactSort
import com.crowleysimon.contacts.data.ContactSummary
import com.crowleysimon.contacts.data.ContactsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

data class ContactsUiState(
    val contacts: List<ContactSummary> = emptyList(),
    val loading: Boolean = false,
    val error: Boolean = false,
) {
    val favourites: List<ContactSummary>
        get() = ContactSort.sortedAlphabetical(contacts.filter { it.starred })

    val allAlphabetical: List<ContactSummary>
        get() = ContactSort.sortedAlphabetical(contacts)
}

sealed interface ContactUiState {
    data object Loading : ContactUiState
    data object Missing : ContactUiState
    data class Loaded(val contact: Contact) : ContactUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ContactsViewModel @Inject constructor(
    private val repository: ContactsRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val refreshTick = MutableStateFlow(0)

    private val contactsFlow = refreshTick.flatMapLatest { repository.contacts }

    val listState: StateFlow<ContactsUiState> = contactsFlow
        .map { ContactsUiState(contacts = it, loading = false) }
        .catch { emit(ContactsUiState(loading = false, error = true)) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ContactsUiState(loading = true),
        )

    val searchQuery: StateFlow<String> = query.asStateFlow()

    val searchResults: StateFlow<List<ContactSummary>> = combine(contactsFlow, query) { contacts, text ->
        if (text.isBlank()) {
            emptyList()
        } else {
            contacts.filter { contact ->
                ContactSearch.matches(
                    query = text,
                    displayName = contact.displayName,
                    phones = contact.phones.ifEmpty { listOfNotNull(contact.primaryPhone) },
                )
            }
        }
    }
        .catch { emit(emptyList()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    fun setQuery(value: String) {
        query.value = value
    }

    fun appendQuery(value: String) {
        query.value = query.value + value
    }

    fun refresh() {
        refreshTick.value += 1
    }

    fun contactState(id: Long): Flow<ContactUiState> = repository.observeContact(id)
        .map { contact -> contact?.let(ContactUiState::Loaded) ?: ContactUiState.Missing }
        .onStart { emit(ContactUiState.Loading) }
        .catch { emit(ContactUiState.Missing) }

    suspend fun save(id: Long?, draft: ContactDraft): Result<Long> =
        if (id == null) {
            repository.create(draft)
        } else {
            repository.update(id, draft).map { id }
        }

    suspend fun delete(id: Long): Result<Unit> = repository.delete(id)

    suspend fun setFavorite(id: Long, favorite: Boolean): Result<Unit> =
        repository.setFavorite(id, favorite)
}
