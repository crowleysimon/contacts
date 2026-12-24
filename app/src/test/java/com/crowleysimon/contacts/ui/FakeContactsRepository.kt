package com.crowleysimon.contacts.ui

import com.crowleysimon.contacts.data.Contact
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.data.ContactEditSource
import com.crowleysimon.contacts.data.ContactRawAccount
import com.crowleysimon.contacts.data.ContactRowRef
import com.crowleysimon.contacts.data.ContactSort
import com.crowleysimon.contacts.data.ContactSummary
import com.crowleysimon.contacts.data.ContactsRepository
import com.crowleysimon.contacts.data.EmailAddress
import com.crowleysimon.contacts.data.PhoneNumber
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map

class FakeContactsRepository(initial: List<Contact> = emptyList()) : ContactsRepository {
    private val state = MutableStateFlow(initial)
    private val createdByOperation = mutableMapOf<String, Long>()
    private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1

    var lastDraft: ContactDraft? = null
        private set
    var lastDeletedId: Long? = null
        private set
    var lastFavorite: Pair<Long, Boolean>? = null
        private set
    var failNextSave: Boolean = false
    var saveGate: CompletableDeferred<Unit>? = null
    var failNextDelete: Boolean = false
    var failNextFavorite: Boolean = false
    var favoriteGate: CompletableDeferred<Unit>? = null
    var contactGate: CompletableDeferred<Unit>? = null

    fun seed(contacts: List<Contact>) {
        state.value = contacts
        nextId = (contacts.maxOfOrNull { it.id } ?: 0L) + 1
        lastDraft = null
        lastDeletedId = null
        lastFavorite = null
        failNextSave = false
        failNextDelete = false
        failNextFavorite = false
        favoriteGate = null
        contactGate = null
        saveGate = null
    }

    override val contacts: Flow<List<ContactSummary>> = state.map { list ->
        ContactSort.sorted(list.map(::summary))
    }

    override fun observeContact(id: Long, lookupKey: String?): Flow<Contact?> = kotlinx.coroutines.flow.flow {
        contactGate?.await()
        emitAll(state.map { list -> list.firstOrNull { it.id == id } })
    }

    override suspend fun create(draft: ContactDraft): Result<Long> {
        if (failNextSave) {
            failNextSave = false
            return Result.failure(IllegalStateException("Simulated save failure"))
        }
        lastDraft = draft
        saveGate?.await()
        val id = nextId++
        val clean = draft.normalized()
        state.value += contact(
            id = id,
            name = clean.name.ifBlank { clean.phone },
            phone = clean.phone,
            email = clean.email,
            note = clean.note,
        )
        return Result.success(id).also {
            draft.operationId?.let { operation -> createdByOperation[operation] = id }
        }
    }

    override suspend fun reconcileCreate(draft: ContactDraft): Result<Long?> =
        Result.success(draft.operationId?.let(createdByOperation::get))

    override suspend fun update(id: Long, draft: ContactDraft): Result<Unit> {
        if (failNextSave) {
            failNextSave = false
            return Result.failure(IllegalStateException("Simulated save failure"))
        }
        lastDraft = draft
        saveGate?.await()
        val clean = draft.normalized()
        state.value = state.value.map {
            if (it.id != id) {
                it
            } else {
                it.copy(
                    displayName = clean.name.ifBlank { clean.phone },
                    phones = listOfNotNull(
                        clean.phone.takeIf { value -> value.isNotEmpty() }?.let { value ->
                            PhoneNumber(value, 2, null, true)
                        },
                    ),
                    emails = listOfNotNull(
                        clean.email.takeIf { value -> value.isNotEmpty() }?.let { value ->
                            EmailAddress(value, 1, null, true)
                        },
                    ),
                    note = clean.note.ifBlank { null },
                )
            }
        }
        return Result.success(Unit)
    }

    override suspend fun delete(id: Long): Result<Boolean> {
        if (failNextDelete) {
            failNextDelete = false
            return Result.failure(IllegalStateException("Simulated delete failure"))
        }
        lastDeletedId = id
        state.value = state.value.filterNot { it.id == id }
        return Result.success(false)
    }

    override suspend fun setFavorite(id: Long, favorite: Boolean): Result<Unit> {
        if (failNextFavorite) {
            failNextFavorite = false
            return Result.failure(IllegalStateException("Simulated favorite failure"))
        }
        lastFavorite = id to favorite
        favoriteGate?.await()
        state.value = state.value.map {
            if (it.id == id) it.copy(starred = favorite) else it
        }
        return Result.success(Unit)
    }
}

fun contact(
    id: Long,
    name: String,
    phone: String = "",
    email: String = "",
    note: String = "",
    starred: Boolean = false,
    readOnly: Boolean = false,
): Contact = Contact(
    id = id,
    lookupKey = null,
    displayName = name,
    phones = if (phone.isEmpty()) {
        emptyList()
    } else {
        listOf(PhoneNumber(phone, android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null, true))
    },
    emails = if (email.isEmpty()) {
        emptyList()
    } else {
        listOf(EmailAddress(email, android.provider.ContactsContract.CommonDataKinds.Email.TYPE_HOME, null, true))
    },
    address = null,
    note = note.ifBlank { null },
    photoUri = null,
    starred = starred,
    groups = emptyList(),
    accountLabels = listOf("On this device"),
    readOnly = readOnly,
    rawContactId = id,
    rawAccounts = listOf(ContactRawAccount(id, "On this device", readOnly)),
    editSource = ContactEditSource(
        contactId = id,
        lookupKey = null,
        targetRawContactId = id,
        name = testRowRef(id, "name", name, readOnly),
        phone = testRowRef(id, "phone", phone, readOnly),
        email = testRowRef(id, "email", email, readOnly),
        note = testRowRef(id, "note", note, readOnly),
    ),
)

private fun testRowRef(
    contactId: Long,
    field: String,
    value: String,
    readOnly: Boolean,
): ContactRowRef? {
    if (value.isEmpty() || contactId <= 0L) return null
    // Stable synthetic IDs reproduce provider row identity without external data.
    val dataId = contactId * 10 + listOf("name", "phone", "email", "note").indexOf(field)
    return ContactRowRef(contactId, dataId, value, readOnly)
}

private fun summary(contact: Contact): ContactSummary = ContactSummary(
    id = contact.id,
    lookupKey = contact.lookupKey,
    displayName = contact.displayName,
    primaryPhone = contact.primaryPhone?.number,
    photoUri = contact.photoUri,
    starred = contact.starred,
    phones = contact.phones.map { it.number },
)
