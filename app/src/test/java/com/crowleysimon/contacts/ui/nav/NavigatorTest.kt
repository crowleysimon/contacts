package com.crowleysimon.contacts.ui.nav

import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NavigatorTest {
    @Test
    fun `push pop and popToRoot`() {
        val navigator = Navigator()
        assertTrue(navigator.current == Screen.Home)
        assertFalse(navigator.canGoBack)

        navigator.push(Screen.Detail(4))
        navigator.push(Screen.Edit(4))
        assertTrue(navigator.canGoBack)

        assertTrue(navigator.pop())
        assertEquals(Screen.Detail(4), navigator.current)
        navigator.popToRoot()
        assertEquals(Screen.Home, navigator.current)
        assertFalse(navigator.canGoBack)
    }

    @Test
    fun `state survives a save and restore`() {
        val navigator = Navigator()
        navigator.push(Screen.Search)
        navigator.push(Screen.Edit(null))
        navigator.push(Screen.Actions(9))

        val bundle = Bundle()
        navigator.saveState(bundle)

        val restored = Navigator()
        restored.restoreState(bundle)

        assertEquals(Screen.Actions(9), restored.current)
        restored.pop()
        assertEquals(Screen.Edit(null), restored.current)
        restored.pop()
        assertEquals(Screen.Search, restored.current)
    }

    @Test
    fun `lookup identity survives restore and resolved aggregate IDs reconcile`() {
        val navigator = Navigator()
        navigator.push(Screen.Detail(9, "stable"))
        navigator.push(Screen.Edit(9, "stable"))
        val bundle = Bundle()
        navigator.saveState(bundle)
        val restored = Navigator()
        restored.restoreState(bundle)

        assertEquals(Screen.Edit(9, "stable"), restored.current)
        restored.updateCurrentContactId(10)
        assertEquals(Screen.Edit(10, "stable"), restored.current)
        restored.updateCurrentContactId(9)
        restored.reconcileContact(9, "stable", 10, "new-stable")
        assertEquals(Screen.Edit(10, "new-stable"), restored.current)
        restored.pop()
        assertEquals(Screen.Detail(10, "new-stable"), restored.current)
    }

    @Test
    fun `a restored stack must still start at Home`() {
        val navigator = Navigator()
        val bundle = Bundle()
        navigator.saveState(bundle)

        val bundleWithoutHome = Bundle()
        val entries = bundle.getParcelableArrayList("contacts.nav.entries", Bundle::class.java)!!
        bundleWithoutHome.putParcelableArrayList(
            "contacts.nav.entries",
            ArrayList(entries.drop(1)),
        )

        val restored = Navigator()
        restored.restoreState(bundleWithoutHome)
        assertEquals(Screen.Home, restored.current)
    }
}
