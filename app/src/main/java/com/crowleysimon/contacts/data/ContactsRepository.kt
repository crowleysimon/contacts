package com.crowleysimon.contacts.data

import kotlinx.coroutines.flow.Flow

/**
 * The only backend: the device's [android.provider.ContactsContract] provider.
 * Google account sync is done by the system sync adapter, never by this app.
 */
interface ContactsRepository {
    /** All contacts, re-emitted whenever the provider changes. */
    val contacts: Flow<List<ContactSummary>>

    /** One aggregate contact, re-emitted whenever the provider changes. */
    fun observeContact(id: Long): Flow<Contact?>

    suspend fun create(draft: ContactDraft): Result<Long>

    suspend fun update(id: Long, draft: ContactDraft): Result<Unit>

    suspend fun delete(id: Long): Result<Unit>

    suspend fun setFavorite(id: Long, favorite: Boolean): Result<Unit>
}
