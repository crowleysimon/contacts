package com.crowleysimon.contacts.ui.screens.actions

import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.ContactUiState
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.testing.grantWriteContacts
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ActionsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun grantWritePermission() {
        grantWriteContacts()
    }

    @Test
    fun `read-only contacts hide Edit and Delete`() {
        composeRule.setContent {
            ContactsTheme {
                ActionsScreen(
                    state = ContactUiState.Loaded(
                        contact(id = 1, name = "Alice", phone = "0400", readOnly = true),
                    ),
                    onToggleFavorite = { _, _ -> },
                    onDelete = {},
                    onEdit = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Add to favourites").assertExists()
        composeRule.onNodeWithText("Edit").assertDoesNotExist()
        composeRule.onNodeWithText("Delete").assertDoesNotExist()
    }

    @Test
    fun `account-backed read-only contact offers no Edit or Delete row`() {
        composeRule.setContent {
            ContactsTheme {
                ActionsScreen(
                    state = ContactUiState.Loaded(
                        contact(id = 22, name = "ReadOnly Rita", phone = "555-0100", readOnly = true),
                    ),
                    onToggleFavorite = { _, _ -> },
                    onDelete = {},
                    onEdit = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Add to favourites").assertExists()
        composeRule.onNodeWithText("Edit").assertDoesNotExist()
        composeRule.onNodeWithText("Delete").assertDoesNotExist()
    }

    @Test
    fun `delete asks for confirmation before running`() {
        var deleted: Long? = null
        composeRule.setContent {
            ContactsTheme {
                ActionsScreen(
                    state = ContactUiState.Loaded(contact(id = 9, name = "Alice", phone = "0400")),
                    onToggleFavorite = { _, _ -> },
                    onDelete = { deleted = it },
                    onEdit = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Delete").performClick()
        composeRule.onNodeWithText("Delete contact?").assertExists()
        composeRule.onNodeWithTag("confirm-action").performClick()

        composeRule.waitForIdle()
        assertEquals(9L, deleted)
    }

    @Test
    fun `delete confirmation survives saved instance state restore`() {
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            ContactsTheme {
                ActionsScreen(
                    state = ContactUiState.Loaded(contact(id = 9, name = "Alice", phone = "0400")),
                    onToggleFavorite = { _, _ -> },
                    onDelete = {},
                    onEdit = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Delete").performClick()
        composeRule.onNodeWithText("Delete contact?").assertExists()

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Delete contact?").assertExists()
    }

    @Test
    fun `favourite action toggles the current state`() {
        var fav: Pair<Long, Boolean>? = null
        composeRule.setContent {
            ContactsTheme {
                ActionsScreen(
                    state = ContactUiState.Loaded(
                        contact(id = 3, name = "Alice", phone = "0400", starred = true),
                    ),
                    onToggleFavorite = { id, value -> fav = id to value },
                    onDelete = {},
                    onEdit = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Remove from favourites").performClick()

        composeRule.waitForIdle()
        assertEquals(3L to false, fav)
    }

    @Test
    fun `hint OK fires the selected row's action`() {
        var toggled: Pair<Long, Boolean>? = null
        composeRule.setContent {
            ContactsTheme {
                ActionsScreen(
                    state = ContactUiState.Loaded(
                        contact(id = 7, name = "Alice", phone = "0400", starred = false),
                    ),
                    onToggleFavorite = { id, value -> toggled = id to value },
                    onDelete = {},
                    onEdit = {},
                    onBack = {},
                )
            }
        }

        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hint-OK").performClick()
        composeRule.waitForIdle()

        assertEquals(7L to true, toggled)
    }

    @Test
    fun `restored contact disables hardware and button writes until lookup resolves`() {
        var state by mutableStateOf(
            ContactUiState.Loaded(contact(id = 9, name = "Alice"), restored = true),
        )
        var favorite: Pair<Long, Boolean>? = null
        var deleted: Long? = null
        var edited: Long? = null
        val controller = AppController(Navigator())
        composeRule.setContent {
            ContactsTheme {
                ActionsScreen(
                    state = state,
                    onToggleFavorite = { id, value -> favorite = id to value },
                    onDelete = { deleted = it },
                    onEdit = { edited = it },
                    onBack = {},
                    resolving = state.restored,
                    controller = controller,
                )
            }
        }

        composeRule.onNodeWithTag("contact-resolving").assertExists()
        composeRule.onNodeWithText("Add to favourites").assertDoesNotExist()
        composeRule.onNodeWithText("Delete").assertDoesNotExist()
        composeRule.onNodeWithText("Edit").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-OK").assertDoesNotExist()
        composeRule.runOnIdle { controller.handleKey(HardwareKey.Call) }
        assertEquals(null, favorite)
        assertEquals(null, deleted)
        assertEquals(null, edited)

        composeRule.runOnIdle {
            state = ContactUiState.Loaded(contact(id = 9, name = "Alice"))
        }
        composeRule.onNodeWithText("Add to favourites").assertExists()
        composeRule.runOnIdle { controller.handleKey(HardwareKey.Call) }
        assertEquals(9L to true, favorite)
        assertEquals(null, deleted)
        assertEquals(null, edited)
    }

    @Test
    fun actionsHintBarOmitsBackHintAndKeepsOkAndCall() {
        composeRule.setContent {
            ContactsTheme {
                ActionsScreen(
                    state = ContactUiState.Loaded(
                        contact(id = 7, name = "Alice", phone = "0400"),
                    ),
                    onToggleFavorite = { _, _ -> },
                    onDelete = {},
                    onEdit = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hint-Back").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-OK").assertExists()
        composeRule.onNodeWithTag("hint-Call").assertExists()
    }
}
