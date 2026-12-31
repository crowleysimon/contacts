package com.crowleysimon.contacts.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ContactSavedStateTest {
    @Test
    fun `draft and contact snapshots retain all provider identities and pending operation`() {
        val phone = ContactRowRef(7L, 99L, "555 0100", readOnly = false)
        val name = ContactRowRef(7L, 90L, "Alice Smith", readOnly = false)
        val source = ContactEditSource(3L, "lookup", 7L, name = name, phone = phone)
        val draft = ContactDraft(
            name = "Alice Smith", phone = "555 0101", operationId = "pending-op",
            source = source, original = ContactDraftValues("Alice Smith", "555 0100"),
        )
        val contact = Contact(
            id = 3L, lookupKey = "lookup", displayName = "Alice Smith",
            phones = listOf(PhoneNumber("555 0100", 2, null, true, phone)), emails = emptyList(),
            address = null, note = "A note", photoUri = null, starred = true,
            groups = listOf("Family"), accountLabels = listOf("On this device"),
            readOnly = false, rawContactId = 7L,
            rawAccounts = listOf(ContactRawAccount(7L, null, false)),
            noteIdentity = ContactRowRef(7L, 101L, "A note", false), editSource = source,
        )

        assertEquals(draft, draft.toSavedJson().fromSavedJson<ContactDraft>())
        assertEquals(contact, contact.toSavedJson().fromSavedJson<Contact>())
        assertNull("{invalid json".fromSavedJson<Contact>())
        assertNull(null.fromSavedJson<ContactDraft>())
    }
}
