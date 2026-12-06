package com.crowleysimon.contacts.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
class StructuredNameWriteTest {

    @Test
    fun `create preserves a typed name containing a comma`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val inserted = mutableListOf<ContentValues>()
        var nextRawId = 100L

        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun getType(uri: Uri): String? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(
                uri: Uri,
                values: ContentValues?,
                selection: String?,
                selectionArgs: Array<out String>?,
            ): Int = 0

            override fun insert(uri: Uri, values: ContentValues?): Uri? {
                val v = ContentValues(values)
                return when (uri) {
                    RawContacts.CONTENT_URI -> {
                        val id = nextRawId++
                        Uri.withAppendedPath(RawContacts.CONTENT_URI, id.toString())
                    }

                    Data.CONTENT_URI -> {
                        inserted += v
                        Uri.withAppendedPath(Data.CONTENT_URI, inserted.size.toLong().toString())
                    }

                    else -> null
                }
            }

            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?,
            ): Cursor {
                if (uri == RawContacts.CONTENT_URI) {
                    val cols = projection ?: arrayOf(RawContacts._ID, RawContacts.CONTACT_ID)
                    val cursor = MatrixCursor(cols)
                    val rawId = selectionArgs?.firstOrNull()?.toLongOrNull() ?: 100L
                    val row = arrayOfNulls<Any>(cols.size)
                    cols.forEachIndexed { i, col ->
                        row[i] = when (col) {
                            RawContacts._ID -> rawId
                            RawContacts.CONTACT_ID -> 42L
                            else -> null
                        }
                    }
                    cursor.addRow(row)
                    return cursor
                }
                return MatrixCursor(projection ?: emptyArray())
            }
        }

        val info = android.content.pm.ProviderInfo().apply { authority = ContactsContract.AUTHORITY }
        provider.attachInfo(context, info)
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider)

        val repo = SystemContactsRepository(context)
        val result = repo.create(ContactDraft(name = "Smith, John", phone = "555"))

        assertTrue("create should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val nameRow = inserted.first { it.getAsString(Data.MIMETYPE) == StructuredName.CONTENT_ITEM_TYPE }
        assertEquals("Smith, John", nameRow.getAsString(StructuredName.DISPLAY_NAME))
        assertEquals(
            "Given name must hold the typed value so the provider cannot re-split on a comma",
            "Smith, John",
            nameRow.getAsString(StructuredName.GIVEN_NAME),
        )
    }
}
