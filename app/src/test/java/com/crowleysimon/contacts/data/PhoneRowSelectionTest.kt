package com.crowleysimon.contacts.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Data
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
class PhoneRowSelectionTest {
    private lateinit var provider: RecordingProvider
    private lateinit var repo: SystemContactsRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        provider = RecordingProvider()
        provider.attachInfo(context, ProviderInfo().apply { authority = ContactsContract.AUTHORITY })
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider)
        repo = SystemContactsRepository(context)
    }

    @Test
    fun `aggregate draft updates exact writable phone row and leaves name components alone`() = runBlocking {
        val result = repo.update(CONTACT_ID, draft(phone = "0499999999"))

        assertTrue("save should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(listOf(PHONE_ROW_ID), provider.updatedRowIds)
        assertEquals("0499999999", provider.rows[PHONE_ROW_ID]?.getAsString(Data.DATA1))
        assertEquals("Smith", provider.rows[NAME_ROW_ID]?.getAsString(StructuredName.FAMILY_NAME))
        assertEquals("Alice", provider.rows[NAME_ROW_ID]?.getAsString(StructuredName.GIVEN_NAME))
    }

    @Test
    fun `removing a seed never substitutes another raw contact row`() = runBlocking {
        val source = source().copy(phone = ref(PHONE_ROW_ID, WRITABLE_RAW_ID, PRIMARY_NUMBER).copy(dataId = 999L))
        val result = repo.update(CONTACT_ID, draft(phone = "0499999999", source = source))

        assertTrue(result.isFailure)
        assertEquals(0, provider.updatedRowIds.size)
        assertEquals(PRIMARY_NUMBER, provider.rows[PHONE_ROW_ID]?.getAsString(Data.DATA1))
    }

    @Test
    fun `read only aggregate primary is rejected rather than redirected`() = runBlocking {
        val readOnly = ref(READ_ONLY_PHONE_ROW_ID, READ_ONLY_RAW_ID, READ_ONLY_NUMBER, true)
        val result = repo.update(CONTACT_ID, draft(phone = "000", source = source().copy(phone = readOnly)))

        assertTrue(result.isFailure)
        assertEquals(0, provider.updatedRowIds.size)
        assertEquals(READ_ONLY_NUMBER, provider.rows[READ_ONLY_PHONE_ROW_ID]?.getAsString(Data.DATA1))
    }

    @Test
    fun `changed original value fails optimistic write`() = runBlocking {
        provider.rows[PHONE_ROW_ID]?.put(Data.DATA1, "synced elsewhere")
        val result = repo.update(CONTACT_ID, draft(phone = "0499999999"))

        assertEquals(0, provider.updatedRowIds.size)
    }

    @Test
    fun `unmodified read only phone does not block another identity bound edit`() = runBlocking {
        val readOnly = ref(READ_ONLY_PHONE_ROW_ID, READ_ONLY_RAW_ID, READ_ONLY_NUMBER, true)
        val result = repo.update(
            CONTACT_ID,
            draft(phone = READ_ONLY_NUMBER, source = source().copy(phone = readOnly))
                .copy(original = ContactDraftValues("Alice Smith", READ_ONLY_NUMBER, "alice@example.test", "original note"), note = "new note"),
        )

        assertTrue("save should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(listOf(NOTE_ROW_ID), provider.updatedRowIds)
        assertEquals(READ_ONLY_NUMBER, provider.rows[READ_ONLY_PHONE_ROW_ID]?.getAsString(Data.DATA1))
    }

    @Test
    fun `unchanged embedded identities do not create provider writes`() = runBlocking {
        val result = repo.update(CONTACT_ID, draft(phone = PRIMARY_NUMBER))

        assertTrue(result.isSuccess)
        assertEquals(0, provider.updatedRowIds.size)
    }

    @Test
    fun `zero row update with unmet postcondition is failure`() = runBlocking {
        provider.returnZeroForUpdates = true
        val result = repo.update(CONTACT_ID, draft(phone = "0499999999"))

        assertTrue("result=$result", result.isFailure)
        assertEquals(0, provider.updatedRowIds.size)
        assertEquals(PRIMARY_NUMBER, provider.rows[PHONE_ROW_ID]?.getAsString(Data.DATA1))
    }

    @Test
    fun `name save changes display only and does not null unedited components`() = runBlocking {
        val result = repo.update(CONTACT_ID, draft(name = "A. Smith"))

        assertTrue("save should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val values = provider.lastUpdatedValues.getValue(NAME_ROW_ID)
        assertEquals("A. Smith", values.getAsString(StructuredName.DISPLAY_NAME))
        assertFalse(values.containsKey(StructuredName.GIVEN_NAME))
        assertFalse(values.containsKey(StructuredName.FAMILY_NAME))
        assertFalse(values.containsKey(StructuredName.PREFIX))
        assertEquals("Smith", provider.rows[NAME_ROW_ID]?.getAsString(StructuredName.FAMILY_NAME))
    }

    private fun draft(
        name: String = "Alice Smith",
        phone: String = "0499999999",
        source: ContactEditSource = source(),
    ) = ContactDraft(
        name = name,
        phone = phone,
        email = "alice@example.test",
        note = "original note",
        source = source,
        original = ContactDraftValues("Alice Smith", PRIMARY_NUMBER, "alice@example.test", "original note"),
    )

    private fun source() = ContactEditSource(
        contactId = CONTACT_ID,
        lookupKey = "lookup",
        targetRawContactId = WRITABLE_RAW_ID,
        name = ref(NAME_ROW_ID, WRITABLE_RAW_ID, "Alice Smith"),
        phone = ref(PHONE_ROW_ID, WRITABLE_RAW_ID, PRIMARY_NUMBER),
        email = ref(EMAIL_ROW_ID, WRITABLE_RAW_ID, "alice@example.test"),
        note = ref(NOTE_ROW_ID, WRITABLE_RAW_ID, "original note"),
    )

    private fun ref(id: Long, rawId: Long, value: String, readOnly: Boolean = false) =
        ContactRowRef(rawId, id, value, readOnly)

    private class RecordingProvider : ContentProvider() {
        val raws = mutableMapOf(
            READ_ONLY_RAW_ID to Raw(READ_ONLY_RAW_ID, CONTACT_ID, "com.google", true),
            WRITABLE_RAW_ID to Raw(WRITABLE_RAW_ID, CONTACT_ID, null, false),
        )
        val rows = linkedMapOf(
            READ_ONLY_PHONE_ROW_ID to values(READ_ONLY_PHONE_ROW_ID, READ_ONLY_RAW_ID, Phone.CONTENT_ITEM_TYPE, READ_ONLY_NUMBER),
            PHONE_ROW_ID to values(PHONE_ROW_ID, WRITABLE_RAW_ID, Phone.CONTENT_ITEM_TYPE, PRIMARY_NUMBER),
            EMAIL_ROW_ID to values(EMAIL_ROW_ID, WRITABLE_RAW_ID, Email.CONTENT_ITEM_TYPE, "alice@example.test"),
            NOTE_ROW_ID to values(NOTE_ROW_ID, WRITABLE_RAW_ID, Note.CONTENT_ITEM_TYPE, "original note"),
            NAME_ROW_ID to values(NAME_ROW_ID, WRITABLE_RAW_ID, StructuredName.CONTENT_ITEM_TYPE, "Alice Smith").apply {
                put(StructuredName.GIVEN_NAME, "Alice")
                put(StructuredName.FAMILY_NAME, "Smith")
                put(StructuredName.MIDDLE_NAME, "Q")
            },
        )
        val updatedRowIds = mutableListOf<Long>()
        val lastUpdatedValues = mutableMapOf<Long, ContentValues>()
        var returnZeroForUpdates = false

        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
            if (uri != Data.CONTENT_URI) return 0
            val id = selectionArgs?.get(0)?.toLong() ?: return 0
            val row = rows[id] ?: return 0
            if (row.getAsString(Data.DATA1) != selectionArgs[3]) return 0
            if (returnZeroForUpdates) return 0
            row.putAll(values)
            updatedRowIds += id
            lastUpdatedValues[id] = ContentValues(values)
            return 1
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val columns = projection ?: emptyArray()
            val selected = when (uri) {
                RawContacts.CONTENT_URI -> raws.values.filter { selectionArgs?.firstOrNull()?.toLong() == it.contactId }.map {
                    matrixRow(columns, RawContacts._ID to it.id, RawContacts.CONTACT_ID to it.contactId,
                        RawContacts.ACCOUNT_NAME to it.account?.let { "account@example.test" }, RawContacts.ACCOUNT_TYPE to it.account,
                        RawContacts.RAW_CONTACT_IS_READ_ONLY to if (it.readOnly) 1 else 0, RawContacts.STARRED to 0)
                }
                Phone.CONTENT_URI -> rows.values.filter { it.getAsString(Data.MIMETYPE) == Phone.CONTENT_ITEM_TYPE }
                    .map { dataProjection(columns, it) }
                Data.CONTENT_URI -> rows.values.filter {
                    if (selection?.contains("${Data._ID} = ?") == true) {
                        it.getAsLong(Data._ID) == selectionArgs?.get(0)?.toLong()
                    } else {
                        it.getAsString(Data.MIMETYPE) == selectionArgs?.lastOrNull()
                    }
                }.map { dataProjection(columns, it) }
                else -> emptyList()
            }
            return MatrixCursor(columns).also { cursor -> selected.forEach(cursor::addRow) }
        }

        private fun dataProjection(columns: Array<out String>, values: ContentValues): Array<Any?> =
            matrixRow(columns, *(values.valueSet().map { it.key to it.value }.toTypedArray()))

        private fun matrixRow(columns: Array<out String>, vararg values: Pair<String, Any?>): Array<Any?> {
            val map = values.toMap()
            return Array(columns.size) { map[columns[it]] }
        }
    }

    private data class Raw(val id: Long, val contactId: Long, val account: String?, val readOnly: Boolean)

    private companion object {
        fun values(id: Long, rawId: Long, mime: String, value: String) = ContentValues().apply {
            put(Data._ID, id)
            put(Data.RAW_CONTACT_ID, rawId)
            put(Data.MIMETYPE, mime)
            put(Data.DATA1, value)
            put(Data.IS_PRIMARY, 1)
        }
        const val CONTACT_ID = 1L
        const val READ_ONLY_RAW_ID = 10L
        const val WRITABLE_RAW_ID = 11L
        const val READ_ONLY_PHONE_ROW_ID = 101L
        const val PHONE_ROW_ID = 202L
        const val EMAIL_ROW_ID = 203L
        const val NOTE_ROW_ID = 204L
        const val NAME_ROW_ID = 205L
        const val PRIMARY_NUMBER = "041234567"
        const val READ_ONLY_NUMBER = "0798765432"
    }
}
