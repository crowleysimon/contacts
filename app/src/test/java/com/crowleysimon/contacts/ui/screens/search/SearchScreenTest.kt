package com.crowleysimon.contacts.ui.screens.search

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import com.crowleysimon.contacts.testing.robots.ScreenTestHarness
import com.crowleysimon.contacts.testing.robots.Hint
import com.crowleysimon.contacts.testing.robots.SearchRobot
import com.crowleysimon.contacts.data.ContactSummary
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SearchScreenTest {
    @get:Rule
    val robot = ScreenTestHarness()

    private val search = SearchRobot(robot)

    private fun summary(id: Long, name: String) = ContactSummary(
        id = id,
        lookupKey = null,
        displayName = name,
        primaryPhone = "0400 111 222",
        photoUri = null,
        starred = false,
    )

    @Test
    fun `results open the contact`() {
        var opened: Long? = null
        search.setContent {
            ContactsTheme {
                SearchScreen(
                    query = "al",
                    results = listOf(summary(11, "Alice")),
                    callbacks = SearchCallbacks(
                        onQueryChange = {},
                        onOpen = { opened = it },
                        onActions = {},
                        onClose = {},
                    ),
                )
            }
        }

        search.clickText("Alice", substring = true)

        search.waitForIdle()
        assertEquals(11L, opened)
    }

    @Test
    fun `hardware digits append at the end and the erase hint removes the last digit`() {
        val controller = AppController(Navigator())
        var query by mutableStateOf("")

        search.setContent {
            ContactsTheme {
                SearchScreen(
                    query = query,
                    results = emptyList(),
                    callbacks = SearchCallbacks(
                        onQueryChange = { query = it },
                        onOpen = {},
                        onActions = {},
                        onClose = {},
                        onAppend = { query += it },
                    ),
                    controller = controller,
                )
            }
        }
        search.waitForIdle()

        search.enterTextInTag("search-field", "0422")
        search.runOnIdle { controller.handleDigit('3') }
        search.enterTextInTag("search-field", "7")

        assertEquals("042237", query)

        search.hints.click(Hint.BACK)
        search.waitForIdle()

        assertEquals("04223", query)
    }

    @Test
    fun digitHandlerIsReleasedWhenFocusMovesToResults() {
        val controller = AppController(Navigator())
        search.setContent {
            ContactsTheme {
                SearchScreen(
                    query = "da",
                    results = listOf(summary(11, "Dave Grohl"), summary(12, "Dan Aykroyd")),
                    callbacks = SearchCallbacks(
                        onQueryChange = {},
                        onOpen = {},
                        onActions = {},
                        onClose = {},
                    ),
                    controller = controller,
                )
            }
        }
        search.waitForIdle()
        search.runOnIdle { assertTrue(controller.hasDigitHandler()) }

        search.pressKeyOnTag("search-field", Key.DirectionDown)
        search.waitForIdle()
        search.assertTagFocused("search-results")
        search.runOnIdle { assertFalse(controller.hasDigitHandler()) }
    }

    @Test
    fun numberedShortcutOpensResultWhileResultsOwnFocus() {
        var opened: Long? = null
        val controller = AppController(Navigator())
        search.setContent {
            ContactsTheme {
                SearchScreen(
                    query = "da",
                    results = listOf(summary(11, "Dave Grohl"), summary(12, "Dan Aykroyd")),
                    callbacks = SearchCallbacks(
                        onQueryChange = {},
                        onOpen = { opened = it },
                        onActions = {},
                        onClose = {},
                    ),
                    controller = controller,
                )
            }
        }
        search.waitForIdle()
        search.pressKeyOnTag("search-field", Key.DirectionDown)
        search.waitForIdle()
        search.assertTagFocused("search-results")

        search.pressKeyOnTag("search-results", Key.Two)
        search.waitForIdle()

        assertEquals(12L, opened)
    }

    @Test
    fun `hardware Back erases the last search character`() {
        var query by mutableStateOf("")

        search.setContent {
            ContactsTheme {
                SearchScreen(
                    query = query,
                    results = emptyList(),
                    callbacks = SearchCallbacks(
                        onQueryChange = { query = it },
                        onOpen = {},
                        onActions = {},
                        onClose = {},
                    ),
                )
            }
        }
        search.waitForIdle()

        search.enterTextInTag("search-field", "dave")
        search.focusTag("search-field")
        search.waitForIdle()

        search.pressKeyOnTag("search-field", Key.Back)
        search.waitForIdle()

        assertEquals("dav", query)
    }

    @Test
    fun `an empty result set says so`() {
        search.setContent {
            ContactsTheme {
                SearchScreen(
                    query = "zz",
                    results = emptyList(),
                    callbacks = SearchCallbacks(
                        onQueryChange = {},
                        onOpen = {},
                        onActions = {},
                        onClose = {},
                    ),
                )
            }
        }

        search.assertTextExists("No contacts match")
    }

    @Test
    fun `revisiting search with a query restores results focus instead of reopening the field`() {
        var showSearch by mutableStateOf(true)
        search.setContent {
            ContactsTheme {
                val holder = rememberSaveableStateHolder()
                if (showSearch) {
                    holder.SaveableStateProvider("search") {
                        SearchScreen(
                            query = "al",
                            results = listOf(summary(11, "Alice"), summary(12, "Alan")),
                            callbacks = SearchCallbacks(
                                onQueryChange = {},
                                onOpen = {},
                                onActions = {},
                                onClose = {},
                            ),
                        )
                    }
                } else {
                    holder.SaveableStateProvider("detail") {
                        Box(modifier = Modifier.testTag("detail-placeholder"))
                    }
                }
            }
        }

        search.waitForIdle()
        search.assertTagFocused("search-field")

        search.pressKeyOnTag("search-field", Key.DirectionDown)
        search.waitForIdle()
        search.assertTagNotFocused("search-field")

        search.runOnIdle { showSearch = false }
        search.waitForIdle()
        search.assertTagExists("detail-placeholder")

        search.runOnIdle { showSearch = true }
        search.waitForIdle()

        search.assertTagNotFocused("search-field")
        search.assertTextExists("Field")
    }


    @Test
    fun emptyResultSetDoesNotAdvertiseOkOrStarHints() {
        val controller = AppController(Navigator())
        var opened = 0L
        var actions = 0L
        search.setContent {
            ContactsTheme {
                SearchScreen(
                    query = "",
                    results = emptyList(),
                    callbacks = SearchCallbacks(
                        onQueryChange = {},
                        onOpen = { opened = it },
                        onActions = { actions = it },
                        onClose = {},
                    ),
                    controller = controller,
                )
            }
        }
        search.waitForIdle()

        search.pressKeyOnTag("search-field", Key.DirectionDown)
        search.waitForIdle()

        search.assertTagFocused("search-results")
        search.hints.assertAbsent(Hint.OK, Hint.STAR)
        search.hints.assertVisible(Hint.BACK)

        assertFalse(search.runOnIdle { controller.handleKey(HardwareKey.Call) })
        assertFalse(search.runOnIdle { controller.handleKey(HardwareKey.Star) })
        assertEquals(0L, opened)
        assertEquals(0L, actions)
    }
}
