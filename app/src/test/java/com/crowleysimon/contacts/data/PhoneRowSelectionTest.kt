package com.crowleysimon.contacts.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowContentResolver

/**
 * The editor shows one phone seeded from the aggregate contact's primary
 * number, but the repository's data rows arrive ordered by Data._ID. Saving
 * must target the row that supplied the shown number, not whichever row has
 * the lowest _ID.
 */
@RunWith(RobolectricTestRunner::class)
class PhoneRowSelectionTest {

    private lateinit var provider: RecordingProvider

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        provider = RecordingProvider()
        provider.attachInfo(context, ProviderInfo().apply { authority = ContactsContract.AUTHORITY })
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider)
    }

    @Test
    fun updateRewritesTheSeededPhoneRowInsteadOfTheLowestId() = runBlocking {
        val repo = SystemContactsRepository(ApplicationProvider.getApplicationContext<Context>())

        val result = repo.update(CONTACT_ID, ContactDraft(name = "Alice", phone = "0499999999"))

        assertTrue("save should succeed", result.isSuccess)
        // Name row 103, then the row the editor showed (102). The lower-_ID
        // number 101 belongs to a different number and must be left alone.
        assertEquals(listOf("103", "102"), provider.updatedRowIds)
        assertEquals(emptyList<String>(), provider.deletedRowIds)
    }

    @Test
    fun clearingTheFieldDeletesTheSeededPhoneRowInsteadOfTheLowestId() = runBlocking {
        val repo = SystemContactsRepository(ApplicationProvider.getApplicationContext<Context>())

        val result = repo.update(CONTACT_ID, ContactDraft(name = "Alice", phone = ""))

        assertTrue("save should succeed", result.isSuccess)
        assertEquals(listOf("103"), provider.updatedRowIds)
        assertEquals(listOf("102"), provider.deletedRowIds)
    }

    private class RecordingProvider : ContentProvider() {
        val updatedRowIds = mutableListOf<String>()
        val deletedRowIds = mutableListOf<String>()

        override fun onCreate(): Boolean = true
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int {
            if (uri == Data.CONTENT_URI) {
                selectionArgs?.firstOrNull()?.let(deletedRowIds::add)
            }
            return 1
        }

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int {
            if (uri == Data.CONTENT_URI) {
                selectionArgs?.firstOrNull()?.let(updatedRowIds::add)
            }
            return 1
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val columns = projection?.toList()?.toTypedArray() ?: emptyArray()
            return when (uri) {
                RawContacts.CONTENT_URI -> MatrixCursor(columns).apply {
                    addRow(
                        row(
                            columns,
                            mapOf(
                                RawContacts._ID to RAW_ID,
                                RawContacts.ACCOUNT_NAME to null,
                                RawContacts.ACCOUNT_TYPE to null,
                                RawContacts.RAW_CONTACT_IS_READ_ONLY to 0,
                            ),
                        ),
                    )
                }

                Phone.CONTENT_URI -> MatrixCursor(columns).apply {
                    addRow(phoneRow(columns, PRIMARY_NUMBER, primary = 1))
                    addRow(phoneRow(columns, OTHER_NUMBER, primary = 0))
                }

                Data.CONTENT_URI -> MatrixCursor(columns).apply {
                    // The other number has the lower _ID, so row order alone
                    // would pick it.
                    addRow(phoneDataRow(columns, OTHER_ROW_ID, OTHER_NUMBER, primary = 0))
                    addRow(phoneDataRow(columns, PRIMARY_ROW_ID, PRIMARY_NUMBER, primary = 1))
                    addRow(
                        row(
                            columns,
                            mapOf(
                                Data._ID to NAME_ROW_ID,
                                Data.MIMETYPE to StructuredName.CONTENT_ITEM_TYPE,
                                Data.DATA1 to "Alice",
                                Data.IS_PRIMARY to 0,
                            ),
                        ),
                    )
                }

                else -> MatrixCursor(columns)
            }
        }

        private fun phoneRow(
            columns: Array<String>,
            number: String,
            primary: Int,
        ): Array<Any?> = row(
            columns,
            mapOf(
                Phone.NUMBER to number,
                Phone.TYPE to Phone.TYPE_MOBILE,
                Phone.LABEL to null,
                Phone.IS_PRIMARY to primary,
            ),
        )

        private fun phoneDataRow(
            columns: Array<String>,
            rowId: Long,
            number: String,
            primary: Int,
        ): Array<Any?> = row(
            columns,
            mapOf(
                Data._ID to rowId,
                Data.MIMETYPE to Phone.CONTENT_ITEM_TYPE,
                Data.DATA1 to number,
                Data.IS_PRIMARY to primary,
            ),
        )

        private fun row(columns: Array<String>, values: Map<String, Any?>): Array<Any?> =
            Array(columns.size) { values[columns[it]] }
    }

    private companion object {
        const val CONTACT_ID = 1L
        const val RAW_ID = 7L
        const val OTHER_ROW_ID = 101L
        const val PRIMARY_ROW_ID = 102L
        const val NAME_ROW_ID = 103L
        const val PRIMARY_NUMBER = "041234567"
        const val OTHER_NUMBER = "0798765432"
    }
}
