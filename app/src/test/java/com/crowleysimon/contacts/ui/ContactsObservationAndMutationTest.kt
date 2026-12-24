package com.crowleysimon.contacts.ui

import androidx.lifecycle.SavedStateHandle
import com.crowleysimon.contacts.data.Contact
import com.crowleysimon.contacts.data.ContactEditSource
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.data.ContactSearch
import com.crowleysimon.contacts.data.ContactSummary
import com.crowleysimon.contacts.data.ContactsRepository
import com.crowleysimon.contacts.data.toSavedJson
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
    fun `completed write is not pending after recreation`() = runTest {
        val savedState = SavedStateHandle()
        val initial = ContactsViewModel(CountingRepository(), savedState)
        initial.save(1L, ContactDraft(name = "Alice"))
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
        val restored = ContactsViewModel(repository, state)
        val resolved = Contact(
            id = 1L, lookupKey = "new-lookup", displayName = "Alice",
            phones = emptyList(), emails = emptyList(), address = null, note = null,
            photoUri = null, starred = false, groups = emptyList(), accountLabels = emptyList(),
            readOnly = false, rawContactId = 7L, editSource = ContactEditSource(1L, "new-lookup", 7L),
        )

        assertTrue(restored.resumePendingEdit(2L, resolved))
        runCurrent()
        assertEquals(1L, repository.lastUpdateId)
        assertEquals("edit-operation", repository.lastUpdateDraft?.operationId)
        assertEquals(1L, repository.lastUpdateDraft?.source?.contactId)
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
            emit(Contact(
                id = id, lookupKey = lookupKey, displayName = "Alice", phones = emptyList(), emails = emptyList(),
                address = null, note = null, photoUri = null, starred = false, groups = emptyList(),
                accountLabels = emptyList(), readOnly = false, rawContactId = 1L,
            ))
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
            return Result.success(Unit)
        }
        override suspend fun delete(id: Long) = Result.success(false)
        override suspend fun setFavorite(id: Long, favorite: Boolean) = Result.success(Unit)
    }
}
