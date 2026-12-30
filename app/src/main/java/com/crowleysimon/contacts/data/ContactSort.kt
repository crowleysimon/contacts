package com.crowleysimon.contacts.data

import java.text.Normalizer
import java.util.Locale

/**
 * Pure contact ordering: [sorted] puts favourites first (legacy default);
 * [sortedAlphabetical] orders purely by display name (used by the `All` tab
 * and `Favourites` tab).
 */
object ContactSort {
    private val accents = Regex("\\p{M}+")

    fun sortKey(name: String): String =
        Normalizer.normalize(name.trim(), Normalizer.Form.NFD)
            .replace(accents, "")
            .lowercase(Locale.ROOT)

    fun compareAlphabetical(a: ContactSummary, b: ContactSummary): Int {
        val aKey = sortKey(a.displayName)
        val bKey = sortKey(b.displayName)
        val aBlank = aKey.isEmpty()
        val bBlank = bKey.isEmpty()
        if (aBlank != bBlank) return if (aBlank) 1 else -1
        val byKey = aKey.compareTo(bKey)
        if (byKey != 0) return byKey
        return a.displayName.compareTo(b.displayName, ignoreCase = true)
    }

    fun compare(a: ContactSummary, b: ContactSummary): Int {
        if (a.starred != b.starred) return if (a.starred) -1 else 1
        return compareAlphabetical(a, b)
    }

    fun sorted(contacts: List<ContactSummary>): List<ContactSummary> =
        contacts.sortedWith(::compare)

    fun sortedAlphabetical(contacts: List<ContactSummary>): List<ContactSummary> =
        contacts.sortedWith(::compareAlphabetical)

    /** Up to two letters/digits for the fallback avatar. */
    fun initials(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return "?"
        val letters = words.mapNotNull { word -> word.firstOrNull { it.isLetterOrDigit() } }
        if (letters.isEmpty()) {
            // No letters/digits at all (e.g. emoji or punctuation-only names):
            // fall back to the raw leading character.
            return words.first().take(1).uppercase(Locale.getDefault())
        }
        return letters.take(2).joinToString("").uppercase(Locale.getDefault())
    }
}
