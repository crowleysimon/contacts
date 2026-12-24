package com.crowleysimon.contacts.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.contacts.data.Contact
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.data.fromSavedJson
import com.crowleysimon.contacts.data.toSavedJson
import com.crowleysimon.contacts.data.ContactSearch
import com.crowleysimon.contacts.data.ContactSummary
import com.crowleysimon.contacts.data.ContactsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ContactsUiState(
    val contacts: List<ContactSummary> = emptyList(),
    val loading: Boolean = false,
    val error: Boolean = false,
    val permissionDenied: Boolean = false,
)

sealed interface ContactUiState {
    data object Loading : ContactUiState
    data object Missing : ContactUiState
    data object PermissionDenied : ContactUiState
    data class Error(val retrying: Boolean) : ContactUiState
    /** A restored value is displayable but cannot authorize a write until lookup resolution succeeds. */
    data class Loaded(val contact: Contact, val error: Boolean = false, val restored: Boolean = false) : ContactUiState
}

enum class MutationCompletion { Saved, Deleted, Favorite }

data class MutationUiState(
    val inFlight: Boolean = false,
    val error: Boolean = false,
    val reconcileCreate: Boolean = false,
    val completion: MutationCompletion? = null,
    val savedId: Long? = null,
    val contactRemains: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ContactsViewModel @Inject constructor(
    private val repository: ContactsRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val refreshTick = MutableStateFlow(0)

    /** One shared provider observation feeds both Home and Search. */
    private val observedContacts: Flow<ContactsUiState> = refreshTick.flatMapLatest {
        flow {
            var last = ContactsUiState(loading = true)
            emit(last)
            var failures = 0
            while (failures <= MAX_RETRIES) {
                try {
                    repository.contacts.collect { contacts ->
                        last = ContactsUiState(contacts = contacts)
                        emit(last)
                    }
                    break
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: SecurityException) {
                    emit(last.copy(loading = false, error = true, permissionDenied = true))
                    break
                } catch (_: Throwable) {
                    failures += 1
                    last = last.copy(loading = false, error = true, permissionDenied = false)
                    emit(last)
                    if (failures <= MAX_RETRIES) delay(failures * RETRY_DELAY_MS) else break
                }
            }
        }
    }.shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    val listState: StateFlow<ContactsUiState> = observedContacts.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ContactsUiState(loading = true),
    )

    val searchQuery: StateFlow<String> = savedState.getStateFlow(KEY_SEARCH_QUERY, "")

    val searchResults: StateFlow<List<ContactSummary>> = combine(observedContacts, searchQuery) { state, text ->
        if (text.isBlank()) {
            emptyList()
        } else {
            state.contacts.filter { contact ->
                ContactSearch.matches(
                    query = text,
                    displayName = contact.displayName,
                    phones = contact.phones.ifEmpty { listOfNotNull(contact.primaryPhone) },
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    fun setQuery(value: String) {
        savedState[KEY_SEARCH_QUERY] = value
    }

    fun appendQuery(value: String) {
        setQuery(searchQuery.value + value)
    }

    fun refresh() {
        refreshTick.value += 1
    }

    private val detailStates = mutableMapOf<Pair<Long, String?>, StateFlow<ContactUiState>>()

    /** A good snapshot is retained across retries and process recreation. */
    fun savedContact(id: Long, lookupKey: String?): ContactUiState.Loaded? =
        savedState.get<String>(detailKey(id, lookupKey))?.fromSavedJson<Contact>()?.let { ContactUiState.Loaded(it, restored = true) }

    private fun cacheContact(contact: Contact) {
        savedState[detailKey(contact.id, contact.lookupKey)] = contact.toSavedJson()
    }

    private fun detailKey(id: Long, lookupKey: String?) = "contacts.detail.$id.${lookupKey ?: "legacy"}"

    fun contactState(id: Long, lookupKey: String? = null): Flow<ContactUiState> =
        detailStates.getOrPut(id to lookupKey) {
            observeContactState(id, lookupKey).stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                savedContact(id, lookupKey) ?: ContactUiState.Loading,
            )
        }

    private fun observeContactState(id: Long, lookupKey: String?): Flow<ContactUiState> = refreshTick.flatMapLatest {
        flow {
            var last: ContactUiState = savedContact(id, lookupKey)
                ?: ContactUiState.Loading
            emit(last)
            var failures = 0
            while (failures <= MAX_RETRIES) {
                try {
                    repository.observeContact(id, lookupKey).collect { contact ->
                        last = contact?.let {
                            cacheContact(it)
                            ContactUiState.Loaded(it)
                        } ?: ContactUiState.Missing
                        emit(last)
                    }
                    break
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: SecurityException) {
                    emit(ContactUiState.PermissionDenied)
                    break
                } catch (_: Throwable) {
                    failures += 1
                    last = when (val previous = last) {
                        is ContactUiState.Loaded -> previous.copy(error = true)
                        else -> ContactUiState.Error(retrying = failures <= MAX_RETRIES)
                    }
                    emit(last)
                    if (failures <= MAX_RETRIES) delay(failures * RETRY_DELAY_MS) else break
                }
            }
        }
    }

    /** Saved draft + target + operation key recovers an ambiguous provider call. */
    val pendingSaveId: StateFlow<Long?> = savedState.getStateFlow(KEY_PENDING_ID, null)
    val pendingSaveDraft: StateFlow<ContactDraft?> = savedState.getStateFlow<String?>(KEY_PENDING_DRAFT, null)
        .map { it?.fromSavedJson<ContactDraft>() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, savedState.get<String>(KEY_PENDING_DRAFT)?.fromSavedJson())
    val savedPendingSaves: Flow<Boolean> = pendingSaveDraft.map { it != null }

    private val _mutationState = MutableStateFlow(
        if (pendingSaveId.value == 0L) {
            MutationUiState(inFlight = true, reconcileCreate = true)
        } else {
            MutationUiState(error = pendingSaveDraft.value != null)
        },
    )
    val mutationState: StateFlow<MutationUiState> = _mutationState.asStateFlow()

    init {
        val draft = pendingSaveDraft.value
        if (pendingSaveId.value == 0L && draft?.operationId != null) {
            viewModelScope.launch { performSavedWrite(null, draft, reconcileFirst = true) }
        }
    }

    /** Edits retain their optimistic baseline but resolve lookup/raw-row identity again. */
    fun resumePendingEdit(originalId: Long, resolved: Contact): Boolean {
        if (_mutationState.value.inFlight || pendingSaveId.value != originalId) return false
        savedState[KEY_PENDING_ID] = resolved.id
        val draft = pendingSaveDraft.value ?: return false
        save(resolved.id, draft.copy(source = resolved.editSource))
        return true
    }


    /** Mutation jobs outlive composition/configuration; they own every provider call. */
    fun save(id: Long?, draft: ContactDraft) {
        if (_mutationState.value.inFlight) return
        val reconcileFirst = id == null && _mutationState.value.reconcileCreate
        val savedDraft = pendingSaveDraft.value
        val operationId = if (
            (reconcileFirst || (id != null && pendingSaveId.value == id)) && savedDraft?.operationId != null
        ) {
            savedDraft.operationId
        } else {
            UUID.randomUUID().toString()
        }
        val write = draft.copy(operationId = operationId)
        savedState[KEY_PENDING_CREATE] = id == null
        savedState[KEY_CREATE_OPERATION] = operationId
        savedState[KEY_PENDING_ID] = id ?: 0L
        savedState[KEY_PENDING_DRAFT] = write.toSavedJson()
        _mutationState.value = MutationUiState(inFlight = true, reconcileCreate = reconcileFirst)
        viewModelScope.launch { performSavedWrite(id, write, reconcileFirst) }
    }

    private suspend fun performSavedWrite(id: Long?, draft: ContactDraft, reconcileFirst: Boolean) {
        val result = if (id == null) {
            if (reconcileFirst) {
                val existing = repository.reconcileCreate(draft)
                existing.exceptionOrNull()?.let { Result.failure(it) }
                    ?: existing.getOrNull()?.let { Result.success(it) }
                    ?: repository.create(draft)
            } else {
                repository.create(draft)
            }
        } else repository.update(id, draft).map { id }
        result.onSuccess { savedId ->
            clearPendingSave()
            savedState.remove<String>(KEY_CREATE_OPERATION)
            savedState.remove<Long>(KEY_PENDING_ID)
            savedState.remove<String>(KEY_PENDING_DRAFT)
            _mutationState.value = MutationUiState(
                completion = MutationCompletion.Saved,
                savedId = savedId,
            )
        }.onFailure {
            // Providers that discard SOURCE_ID cannot guarantee exactly-once writes.
            _mutationState.value = MutationUiState(error = true, reconcileCreate = id == null)
        }
    }

    fun delete(id: Long) {
        if (_mutationState.value.inFlight) return
        _mutationState.value = MutationUiState(inFlight = true)
        viewModelScope.launch {
            repository.delete(id).onSuccess { remains ->
                _mutationState.value = MutationUiState(
                    completion = MutationCompletion.Deleted,
                    contactRemains = remains,
                )
            }.onFailure {
                _mutationState.value = MutationUiState(error = true)
            }
        }
    }

    fun setFavorite(id: Long, favorite: Boolean) {
        if (_mutationState.value.inFlight) return
        _mutationState.value = MutationUiState(inFlight = true)
        viewModelScope.launch {
            repository.setFavorite(id, favorite).onSuccess {
                _mutationState.value = MutationUiState(completion = MutationCompletion.Favorite)
            }.onFailure {
                _mutationState.value = MutationUiState(error = true)
            }
        }
    }

    fun abandonSave(id: Long?) {
        val pendingId = savedState.get<Long>(KEY_PENDING_ID) ?: return
        if (pendingId == (id ?: 0L)) {
            clearPendingSave()
            if (!_mutationState.value.inFlight) _mutationState.value = MutationUiState()
        }
    }

    private fun clearPendingSave() {
        savedState[KEY_PENDING_CREATE] = false
        savedState.remove<String>(KEY_CREATE_OPERATION)
        savedState.remove<Long>(KEY_PENDING_ID)
        savedState.remove<String>(KEY_PENDING_DRAFT)
    }

    fun clearMutation() {
        if (!_mutationState.value.inFlight) _mutationState.value = MutationUiState()
    }

    private companion object {
        const val KEY_SEARCH_QUERY = "contacts.search.query"
        const val KEY_PENDING_CREATE = "contacts.create.pending"
        const val KEY_CREATE_OPERATION = "contacts.create.operation"
        const val KEY_PENDING_ID = "contacts.pending.id"
        const val KEY_PENDING_DRAFT = "contacts.pending.draft"
        const val MAX_RETRIES = 3
        const val RETRY_DELAY_MS = 250L
    }
}
