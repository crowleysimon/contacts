package com.crowleysimon.contacts.ui.screens.edit

import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.PlatformTextInputMethodTestOverride
import androidx.compose.ui.test.WindowInsets as OverriddenWindowInsets
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.crowleysimon.contacts.data.Contact
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.testing.grantWriteContacts
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config


@RunWith(RobolectricTestRunner::class)
class EditScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val controller = AppController(Navigator())

    @Before
    fun grantWritePermission() {
        grantWriteContacts()
    }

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
                        // Outward completion now belongs to the ViewModel, not this callback.
                        saved = true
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
    fun typingIntoAPrefilledNameReplacesTheSeed() {
        var captured: ContactDraft? = null

        composeRule.setContent {
            ContactsTheme {
                EditScreen(
                    existing = contact(
                        id = 4,
                        name = "Alice Smith",
                        phone = "0400 111 222",
                    ),
                    loading = false,
                    missing = false,
                    save = { draft ->
                        captured = draft
                        Result.success(4L)
                    },
                    onSaved = {},
                    onBack = {},
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()

        // The editor opens the existing name with the whole seed selected, so
        // the first key the IME delivers replaces it instead of splicing in.
        composeRule.onNodeWithTag("field-name").performTextInput("B")
        composeRule.onNodeWithTag("field-name").performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        composeRule.waitForIdle()

        assertEquals("B", captured?.name)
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
    fun discardConfirmationSurvivesSavedInstanceStateRestore() {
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
        composeRule.onNodeWithTag("hint-Back").performClick()
        composeRule.onNodeWithText("Discard changes?").assertExists()

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Discard changes?").assertExists()
    }

    @Test
    fun focusReturnsToTheNameFieldWhenRowsComposeAfterRecreation() {
        val restorationTester = StateRestorationTester(composeRule)
        var loading by mutableStateOf(true)
        var existing by mutableStateOf<Contact?>(null)

        restorationTester.setContent {
            ContactsTheme {
                EditScreen(
                    existing = existing,
                    loading = loading,
                    missing = false,
                    save = { Result.success(4L) },
                    onSaved = {},
                    onBack = {},
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()

        // The contact arrives and the editor fills; Name takes focus.
        composeRule.runOnIdle {
            existing = contact(id = 4, name = "Alice Smith")
            loading = false
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("field-name").assertIsFocused()

        // A configuration change restarts the route on its Loading frame while
        // rememberSaveable carries the initialized editor across.
        composeRule.runOnIdle {
            existing = null
            loading = true
        }
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit-loading").assertExists()

        // The contact arrives again; the field rows re-enter composition.
        composeRule.runOnIdle {
            existing = contact(id = 4, name = "Alice Smith")
            loading = false
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("field-name").assertIsFocused()
    }

    @Test
    fun focusReturnsToThePreviouslyFocusedFieldAfterRecreation() {
        val restorationTester = StateRestorationTester(composeRule)
        var loading by mutableStateOf(true)
        var existing by mutableStateOf<Contact?>(null)

        restorationTester.setContent {
            ContactsTheme {
                EditScreen(
                    existing = existing,
                    loading = loading,
                    missing = false,
                    save = { Result.success(4L) },
                    onSaved = {},
                    onBack = {},
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            existing = contact(id = 4, name = "Alice Smith")
            loading = false
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("field-phone").requestFocus()
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            existing = null
            loading = true
        }
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            existing = contact(id = 4, name = "Alice Smith")
            loading = false
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("field-phone").assertIsFocused()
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

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun backOnComposingNameShowsDiscardDialogAndKeepsEditor() {
        var outerPopped = false
        lateinit var session: ComposingTextInputSession
        lateinit var dispatcher: OnBackPressedDispatcher

        composeRule.setContent {
            val hostView = LocalView.current
            val inputSession = remember { ComposingTextInputSession(hostView) }
            session = inputSession
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            ContactsTheme {
                PlatformTextInputMethodTestOverride(inputSession) {
                    // Mirrors ContactsShell: Back only reaches this when the
                    // editor declines to handle it.
                    BackHandler { outerPopped = true }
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
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("field-name").requestFocus()
        composeRule.waitUntil(5_000L) { session.connection != null }

        // Compose the name and press Back before a recomposition can update
        // the BackHandler; the editor must still see the current draft.
        composeRule.runOnUiThread {
            session.connection!!.setComposingText("Dirty", 1)
            dispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Discard changes?").assertExists()
        assertFalse("Back fell through to the navigator", outerPopped)
        composeRule.onNodeWithTag("edit-screen").assertExists()
    }

    @Test
    fun liveInFlightExitGuardSuppressesBackHintAndDiscardConfirmation() {
        var saving by mutableStateOf(false)
        var backCalls = 0
        composeRule.setContent {
            ContactsTheme {
                EditScreen(
                    existing = null,
                    loading = false,
                    missing = false,
                    save = { Result.success(1L) },
                    onSaved = {},
                    saving = saving,
                    canNavigateBack = { !saving },
                    onBack = { backCalls++ },
                    controller = controller,
                )
            }
        }
        composeRule.onNodeWithTag("field-name").performTextInput("Dirty draft")
        composeRule.onNodeWithTag("hint-Back").performClick()
        composeRule.onNodeWithText("Discard changes?").assertExists()

        composeRule.runOnIdle { saving = true }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Discard").onLast().performClick()
        assertEquals(0, backCalls)
        composeRule.onNodeWithText("Discard changes?").assertExists()

        composeRule.onNodeWithTag("hint-Back").performClick()
        assertEquals(0, backCalls)
        composeRule.onNodeWithText("Discard changes?").assertExists()
        composeRule.onNodeWithTag("field-name").assertTextContains("Dirty draft")

        composeRule.runOnIdle { saving = false }
        composeRule.onAllNodesWithText("Discard").onLast().performClick()
        assertEquals(1, backCalls)
    }

    @Test
    fun typingDigitTwoIntoNameFieldLiteralisesAsTwo() {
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
        composeRule.onNodeWithTag("field-name").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("field-name").performKeyInput {
            pressKey(Key.Two)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("field-name").assertTextContains("2")

        // Saving proves the literal digit, not a T9-mapped letter, reached the draft.
        composeRule.onNodeWithTag("field-name").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertEquals("2", captured?.name)
    }

    @Test
    fun `hardware digits dispatched before the IME are inserted literally in every field`() {
        var captured: ContactDraft? = null
        lateinit var root: View
        composeRule.setContent {
            root = LocalView.current.rootView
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

        // The real device path arrives through the window's pre-IME stage,
        // which runs ahead of the T9 IME. Dispatching there (rather than
        // injecting Compose keys) is what proves the IME cannot map 7/5/8 to
        // letters before the editor sees them.
        val digitsByField = listOf(
            "field-name" to "758",
            "field-phone" to "425",
            "field-email" to "917",
            "field-note" to "386",
        )
        for ((tag, digits) in digitsByField) {
            composeRule.onNodeWithTag(tag).requestFocus()
            composeRule.waitForIdle()
            composeRule.runOnUiThread {
                for (digit in digits) {
                    val keyCode = KeyEvent.KEYCODE_0 + (digit - '0')
                    val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
                    val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
                    assertTrue(
                        "the IME must never see the $digit press for $tag",
                        root.dispatchKeyEventPreIme(down),
                    )
                    assertTrue(root.dispatchKeyEventPreIme(up))
                }
            }
            composeRule.waitForIdle()
        }

        composeRule.onNodeWithTag("field-name").assertTextContains("758")
        composeRule.onNodeWithTag("field-phone").assertTextContains("425")
        composeRule.onNodeWithTag("field-email").assertTextContains("917")
        composeRule.onNodeWithTag("field-note").assertTextContains("386")

        composeRule.onNodeWithTag("field-note").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertEquals("758", captured?.name)
        assertEquals("425", captured?.phone)
        assertEquals("917", captured?.email)
        assertEquals("386", captured?.note)

        // Non-digit keys still fall through to the IME.
        composeRule.runOnIdle {
            val backspace = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL)
            assertFalse(root.dispatchKeyEventPreIme(backspace))
        }
    }

    @Test
    fun controllerDigitHandlerInsertsLiteralDigitsInAllFieldsAndReplacesPrefilledSelection() {
        var captured: ContactDraft? = null
        val prefilled = contact(
            id = 9L,
            name = "Alice",
            phone = "0412",
            email = "a@b.com",
            note = "old note",
        )
        composeRule.setContent {
            ContactsTheme {
                EditScreen(
                    existing = prefilled,
                    loading = false,
                    missing = false,
                    save = { draft ->
                        captured = draft
                        Result.success(9L)
                    },
                    onSaved = {},
                    onBack = {},
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()

        val checks = listOf(
            "field-name" to Pair('7', '5'),
            "field-phone" to Pair('4', '2'),
            "field-email" to Pair('9', '1'),
            "field-note" to Pair('3', '8'),
        )
        for ((tag, digits) in checks) {
            composeRule.onNodeWithTag(tag).requestFocus()
            composeRule.waitForIdle()
            assertTrue("controller digit handler must be active for $tag", controller.hasDigitHandler())
            composeRule.runOnIdle {
                assertTrue(controller.handleDigit(digits.first))
                assertTrue(controller.handleDigit(digits.second))
            }
            composeRule.waitForIdle()
        }

        composeRule.onNodeWithTag("field-note").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertEquals("75", captured?.name)
        assertEquals("42", captured?.phone)
        assertEquals("91", captured?.email)
        assertEquals("38", captured?.note)
    }

    @Test
    fun restoredDraftSaveDoesNotDiscardDraft() {
        var saveAttempts = 0
        composeRule.setContent {
            ContactsTheme {
                EditScreen(
                    existing = contact(id = 4, name = "Alice Smith"),
                    loading = false,
                    missing = false,
                    identityResolving = true,
                    restoredDraft = ContactDraft(name = "Alice Smith", operationId = "draft"),
                    save = { saveAttempts++ },
                    onSaved = {},
                    onBack = {},
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("field-name").performTextClearance()
        composeRule.onNodeWithTag("field-name").performTextInput("Updated name")
        composeRule.onNodeWithTag("field-name").assertTextContains("Updated name")
        assertEquals(0, saveAttempts)
        composeRule.onNodeWithText("Resolving contact. Writes are temporarily unavailable.").assertExists()
    }

    @Test
    fun `restored edit save keeps draft but exposes no save button until lookup resolves`() {
        val restorationTester = StateRestorationTester(composeRule)
        var restoring by mutableStateOf(true)
        val saved = mutableListOf<ContactDraft>()
        restorationTester.setContent {
            ContactsTheme {
                EditScreen(
                    existing = contact(id = 5, name = "Alice", phone = "0400"),
                    loading = false,
                    missing = false,
                    save = { saved += it },
                    onSaved = {},
                    identityResolving = restoring,
                    onBack = {},
                    controller = controller,
                )
            }
        }
        composeRule.onNodeWithTag("field-name").performTextInput("Restored Alice")
        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithTag("contact-resolving").assertExists()
        composeRule.onNodeWithTag("hint-OK").assertDoesNotExist()
        composeRule.onNodeWithTag("field-name").performKeyInput {
            keyDown(androidx.compose.ui.input.key.Key.DirectionCenter)
            keyUp(androidx.compose.ui.input.key.Key.DirectionCenter)
        }
        composeRule.onNodeWithTag("field-name").assertTextContains("Restored Alice")
        assertEquals("Restored Alice", saved.last().name)

        composeRule.runOnIdle { restoring = false }
        composeRule.onNodeWithTag("hint-OK").assertExists()
        composeRule.onNodeWithTag("field-name").performKeyInput {
            keyDown(androidx.compose.ui.input.key.Key.DirectionCenter)
            keyUp(androidx.compose.ui.input.key.Key.DirectionCenter)
        }
        assertEquals(2, saved.size)
        assertEquals("Restored Alice", saved.last().name)
    }

    @Test
    fun backHintReflectsImeOwnershipAndErasesFocusedField() {
        var imeVisible by mutableStateOf(true)
        var hideCalls = 0
        var backCalls = 0
        val fakeKeyboard = object : SoftwareKeyboardController {
            override fun show() {}
            override fun hide() {
                hideCalls++
            }
        }

        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.OverriddenWindowInsets(
                    WindowInsetsCompat.Builder()
                        .setInsets(
                            WindowInsetsCompat.Type.ime(),
                            Insets.of(0, 0, 0, if (imeVisible) 240 else 0),
                        )
                        .setVisible(WindowInsetsCompat.Type.ime(), imeVisible)
                        .build(),
                ),
            ) {
                CompositionLocalProvider(LocalSoftwareKeyboardController provides fakeKeyboard) {
                    ContactsTheme {
                        EditScreen(
                            existing = null,
                            loading = false,
                            missing = false,
                            save = { Result.success(1L) },
                            onSaved = {},
                            onBack = { backCalls++ },
                            controller = controller,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hint-Back").assertTextContains("Hide keyboard", substring = true)
        composeRule.onNodeWithTag("hint-Back").performClick()
        composeRule.waitForIdle()
        assertEquals(1, hideCalls)
        assertEquals(0, backCalls)

        composeRule.onNodeWithTag("field-name").performTextInput("Alice")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hint-Back").assertTextContains("Erase", substring = true)
        composeRule.onNodeWithTag("hint-Back").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("field-name").assertTextContains("Alic")
        assertEquals(0, backCalls)

        imeVisible = false
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hint-Back").assertTextContains("Discard", substring = true)
    }
}

private class ComposingTextInputSession(
    private val hostView: View,
) : PlatformTextInputSession {
    @Volatile
    var connection: InputConnection? = null
        private set

    override val view: View get() = hostView

    override suspend fun startInputMethod(request: PlatformTextInputMethodRequest): Nothing {
        connection = request.createInputConnection(EditorInfo())
        awaitCancellation()
    }
}
