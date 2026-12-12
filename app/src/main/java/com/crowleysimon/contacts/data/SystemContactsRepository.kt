package com.crowleysimon.contacts.data

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

/**
 * Reads and writes the system address book through [ContactsContract]. The
 * provider is the source of truth; Google account sync is handled by the
 * device's sync adapter.
 *
 * Aggregated contacts can be backed by several raw contacts. Writes target the
 * first writable raw contact; a contact is read-only only when every raw
 * contact behind it is read-only.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Singleton
class SystemContactsRepository @Inject constructor(
    @ApplicationContext context: Context,
) : ContactsRepository {

    private val resolver: ContentResolver = context.contentResolver
    private val io = Dispatchers.IO

    override val contacts: Flow<List<ContactSummary>> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        val registered = runCatching {
            resolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer)
            true
        }.getOrDefault(false)
        trySend(Unit)
        awaitClose {
            if (registered) {
                runCatching { resolver.unregisterContentObserver(observer) }
            }
        }
    }
        .conflate()
        .mapLatest { loadSummaries() }
        .flowOn(io)

    override fun observeContact(id: Long): Flow<Contact?> =
        contacts.mapLatest { loadContact(id) }

    override suspend fun create(draft: ContactDraft): Result<Long> = withContext(io) {
        runCatching {
            val clean = draft.normalized()
            require(clean.isSavable()) { "A contact needs a name or a phone number" }

            val ops = ArrayList<ContentProviderOperation>()
            ops += ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                // A local raw contact has no account. The explicit null keys also
                // give the provider a non-null ContentValues for applyBatch.
                .withValue(RawContacts.ACCOUNT_TYPE, null)
                .withValue(RawContacts.ACCOUNT_NAME, null)
                .withValue(RawContacts.STARRED, 0)
                .build()
            val displayName = clean.name.ifBlank { clean.phone }
            ops += dataInsert(0, StructuredName.CONTENT_ITEM_TYPE) {
                putAll(structuredNameValues(displayName))
            }
            if (clean.phone.isNotEmpty()) {
                ops += dataInsert(0, Phone.CONTENT_ITEM_TYPE) {
                    put(Phone.NUMBER, clean.phone)
                    put(Phone.TYPE, Phone.TYPE_MOBILE)
                }
            }
            if (clean.email.isNotEmpty()) {
                ops += dataInsert(0, Email.CONTENT_ITEM_TYPE) {
                    put(Email.ADDRESS, clean.email)
                    put(Email.TYPE, Email.TYPE_HOME)
                }
            }
            if (clean.note.isNotEmpty()) {
                ops += dataInsert(0, Note.CONTENT_ITEM_TYPE) {
                    put(Note.NOTE, clean.note)
                }
            }

            val results = resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            val rawUri = results.firstOrNull()?.uri ?: error("Provider returned no raw contact")
            val rawId = ContentUris.parseId(rawUri)
            contactIdForRaw(rawId) ?: error("Created contact has no aggregate id")
        }
    }

    override suspend fun update(id: Long, draft: ContactDraft): Result<Unit> = withContext(io) {
        runCatching {
            val clean = draft.normalized()
            require(clean.isSavable()) { "A contact needs a name or a phone number" }
            val rawId = rawContacts(id).firstOrNull { !it.readOnly }?.id
                ?: error("Contact is read-only")

            val rows = dataRows(rawId)
            val ops = ArrayList<ContentProviderOperation>()
            val displayName = clean.name.ifBlank { clean.phone }

            ops += upsert(
                mimeType = StructuredName.CONTENT_ITEM_TYPE,
                rowId = rows[StructuredName.CONTENT_ITEM_TYPE]?.firstOrNull()?.id,
                rawId = rawId,
                values = structuredNameValues(displayName),
            )
            // The editor seeded its phone from the aggregate's primary number;
            // rewriting any other row would change the wrong number.
            val seededPhone = loadPhones(id).firstOrNull()?.number
            upsertSingleValue(
                mimeType = Phone.CONTENT_ITEM_TYPE,
                rowId = selectSeededRow(rows[Phone.CONTENT_ITEM_TYPE].orEmpty(), seededPhone)?.id,
                rawId = rawId,
                valueKey = Phone.NUMBER,
                value = clean.phone,
                insertExtras = ContentValues().apply { put(Phone.TYPE, Phone.TYPE_MOBILE) },
            )?.let { ops += it }
            upsertSingleValue(
                mimeType = Email.CONTENT_ITEM_TYPE,
                rowId = rows[Email.CONTENT_ITEM_TYPE]?.firstOrNull()?.id,
                rawId = rawId,
                valueKey = Email.ADDRESS,
                value = clean.email,
                insertExtras = ContentValues().apply { put(Email.TYPE, Email.TYPE_HOME) },
            )?.let { ops += it }
            upsertSingleValue(
                mimeType = Note.CONTENT_ITEM_TYPE,
                rowId = rows[Note.CONTENT_ITEM_TYPE]?.firstOrNull()?.id,
                rawId = rawId,
                valueKey = Note.NOTE,
                value = clean.note,
            )?.let { ops += it }

            if (ops.isNotEmpty()) {
                resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            }
            Unit
        }
    }

    override suspend fun delete(id: Long): Result<Unit> = withContext(io) {
        runCatching {
            // Contacts is an aggregate; raw contacts are what can be deleted.
            val deletedRaw = resolver.delete(
                RawContacts.CONTENT_URI,
                "${RawContacts.CONTACT_ID} = ?",
                arrayOf(id.toString()),
            )
            if (deletedRaw == 0) {
                val deletedAggregate = resolver.delete(
                    ContactsContract.Contacts.CONTENT_URI,
                    "${ContactsContract.Contacts._ID} = ?",
                    arrayOf(id.toString()),
                )
                check(deletedAggregate > 0) { "Contact not found" }
            }
        }
    }

    override suspend fun setFavorite(id: Long, favorite: Boolean): Result<Unit> = withContext(io) {
        runCatching {
            val values = ContentValues().apply {
                put(RawContacts.STARRED, if (favorite) 1 else 0)
            }
            val updated = resolver.update(
                RawContacts.CONTENT_URI,
                values,
                "${RawContacts.CONTACT_ID} = ?",
                arrayOf(id.toString()),
            )
            if (updated == 0) {
                resolver.update(
                    ContactsContract.Contacts.CONTENT_URI,
                    values,
                    "${ContactsContract.Contacts._ID} = ?",
                    arrayOf(id.toString()),
                )
            }
            Unit
        }
    }

    // ---------------------------------------------------------------- reads

    private fun loadSummaries(): List<ContactSummary> {
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.DISPLAY_NAME,
            ContactsContract.Contacts.STARRED,
            ContactsContract.Contacts.PHOTO_URI,
        )
        return try {
            val phones = loadPhoneNumbers()
            val rows = mutableListOf<ContactSummary>()
            resolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                projection,
                null,
                null,
                null,
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
                val lookupIndex = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)
                val nameIndex = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                val fallbackNameIndex = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME)
                val starredIndex = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.STARRED)
                val photoIndex = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.PHOTO_URI)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIndex)
                    val contactPhones = phones[id].orEmpty()
                    rows += ContactSummary(
                        id = id,
                        lookupKey = cursor.stringOrNull(lookupIndex),
                        displayName = cursor.stringOrNull(nameIndex)
                            ?: cursor.stringOrNull(fallbackNameIndex)
                            ?: "",
                        primaryPhone = contactPhones.firstOrNull(),
                        photoUri = cursor.stringOrNull(photoIndex),
                        starred = cursor.intOrZero(starredIndex) != 0,
                        phones = contactPhones,
                    )
                }
            }
            ContactSort.sorted(rows)
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    private fun loadPhoneNumbers(): Map<Long, List<String>> {
        val numbers = HashMap<Long, MutableList<Pair<String, Boolean>>>()
        resolver.query(
            Phone.CONTENT_URI,
            arrayOf(Phone.CONTACT_ID, Phone.NUMBER, Phone.IS_PRIMARY),
            null,
            null,
            null,
        )?.use { cursor ->
            val contactIndex = cursor.getColumnIndexOrThrow(Phone.CONTACT_ID)
            val numberIndex = cursor.getColumnIndexOrThrow(Phone.NUMBER)
            val primaryIndex = cursor.getColumnIndexOrThrow(Phone.IS_PRIMARY)
            while (cursor.moveToNext()) {
                val number = cursor.stringOrNull(numberIndex)?.trim().orEmpty()
                if (number.isEmpty()) continue
                val contactId = cursor.getLong(contactIndex)
                val primary = cursor.intOrZero(primaryIndex) == 1
                numbers.getOrPut(contactId) { mutableListOf() } += number to primary
            }
        }
        return numbers.mapValues { (_, values) ->
            // Primary first so the list row shows the number the user chose.
            values.sortedByDescending { it.second }.map { it.first }.distinct()
        }
    }

    private fun loadContact(id: Long): Contact? {
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.DISPLAY_NAME,
            ContactsContract.Contacts.STARRED,
            ContactsContract.Contacts.PHOTO_URI,
        )
        return try {
            val base = resolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                projection,
                "${ContactsContract.Contacts._ID} = ?",
                arrayOf(id.toString()),
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                BaseContact(
                    id = cursor.getLong(cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)),
                    lookupKey = cursor.stringOrNull(
                        cursor.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY),
                    ),
                    displayName = cursor.stringOrNull(
                        cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
                    ) ?: cursor.stringOrNull(
                        cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME),
                    ) ?: "",
                    starred = cursor.intOrZero(
                        cursor.getColumnIndexOrThrow(ContactsContract.Contacts.STARRED),
                    ) != 0,
                    photoUri = cursor.stringOrNull(
                        cursor.getColumnIndexOrThrow(ContactsContract.Contacts.PHOTO_URI),
                    ),
                )
            } ?: return null

            val phones = loadPhones(id)
            val emails = loadEmails(id)
            val raw = rawContacts(id)
            Contact(
                id = base.id,
                lookupKey = base.lookupKey,
                displayName = base.displayName,
                phones = phones,
                emails = emails,
                address = loadAddress(id),
                note = loadNote(id),
                photoUri = base.photoUri,
                starred = base.starred,
                groups = loadGroups(id),
                accountLabels = raw.map { it.accountLabel }.distinct(),
                readOnly = raw.isNotEmpty() && raw.all { it.readOnly },
                rawContactId = (raw.firstOrNull { !it.readOnly } ?: raw.firstOrNull())?.id,
            )
        } catch (_: SecurityException) {
            null
        }
    }

    private fun loadPhones(contactId: Long): List<PhoneNumber> {
        val rows = mutableListOf<PhoneNumber>()
        resolver.query(
            Phone.CONTENT_URI,
            arrayOf(Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_PRIMARY),
            "${Phone.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            null,
        )?.use { cursor ->
            val numberIndex = cursor.getColumnIndexOrThrow(Phone.NUMBER)
            val typeIndex = cursor.getColumnIndexOrThrow(Phone.TYPE)
            val labelIndex = cursor.getColumnIndexOrThrow(Phone.LABEL)
            val primaryIndex = cursor.getColumnIndexOrThrow(Phone.IS_PRIMARY)
            while (cursor.moveToNext()) {
                val number = cursor.stringOrNull(numberIndex)?.trim().orEmpty()
                if (number.isEmpty()) continue
                rows += PhoneNumber(
                    number = number,
                    type = cursor.intOrZero(typeIndex),
                    label = cursor.stringOrNull(labelIndex),
                    isPrimary = cursor.intOrZero(primaryIndex) == 1,
                )
            }
        }
        return rows.sortedByDescending { it.isPrimary }.distinctBy { it.number }
    }

    private fun loadEmails(contactId: Long): List<EmailAddress> {
        val rows = mutableListOf<EmailAddress>()
        resolver.query(
            Email.CONTENT_URI,
            arrayOf(Email.ADDRESS, Email.TYPE, Email.LABEL, Email.IS_PRIMARY),
            "${Email.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            null,
        )?.use { cursor ->
            val addressIndex = cursor.getColumnIndexOrThrow(Email.ADDRESS)
            val typeIndex = cursor.getColumnIndexOrThrow(Email.TYPE)
            val labelIndex = cursor.getColumnIndexOrThrow(Email.LABEL)
            val primaryIndex = cursor.getColumnIndexOrThrow(Email.IS_PRIMARY)
            while (cursor.moveToNext()) {
                val address = cursor.stringOrNull(addressIndex)?.trim().orEmpty()
                if (address.isEmpty()) continue
                rows += EmailAddress(
                    address = address,
                    type = cursor.intOrZero(typeIndex),
                    label = cursor.stringOrNull(labelIndex),
                    isPrimary = cursor.intOrZero(primaryIndex) == 1,
                )
            }
        }
        return rows.sortedByDescending { it.isPrimary }.distinctBy { it.address.lowercase() }
    }

    private fun loadAddress(contactId: Long): String? {
        return resolver.query(
            StructuredPostal.CONTENT_URI,
            arrayOf(
                StructuredPostal.STREET,
                StructuredPostal.POBOX,
                StructuredPostal.NEIGHBORHOOD,
                StructuredPostal.CITY,
                StructuredPostal.REGION,
                StructuredPostal.POSTCODE,
                StructuredPostal.COUNTRY,
            ),
            "${StructuredPostal.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            listOf(
                StructuredPostal.STREET,
                StructuredPostal.POBOX,
                StructuredPostal.NEIGHBORHOOD,
                StructuredPostal.CITY,
                StructuredPostal.REGION,
                StructuredPostal.POSTCODE,
                StructuredPostal.COUNTRY,
            ).mapNotNull { column ->
                cursor.stringOrNull(cursor.getColumnIndexOrThrow(column))?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }.joinToString(", ").takeIf { it.isNotEmpty() }
        }
    }

    private fun loadNote(contactId: Long): String? {
        return resolver.query(
            Data.CONTENT_URI,
            arrayOf(Note.NOTE),
            "${Data.CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
            arrayOf(contactId.toString(), Note.CONTENT_ITEM_TYPE),
            null,
        )?.use { cursor ->
            val index = cursor.getColumnIndexOrThrow(Note.NOTE)
            while (cursor.moveToNext()) {
                val note = cursor.stringOrNull(index)?.trim().orEmpty()
                if (note.isNotEmpty()) return@use note
            }
            null
        }
    }

    private fun loadGroups(contactId: Long): List<String> {
        val groupIds = mutableListOf<Long>()
        resolver.query(
            Data.CONTENT_URI,
            arrayOf(GroupMembership.GROUP_ROW_ID),
            "${Data.CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
            arrayOf(contactId.toString(), GroupMembership.CONTENT_ITEM_TYPE),
            null,
        )?.use { cursor ->
            val index = cursor.getColumnIndexOrThrow(GroupMembership.GROUP_ROW_ID)
            while (cursor.moveToNext()) {
                val id = cursor.longOrZero(index)
                if (id > 0) groupIds += id
            }
        }
        if (groupIds.isEmpty()) return emptyList()

        val placeholders = groupIds.joinToString(",") { "?" }
        val titles = mutableListOf<String>()
        resolver.query(
            Groups.CONTENT_URI,
            arrayOf(Groups.TITLE),
            "${Groups._ID} IN ($placeholders)",
            groupIds.map(Long::toString).toTypedArray(),
            null,
        )?.use { cursor ->
            val index = cursor.getColumnIndexOrThrow(Groups.TITLE)
            while (cursor.moveToNext()) {
                cursor.stringOrNull(index)?.takeIf { it.isNotBlank() }?.let(titles::add)
            }
        }
        return titles.distinct().sorted()
    }

    internal data class RawContactRow(
        val id: Long,
        val accountLabel: String,
        val readOnly: Boolean,
    )

    private fun rawContacts(contactId: Long): List<RawContactRow> {
        // Some providers (including the emulator's) reject the documented
        // RAW_CONTACT_IS_READ_ONLY column. Fall back to a query without it so
        // a detail screen never becomes "not found" over one optional column.
        val withFlag = runCatching { queryRawContacts(contactId, includeReadOnly = true) }
            .getOrNull()
        if (withFlag != null) return withFlag
        return queryRawContacts(contactId, includeReadOnly = false)
    }

    internal fun queryRawContacts(contactId: Long, includeReadOnly: Boolean): List<RawContactRow> {
        val projection = if (includeReadOnly) {
            arrayOf(
                RawContacts._ID,
                RawContacts.ACCOUNT_NAME,
                RawContacts.ACCOUNT_TYPE,
                RawContacts.RAW_CONTACT_IS_READ_ONLY,
            )
        } else {
            arrayOf(
                RawContacts._ID,
                RawContacts.ACCOUNT_NAME,
                RawContacts.ACCOUNT_TYPE,
            )
        }
        val rows = mutableListOf<RawContactRow>()
        resolver.query(
            RawContacts.CONTENT_URI,
            projection,
            "${RawContacts.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            null,
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(RawContacts._ID)
            val nameIndex = cursor.getColumnIndexOrThrow(RawContacts.ACCOUNT_NAME)
            val typeIndex = cursor.getColumnIndexOrThrow(RawContacts.ACCOUNT_TYPE)
            val readOnlyIndex = if (includeReadOnly) {
                cursor.getColumnIndexOrThrow(RawContacts.RAW_CONTACT_IS_READ_ONLY)
            } else {
                -1
            }
            while (cursor.moveToNext()) {
                val accountName = cursor.stringOrNull(nameIndex)
                val accountType = cursor.stringOrNull(typeIndex)
                val readOnlyFlag = if (readOnlyIndex >= 0) {
                    cursor.intOrZero(readOnlyIndex) != 0
                } else {
                    null
                }
                rows += RawContactRow(
                    id = cursor.getLong(idIndex),
                    accountLabel = accountName?.takeIf { it.isNotBlank() }
                        ?: accountType?.takeIf { it.isNotBlank() }
                        ?: "On this device",
                    readOnly = rawContactIsReadOnly(readOnlyFlag, accountType),
                )
            }
        }
        return rows
    }

    private fun dataRows(rawContactId: Long): Map<String, List<DataValueRow>> {
        val rows = mutableMapOf<String, MutableList<DataValueRow>>()
        resolver.query(
            Data.CONTENT_URI,
            // DATA1 holds the value for each mime type the editor writes
            // (phone number, email address, note, display name).
            arrayOf(Data._ID, Data.MIMETYPE, Data.DATA1, Data.IS_PRIMARY),
            "${Data.RAW_CONTACT_ID} = ?",
            arrayOf(rawContactId.toString()),
            "${Data._ID} ASC",
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(Data._ID)
            val mimeIndex = cursor.getColumnIndexOrThrow(Data.MIMETYPE)
            val valueIndex = cursor.getColumnIndexOrThrow(Data.DATA1)
            val primaryIndex = cursor.getColumnIndexOrThrow(Data.IS_PRIMARY)
            while (cursor.moveToNext()) {
                val mime = cursor.stringOrNull(mimeIndex) ?: continue
                rows.getOrPut(mime) { mutableListOf() } += DataValueRow(
                    id = cursor.getLong(idIndex),
                    value = cursor.stringOrNull(valueIndex),
                    isPrimary = cursor.intOrZero(primaryIndex) == 1,
                )
            }
        }
        return rows
    }

    private fun contactIdForRaw(rawContactId: Long): Long? {
        return resolver.query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts.CONTACT_ID),
            "${RawContacts._ID} = ?",
            arrayOf(rawContactId.toString()),
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            cursor.longOrZero(cursor.getColumnIndexOrThrow(RawContacts.CONTACT_ID))
        }?.takeIf { it > 0 }
    }

    // --------------------------------------------------------------- writes

    private fun dataInsert(
        rawContactBackReference: Int,
        mimeType: String,
        values: ContentValues.() -> Unit,
    ): ContentProviderOperation {
        val content = ContentValues().apply {
            put(Data.MIMETYPE, mimeType)
            values()
        }
        return ContentProviderOperation.newInsert(Data.CONTENT_URI)
            .withValueBackReference(Data.RAW_CONTACT_ID, rawContactBackReference)
            .withValues(content)
            .build()
    }

    /**
     * Updates the first data row of a mime type, inserts one when absent, or
     * deletes the row when the new value is blank.
     */
    private fun upsertSingleValue(
        mimeType: String,
        rowId: Long?,
        rawId: Long,
        valueKey: String,
        value: String,
        insertExtras: ContentValues = ContentValues(),
    ): ContentProviderOperation? {
        return when {
            value.isEmpty() && rowId != null -> ContentProviderOperation.newDelete(Data.CONTENT_URI)
                .withSelection("${Data._ID} = ?", arrayOf(rowId.toString()))
                .build()

            value.isEmpty() -> null

            rowId != null -> ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                .withSelection("${Data._ID} = ?", arrayOf(rowId.toString()))
                .withValue(valueKey, value)
                .build()

            else -> ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValue(Data.RAW_CONTACT_ID, rawId)
                .withValue(Data.MIMETYPE, mimeType)
                .withValue(valueKey, value)
                .withValues(insertExtras)
                .build()
        }
    }

    private fun upsert(
        mimeType: String,
        rowId: Long?,
        rawId: Long,
        values: ContentValues,
    ): ContentProviderOperation = if (rowId != null) {
        ContentProviderOperation.newUpdate(Data.CONTENT_URI)
            .withSelection("${Data._ID} = ?", arrayOf(rowId.toString()))
            .withValues(values)
            .build()
    } else {
        ContentProviderOperation.newInsert(Data.CONTENT_URI)
            .withValue(Data.RAW_CONTACT_ID, rawId)
            .withValue(Data.MIMETYPE, mimeType)
            .withValues(values)
            .build()
    }

    private data class BaseContact(
        val id: Long,
        val lookupKey: String?,
        val displayName: String,
        val starred: Boolean,
        val photoUri: String?,
    )

    private fun Cursor.stringOrNull(index: Int): String? =
        if (index >= 0 && !isNull(index)) getString(index) else null

    private fun Cursor.intOrZero(index: Int): Int =
        if (index >= 0 && !isNull(index)) getInt(index) else 0

    private fun Cursor.longOrZero(index: Int): Long =
        if (index >= 0 && !isNull(index)) getLong(index) else 0L
}

