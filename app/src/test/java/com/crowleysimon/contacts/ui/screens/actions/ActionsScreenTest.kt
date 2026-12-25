package com.crowleysimon.contacts.ui.screens.actions

import com.crowleysimon.contacts.testing.robots.ContactActionsRobot
import com.crowleysimon.contacts.testing.robots.Hint
import com.crowleysimon.contacts.testing.robots.ScreenTestHarness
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
    val robot = ScreenTestHarness()

    private val actions = ContactActionsRobot(robot)

    @Before
    fun grantWritePermission() {
        grantWriteContacts()
    }

    @Test
    fun `read-only contacts hide Edit and Delete`() {
        actions.setContent {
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

        actions.assertTextExists("Add to favourites")
        actions.assertTextAbsent("Edit")
        actions.assertTextAbsent("Delete")
    }

    @Test
    fun `account-backed read-only contact offers no Edit or Delete row`() {
        actions.setContent {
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

        actions.assertTextExists("Add to favourites")
        actions.assertTextAbsent("Edit")
        actions.assertTextAbsent("Delete")
    }

    @Test
    fun `delete asks for confirmation before running`() {
        var deleted: Long? = null
        actions.setContent {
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

        actions.clickText("Delete")
        actions.deleteConfirmation().assertExists()
        actions.deleteConfirmation().confirmWithTag()

        actions.waitForIdle()
        assertEquals(9L, deleted)
    }

    @Test
    fun `delete confirmation survives saved instance state restore`() {
        actions.setContent(preserveInstanceState = true) {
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
        actions.waitForIdle()

        actions.clickText("Delete")
        actions.deleteConfirmation().assertExists()

        actions.restoreState()

        actions.deleteConfirmation().assertExists()
    }

    @Test
    fun `favourite action toggles the current state`() {
        var fav: Pair<Long, Boolean>? = null
        actions.setContent {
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

        actions.clickText("Remove from favourites")

        actions.waitForIdle()
        assertEquals(3L to false, fav)
    }

    @Test
    fun `hint OK fires the selected row's action`() {
        var toggled: Pair<Long, Boolean>? = null
        actions.setContent {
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

        actions.waitForIdle()

        actions.hints.click(Hint.OK)
        actions.waitForIdle()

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
        actions.setContent {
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

        actions.assertTagExists("contact-resolving")
        actions.assertTextAbsent("Add to favourites")
        actions.assertTextAbsent("Delete")
        actions.assertTextAbsent("Edit")
        actions.hints.assertAbsent(Hint.OK)
        actions.runOnIdle { controller.handleKey(HardwareKey.Call) }
        assertEquals(null, favorite)
        assertEquals(null, deleted)
        assertEquals(null, edited)

        actions.runOnIdle {
            state = ContactUiState.Loaded(contact(id = 9, name = "Alice"))
        }
        actions.assertTextExists("Add to favourites")
        actions.runOnIdle { controller.handleKey(HardwareKey.Call) }
        assertEquals(9L to true, favorite)
        assertEquals(null, deleted)
        assertEquals(null, edited)
    }

    @Test
    fun actionsHintBarOmitsBackHintAndKeepsOkAndCall() {
        actions.setContent {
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
        actions.waitForIdle()

        actions.hints.assertAbsent(Hint.BACK)
        actions.hints.assertVisible(Hint.OK, Hint.CALL)
    }
}
