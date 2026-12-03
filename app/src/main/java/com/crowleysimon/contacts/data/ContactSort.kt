package com.crowleysimon.contacts.data

import java.text.Normalizer
import java.util.Locale

/**
 * Pure contact ordering: favourites first, then a case/accent-insensitive
 * display name, with unnamed contacts last and the raw name as the tie-break.
 */
object ContactSort {
    private val accents = Regex("\\p{M}+")

    fun sortKey(name: String): String =
        Normalizer.normalize(name.trim(), Normalizer.Form.NFD)
            .replace(accents, "")
            .lowercase(Locale.ROOT)

    fun compare(a: ContactSummary, b: ContactSummary): Int {
        if (a.starred != b.starred) return if (a.starred) -1 else 1
        val aKey = sortKey(a.displayName)
        val bKey = sortKey(b.displayName)
        val aBlank = aKey.isEmpty()
        val bBlank = bKey.isEmpty()
        if (aBlank != bBlank) return if (aBlank) 1 else -1
        val byKey = aKey.compareTo(bKey)
        if (byKey != 0) return byKey
        return a.displayName.compareTo(b.displayName, ignoreCase = true)
    }

    fun sorted(contacts: List<ContactSummary>): List<ContactSummary> =
        contacts.sortedWith(::compare)

    /** Up to two letters/digits for the fallback avatar. */
    fun initials(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return "?"
        if (words.size == 1) {
            return words[0].take(1).uppercase(Locale.getDefault())
        }
        return buildString {
            append(words.first().take(1))
            append(words.last().take(1))
        }.uppercase(Locale.getDefault())
    }
}
