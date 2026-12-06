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
                @Suppress("TYPE_INTERSECTION_AS_REIFIED_ERROR")
return MatrixCursor(projection ?: arrayOf(RawContacts._ID, RawContacts.ACCOUNT_NAME, RawContacts.ACCOUNT_TYPE)).apply {
                    addRow(arrayOf(1L, "ro@gmail.com", "com.google"))
                    addRow(arrayOf(2L, null, null))
                }
            }
        }
        val info = android.content.pm.ProviderInfo().apply { authority = ContactsContract.AUTHORITY }
        provider.attachInfo(context, info)
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider)

        val repo = SystemContactsRepository(context)
        val method = SystemContactsRepository::class.java.getDeclaredMethod(
            "rawContacts",
            Long::class.javaPrimitiveType,
        )
        method.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val rows = method.invoke(repo, 99L) as List<Any>

        assertTrue("account-backed raw contact should be read-only in fallback", readOnlyOf(rows[0]))
        assertFalse("local raw contact should remain writable in fallback", readOnlyOf(rows[1]))
    }

    private fun readOnlyOf(row: Any): Boolean {
        val field = row.javaClass.getDeclaredField("readOnly")
        field.isAccessible = true
        return field.getBoolean(row)
    }
}