/** One data row holding a single value, as returned for the editable fields. */
internal data class DataValueRow(
    val id: Long,
    val value: String?,
    val isPrimary: Boolean,
)

/**
 * Writes the user's typed name as both DISPLAY_NAME and GIVEN_NAME. The
 * provider re-splits DISPLAY_NAME on commas into family/given components and
 * rebuilds DISPLAY_NAME_PRIMARY from them, so a literal "Smith, John" would be
 * read back as "John Smith". Pinning the whole value in GIVEN_NAME (and
 * clearing the other components) leaves nothing to split.
 */
internal fun structuredNameValues(displayName: String): ContentValues = ContentValues().apply {
    put(StructuredName.DISPLAY_NAME, displayName)
    put(StructuredName.GIVEN_NAME, displayName)
    putNull(StructuredName.FAMILY_NAME)
    putNull(StructuredName.MIDDLE_NAME)
    putNull(StructuredName.PREFIX)
    putNull(StructuredName.SUFFIX)
}

/**
 * Picks the row the editor's single field was seeded from. Rows arrive ordered
 * by _ID, which has no relation to the value shown, so prefer the row whose
 * value is the seed; fall back to the provider's primary row, then to row
 * order only when neither identifies one.
 */
internal fun selectSeededRow(rows: List<DataValueRow>, seededValue: String?): DataValueRow? {
    val seed = seededValue?.trim().orEmpty()
    val matching = if (seed.isEmpty()) {
        null
    } else {
        rows.firstOrNull { it.value?.trim() == seed }
    }
    return matching ?: rows.firstOrNull { it.isPrimary } ?: rows.firstOrNull()
}

/**
 * Resolves a raw contact's writability. When the provider supplies
 * [RAW_CONTACT_IS_READ_ONLY] use it; otherwise infer conservatively from the
 * account type so account-backed contacts (e.g. Google) are not advertised as
 * writable when the column is unavailable. Local raw contacts (no account type)
 * remain writable.
 */
internal fun rawContactIsReadOnly(readOnlyFlag: Boolean?, accountType: String?): Boolean =
    readOnlyFlag ?: !accountType.isNullOrBlank()
