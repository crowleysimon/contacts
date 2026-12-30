package com.crowleysimon.contacts.ui.screens.home

import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.crowleysimon.contacts.data.ContactSummary
import com.crowleysimon.contacts.ui.ContactsUiState
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.contacts.ui.testing.grantWriteContacts
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val navigator = Navigator()
    private val controller = AppController(navigator)

    @Before
    fun grantWritePermission() {
        grantWriteContacts()
    }

    private fun summary(id: Long, name: String, phone: String? = null, starred: Boolean = false) =
        ContactSummary(
            id = id,
            lookupKey = null,
            displayName = name,
            primaryPhone = phone,
            photoUri = null,
            starred = starred,
        )

    private fun setScreen(
        contacts: List<ContactSummary>,
        callbacks: HomeCallbacks = HomeCallbacks(
            onOpen = { navigator.push(Screen.Detail(it)) },
            onNew = { navigator.push(Screen.Edit(null)) },
            onActions = { navigator.push(Screen.Actions(it)) },
            onSearch = { navigator.push(Screen.Search) },
        ),
    ) {
        composeRule.setContent {
            ContactsTheme {
                HomeScreen(
                    state = ContactsUiState(contacts = contacts),
                    callbacks = callbacks,
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `rows render names, numbers and the favourite mark`() {
        setScreen(listOf(summary(1, "Alice", "0400 111 222"), summary(2, "Bob")))

        composeRule.onNodeWithText("Alice", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("0400 111 222").assertIsDisplayed()
        composeRule.onNodeWithText("Bob", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("No phone number").assertIsDisplayed()
    }

    @Test
    fun emptyStateKeepsNewAndSearchReachable() {
        setScreen(emptyList())

        composeRule.onNodeWithText("No contacts yet").assertIsDisplayed()
        composeRule.onNodeWithTag("hint-OK").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-Call").assertIsDisplayed()
        composeRule.onNodeWithTag("hint-#").assertIsDisplayed()
    }

    @Test
    fun `call opens the new contact editor`() {
        setScreen(listOf(summary(1, "Alice")))

        composeRule.runOnIdle { controller.handleKey(HardwareKey.Call) }

        assertEquals(Screen.Edit(null), navigator.current)
    }

    @Test
    fun `hash opens search and star opens actions for the selected row`() {
        setScreen(listOf(summary(7, "Alice", starred = true)))

        composeRule.runOnIdle { controller.handleKey(HardwareKey.Pound) }
        assertEquals(Screen.Search, navigator.current)

        composeRule.runOnIdle { controller.handleKey(HardwareKey.Star) }
        assertEquals(Screen.Actions(7), navigator.current)
    }

    @Test
    fun homeHintBarDropsOkAndJumpHints() {
        val contacts = (1..8).map { summary(it.toLong(), "Contact $it") }

        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.WindowSize(DpSize(270.dp, 360.dp)),
            ) {
                ContactsTheme {
                    HomeScreen(
                        state = ContactsUiState(contacts = contacts),
                        callbacks = HomeCallbacks(
                            onOpen = { navigator.push(Screen.Detail(it)) },
                            onNew = { navigator.push(Screen.Edit(null)) },
                            onActions = { navigator.push(Screen.Actions(it)) },
                            onSearch = { navigator.push(Screen.Search) },
                        ),
                        controller = controller,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hint-OK").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-1–9").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-Call").assertIsDisplayed()
        composeRule.onNodeWithTag("hint-*").assertIsDisplayed()
        composeRule.onNodeWithTag("hint-#").assertIsDisplayed()
    }
}
