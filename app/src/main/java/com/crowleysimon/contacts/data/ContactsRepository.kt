package com.crowleysimon.contacts.data

import kotlinx.coroutines.flow.Flow

/**
 * The only backend: the device's [android.provider.ContactsContract] provider.
 * Google account sync is done by the system sync adapter, never by this app.
 */
interface ContactsRepository {
    /** All contacts, re-emitted whenever the provider changes. */
    val contacts: Flow<List<ContactSummary>>

    /** One aggregate contact, observed without loading the full address book. */
    fun observeContact(id: Long, lookupKey: String? = null): Flow<Contact?>

    suspend fun create(draft: ContactDraft): Result<Long>

    /** Resolve a potentially completed create by its provider source ID. */
    suspend fun reconcileCreate(draft: ContactDraft): Result<Long?>

    suspend fun update(id: Long, draft: ContactDraft): Result<Unit>

    /** Delete only writable raw accounts; true means read-only accounts remain. */
    suspend fun delete(id: Long): Result<Boolean>

    suspend fun setFavorite(id: Long, favorite: Boolean): Result<Unit>
}
