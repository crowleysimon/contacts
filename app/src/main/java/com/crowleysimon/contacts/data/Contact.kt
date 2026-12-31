package com.crowleysimon.contacts.data

/** A row in the contact list. */
data class ContactSummary(
    val id: Long,
    val lookupKey: String?,
    val displayName: String,
    val primaryPhone: String?,
    val photoUri: String?,
    val starred: Boolean,
    /** Every number on the contact, digits searchable; [primaryPhone] is the display one. */
    val phones: List<String> = emptyList(),
)

/** Exact provider identity of a value displayed by the aggregate contact. */
data class ContactRowRef(
    val rawContactId: Long,
    val dataId: Long,
    val value: String,
    val readOnly: Boolean,
)

data class ContactRawAccount(
    val id: Long,
    val label: String?,
    val readOnly: Boolean,
)

/** Provider identities captured when an edit session is populated. */
data class ContactEditSource(
    val contactId: Long,
    val lookupKey: String?,
    val targetRawContactId: Long?,
    val name: ContactRowRef? = null,
    val phone: ContactRowRef? = null,
    val email: ContactRowRef? = null,
    val note: ContactRowRef? = null,
)

/** One phone number belonging to an aggregate contact. */
data class PhoneNumber(
    val number: String,
    val type: Int,
    val label: String?,
    val isPrimary: Boolean,
    val identity: ContactRowRef? = null,
)

/** One email address belonging to an aggregate contact. */
data class EmailAddress(
    val address: String,
    val type: Int,
    val label: String?,
    val isPrimary: Boolean,
    val identity: ContactRowRef? = null,
)

/** Everything the detail screen needs. */
data class Contact(
    val id: Long,
    val lookupKey: String?,
    val displayName: String,
    val phones: List<PhoneNumber>,
    val emails: List<EmailAddress>,
    val address: String?,
    val note: String?,
    val photoUri: String?,
    val starred: Boolean,
    val groups: List<String>,
    val accountLabels: List<String>,
    val readOnly: Boolean,
    val rawContactId: Long?,
    val rawAccounts: List<ContactRawAccount> = emptyList(),
    val noteIdentity: ContactRowRef? = null,
    val editSource: ContactEditSource? = null,
) {
    val primaryPhone: PhoneNumber?
        get() = phones.firstOrNull { it.isPrimary } ?: phones.firstOrNull()
}

data class ContactDraftValues(
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val note: String = "",
) {
    fun normalized(): ContactDraftValues = copy(
        name = name.trim(),
        phone = phone.trim(),
        email = email.trim(),
        note = note.trim(),
    )
}

/** The editable subset of a contact: v1 edits one phone and one email. */
data class ContactDraft(
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val note: String = "",
    val operationId: String? = null,
    val source: ContactEditSource? = null,
    val original: ContactDraftValues? = null,
) {
    fun normalized(): ContactDraft = copy(
        name = name.trim(),
        phone = phone.trim(),
        email = email.trim(),
        note = note.trim(),
        original = original?.normalized(),
    )

    fun isSavable(): Boolean {
        val clean = normalized()
        return clean.name.isNotEmpty() || clean.phone.isNotEmpty()
    }

    /** Read-only values are never redirected to another writable raw contact. */
    fun editsReadOnlyValue(): Boolean {
        val clean = normalized()
        val baseline = clean.original ?: ContactDraftValues()
        return (clean.name != baseline.name && clean.source?.name?.readOnly == true) ||
            (clean.phone != baseline.phone && clean.source?.phone?.readOnly == true) ||
            (clean.email != baseline.email && clean.source?.email?.readOnly == true) ||
            (clean.note != baseline.note && clean.source?.note?.readOnly == true)
    }
}
