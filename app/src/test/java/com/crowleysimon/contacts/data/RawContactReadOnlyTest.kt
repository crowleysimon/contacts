package com.crowleysimon.contacts.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RawContactReadOnlyTest {

    @Test
    fun `account-backed raw contact is read-only when provider flag is unavailable`() {
        // Fallback: no column -> infer from account type conservatively.
        assertTrue(rawContactIsReadOnly(readOnlyFlag = null, accountType = "com.google"))
        assertFalse(rawContactIsReadOnly(readOnlyFlag = null, accountType = null))
        assertFalse(rawContactIsReadOnly(readOnlyFlag = null, accountType = ""))
        assertFalse(rawContactIsReadOnly(readOnlyFlag = null, accountType = "   "))

        // Provider flag wins when present.
        assertTrue(rawContactIsReadOnly(readOnlyFlag = true, accountType = "com.google"))
        assertFalse(rawContactIsReadOnly(readOnlyFlag = false, accountType = "com.google"))
        assertFalse(rawContactIsReadOnly(readOnlyFlag = false, accountType = null))
    }
}
