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

/** One phone number belonging to an aggregate contact. */
data class PhoneNumber(
    val number: String,
    val type: Int,
    val label: String?,
    val isPrimary: Boolean,
)

/** One email address belonging to an aggregate contact. */
data class EmailAddress(
    val address: String,
    val type: Int,
    val label: String?,
    val isPrimary: Boolean,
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
) {
    val primaryPhone: PhoneNumber?
        get() = phones.firstOrNull { it.isPrimary } ?: phones.firstOrNull()
}

/** The editable subset of a contact: v1 edits one phone and one email. */
data class ContactDraft(
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val note: String = "",
) {
    fun normalized(): ContactDraft = copy(
        name = name.trim(),
        phone = phone.trim(),
        email = email.trim(),
        note = note.trim(),
    )

    fun isSavable(): Boolean {
        val clean = normalized()
        return clean.name.isNotEmpty() || clean.phone.isNotEmpty()
    }
}
