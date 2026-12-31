package com.crowleysimon.contacts.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.RawContacts
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
class RawContactReadOnlyTest {

    @Test
    fun `account-backed raw contact is read-only when provider flag is unavailable`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun getType(uri: Uri): String? = null
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(
                uri: Uri,
                values: ContentValues?,
                selection: String?,
                selectionArgs: Array<out String>?,
            ): Int = 0

            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?,
            ): Cursor? {
                if (uri != RawContacts.CONTENT_URI) return MatrixCursor(projection ?: emptyArray())
                // Simulate a provider that rejects the optional read-only column.
                if (projection?.contains(RawContacts.RAW_CONTACT_IS_READ_ONLY) == true) {
                    throw IllegalArgumentException("Invalid column ${RawContacts.RAW_CONTACT_IS_READ_ONLY}")
                }
                val columns = projection ?: arrayOf(
                    RawContacts._ID,
                    RawContacts.ACCOUNT_NAME,
                    RawContacts.ACCOUNT_TYPE,
                    RawContacts.STARRED,
                )
                return MatrixCursor(columns).apply {
                    addRow(columns.map<String, Any?> { column ->
                        when (column) {
                            RawContacts._ID -> 1L
                            RawContacts.ACCOUNT_NAME -> "ro@gmail.com"
                            RawContacts.ACCOUNT_TYPE -> "com.google"
                            else -> 0
                        }
                    }.toTypedArray())
                    addRow(columns.map<String, Any?> { column ->
                        when (column) {
                            RawContacts._ID -> 2L
                            RawContacts.ACCOUNT_NAME -> null
                            RawContacts.ACCOUNT_TYPE -> null
                            else -> 0
                        }
                    }.toTypedArray())
                }
            }
        }
        val info = android.content.pm.ProviderInfo().apply { authority = ContactsContract.AUTHORITY }
        provider.attachInfo(context, info)
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider)

        val repo = SystemContactsRepository(context)
        val rows = kotlinx.coroutines.runBlocking { repo.rawContacts(99L) }

        assertTrue("account-backed raw contact should be read-only in fallback", rows[0].readOnly)
        assertFalse("local raw contact should remain writable in fallback", rows[1].readOnly)
    }
}
