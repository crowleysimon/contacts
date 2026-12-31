package com.crowleysimon.contacts.testing.fixtures

import android.provider.ContactsContract
import com.crowleysimon.contacts.data.EmailAddress
import com.crowleysimon.contacts.data.PhoneNumber
import com.crowleysimon.contacts.ui.contact

/** Named, fresh contact fixtures for the recurring address-book scenarios. */
object ContactFixtures {
    fun alice(
        email: String = "",
        note: String = "",
        readOnly: Boolean = false,
    ) = contact(
        id = 1,
        name = "Alice Smith",
        phone = "0400 111 222",
        email = email,
        note = note,
        readOnly = readOnly,
    )

    fun bob() = contact(id = 2, name = "Bob Jones", phone = "0400 333 444")

    fun zoe(id: Long = 2) = contact(id = id, name = "Zoe Parker", phone = "0499 888 777")

    fun alan() = contact(id = 2, name = "Alan Turing", phone = "0400 333 444")

    fun zaraStarred() = contact(id = 2, name = "Zara Star", phone = "0400 777 888", starred = true)

    fun zaraParker() = contact(id = 2, name = "Zara Parker", phone = "0400 555 666")

    fun noPhonePerson() = contact(id = 3, name = "No Phone Person", phone = "")

    fun readOnlyContact() = contact(
        id = 2,
        name = "Read Only Contact",
        phone = "0400 999 000",
        readOnly = true,
    )

    fun noDetailsContact() = contact(
        id = 3,
        name = "No Details Contact",
        phone = "",
        email = "",
        note = "",
    ).copy(accountLabels = emptyList())

    fun aliceWithDetails() = alice(
        email = "alice@example.com",
        note = "Call after lunch",
    ).copy(
        phones = listOf(
            PhoneNumber("0400 111 222", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null, true),
            PhoneNumber("02 9000 1234", ContactsContract.CommonDataKinds.Phone.TYPE_WORK, null, false),
        ),
        emails = listOf(
            EmailAddress("alice@example.com", ContactsContract.CommonDataKinds.Email.TYPE_HOME, null, true),
        ),
        address = "42 Wallaby Way, Sydney",
        groups = listOf("Family"),
        accountLabels = listOf("Google"),
    )

    fun multiAccount() = contact(
        id = 3,
        name = "Multi Account",
        phone = "0420 861 557",
        email = "same@example.com",
        note = "Synced from Google and WhatsApp",
    ).copy(
        phones = listOf(
            PhoneNumber("0420 861 557", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null, true),
            PhoneNumber("0420 861 557", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null, false),
        ),
        emails = listOf(
            EmailAddress("same@example.com", ContactsContract.CommonDataKinds.Email.TYPE_HOME, null, true),
            EmailAddress("same@example.com", ContactsContract.CommonDataKinds.Email.TYPE_WORK, null, false),
        ),
        groups = listOf("Family", "Work"),
        accountLabels = listOf("Google", "WhatsApp"),
    )
}
