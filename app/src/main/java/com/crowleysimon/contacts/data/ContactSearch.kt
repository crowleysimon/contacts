package com.crowleysimon.contacts.data

/**
 * T9 matching shared by the search screen and its tests.
 *
 * A query that contains digits is matched against the T9 digits of the display
 * name and against the digits of every phone number. A query with only letters
 * is a plain case-insensitive substring match on the name. Punctuation in a
 * typed number (spaces, dashes, brackets) is ignored.
 */
object ContactSearch {
    private val letterToDigit: Map<Char, Char> = buildMap {
        fun putAll(letters: String, digit: Char) = letters.forEach { put(it, digit) }
        putAll("abc", '2')
        putAll("def", '3')
        putAll("ghi", '4')
        putAll("jkl", '5')
        putAll("mno", '6')
        putAll("pqrs", '7')
        putAll("tuv", '8')
        putAll("wxyz", '9')
    }

    /** Digits that the given text would produce on a T9 keypad. */
    fun t9Digits(text: String): String = buildString {
        for (char in text.lowercase()) {
            when {
                char.isDigit() -> append(char)
                letterToDigit.containsKey(char) -> append(letterToDigit.getValue(char))
            }
        }
    }

    /** Phone numbers compared without punctuation. */
    fun phoneDigits(number: String): String = number.filter(Char::isDigit)

    fun matches(query: String, displayName: String, phones: List<String>): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return true

        val digitQuery = trimmed.filter(Char::isDigit)
        val letterQuery = trimmed.filter(Char::isLetter)

        val nameLetters = displayName.filter(Char::isLetter)

        if (letterQuery.isEmpty() && digitQuery.isNotEmpty()) {
            if (t9Digits(displayName).contains(digitQuery)) return true
            return phones.any { phoneDigits(it).contains(digitQuery) }
        }

        if (digitQuery.isEmpty()) {
            return nameLetters.contains(letterQuery, ignoreCase = true)
        }

        // Mixed query: both the letters and the digits must agree.
        val nameMatches = nameLetters.contains(letterQuery, ignoreCase = true)
        val numberMatches = phones.any { phoneDigits(it).contains(digitQuery) }
        return nameMatches &&
            (t9Digits(displayName).contains(digitQuery) || numberMatches)
    }
}
