package com.crowleysimon.contacts.ui.screens.edit

import androidx.compose.ui.input.key.Key
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith


@RunWith(RobolectricTestRunner::class)
class EditScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val controller = AppController(Navigator())

    @Test
    fun callIsDisabledWhileFieldFocusedAndOkSavesDraft() {
        var captured: ContactDraft? = null
        var saved = false

        composeRule.setContent {
            ContactsTheme {
                EditScreen(
                    existing = null,
                    loading = false,
                    missing = false,
                    save = { draft ->
                        captured = draft
                        Result.success(1L)
                    },
                    onSaved = { saved = true },
                    onBack = {},
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hint-OK").assertExists()
        composeRule.onNodeWithTag("field-name").performTextInput("Alice")
        composeRule.onNodeWithTag("field-phone").performTextInput("0400 111 222")
        composeRule.onNodeWithTag("field-name").requestFocus()
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertFalse(controller.hardwareShortcutsEnabled)
            assertFalse(controller.handleKey(HardwareKey.Call))
        }
        composeRule.waitForIdle()

        assertNull(captured)
        assertFalse(saved)

        composeRule.onNodeWithTag("field-name").performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        composeRule.waitForIdle()

        assertEquals("Alice", captured?.name)
        assertEquals("0400 111 222", captured?.phone)
        assertTrue(saved)
    }

    @Test
    fun `existing contact populates the fields`() {
        composeRule.setContent {
            ContactsTheme {
                EditScreen(
                    existing = contact(
                        id = 4,
                        name = "Alice Smith",
                        phone = "0400 111 222",
                        email = "alice@example.com",
                        note = "After lunch",
                    ),
                    loading = false,
                    missing = false,
                    save = { Result.success(4L) },
                    onSaved = {},
                    onBack = {},
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("field-name").assertTextContains("Alice Smith")
        composeRule.onNodeWithTag("field-phone").assertTextContains("0400 111 222")
        composeRule.onNodeWithTag("field-email").assertTextContains("alice@example.com")
        composeRule.onNodeWithTag("field-note").assertTextContains("After lunch")
    }

    @Test
    fun draftSurvivesSavedInstanceStateRestore() {
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            ContactsTheme {
                EditScreen(
                    existing = null,
                    loading = false,
                    missing = false,
                    save = { Result.success(1L) },
                    onSaved = {},
                    onBack = {},
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("field-name").performTextInput("Alice")
        composeRule.onNodeWithTag("field-phone").performTextInput("0400 111 222")

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithTag("field-name").assertTextContains("Alice")
        composeRule.onNodeWithTag("field-phone").assertTextContains("0400 111 222")
    }

    @Test
    fun `a contact with only an email is rejected`() {
        var captured: ContactDraft? = null
        composeRule.setContent {
            ContactsTheme {
                EditScreen(
                    existing = null,
                    loading = false,
                    missing = false,
                    save = { draft -> captured = draft; Result.success(1L) },
                    onSaved = {},
                    onBack = {},
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("field-email").performTextInput("alice@example.com")
        composeRule.onNodeWithTag("field-email").performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        composeRule.waitForIdle()

        assertEquals(null, captured)
        composeRule.onNodeWithTag("edit-screen").assertExists()
    }

    @Test
    @Config(qualifiers = "w320dp-h240dp")
    fun validationErrorIsDisplayedWhenSavingEmptyNewContact() {
        var captured: ContactDraft? = null
        composeRule.setContent {
            ContactsTheme {
                EditScreen(
                    existing = null,
                    loading = false,
                    missing = false,
                    save = { draft ->
                        captured = draft
                        Result.success(1L)
                    },
                    onSaved = {},
                    onBack = {},
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()

        // Focus the name field and press done to trigger save on empty form
        composeRule.onNodeWithTag("field-name").requestFocus()
        composeRule.waitForIdle()

        // Press done on keyboard to trigger saveNow; with empty form this sets the validation error
        composeRule.onNodeWithTag("field-name").performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        composeRule.waitForIdle()

        // The error text should be displayed at the top of the form,
        // visible even with the keyboard open on this small screen
        composeRule.onNodeWithTag("edit-validation-error").assertExists()
        composeRule.onNodeWithTag("edit-validation-error").assertTextContains(
            "Enter a name or a phone number"
        )
    }
}
