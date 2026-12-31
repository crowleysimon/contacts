package com.crowleysimon.contacts.data

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.RawContacts
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
class WriteOutcomeTest {
    private lateinit var repo: SystemContactsRepository
    private lateinit var provider: AccountsProvider

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        provider = AccountsProvider()
        provider.attachInfo(context, ProviderInfo().apply { authority = ContactsContract.AUTHORITY })
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider)
        repo = SystemContactsRepository(context)
    }

    @Test
    fun `mixed account delete only targets writable raws and reports remaining aggregate`() = runBlocking {
        val remains = repo.delete(CONTACT_ID).getOrThrow()

        assertTrue(remains)
        assertEquals(listOf(WRITABLE_RAW_ID), provider.deletedRawIds)
        assertTrue(provider.raws.containsKey(READ_ONLY_RAW_ID))
        assertFalse(provider.raws.containsKey(WRITABLE_RAW_ID))
    }

    @Test
    fun `incomplete deletion outcome is failure rather than success`() = runBlocking {
        provider.deletionReturnsZero = true
        val result = repo.delete(CONTACT_ID)

        assertTrue(result.isFailure)
        assertTrue(provider.raws.containsKey(WRITABLE_RAW_ID))
        assertTrue(provider.raws.containsKey(READ_ONLY_RAW_ID))
    }

    @Test
    fun `zero row favorite update fails if postcondition is not met`() = runBlocking {
        provider.favoriteReturnsZero = true
        val result = repo.setFavorite(CONTACT_ID, true)

        assertTrue(result.isFailure)
        assertFalse(provider.raws.getValue(WRITABLE_RAW_ID).starred)
    }

    @Test
    fun `zero row favorite update succeeds when reread proves already applied`() = runBlocking {
        provider.raws.getValue(WRITABLE_RAW_ID).starred = true
        provider.favoriteReturnsZero = true
        val result = repo.setFavorite(CONTACT_ID, true)

        assertTrue("existing state fulfills write: ${result.exceptionOrNull()}", result.isSuccess)
    }

    @Test
    fun `aggregate favorite fallback checks zero count against contact row`() = runBlocking {
        provider.raws.values.forEach { it.readOnly = true; it.starred = false }
        provider.aggregateStarred = false
        provider.favoriteReturnsZero = true
        val result = repo.setFavorite(CONTACT_ID, true)

        assertTrue(result.isFailure)
        assertFalse(provider.aggregateStarred)
    }

    private class AccountsProvider : ContentProvider() {
        val raws = linkedMapOf(
            READ_ONLY_RAW_ID to Account(READ_ONLY_RAW_ID, CONTACT_ID, "com.google", true),
            WRITABLE_RAW_ID to Account(WRITABLE_RAW_ID, CONTACT_ID, null, false),
        )
        val deletedRawIds = mutableListOf<Long>()
        var deletionReturnsZero = false
        var favoriteReturnsZero = false
        var aggregateStarred = false

        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            if (uri.authority != ContactsContract.AUTHORITY || uri.pathSegments.firstOrNull() != "raw_contacts") return 0
            val id = ContentUris.parseId(uri)
            deletedRawIds += id
            if (deletionReturnsZero) return 0
            return if (raws.remove(id) != null) 1 else 0
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
            val starred = values?.getAsBoolean(RawContacts.STARRED) ?: return 0
            if (favoriteReturnsZero) return 0
            return when {
                uri.pathSegments.firstOrNull() == "raw_contacts" -> {
                    raws[ContentUris.parseId(uri)]?.let { it.starred = starred; 1 } ?: 0
                }
                uri.pathSegments.firstOrNull() == "contacts" -> {
                    aggregateStarred = starred
                    1
                }
                else -> 0
            }
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val columns = projection ?: emptyArray()
            return when (uri) {
                RawContacts.CONTENT_URI -> MatrixCursor(columns).apply {
                    raws.values.filter { selectionArgs?.firstOrNull()?.toLong() == it.contactId }.forEach { account ->
                        addRow(projectionRow(columns, RawContacts._ID to account.id, RawContacts.CONTACT_ID to account.contactId,
                            RawContacts.ACCOUNT_TYPE to account.account,
                            RawContacts.ACCOUNT_NAME to account.account?.let { "person@example.test" },
                            RawContacts.RAW_CONTACT_IS_READ_ONLY to if (account.readOnly) 1 else 0,
                            RawContacts.STARRED to if (account.starred) 1 else 0))
                    }
                }
                ContactsContract.Contacts.CONTENT_URI -> MatrixCursor(columns).apply {
                    addRow(projectionRow(columns, ContactsContract.Contacts.STARRED to if (aggregateStarred) 1 else 0))
                }
                else -> MatrixCursor(columns)
            }
        }

        private fun projectionRow(columns: Array<out String>, vararg values: Pair<String, Any?>): Array<Any?> {
            val map = values.toMap()
            return Array(columns.size) { map[columns[it]] }
        }
    }

    private data class Account(
        val id: Long,
        val contactId: Long,
        val account: String?,
        var readOnly: Boolean,
        var starred: Boolean = false,
    )

    private companion object {
        const val CONTACT_ID = 50L
        const val READ_ONLY_RAW_ID = 51L
        const val WRITABLE_RAW_ID = 52L
    }
}
