package com.crowleysimon.contacts.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ContactSortTest {
    private fun summary(id: Long, name: String, starred: Boolean = false) = ContactSummary(
        id = id,
        lookupKey = null,
        displayName = name,
        primaryPhone = null,
        photoUri = null,
        starred = starred,
    )

    @Test
    fun `favourites come first even when their name sorts later`() {
        val sorted = ContactSort.sorted(
            listOf(
                summary(1, "Aaron"),
                summary(2, "Zoe", starred = true),
                summary(3, "Bob"),
            ),
        )
        assertEquals(listOf(2L, 1L, 3L), sorted.map { it.id })
    }

    @Test
    fun `case and accents are ignored`() {
        val sorted = ContactSort.sorted(
            listOf(summary(1, "Émile"), summary(2, "anna"), summary(3, "Bob")),
        )
        assertEquals(listOf(2L, 3L, 1L), sorted.map { it.id })
    }

    @Test
    fun `unnamed contacts sort last`() {
        val sorted = ContactSort.sorted(
            listOf(summary(1, ""), summary(2, "Alice"), summary(3, "Bob")),
        )
        assertEquals(listOf(2L, 3L, 1L), sorted.map { it.id })
    }

    @Test
    fun `initials use the first and last word`() {
        assertEquals("AB", ContactSort.initials("Alice Bob"))
        assertEquals("A", ContactSort.initials("Alice"))
        assertEquals("?", ContactSort.initials("   "))
        assertEquals("J", ContactSort.initials("  José "))
    }
}
