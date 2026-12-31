package com.crowleysimon.contacts.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.OperationApplicationException
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
class ContactObservationTest {
    @Test
    fun `detail lookup resolves aggregate identity without reading whole book`() = runBlocking {
        val provider = TrackingProvider()
        val repo = repository(provider)

        val contact = withTimeout(5_000) {
            repo.observeContact(7L, "stable-lookup").first()
        }

        assertEquals(2L, contact?.id)
        assertEquals("new-lookup", contact?.lookupKey)
        assertNotNull(contact?.rawContactId)
        assertEquals(0, provider.fullContactQueries)
        assertEquals(1, provider.lookupQueries)
        assertTrue(provider.queries.none { it.uri == ContactsContract.CommonDataKinds.Phone.CONTENT_URI && it.selection == null })
    }

    @Test
    fun `cancelling slow lookup cancels provider signal`() = runBlocking {
        val provider = TrackingProvider().apply { blockLookup = true }
        val repo = repository(provider)
        val collection = launch(Dispatchers.IO) { repo.observeContact(7L, "stable-lookup").collect {} }

        assertTrue("lookup did not start", provider.lookupStarted.await(5, TimeUnit.SECONDS))
        collection.cancelAndJoin()
        assertTrue("provider was not cancelled", provider.providerCancelled.await(5, TimeUnit.SECONDS))
    }

    private fun repository(provider: TrackingProvider): SystemContactsRepository {
        val context = ApplicationProvider.getApplicationContext<Context>()
        provider.attachInfo(context, ProviderInfo().apply { authority = ContactsContract.AUTHORITY })
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider)
        return SystemContactsRepository(context)
    }

    private class TrackingProvider : ContentProvider() {
        var fullContactQueries = 0
        var lookupQueries = 0
        var blockLookup = false
        val lookupStarted = CountDownLatch(1)
        val providerCancelled = CountDownLatch(1)
        val queries = mutableListOf<Query>()

        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
            cancellationSignal: CancellationSignal?,
        ): Cursor? {
            if (blockLookup && uri.toString().startsWith(ContactsContract.Contacts.CONTENT_LOOKUP_URI.toString())) {
                lookupStarted.countDown()
                cancellationSignal?.setOnCancelListener { providerCancelled.countDown() }
                // The test coroutine stays active until the caller cancels this query.
                providerCancelled.await(5, TimeUnit.SECONDS)
                return MatrixCursor(projection ?: emptyArray())
            }
            return query(uri, projection, selection, selectionArgs, sortOrder)
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val columns = projection ?: emptyArray()
            queries += Query(uri, selection)
            return when {
                uri == ContactsContract.Contacts.CONTENT_URI -> {
                    fullContactQueries += 1
                    MatrixCursor(columns)
                }
                uri.toString().startsWith(ContactsContract.Contacts.CONTENT_LOOKUP_URI.toString()) -> {
                    lookupQueries += 1
                    MatrixCursor(columns).apply {
                        val row = arrayOfNulls<Any>(columns.size)
                        columns.forEachIndexed { index, column ->
                            row[index] = when (column) {
                                ContactsContract.Contacts._ID -> 2L
                                ContactsContract.Contacts.LOOKUP_KEY -> "new-lookup"
                                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY -> "Alice"
                                ContactsContract.Contacts.DISPLAY_NAME -> "Alice"
                                else -> null
                            }
                        }
                        addRow(row)
                    }
                }
                uri == ContactsContract.RawContacts.CONTENT_URI -> MatrixCursor(columns).apply {
                    val row = arrayOfNulls<Any>(columns.size)
                    columns.forEachIndexed { index, column ->
                        row[index] = when (column) {
                            ContactsContract.RawContacts._ID -> 22L
                            ContactsContract.RawContacts.CONTACT_ID -> 2L
                            ContactsContract.RawContacts.RAW_CONTACT_IS_READ_ONLY -> 0
                            else -> null
                        }
                    }
                    addRow(row)
                }
                else -> MatrixCursor(columns)
            }
        }
    }

    private data class Query(val uri: Uri, val selection: String?)
}
