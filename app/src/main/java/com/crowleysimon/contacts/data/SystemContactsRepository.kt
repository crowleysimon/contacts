package com.crowleysimon.contacts.data

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.os.CancellationSignal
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
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

/**
 * Reads and writes the system address book through [ContactsContract]. Account
 * sync remains owned by the system's sync adapters. Edits retain the exact raw
 * contact/data row that supplied a displayed value; they never redirect a
 * read-only or missing value to whichever row happens to be first.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Singleton
class SystemContactsRepository @Inject constructor(
    @ApplicationContext context: Context,
) : ContactsRepository {

    private val resolver: ContentResolver = context.contentResolver
    private val io = Dispatchers.IO

    override val contacts: Flow<List<ContactSummary>> = observe(
        ContactsContract.Contacts.CONTENT_URI,
        ::loadSummaries,
    )

    override fun observeContact(id: Long, lookupKey: String?): Flow<Contact?> {
        val uri = ContactsContract.Contacts.getLookupUri(id, lookupKey)
        return observe(uri) { loadContact(id, lookupKey) }
    }

    private fun <T> observe(uri: android.net.Uri, load: suspend () -> T): Flow<T> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        val registered = runCatching {
            resolver.registerContentObserver(uri, true, observer)
            true
        }.getOrDefault(false)
        trySend(Unit)
        awaitClose {
            if (registered) runCatching { resolver.unregisterContentObserver(observer) }
        }
    }
        .conflate()
        .mapLatest { load() }
        .flowOn(io)

    override suspend fun create(draft: ContactDraft): Result<Long> = writeResult {
        val clean = draft.normalized()
        require(clean.isSavable()) { "A contact needs a name or a phone number" }
        val operationId = clean.operationId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val ops = ArrayList<ContentProviderOperation>()
        ops += ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
            .withValue(RawContacts.ACCOUNT_TYPE, null)
            .withValue(RawContacts.ACCOUNT_NAME, null)
            .withValue(RawContacts.SOURCE_ID, operationId)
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
            ops += dataInsert(0, Note.CONTENT_ITEM_TYPE) { put(Note.NOTE, clean.note) }
        }

        val results = resolver.applyBatch(ContactsContract.AUTHORITY, ops)
        check(results.size == ops.size) { "Provider returned an incomplete create result" }
        check(results.all { it.uri != null }) { "Provider did not return every inserted row" }
        val rawId = ContentUris.parseId(results.first().uri!!)
        contactIdForRaw(rawId) ?: error("Created contact has no aggregate id")
    }

    override suspend fun reconcileCreate(draft: ContactDraft): Result<Long?> = writeResult {
        val operationId = draft.operationId?.takeIf { it.isNotBlank() } ?: return@writeResult null
        withQuery(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts.CONTACT_ID),
            "${RawContacts.ACCOUNT_TYPE} IS NULL AND ${RawContacts.ACCOUNT_NAME} IS NULL " +
                "AND ${RawContacts.SOURCE_ID} = ?",
            arrayOf(operationId),
            null,
        ) { cursor -> if (cursor.moveToFirst()) cursor.longOrZero(0).takeIf { it > 0 } else null }
    }

    override suspend fun update(id: Long, draft: ContactDraft): Result<Unit> = writeResult {
        val clean = draft.normalized()
        require(clean.isSavable()) { "A contact needs a name or a phone number" }
        val source = requireNotNull(clean.source) { "The edit session has no provider identities" }
        require(source.contactId == id) { "The edit session belongs to another contact" }
        val baseline = clean.original ?: ContactDraftValues(
            name = source.name?.value.orEmpty(),
            phone = source.phone?.value.orEmpty(),
            email = source.email?.value.orEmpty(),
            note = source.note?.value.orEmpty(),
        )
        val rawAccounts = rawContacts(id)
        val byId = rawAccounts.associateBy { it.id }
        val plans = mutableListOf<UpdatePlan>()

        fun targetRaw(ref: ContactRowRef?): RawContactRow {
            val rawId = ref?.rawContactId ?: source.targetRawContactId
                ?: error("No writable raw contact was selected")
            return byId[rawId]?.also { check(!it.readOnly) { "This value belongs to a read-only account" } }
                ?: error("The selected raw contact is no longer part of this contact")
        }

        suspend fun planField(
            ref: ContactRowRef?,
            mimeType: String,
            valueKey: String,
            originalValue: String,
            newValue: String,
            extras: ContentValues = ContentValues(),
        ) {
            val raw = targetRaw(ref)
            if (ref == null) {
                check(originalValue.isEmpty()) { "The value changed while the editor was closed; reopen it" }
                if (newValue.isNotEmpty()) {
                    val operation = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                        .withValue(Data.RAW_CONTACT_ID, raw.id)
                        .withValue(Data.MIMETYPE, mimeType)
                        .withValue(valueKey, newValue)
                        .withValues(extras)
                        .build()
                    plans += UpdatePlan(operation, null, raw.id, mimeType, newValue)
                }
                return
            }

            val current = dataValue(ref.dataId, raw.id, mimeType)
            check(current == originalValue) {
                "The value changed during editing for $mimeType data row ${ref.dataId}; review and save again"
            }
            val operation = if (newValue.isEmpty()) {
                ContentProviderOperation.newDelete(Data.CONTENT_URI)
                    .withSelection(exactSelection, exactArgs(ref, raw.id, mimeType, originalValue))
                    .build()
            } else {
                ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                    .withSelection(exactSelection, exactArgs(ref, raw.id, mimeType, originalValue))
                    .withValue(valueKey, newValue)
                    .build()
            }
            plans += UpdatePlan(operation, ref.dataId, raw.id, mimeType, newValue.ifEmpty { null })
        }

        if (clean.name != baseline.name) {
            planField(
                source.name,
                StructuredName.CONTENT_ITEM_TYPE,
                StructuredName.DISPLAY_NAME,
                baseline.name,
                clean.name.ifBlank { clean.phone },
            )
        }
        if (clean.phone != baseline.phone) {
            planField(
                source.phone,
                Phone.CONTENT_ITEM_TYPE,
                Phone.NUMBER,
                baseline.phone,
                clean.phone,
                ContentValues().apply { put(Phone.TYPE, Phone.TYPE_MOBILE) },
            )
        }
        if (clean.email != baseline.email) {
            planField(
                source.email,
                Email.CONTENT_ITEM_TYPE,
                Email.ADDRESS,
                baseline.email,
                clean.email,
                ContentValues().apply { put(Email.TYPE, Email.TYPE_HOME) },
            )
        }
        if (clean.note != baseline.note) {
            planField(source.note, Note.CONTENT_ITEM_TYPE, Note.NOTE, baseline.note, clean.note)
        }

        if (plans.isEmpty()) return@writeResult Unit
        val results = resolver.applyBatch(ContactsContract.AUTHORITY, ArrayList(plans.map { it.operation }))
        check(results.size == plans.size) { "Provider returned an incomplete update result" }
        plans.forEachIndexed { index, plan ->
            val result = results[index]
            val dataId = plan.dataId ?: result.uri?.let(ContentUris::parseId)
                ?: error("Provider returned no inserted data row")
            // Zero is legal for some no-op/provider implementations. It is not a
            // success signal: the independently read postcondition decides that.
            checkDataValue(dataId, plan.rawContactId, plan.mimeType, plan.expectedValue)
        }
    }

    override suspend fun delete(id: Long): Result<Boolean> = writeResult {
        val raws = rawContacts(id)
        val writable = raws.filter { !it.readOnly }
        check(writable.isNotEmpty()) { "Contact is read-only" }
        val operations = ArrayList<ContentProviderOperation>()
        writable.forEach { raw ->
            operations += ContentProviderOperation.newDelete(
                ContentUris.withAppendedId(RawContacts.CONTENT_URI, raw.id),
            ).build()
        }
        val results = resolver.applyBatch(ContactsContract.AUTHORITY, operations)
        check(results.size == writable.size) { "Provider returned an incomplete deletion result" }
        val remaining = rawContacts(id)
        check(remaining.none { remainingRaw -> writable.any { it.id == remainingRaw.id } }) {
            "Not every selected writable account was deleted"
        }
        remaining.isNotEmpty()
    }

    override suspend fun setFavorite(id: Long, favorite: Boolean): Result<Unit> = writeResult {
        val values = ContentValues().apply {
            put(RawContacts.STARRED, if (favorite) 1 else 0)
        }
        val raws = rawContacts(id)
        val writable = raws.filter { !it.readOnly }
        if (writable.isNotEmpty()) {
            writable.forEach { raw ->
                resolver.update(ContentUris.withAppendedId(RawContacts.CONTENT_URI, raw.id), values, null, null)
            }
            val updated = rawContacts(id).associateBy { it.id }
            check(writable.all { updated[it.id]?.starred == favorite }) {
                "Favourite state was not applied to every writable raw contact"
            }
        } else {
            check(raws.isNotEmpty()) { "Contact not found" }
            resolver.update(
                ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id),
                values,
                null,
                null,
            )
            check(readStarred(id) == favorite) { "Favourite fallback did not change the contact" }
        }
    }

    private suspend fun loadSummaries(): List<ContactSummary> {
        val phones = loadPhoneNumbers()
        val rows = mutableListOf<ContactSummary>()
        withQuery(
            ContactsContract.Contacts.CONTENT_URI,
            summaryProjection,
            null,
            null,
            null,
        ) { cursor ->
            cursor.forEachRow {
                val id = cursor.getLong(cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID))
                val contactPhones = phones[id].orEmpty()
                rows += ContactSummary(
                    id = id,
                    lookupKey = cursor.stringOrNull(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)),
                    displayName = cursor.stringOrNull(
                        cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
                    ) ?: cursor.stringOrNull(
                        cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME),
                    ).orEmpty(),
                    primaryPhone = contactPhones.firstOrNull(),
                    photoUri = cursor.stringOrNull(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.PHOTO_URI)),
                    starred = cursor.intOrZero(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.STARRED)) != 0,
                    phones = contactPhones,
                )
            }
        }
        return ContactSort.sorted(rows)
    }

    private suspend fun loadPhoneNumbers(): Map<Long, List<String>> {
        val numbers = HashMap<Long, MutableList<Pair<String, Boolean>>>()
        withQuery(
            Phone.CONTENT_URI,
            arrayOf(Phone.CONTACT_ID, Phone.NUMBER, Phone.IS_PRIMARY),
            null,
            null,
            null,
        ) { cursor ->
            cursor.forEachRow {
                val number = cursor.stringOrNull(cursor.getColumnIndexOrThrow(Phone.NUMBER))?.trim().orEmpty()
                if (number.isNotEmpty()) {
                    val contactId = cursor.getLong(cursor.getColumnIndexOrThrow(Phone.CONTACT_ID))
                    val primary = cursor.intOrZero(cursor.getColumnIndexOrThrow(Phone.IS_PRIMARY)) == 1
                    numbers.getOrPut(contactId) { mutableListOf() } += number to primary
                }
            }
        }
        return numbers.mapValues { (_, values) ->
            values.sortedByDescending { it.second }.map { it.first }.distinct()
        }
    }

    private suspend fun loadContact(id: Long, lookupKey: String? = null): Contact? {
        val uri = ContactsContract.Contacts.getLookupUri(id, lookupKey)
        val base = withQuery(uri, summaryProjection, null, null, null) { cursor ->
            if (!cursor.moveToFirst()) return@withQuery null
            BaseContact(
                id = cursor.getLong(cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)),
                lookupKey = cursor.stringOrNull(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)),
                displayName = cursor.stringOrNull(
                    cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
                ) ?: cursor.stringOrNull(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME)).orEmpty(),
                starred = cursor.intOrZero(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.STARRED)) != 0,
                photoUri = cursor.stringOrNull(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.PHOTO_URI)),
            )
        } ?: return null

        val raw = rawContacts(base.id)
        val rawById = raw.associateBy { it.id }
        val phones = loadPhones(base.id, rawById)
        val emails = loadEmails(base.id, rawById)
        val note = loadNoteValue(base.id, rawById)
        val name = loadNameIdentity(base.id, base.displayName, rawById)
        val primaryPhone = phones.firstOrNull { it.isPrimary } ?: phones.firstOrNull()
        val primaryEmail = emails.firstOrNull()
        val targetRaw = raw.firstOrNull { !it.readOnly }?.id
        return Contact(
            id = base.id,
            lookupKey = base.lookupKey,
            displayName = base.displayName,
            phones = phones,
            emails = emails,
            address = loadAddress(base.id),
            note = note?.value,
            photoUri = base.photoUri,
            starred = base.starred,
            groups = loadGroups(base.id),
            accountLabels = raw.mapNotNull { it.accountLabel }.distinct(),
            readOnly = raw.isNotEmpty() && raw.all { it.readOnly },
            rawContactId = targetRaw ?: raw.firstOrNull()?.id,
            rawAccounts = raw.map { ContactRawAccount(it.id, it.accountLabel, it.readOnly) },
            noteIdentity = note?.identity,
            editSource = ContactEditSource(
                contactId = base.id,
                lookupKey = base.lookupKey,
                targetRawContactId = targetRaw,
                name = name,
                phone = primaryPhone?.identity,
                email = primaryEmail?.identity,
                note = note?.identity,
            ),
        )
    }

    private suspend fun loadPhones(contactId: Long, raws: Map<Long, RawContactRow>): List<PhoneNumber> {
        val rows = mutableListOf<PhoneNumber>()
        withQuery(
            Phone.CONTENT_URI,
            arrayOf(Data._ID, Data.RAW_CONTACT_ID, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_PRIMARY),
            "${Phone.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            null,
        ) { cursor ->
            cursor.forEachRow {
                val number = cursor.stringOrNull(cursor.getColumnIndexOrThrow(Phone.NUMBER))?.trim().orEmpty()
                if (number.isNotEmpty()) {
                    val rawId = cursor.getLong(cursor.getColumnIndexOrThrow(Data.RAW_CONTACT_ID))
                    rows += PhoneNumber(
                        number = number,
                        type = cursor.intOrZero(cursor.getColumnIndexOrThrow(Phone.TYPE)),
                        label = cursor.stringOrNull(cursor.getColumnIndexOrThrow(Phone.LABEL)),
                        isPrimary = cursor.intOrZero(cursor.getColumnIndexOrThrow(Phone.IS_PRIMARY)) == 1,
                        identity = ContactRowRef(
                            rawId,
                            cursor.getLong(cursor.getColumnIndexOrThrow(Data._ID)),
                            number,
                            raws[rawId]?.readOnly ?: true,
                        ),
                    )
                }
            }
        }
        return rows.sortedByDescending { it.isPrimary }.distinctBy { it.number }
    }

    private suspend fun loadEmails(contactId: Long, raws: Map<Long, RawContactRow>): List<EmailAddress> {
        val rows = mutableListOf<EmailAddress>()
        withQuery(
            Email.CONTENT_URI,
            arrayOf(Data._ID, Data.RAW_CONTACT_ID, Email.ADDRESS, Email.TYPE, Email.LABEL, Email.IS_PRIMARY),
            "${Email.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            null,
        ) { cursor ->
            cursor.forEachRow {
                val address = cursor.stringOrNull(cursor.getColumnIndexOrThrow(Email.ADDRESS))?.trim().orEmpty()
                if (address.isNotEmpty()) {
                    val rawId = cursor.getLong(cursor.getColumnIndexOrThrow(Data.RAW_CONTACT_ID))
                    rows += EmailAddress(
                        address = address,
                        type = cursor.intOrZero(cursor.getColumnIndexOrThrow(Email.TYPE)),
                        label = cursor.stringOrNull(cursor.getColumnIndexOrThrow(Email.LABEL)),
                        isPrimary = cursor.intOrZero(cursor.getColumnIndexOrThrow(Email.IS_PRIMARY)) == 1,
                        identity = ContactRowRef(
                            rawId,
                            cursor.getLong(cursor.getColumnIndexOrThrow(Data._ID)),
                            address,
                            raws[rawId]?.readOnly ?: true,
                        ),
                    )
                }
            }
        }
        return rows.sortedByDescending { it.isPrimary }.distinctBy { it.address.lowercase() }
    }

    private suspend fun loadNameIdentity(
        contactId: Long,
        aggregateName: String,
        raws: Map<Long, RawContactRow>,
    ): ContactRowRef? = withQuery(
        Data.CONTENT_URI,
        arrayOf(Data._ID, Data.RAW_CONTACT_ID, StructuredName.DISPLAY_NAME),
        "${Data.CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
        arrayOf(contactId.toString(), StructuredName.CONTENT_ITEM_TYPE),
        null,
    ) { cursor ->
        var match: ContactRowRef? = null
        cursor.forEachRow {
            val value = cursor.stringOrNull(cursor.getColumnIndexOrThrow(StructuredName.DISPLAY_NAME)).orEmpty()
            if (match == null && value.trim() == aggregateName.trim()) {
                val rawId = cursor.getLong(cursor.getColumnIndexOrThrow(Data.RAW_CONTACT_ID))
                match = ContactRowRef(
                    rawId,
                    cursor.getLong(cursor.getColumnIndexOrThrow(Data._ID)),
                    value,
                    raws[rawId]?.readOnly ?: true,
                )
            }
        }
        match
    }

    private suspend fun loadNoteValue(contactId: Long, raws: Map<Long, RawContactRow>): NoteValue? =
        withQuery(
            Data.CONTENT_URI,
            arrayOf(Data._ID, Data.RAW_CONTACT_ID, Note.NOTE),
            "${Data.CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
            arrayOf(contactId.toString(), Note.CONTENT_ITEM_TYPE),
            null,
        ) { cursor ->
            var found: NoteValue? = null
            cursor.forEachRow {
                val note = cursor.stringOrNull(cursor.getColumnIndexOrThrow(Note.NOTE))?.trim().orEmpty()
                if (found == null && note.isNotEmpty()) {
                    val rawId = cursor.getLong(cursor.getColumnIndexOrThrow(Data.RAW_CONTACT_ID))
                    found = NoteValue(
                        note,
                        ContactRowRef(
                            rawId,
                            cursor.getLong(cursor.getColumnIndexOrThrow(Data._ID)),
                            note,
                            raws[rawId]?.readOnly ?: true,
                        ),
                    )
                }
            }
            found
        }

    private suspend fun loadAddress(contactId: Long): String? = withQuery(
        StructuredPostal.CONTENT_URI,
        arrayOf(
            StructuredPostal.STREET, StructuredPostal.POBOX, StructuredPostal.NEIGHBORHOOD,
            StructuredPostal.CITY, StructuredPostal.REGION, StructuredPostal.POSTCODE, StructuredPostal.COUNTRY,
        ),
        "${StructuredPostal.CONTACT_ID} = ?",
        arrayOf(contactId.toString()),
        null,
    ) { cursor ->
        if (!cursor.moveToFirst()) return@withQuery null
        listOf(
            StructuredPostal.STREET, StructuredPostal.POBOX, StructuredPostal.NEIGHBORHOOD,
            StructuredPostal.CITY, StructuredPostal.REGION, StructuredPostal.POSTCODE, StructuredPostal.COUNTRY,
        ).mapNotNull { column ->
            cursor.stringOrNull(cursor.getColumnIndexOrThrow(column))?.trim()?.takeIf { it.isNotEmpty() }
        }.joinToString(", ").takeIf { it.isNotEmpty() }
    }

    private suspend fun loadGroups(contactId: Long): List<String> {
        val groupIds = mutableListOf<Long>()
        withQuery(
            Data.CONTENT_URI,
            arrayOf(GroupMembership.GROUP_ROW_ID),
            "${Data.CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
            arrayOf(contactId.toString(), GroupMembership.CONTENT_ITEM_TYPE),
            null,
        ) { cursor ->
            cursor.forEachRow {
                val id = cursor.longOrZero(cursor.getColumnIndexOrThrow(GroupMembership.GROUP_ROW_ID))
                if (id > 0) groupIds += id
            }
        }
        if (groupIds.isEmpty()) return emptyList()
        val titles = mutableListOf<String>()
        withQuery(
            Groups.CONTENT_URI,
            arrayOf(Groups.TITLE),
            "${Groups._ID} IN (${groupIds.joinToString(",") { "?" }})",
            groupIds.map(Long::toString).toTypedArray(),
            null,
        ) { cursor ->
            cursor.forEachRow { cursor.stringOrNull(0)?.takeIf { it.isNotBlank() }?.let(titles::add) }
        }
        return titles.distinct().sorted()
    }

    internal suspend fun rawContacts(contactId: Long): List<RawContactRow> {
        val withFlag = try {
            queryRawContacts(contactId, includeReadOnly = true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            null
        }
        return withFlag ?: queryRawContacts(contactId, includeReadOnly = false)
    }

    internal suspend fun queryRawContacts(contactId: Long, includeReadOnly: Boolean): List<RawContactRow> {
        val projection = buildList {
            add(RawContacts._ID)
            add(RawContacts.ACCOUNT_NAME)
            add(RawContacts.ACCOUNT_TYPE)
            add(RawContacts.STARRED)
            if (includeReadOnly) add(RawContacts.RAW_CONTACT_IS_READ_ONLY)
        }.toTypedArray()
        val rows = mutableListOf<RawContactRow>()
        withQuery(
            RawContacts.CONTENT_URI,
            projection,
            "${RawContacts.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            null,
        ) { cursor ->
            cursor.forEachRow {
                val accountName = cursor.stringOrNull(cursor.getColumnIndexOrThrow(RawContacts.ACCOUNT_NAME))
                val accountType = cursor.stringOrNull(cursor.getColumnIndexOrThrow(RawContacts.ACCOUNT_TYPE))
                val readOnlyIndex = cursor.getColumnIndex(RawContacts.RAW_CONTACT_IS_READ_ONLY)
                val readOnlyFlag = if (readOnlyIndex >= 0) cursor.intOrZero(readOnlyIndex) != 0 else null
                rows += RawContactRow(
                    id = cursor.getLong(cursor.getColumnIndexOrThrow(RawContacts._ID)),
                    accountLabel = accountName?.takeIf { it.isNotBlank() }
                        ?: accountType?.takeIf { it.isNotBlank() },
                    readOnly = rawContactIsReadOnly(readOnlyFlag, accountType),
                    starred = cursor.intOrZero(cursor.getColumnIndexOrThrow(RawContacts.STARRED)) == 1,
                )
            }
        }
        return rows
    }

    private suspend fun readStarred(id: Long): Boolean? = withQuery(
        ContactsContract.Contacts.CONTENT_URI,
        arrayOf(ContactsContract.Contacts.STARRED),
        "${ContactsContract.Contacts._ID} = ?",
        arrayOf(id.toString()),
        null,
    ) { cursor -> if (cursor.moveToFirst()) cursor.intOrZero(0) == 1 else null }

    private suspend fun contactIdForRaw(rawContactId: Long): Long? = withQuery(
        RawContacts.CONTENT_URI,
        arrayOf(RawContacts.CONTACT_ID),
        "${RawContacts._ID} = ?",
        arrayOf(rawContactId.toString()),
        null,
    ) { cursor -> if (cursor.moveToFirst()) cursor.longOrZero(0).takeIf { it > 0 } else null }

    private suspend fun dataValue(dataId: Long, rawId: Long, mimeType: String): String? = withQuery(
        Data.CONTENT_URI,
        arrayOf(Data.DATA1),
        "${Data._ID} = ? AND ${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
        arrayOf(dataId.toString(), rawId.toString(), mimeType),
        null,
    ) { cursor -> if (cursor.moveToFirst()) cursor.stringOrNull(0) else null }

    private suspend fun checkDataValue(dataId: Long, rawId: Long, mimeType: String, expected: String?) {
        val actual = dataValue(dataId, rawId, mimeType)?.trim()
        check(actual == expected?.ifEmpty { null }) { "Provider did not fulfill the requested write" }
    }

    private fun dataInsert(
        rawContactBackReference: Int,
        mimeType: String,
        values: ContentValues.() -> Unit,
    ): ContentProviderOperation = ContentProviderOperation.newInsert(Data.CONTENT_URI)
        .withValueBackReference(Data.RAW_CONTACT_ID, rawContactBackReference)
        .withValues(ContentValues().apply {
            put(Data.MIMETYPE, mimeType)
            values()
        })
        .build()

    private fun exactArgs(ref: ContactRowRef, rawId: Long, mimeType: String, original: String) =
        arrayOf(ref.dataId.toString(), rawId.toString(), mimeType, original)

    @OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)
    private suspend fun <T> withQuery(
        uri: android.net.Uri,
        projection: Array<String>,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
        read: suspend (Cursor) -> T,
    ): T {
        val signal = CancellationSignal()
        // Completion alone is too late: a blocking provider call may prevent
        // the coroutine from reaching the terminal state. Signal on cancelling.
        val completion = currentCoroutineContext()[Job]?.invokeOnCompletion(
            onCancelling = true,
            invokeImmediately = true,
        ) { signal.cancel() }
        try {
            val cursor = resolver.query(uri, projection, selection, selectionArgs, sortOrder, signal)
                ?: error("Contacts provider returned no cursor")
            return cursor.use { read(it) }
        } finally {
            completion?.dispose()
        }
    }

    private suspend fun Cursor.forEachRow(action: (Cursor) -> Unit) {
        while (moveToNext()) {
            currentCoroutineContext().ensureActive()
            action(this)
        }
        currentCoroutineContext().ensureActive()
    }

    private suspend fun <T> writeResult(block: suspend () -> T): Result<T> = withContext(io) {
        try {
            Result.success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            Result.failure(failure)
        }
    }

    internal data class RawContactRow(
        val id: Long,
        val accountLabel: String?,
        val readOnly: Boolean,
        val starred: Boolean = false,
    )

    private data class BaseContact(val id: Long, val lookupKey: String?, val displayName: String, val starred: Boolean, val photoUri: String?)
    private data class NoteValue(val value: String, val identity: ContactRowRef)
    private data class UpdatePlan(
        val operation: ContentProviderOperation,
        val dataId: Long?,
        val rawContactId: Long,
        val mimeType: String,
        val expectedValue: String?,
    )

    private companion object {
        val summaryProjection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.DISPLAY_NAME,
            ContactsContract.Contacts.STARRED,
            ContactsContract.Contacts.PHOTO_URI,
        )
        const val exactSelection = "${Data._ID} = ? AND ${Data.RAW_CONTACT_ID} = ? " +
            "AND ${Data.MIMETYPE} = ? AND ${Data.DATA1} = ?"
    }
}

/** Cursor helpers handle nullable provider values without treating an absent cursor as empty data. */
private fun Cursor.stringOrNull(index: Int): String? = if (index >= 0 && !isNull(index)) getString(index) else null
private fun Cursor.intOrZero(index: Int): Int = if (index >= 0 && !isNull(index)) getInt(index) else 0
private fun Cursor.longOrZero(index: Int): Long = if (index >= 0 && !isNull(index)) getLong(index) else 0L

/** New local contacts retain the typed name. Existing names update DISPLAY_NAME only. */
internal fun structuredNameValues(displayName: String): ContentValues = ContentValues().apply {
    put(StructuredName.DISPLAY_NAME, displayName)
    put(StructuredName.GIVEN_NAME, displayName)
}

/** Conservative account fallback for providers which reject the optional read-only column. */
internal fun rawContactIsReadOnly(readOnlyFlag: Boolean?, accountType: String?): Boolean =
    readOnlyFlag ?: !accountType.isNullOrBlank()
