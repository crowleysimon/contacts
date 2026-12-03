package com.crowleysimon.contacts.ui.screens.detail

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.contacts.ui.ContactUiState
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DetailScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val navigator = Navigator()
    private val controller = AppController(navigator)

    private fun setScreen(readOnly: Boolean = false) {
        val contact = contact(
            id = 5,
            name = "Alice Smith",
            phone = "0400 111 222",
            email = "alice@example.com",
            note = "Call after lunch",
            readOnly = readOnly,
        )
        composeRule.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Loaded(contact),
                    callbacks = DetailCallbacks(
                        onActions = { navigator.push(Screen.Actions(it)) },
                        onBack = { navigator.pop() },
                    ),
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `detail shows the phone, email and note`() {
        setScreen()

        composeRule.onNodeWithText("Alice Smith").assertIsDisplayed()
        composeRule.onNodeWithText("0400 111 222").assertIsDisplayed()
        composeRule.onNodeWithText("alice@example.com").assertIsDisplayed()
        composeRule.onNodeWithText("Call after lunch").assertIsDisplayed()
        composeRule.onNodeWithText("Mobile").assertIsDisplayed()
    }

    @Test
    fun `star opens the actions screen`() {
        setScreen()

        composeRule.runOnIdle { controller.handleKey(HardwareKey.Star) }

        assertEquals(Screen.Actions(5), navigator.current)
    }

    @Test
    fun `read-only contacts say so and still show the data`() {
        setScreen(readOnly = true)

        composeRule.onNodeWithText("Read-only account", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("0400 111 222").assertIsDisplayed()
    }

    @Test
    fun `missing contact shows the honest empty state`() {
        composeRule.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Missing,
                    callbacks = DetailCallbacks(onActions = {}, onBack = {}),
                )
            }
        }

        composeRule.onNodeWithText("Contact not found").assertIsDisplayed()
    }
}
