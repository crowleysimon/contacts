package com.crowleysimon.contacts.ui.screens.actions

import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
