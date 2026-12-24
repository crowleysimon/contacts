package com.crowleysimon.contacts.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactSearchTest {
    @Test
    fun `blank query matches everything`() {
        assertTrue(ContactSearch.matches("", "Alice", emptyList()))
        assertTrue(ContactSearch.matches("   ", "Alice", emptyList()))
    }

    @Test
    fun `letters map to t9 digits`() {
        assertEquals("2", ContactSearch.t9Digits("a"))
        assertEquals("7", ContactSearch.t9Digits("p"))
        assertEquals("9", ContactSearch.t9Digits("z"))
        assertEquals("436743", ContactSearch.t9Digits("george"))
        assertEquals("44", ContactSearch.t9Digits("g4"))
    }

    @Test
    fun `digit query matches a name`() {
        assertTrue(ContactSearch.matches("4", "George", emptyList()))
        assertTrue(ContactSearch.matches("4367", "George", emptyList()))
        assertFalse(ContactSearch.matches("999999", "George", emptyList()))
    }

    @Test
    fun `digit query matches a phone number and ignores punctuation`() {
        assertTrue(ContactSearch.matches("0400", "Bob", listOf("0400 123 456")))
        assertTrue(ContactSearch.matches("123456", "Bob", listOf("0400 123 456")))
        assertTrue(ContactSearch.matches("(04) 001-234", "Bob", listOf("0400 1234")))
    }

    @Test
    fun `letter query matches the name case-insensitively`() {
        assertTrue(ContactSearch.matches("geo", "George", emptyList()))
        assertTrue(ContactSearch.matches("GEO", "George", emptyList()))
        assertFalse(ContactSearch.matches("george", "Geoff", emptyList()))
    }

    @Test
    fun multiWordNameMatchesAcrossSpaces() {
        assertTrue(ContactSearch.matches("Carol Danvers", "Carol Danvers", emptyList()))
        assertTrue(ContactSearch.matches("CarolDanvers", "Carol Danvers", emptyList()))
        assertFalse(ContactSearch.matches("Carol Grohl", "Carol Danvers", emptyList()))
    }

    @Test
    fun `mixed query needs both the letters and digits to agree`() {
        assertTrue(ContactSearch.matches("ge4", "George", emptyList()))
        assertFalse(ContactSearch.matches("al4", "George", emptyList()))
    }
}
