package com.crowleysimon.contacts.ui.screens.search

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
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
    val composeRule = createComposeRule()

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
        composeRule.setContent {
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

        composeRule.onNodeWithText("Alice", substring = true).performClick()

        composeRule.waitForIdle()
        assertEquals(11L, opened)
    }

    @Test
    fun `hardware digits append at the end and the erase hint removes the last digit`() {
        val controller = AppController(Navigator())
        var query by mutableStateOf("")

        composeRule.setContent {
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
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("search-field").performTextInput("0422")
        composeRule.runOnIdle { controller.handleDigit('3') }
        composeRule.onNodeWithTag("search-field").performTextInput("7")

        assertEquals("042237", query)

        composeRule.onNodeWithTag("hint-Back").performClick()
        composeRule.waitForIdle()

        assertEquals("04223", query)
    }

    @Test
    fun digitHandlerIsReleasedWhenFocusMovesToResults() {
        val controller = AppController(Navigator())
        composeRule.setContent {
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
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertTrue(controller.hasDigitHandler()) }

        composeRule.onNodeWithTag("search-field").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-results").assertIsFocused()
        composeRule.runOnIdle { assertFalse(controller.hasDigitHandler()) }
    }

    @Test
    fun numberedShortcutOpensResultWhileResultsOwnFocus() {
        var opened: Long? = null
        val controller = AppController(Navigator())
        composeRule.setContent {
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
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-field").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-results").assertIsFocused()

        composeRule.onNodeWithTag("search-results").performKeyInput { pressKey(Key.Two) }
        composeRule.waitForIdle()

        assertEquals(12L, opened)
    }

    @Test
    fun `hardware Back erases the last search character`() {
        var query by mutableStateOf("")

        composeRule.setContent {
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
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("search-field").performTextInput("dave")
        composeRule.onNodeWithTag("search-field").requestFocus()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("search-field").performKeyInput { pressKey(Key.Back) }
        composeRule.waitForIdle()

        assertEquals("dav", query)
    }

    @Test
    fun `an empty result set says so`() {
        composeRule.setContent {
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

        composeRule.onNodeWithText("No contacts match").assertExists()
    }

    @Test
    fun `revisiting search with a query restores results focus instead of reopening the field`() {
        var showSearch by mutableStateOf(true)
        composeRule.setContent {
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

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-field").assertIsFocused()

        composeRule.onNodeWithTag("search-field").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-field").assertIsNotFocused()

        composeRule.runOnIdle { showSearch = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("detail-placeholder").assertExists()

        composeRule.runOnIdle { showSearch = true }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("search-field").assertIsNotFocused()
        composeRule.onNodeWithText("Field").assertExists()
    }


    @Test
    fun emptyResultSetDoesNotAdvertiseOkOrStarHints() {
        val controller = AppController(Navigator())
        var opened = 0L
        var actions = 0L
        composeRule.setContent {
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
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("search-field").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("search-results").assertIsFocused()
        composeRule.onNodeWithTag("hint-OK").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-*").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-Back").assertExists()

        assertFalse(composeRule.runOnIdle { controller.handleKey(HardwareKey.Call) })
        assertFalse(composeRule.runOnIdle { controller.handleKey(HardwareKey.Star) })
        assertEquals(0L, opened)
        assertEquals(0L, actions)
    }
}
