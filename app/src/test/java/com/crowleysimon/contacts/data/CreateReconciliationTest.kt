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
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
class CreateReconciliationTest {
    @Test
    fun `local operation id reconciles an uncertain create without another insert`() = runBlocking {
        val provider = LocalContactProvider()
        val context = ApplicationProvider.getApplicationContext<Context>()
        provider.attachInfo(context, ProviderInfo().apply { authority = ContactsContract.AUTHORITY })
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider)
        val repository = SystemContactsRepository(context)
        val draft = ContactDraft(name = "Alice", phone = "555", operationId = "create-attempt-42")

        assertEquals(80L, repository.create(draft).getOrThrow())
        assertEquals("create-attempt-42", provider.raws.getValue(42L).sourceId)
        assertEquals(1, provider.raws.size)

        assertEquals(80L, repository.reconcileCreate(draft).getOrThrow())
        assertEquals(1, provider.raws.size)
    }

    @Test
    fun `reconcile does not treat a different account or operation as its create`() = runBlocking {
        val provider = LocalContactProvider().apply {
            raws[9L] = LocalRaw(80L, "unrelated-attempt", "com.example")
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        provider.attachInfo(context, ProviderInfo().apply { authority = ContactsContract.AUTHORITY })
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider)
        val repository = SystemContactsRepository(context)

        val result = repository.reconcileCreate(
            ContactDraft(name = "Alice", operationId = "create-attempt-42"),
        ).getOrThrow()

        assertEquals(null, result)
        assertTrue(provider.raws.size == 1)
    }

    private class LocalContactProvider : ContentProvider() {
        val raws = mutableMapOf<Long, LocalRaw>()
        private val nextRaw = AtomicLong(42L)
        private val nextData = AtomicLong(1000L)

        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

        override fun insert(uri: Uri, values: ContentValues?): Uri? = when (uri) {
            RawContacts.CONTENT_URI -> {
                val id = nextRaw.getAndIncrement()
                raws[id] = LocalRaw(
                    80L,
                    values?.getAsString(RawContacts.SOURCE_ID),
                    values?.getAsString(RawContacts.ACCOUNT_TYPE),
                    values?.getAsString(RawContacts.ACCOUNT_NAME),
                )
                ContentUris.withAppendedId(RawContacts.CONTENT_URI, id)
            }
            ContactsContract.Data.CONTENT_URI -> ContentUris.withAppendedId(
                ContactsContract.Data.CONTENT_URI,
                nextData.getAndIncrement(),
            )
            else -> null
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor = MatrixCursor(projection ?: emptyArray()).apply {
            if (uri != RawContacts.CONTENT_URI) return@apply
            val rows = when {
                selection?.contains(RawContacts.SOURCE_ID) == true -> raws.values.filter {
                    it.accountType == null && it.accountName == null &&
                        it.sourceId == selectionArgs?.lastOrNull()
                }
                selection?.contains(RawContacts._ID) == true -> listOfNotNull(
                    raws[selectionArgs?.firstOrNull()?.toLongOrNull()],
                )
                else -> emptyList()
            }
            rows.forEach { raw ->
                addRow(Array<Any?>(columnCount) { index ->
                    when (getColumnName(index)) {
                        RawContacts.CONTACT_ID -> raw.contactId
                        RawContacts._ID -> 42L
                        else -> null
                    }
                })
            }
        }
    }

    private data class LocalRaw(
        val contactId: Long,
        val sourceId: String?,
        val accountType: String? = null,
        val accountName: String? = null,
    )
}
