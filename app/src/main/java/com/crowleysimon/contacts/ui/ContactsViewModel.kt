package com.crowleysimon.contacts.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.contacts.data.Contact
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.data.fromSavedJson
import com.crowleysimon.contacts.data.toSavedJson
import com.crowleysimon.contacts.data.ContactSearch
import com.crowleysimon.contacts.data.ContactSort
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
) {
    val favourites: List<ContactSummary>
        get() = ContactSort.sortedAlphabetical(contacts.filter { it.starred })

    val allAlphabetical: List<ContactSummary>
        get() = ContactSort.sortedAlphabetical(contacts)
}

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
    /** The requested write was not submitted; retry after current lookup resolution. */
    val resolving: Boolean = false,
    val reconcileCreate: Boolean = false,
    val completion: MutationCompletion? = null,
    val savedId: Long? = null,
    /** Identifies the save that owns a transient, error, or completed result. */
    val operationId: String? = null,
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

    // Saved contacts are display snapshots, never proof of current write identity.
    // Only emission through observeContactState, using the exact requested ID and
    // lookup key, populates this in-memory registry for the current ViewModel.
    private val resolvedContacts = mutableMapOf<Pair<Long, String?>, Contact>()
    private var resolvingIdentity: Pair<Long, String?>? = null
    private fun contactKey(id: Long, lookupKey: String?) = id to lookupKey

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
            // A refresh invalidates both restored snapshots and older fresh reads
            // until this exact lookup produces a new provider result.
            resolvedContacts.remove(contactKey(id, lookupKey))
            var last: ContactUiState = savedContact(id, lookupKey)
                ?: ContactUiState.Loading
            emit(last)
            var failures = 0
            while (failures <= MAX_RETRIES) {
                try {
                    repository.observeContact(id, lookupKey).collect { contact ->
                        last = contact?.let {
                            resolvedContacts[contactKey(id, lookupKey)] = it
                            savedState[detailKey(id, lookupKey)] = it.toSavedJson()
                            cacheContact(it)
                            if (resolvingIdentity == contactKey(id, lookupKey)) {
                                resolvingIdentity = null
                                _mutationState.value = MutationUiState()
                            }
                            ContactUiState.Loaded(it)
                        } ?: run {
                            resolvedContacts.remove(contactKey(id, lookupKey))
                            ContactUiState.Missing
                        }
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
    private val _pendingSaveDraft = MutableStateFlow(
        savedState.get<String>(KEY_PENDING_DRAFT)?.fromSavedJson<ContactDraft>(),
    )
    val pendingSaveDraft: StateFlow<ContactDraft?> = _pendingSaveDraft.asStateFlow()
    val savedPendingSaves: Flow<Boolean> = pendingSaveDraft.map { it != null }

    private val _mutationState = MutableStateFlow(
        if (pendingSaveId.value == 0L) {
            MutationUiState(inFlight = true, reconcileCreate = true, operationId = pendingSaveDraft.value?.operationId)
        } else {
            MutationUiState(resolving = pendingSaveDraft.value != null, operationId = pendingSaveDraft.value?.operationId)
        },
    )
    val mutationState: StateFlow<MutationUiState> = _mutationState.asStateFlow()

    init {
        val draft = pendingSaveDraft.value
        if (pendingSaveId.value == 0L && draft?.operationId != null) {
            viewModelScope.launch { performSavedWrite(null, draft, reconcileFirst = true) }
        }
    }

    /** Only the observation for the original lookup can authorize rebinding a pending edit. */
    fun resumePendingEdit(originalId: Long, lookupKey: String?, resolved: Contact): Boolean {
        val originalKey = contactKey(originalId, lookupKey)
        if (_mutationState.value.inFlight ||
            pendingSaveId.value != originalId ||
            resolvedContacts[originalKey] != resolved ||
            resolved.editSource?.contactId != resolved.id
        ) {
            return false
        }
        val draft = pendingSaveDraft.value ?: return false
        val write = draft.copy(source = resolved.editSource)
        resolvingIdentity = null
        savedState[KEY_PENDING_ID] = resolved.id
        startSave(resolved.id, write)
        return true
    }

    /** A write not backed by current provider resolution is a visible no-op. */
    private fun waitForResolution(id: Long, lookupKey: String?) {
        resolvingIdentity = contactKey(id, lookupKey)
        _mutationState.value = MutationUiState(resolving = true)
    }

    /** Mutation jobs outlive composition/configuration; they own every provider call. */
    fun save(id: Long?, draft: ContactDraft, lookupKey: String? = null) {
        if (_mutationState.value.inFlight) return
        // Creation has no existing target and remains available while details resolve.
        if (id != null) {
            val resolved = resolvedContacts[contactKey(id, lookupKey)]?.takeIf { it.id == id }
            // The source must be the freshly read row identity, not an aggregate
            // snapshot retained by the editor. A pending edit uses the provenance-
            // checked resumePendingEdit path instead of substituting that identity.
            if (resolved == null || draft.source == null || draft.source != resolved.editSource) {
                waitForResolution(id, lookupKey)
                return
            }
        }
        resolvingIdentity = null
        startSave(id, draft)
    }

    private fun startSave(id: Long?, draft: ContactDraft) {
        if (_mutationState.value.inFlight) return
        val reconcileFirst = id == null && _mutationState.value.reconcileCreate
        val savedDraft = pendingSaveDraft.value
        val operationId = draft.operationId ?: if (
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
        _pendingSaveDraft.value = write
        savedState[KEY_PENDING_DRAFT] = write.toSavedJson()
        _mutationState.value = MutationUiState(
            inFlight = true,
            reconcileCreate = reconcileFirst,
            operationId = operationId,
        )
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
                operationId = draft.operationId,
            )
        }.onFailure {
            // Providers that discard SOURCE_ID cannot guarantee exactly-once writes.
            _mutationState.value = MutationUiState(
                error = true,
                reconcileCreate = id == null,
                operationId = draft.operationId,
            )
        }
    }

    fun delete(id: Long, lookupKey: String? = null): Boolean {
        if (_mutationState.value.inFlight) return false
        if (resolvedContacts[contactKey(id, lookupKey)]?.id != id) {
            waitForResolution(id, lookupKey)
            return false
        }
        resolvingIdentity = null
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
        return true
    }

    fun setFavorite(id: Long, favorite: Boolean, lookupKey: String? = null): Boolean {
        if (_mutationState.value.inFlight) return false
        if (resolvedContacts[contactKey(id, lookupKey)]?.id != id) {
            waitForResolution(id, lookupKey)
            return false
        }
        resolvingIdentity = null
        _mutationState.value = MutationUiState(inFlight = true)
        viewModelScope.launch {
            repository.setFavorite(id, favorite).onSuccess {
                _mutationState.value = MutationUiState(completion = MutationCompletion.Favorite)
            }.onFailure {
                _mutationState.value = MutationUiState(error = true)
            }
        }
        return true
    }

    fun abandonSave(id: Long?) {
        val pendingId = savedState.get<Long>(KEY_PENDING_ID) ?: return
        // Submission cannot be cancelled by navigation. Retain both operation
        // metadata and the draft until the provider resolves the write.
        if (_mutationState.value.inFlight) return
        if (pendingId == (id ?: 0L)) {
            clearPendingSave()
            if (!_mutationState.value.inFlight) _mutationState.value = MutationUiState()
        }
    }

    private fun clearPendingSave() {
        _pendingSaveDraft.value = null
        savedState[KEY_PENDING_CREATE] = false
        savedState.remove<String>(KEY_CREATE_OPERATION)
        savedState.remove<Long>(KEY_PENDING_ID)
        savedState.remove<String>(KEY_PENDING_DRAFT)
    }

    fun clearMutation() {
        resolvingIdentity = null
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
