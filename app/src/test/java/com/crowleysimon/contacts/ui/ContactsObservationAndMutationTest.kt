package com.crowleysimon.contacts.ui

import androidx.lifecycle.SavedStateHandle
import com.crowleysimon.contacts.data.Contact
import com.crowleysimon.contacts.data.ContactEditSource
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.data.ContactSearch
import com.crowleysimon.contacts.data.ContactSummary
import com.crowleysimon.contacts.data.ContactsRepository
import com.crowleysimon.contacts.data.toSavedJson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ContactsObservationAndMutationTest {
    @Before
    fun setUpMain() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun resetMain() = Dispatchers.resetMain()

    @Test
    fun `list and search share one summary observation and query survives state restoration`() = runTest {
        val repository = CountingRepository()
        val state = SavedStateHandle(mapOf("contacts.search.query" to "Alice"))
        val viewModel = ContactsViewModel(repository, state)
        backgroundScope.launch { viewModel.listState.collect {} }
        backgroundScope.launch { viewModel.searchResults.collect {} }
        runCurrent()

        assertEquals(1, repository.summaryCollections)
        assertEquals("Alice", viewModel.searchQuery.value)
        assertEquals(listOf(1L), viewModel.searchResults.value.map { it.id })
    }

    @Test
    fun `provider failure keeps last good summaries and retries are bounded`() = runTest {
        val repository = CountingRepository().apply { failAfterFirst = true }
        val viewModel = ContactsViewModel(repository, SavedStateHandle())
        backgroundScope.launch { viewModel.listState.collect {} }
        runCurrent()
        assertEquals(listOf(1L), viewModel.listState.value.contacts.map { it.id })
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(4, repository.summaryCollections)
        assertTrue(viewModel.listState.value.error)
        assertEquals(listOf(1L), viewModel.listState.value.contacts.map { it.id })
        advanceTimeBy(10_000)
        assertEquals(4, repository.summaryCollections)
    }

    @Test
    fun `permission failure does not loop through observation retries`() = runTest {
        val repository = CountingRepository().apply { failPermission = true }
        val viewModel = ContactsViewModel(repository, SavedStateHandle())
        backgroundScope.launch { viewModel.listState.collect {} }
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(1, repository.summaryCollections)
        assertTrue(viewModel.listState.value.permissionDenied)
    }

    @Test
    fun `detail failure retains cached last good contact and retries are bounded`() = runTest {
        val repository = CountingRepository().apply { failContactAfterFirst = true }
        val viewModel = ContactsViewModel(repository, SavedStateHandle())
        var observations = 0
        backgroundScope.launch { viewModel.contactState(1L, "stable").collect { observations++ } }
        runCurrent()
        val contact = viewModel.contactState(1L, "stable").filterIsInstance<ContactUiState.Loaded>().first().contact
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(4, repository.contactCollections)
        assertEquals(contact, (viewModel.contactState(1L, "stable").first() as ContactUiState.Loaded).contact)
        assertTrue((viewModel.contactState(1L, "stable").first() as ContactUiState.Loaded).error)
        backgroundScope.launch { viewModel.contactState(1L, "stable").collect { observations++ } }
        assertTrue(observations >= 2)
    }

    @Test
    fun `mutation completion belongs to view model and restored create reconciles`() = runTest {
        val repository = CountingRepository()
        val savedState = SavedStateHandle()
        val viewModel = ContactsViewModel(repository, savedState)
        repository.failCreate = true
        viewModel.save(null, ContactDraft(name = "Alice"))
        runCurrent()
        assertTrue(viewModel.mutationState.value.inFlight.not())
        assertTrue(savedState.get<Boolean>("contacts.create.pending") == true)

        repository.failCreate = false
        val restored = ContactsViewModel(repository, savedState)
        runCurrent()
        assertEquals(42L, restored.mutationState.value.savedId)
        assertEquals(1, repository.reconciliations)
        assertFalse(savedState.get<String>("contacts.pending.draft") != null)
        assertEquals(1, repository.reconciliations)
    }

    @Test
    fun `restored pending create resumes source reconciliation before another insert`() = runTest {
        val repository = CountingRepository()
        val savedState = SavedStateHandle(
            mapOf(
                "contacts.pending.id" to 0L,
                "contacts.create.operation" to "saved-local-operation",
                "contacts.pending.draft" to ContactDraft(name = "Alice", operationId = "saved-local-operation").toSavedJson(),
            ),
        )
        val restored = ContactsViewModel(repository, savedState)
        backgroundScope.launch { restored.savedPendingSaves.collect {} }
        runCurrent()

        assertEquals(1, repository.reconciliations)
        assertEquals("saved-local-operation", repository.lastOperationId)
        assertEquals(42L, restored.mutationState.value.savedId)
    }

    @Test
    fun `cached contact remains good through a new view model before provider observation`() = runTest {
        val repository = CountingRepository()
        val savedState = SavedStateHandle()
        val initial = ContactsViewModel(repository, savedState)
        backgroundScope.launch { initial.contactState(1L, "stable").collect {} }
        val loaded = initial.contactState(1L, "stable")
            .filterIsInstance<ContactUiState.Loaded>()
            .first { !it.restored }
        assertEquals("Alice", loaded.contact.displayName)

        val restored = ContactsViewModel(repository, savedState)
        val cached = requireNotNull(restored.savedContact(1L, "stable"))
        assertTrue(cached.restored)
        assertEquals("Alice", cached.contact.displayName)
    }

    @Test
    fun `in flight abandonment retains draft and completion until consumed`() = runTest {
        val repository = CountingRepository()
        val savedState = SavedStateHandle()
        val viewModel = ContactsViewModel(repository, savedState)
        val resolved = viewModel.contactState(1L, "stable")
            .filterIsInstance<ContactUiState.Loaded>().first { !it.restored }.contact
        repository.updateGate = CompletableDeferred()
        viewModel.save(
            1L,
            ContactDraft(name = "Pending", source = resolved.editSource, operationId = "pending-edit"),
            lookupKey = "stable",
        )
        runCurrent()
        val pendingJson = savedState.get<String>("contacts.pending.draft")

        viewModel.abandonSave(1L)
        assertEquals(pendingJson, savedState.get<String>("contacts.pending.draft"))
        assertEquals("Pending", viewModel.pendingSaveDraft.value?.name)
        assertTrue(viewModel.mutationState.value.inFlight)

        repository.updateGate?.complete(Unit)
        runCurrent()
        assertNull(savedState.get<String>("contacts.pending.draft"))
        assertEquals(MutationCompletion.Saved, viewModel.mutationState.value.completion)
        assertEquals("pending-edit", viewModel.mutationState.value.operationId)

        viewModel.clearMutation()
        assertNull(viewModel.mutationState.value.completion)
    }

    @Test
    fun `completed write is not pending after recreation`() = runTest {
        val savedState = SavedStateHandle()
        val initial = ContactsViewModel(CountingRepository(), savedState)
        val resolved = initial.contactState(1L, "stable")
            .filterIsInstance<ContactUiState.Loaded>()
            .first { !it.restored }.contact
        initial.save(
            1L,
            ContactDraft(name = "Alice", source = resolved.editSource),
            lookupKey = "stable",
        )
        runCurrent()

        val restored = ContactsViewModel(CountingRepository(), savedState)
        assertFalse(restored.mutationState.value.inFlight)
        assertFalse(restored.mutationState.value.error)
        assertEquals(null, restored.mutationState.value.savedId)
    }

    @Test
    fun `pending edit retains operation while rebinding to new aggregate identity`() = runTest {
        val repository = CountingRepository()
        val draft = ContactDraft(
            name = "Renamed", operationId = "edit-operation",
            source = ContactEditSource(2L, "old-lookup", 7L),
        )
        val state = SavedStateHandle(
            mapOf("contacts.pending.id" to 2L, "contacts.pending.draft" to draft.toSavedJson()),
        )
        val resolved = Contact(
            id = 1L, lookupKey = "new-lookup", displayName = "Alice",
            phones = emptyList(), emails = emptyList(), address = null, note = null,
            photoUri = null, starred = false, groups = emptyList(), accountLabels = emptyList(),
            readOnly = false, rawContactId = 7L, editSource = ContactEditSource(1L, "new-lookup", 7L),
        )
        repository.resolveContact = { _, _ -> resolved }
        val restored = ContactsViewModel(repository, state)
        backgroundScope.launch { restored.contactState(2L, "old-lookup").collect {} }
        runCurrent()

        assertTrue(restored.resumePendingEdit(2L, "old-lookup", resolved))
        runCurrent()
        assertEquals(1L, repository.lastUpdateId)
        assertEquals("edit-operation", repository.lastUpdateDraft?.operationId)
        assertEquals(1L, repository.lastUpdateDraft?.source?.contactId)
    }

    @Test
    fun `restored delete and favorite wait for current provider resolution`() = runTest {
        val repository = CountingRepository()
        val state = SavedStateHandle()
        val initial = ContactsViewModel(repository, state)
        initial.contactState(1L, "stable").filterIsInstance<ContactUiState.Loaded>().first { !it.restored }
        val gate = CompletableDeferred<Unit>()
        repository.contactGate = gate
        val restored = ContactsViewModel(repository, state)
        backgroundScope.launch { restored.contactState(1L, "stable").collect {} }
        runCurrent()

        assertTrue((restored.contactState(1L, "stable").first() as ContactUiState.Loaded).restored)
        restored.delete(1L, "stable")
        restored.setFavorite(1L, true, "stable")
        runCurrent()

        assertTrue(restored.mutationState.value.resolving)
        assertFalse(restored.mutationState.value.inFlight)
        assertTrue(repository.deletedIds.isEmpty())
        assertTrue(repository.favoriteCalls.isEmpty())

        gate.complete(Unit)
        runCurrent()
        assertFalse((restored.contactState(1L, "stable").first() as ContactUiState.Loaded).restored)
        assertFalse(restored.mutationState.value.resolving)
        restored.setFavorite(1L, true, "stable")
        runCurrent()
        assertEquals(listOf(1L to true), repository.favoriteCalls)
        restored.clearMutation()
        restored.delete(1L, "stable")
        runCurrent()
        assertEquals(listOf(1L), repository.deletedIds)
    }

    @Test
    fun `creation remains available while an existing restored contact is resolving`() = runTest {
        val repository = CountingRepository().apply { contactGate = CompletableDeferred() }
        val restored = ContactsViewModel(repository, SavedStateHandle())

        restored.save(null, ContactDraft(name = "New contact"))
        runCurrent()

        assertEquals(1L, restored.mutationState.value.savedId)
        assertFalse(restored.mutationState.value.resolving)
    }

    @Test
    fun `restored edit is a no-op retaining its draft until a fresh source is supplied`() = runTest {
        val repository = CountingRepository()
        val state = SavedStateHandle()
        val initial = ContactsViewModel(repository, state)
        val original = initial.contactState(1L, "stable")
            .filterIsInstance<ContactUiState.Loaded>().first { !it.restored }.contact
        val gate = CompletableDeferred<Unit>()
        repository.contactGate = gate
        val restored = ContactsViewModel(repository, state)
        backgroundScope.launch { restored.contactState(1L, "stable").collect {} }
        runCurrent()
        val draft = ContactDraft(
            name = "Edited",
            source = original.editSource,
            original = com.crowleysimon.contacts.data.ContactDraftValues("Alice", "", "", ""),
        )

        restored.save(1L, draft, "stable")
        runCurrent()

        assertTrue(restored.mutationState.value.resolving)
        assertNull(state.get<String>("contacts.pending.draft"))
        assertNull(repository.lastUpdateDraft)

        gate.complete(Unit)
        runCurrent()
        // Resolution makes retry available; it must not silently trigger the earlier no-op.
        assertNull(repository.lastUpdateDraft)
        val current = restored.contactState(1L, "stable")
            .filterIsInstance<ContactUiState.Loaded>().first { !it.restored }.contact
        restored.save(1L, draft.copy(source = current.editSource), "stable")
        runCurrent()

        assertEquals("Edited", repository.lastUpdateDraft?.name)
        assertEquals(draft.original, repository.lastUpdateDraft?.original)
        assertEquals(current.editSource, repository.lastUpdateDraft?.source)
    }

    @Test
    fun `changed aggregate id cannot authorize a write before its new route resolves`() = runTest {
        val repository = CountingRepository()
        val rebound = Contact(
            id = 1L, lookupKey = "new-lookup", displayName = "Alice",
            phones = emptyList(), emails = emptyList(), address = null, note = null,
            photoUri = null, starred = false, groups = emptyList(), accountLabels = emptyList(),
            readOnly = false, rawContactId = 7L,
            editSource = ContactEditSource(1L, "new-lookup", 7L),
        )
        repository.resolveContact = { _, _ -> rebound }
        val state = SavedStateHandle()
        val initial = ContactsViewModel(repository, state)
        initial.contactState(2L, "old-lookup")
            .filterIsInstance<ContactUiState.Loaded>().first { !it.restored }
        val gate = CompletableDeferred<Unit>()
        repository.contactGate = gate
        val restored = ContactsViewModel(repository, state)
        backgroundScope.launch { restored.contactState(2L, "old-lookup").collect {} }
        runCurrent()

        // The cached snapshot rebinding the display to ID 1 is not current
        // provider proof for ID 1 and must not authorize deleting that contact.
        restored.delete(1L, "new-lookup")
        restored.setFavorite(1L, true, "new-lookup")
        restored.save(1L, ContactDraft(name = "Wrong", source = rebound.editSource), "new-lookup")
        runCurrent()
        assertTrue(restored.mutationState.value.resolving)
        assertTrue(repository.deletedIds.isEmpty())
        assertTrue(repository.favoriteCalls.isEmpty())
        assertNull(repository.lastUpdateDraft)

        gate.complete(Unit)
        val resolved = restored.contactState(1L, "new-lookup")
            .filterIsInstance<ContactUiState.Loaded>().first { !it.restored }.contact
        runCurrent()
        restored.save(1L, ContactDraft(name = "Safe", source = resolved.editSource), "new-lookup")
        runCurrent()
        assertEquals(1L, repository.lastUpdateId)
        assertEquals(resolved.editSource, repository.lastUpdateDraft?.source)
    }

    private class CountingRepository : ContactsRepository {
        val summaries = listOf(ContactSummary(1, "lookup-alice", "Alice Smith", "555", null, false, listOf("555")))
        var summaryCollections = 0
        var failAfterFirst = false
        var failPermission = false
        var failContactAfterFirst = false
        var contactCollections = 0
        var failCreate = false
        var reconciliations = 0
        var lastOperationId: String? = null
        var lastUpdateId: Long? = null
        var lastUpdateDraft: ContactDraft? = null
        var contactGate: CompletableDeferred<Unit>? = null
        var updateGate: CompletableDeferred<Unit>? = null
        val deletedIds = mutableListOf<Long>()
        val favoriteCalls = mutableListOf<Pair<Long, Boolean>>()
        var resolveContact: ((Long, String?) -> Contact)? = null

        private fun resolvedContact(id: Long, lookupKey: String?) =
            resolveContact?.invoke(id, lookupKey) ?: Contact(
                id = id, lookupKey = lookupKey, displayName = "Alice", phones = emptyList(), emails = emptyList(),
                address = null, note = null, photoUri = null, starred = false, groups = emptyList(),
                accountLabels = emptyList(), readOnly = false, rawContactId = id,
                editSource = ContactEditSource(id, lookupKey, id),
            )

        override val contacts: Flow<List<ContactSummary>> = flow {
            summaryCollections += 1
            if (failPermission) throw SecurityException("denied")
            emit(summaries)
            if (failAfterFirst) {
                delay(1)
                throw IllegalStateException("provider unavailable")
            }
            awaitCancellation()
        }
        override fun observeContact(id: Long, lookupKey: String?): Flow<Contact?> = flow {
            contactCollections += 1
            contactGate?.await()
            emit(resolvedContact(id, lookupKey))
            if (failContactAfterFirst) {
                delay(1)
                throw IllegalStateException("detail provider unavailable")
            }
            awaitCancellation()
        }
        override suspend fun create(draft: ContactDraft): Result<Long> =
            if (failCreate) Result.failure(IllegalStateException("ambiguous write")) else Result.success(1L)
        override suspend fun reconcileCreate(draft: ContactDraft): Result<Long?> {
            reconciliations += 1
            lastOperationId = draft.operationId
            return Result.success(42L)
        }
        override suspend fun update(id: Long, draft: ContactDraft): Result<Unit> {
            lastUpdateId = id
            lastUpdateDraft = draft
            updateGate?.await()
            return Result.success(Unit)
        }
        override suspend fun delete(id: Long): Result<Boolean> {
            deletedIds += id
            return Result.success(false)
        }
        override suspend fun setFavorite(id: Long, favorite: Boolean): Result<Unit> {
            favoriteCalls += id to favorite
            return Result.success(Unit)
        }
    }
}
