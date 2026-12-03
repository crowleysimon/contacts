package com.crowleysimon.contacts.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactDraftTest {
    @Test
    fun `normalize trims every field`() {
        assertEquals(
            ContactDraft("Alice", "0400", "a@b.c", "note"),
            ContactDraft("  Alice ", " 0400 ", " a@b.c ", " note ").normalized(),
        )
    }

    @Test
    fun `a name or a phone is enough`() {
        assertTrue(ContactDraft(name = "Alice").isSavable())
        assertTrue(ContactDraft(phone = "0400").isSavable())
        assertFalse(ContactDraft(name = "  ").isSavable())
        assertFalse(ContactDraft(email = "a@b.c").isSavable())
    }

    @Test
    fun `phone labels cover the common types`() {
        assertEquals(PhoneKind.MOBILE, PhoneLabels.kind(android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE))
        assertEquals(PhoneKind.HOME, PhoneLabels.kind(android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_HOME))
        assertEquals(PhoneKind.WORK, PhoneLabels.kind(android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_WORK))
        assertEquals(
            PhoneKind.FAX,
            PhoneLabels.kind(android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_FAX_WORK),
        )
        assertEquals(PhoneKind.OTHER, PhoneLabels.kind(123_456))
    }
}
