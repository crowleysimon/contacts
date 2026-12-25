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
import com.crowleysimon.contacts.testing.robots.RobotPlatformTextInputOverride
import com.crowleysimon.contacts.testing.robots.RobotWindowInsetsOverride
import com.crowleysimon.contacts.testing.robots.Hint
import com.crowleysimon.contacts.testing.robots.EditContactRobot
import com.crowleysimon.contacts.testing.robots.ScreenTestHarness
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
    val robot = ScreenTestHarness()

    private val editor = EditContactRobot(robot)

    private val controller = AppController(Navigator())

    @Before
    fun grantWritePermission() {
        grantWriteContacts()
    }

    @Test
    fun callIsDisabledWhileFieldFocusedAndOkSavesDraft() {
        var captured: ContactDraft? = null
        var saved = false

        editor.setContent {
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
        editor.waitForIdle()

        editor.hints.assertVisible(Hint.OK)
        editor.enterName("Alice")
        editor.enterPhone("0400 111 222")
        editor.focusTag("field-name")
        editor.waitForIdle()

        editor.runOnIdle {
            assertFalse(controller.hardwareShortcutsEnabled)
            assertFalse(controller.handleKey(HardwareKey.Call))
        }
        editor.waitForIdle()

        assertNull(captured)
        assertFalse(saved)

        editor.keyDownAndUpOnTag("field-name", Key.DirectionCenter)
        editor.waitForIdle()

        assertEquals("Alice", captured?.name)
        assertEquals("0400 111 222", captured?.phone)
        assertTrue(saved)
    }

    @Test
    fun `existing contact populates the fields`() {
        editor.setContent {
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
        editor.waitForIdle()

        editor.assertName("Alice Smith")
        editor.assertPhone("0400 111 222")
        editor.assertTagText("field-email", "alice@example.com")
        editor.assertTagText("field-note", "After lunch")
    }

    @Test
    fun typingIntoAPrefilledNameReplacesTheSeed() {
        var captured: ContactDraft? = null

        editor.setContent {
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
        editor.waitForIdle()

        // The editor opens the existing name with the whole seed selected, so
        // the first key the IME delivers replaces it instead of splicing in.
        editor.enterName("B")
        editor.keyDownAndUpOnTag("field-name", Key.DirectionCenter)
        editor.waitForIdle()

        assertEquals("B", captured?.name)
    }

    @Test
    fun draftSurvivesSavedInstanceStateRestore() {
        editor.setContent(preserveInstanceState = true) {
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
        editor.waitForIdle()

        editor.enterName("Alice")
        editor.enterPhone("0400 111 222")

        editor.restoreState()

        editor.assertName("Alice")
        editor.assertPhone("0400 111 222")
    }

    @Test
    fun discardConfirmationSurvivesSavedInstanceStateRestore() {
        editor.setContent(preserveInstanceState = true) {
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
        editor.waitForIdle()

        editor.enterName("Alice")
        editor.hints.click(Hint.BACK)
        editor.discardConfirmation().assertExists()

        editor.restoreState()

        editor.discardConfirmation().assertExists()
    }

    @Test
    fun focusReturnsToTheNameFieldWhenRowsComposeAfterRecreation() {
        var loading by mutableStateOf(true)
        var existing by mutableStateOf<Contact?>(null)

        editor.setContent(preserveInstanceState = true) {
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
        editor.waitForIdle()

        // The contact arrives and the editor fills; Name takes focus.
        editor.runOnIdle {
            existing = contact(id = 4, name = "Alice Smith")
            loading = false
        }
        editor.waitForIdle()
        editor.assertTagFocused("field-name")

        // A configuration change restarts the route on its Loading frame while
        // rememberSaveable carries the initialized editor across.
        editor.runOnIdle {
            existing = null
            loading = true
        }
        editor.restoreState()
        editor.waitForIdle()
        editor.assertTagExists("edit-loading")

        // The contact arrives again; the field rows re-enter composition.
        editor.runOnIdle {
            existing = contact(id = 4, name = "Alice Smith")
            loading = false
        }
        editor.waitForIdle()

        editor.assertTagFocused("field-name")
    }

    @Test
    fun focusReturnsToThePreviouslyFocusedFieldAfterRecreation() {
        var loading by mutableStateOf(true)
        var existing by mutableStateOf<Contact?>(null)

        editor.setContent(preserveInstanceState = true) {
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
        editor.waitForIdle()

        editor.runOnIdle {
            existing = contact(id = 4, name = "Alice Smith")
            loading = false
        }
        editor.waitForIdle()
        editor.focusTag("field-phone")
        editor.waitForIdle()

        editor.runOnIdle {
            existing = null
            loading = true
        }
        editor.restoreState()
        editor.waitForIdle()

        editor.runOnIdle {
            existing = contact(id = 4, name = "Alice Smith")
            loading = false
        }
        editor.waitForIdle()

        editor.assertTagFocused("field-phone")
    }

    @Test
    fun `a contact with only an email is rejected`() {
        var captured: ContactDraft? = null
        editor.setContent {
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
        editor.waitForIdle()

        editor.enterTextInTag("field-email", "alice@example.com")
        editor.keyDownAndUpOnTag("field-email", Key.DirectionCenter)
        editor.waitForIdle()

        assertEquals(null, captured)
        editor.assertTagExists("edit-screen")
    }

    @Test
    @Config(qualifiers = "w320dp-h240dp")
    fun validationErrorIsDisplayedWhenSavingEmptyNewContact() {
        var captured: ContactDraft? = null
        editor.setContent {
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
        editor.waitForIdle()

        // Focus the name field and press done to trigger save on empty form
        editor.focusTag("field-name")
        editor.waitForIdle()

        // Press done on keyboard to trigger saveNow; with empty form this sets the validation error
        editor.keyDownAndUpOnTag("field-name", Key.DirectionCenter)
        editor.waitForIdle()

        // The error text should be displayed at the top of the form,
        // visible even with the keyboard open on this small screen
        editor.assertTagExists("edit-validation-error")
        editor.assertTagText(
            "edit-validation-error",
            "Enter a name or a phone number",
        )
    }

    @Test
    fun backOnComposingNameShowsDiscardDialogAndKeepsEditor() {
        var outerPopped = false
        lateinit var session: ComposingTextInputSession
        lateinit var dispatcher: OnBackPressedDispatcher

        editor.setContent {
            val hostView = LocalView.current
            val inputSession = remember { ComposingTextInputSession(hostView) }
            session = inputSession
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            ContactsTheme {
                RobotPlatformTextInputOverride(inputSession) {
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
        editor.waitForIdle()
        editor.focusTag("field-name")
        editor.waitUntil(5_000L) { session.connection != null }

        // Compose the name and press Back before a recomposition can update
        // the BackHandler; the editor must still see the current draft.
        editor.runOnUiThread {
            session.connection!!.setComposingText("Dirty", 1)
            dispatcher.onBackPressed()
        }
        editor.waitForIdle()

        editor.discardConfirmation().assertExists()
        assertFalse("Back fell through to the navigator", outerPopped)
        editor.assertTagExists("edit-screen")
    }

    @Test
    fun liveInFlightExitGuardSuppressesBackHintAndDiscardConfirmation() {
        var saving by mutableStateOf(false)
        var backCalls = 0
        editor.setContent {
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
        editor.enterName("Dirty draft")
        editor.hints.click(Hint.BACK)
        editor.discardConfirmation().assertExists()

        editor.runOnIdle { saving = true }
        editor.waitForIdle()
        editor.discardConfirmation().confirmWithLastText("Discard")
        assertEquals(0, backCalls)
        editor.discardConfirmation().assertExists()

        editor.hints.click(Hint.BACK)
        assertEquals(0, backCalls)
        editor.discardConfirmation().assertExists()
        editor.assertName("Dirty draft")

        editor.runOnIdle { saving = false }
        editor.discardConfirmation().confirmWithLastText("Discard")
        assertEquals(1, backCalls)
    }

    @Test
    fun typingDigitTwoIntoNameFieldLiteralisesAsTwo() {
        var captured: ContactDraft? = null
        editor.setContent {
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
        editor.waitForIdle()
        editor.focusTag("field-name")
        editor.waitForIdle()
        editor.pressKeyOnTag("field-name", Key.Two)
        editor.waitForIdle()
        editor.assertName("2")

        // Saving proves the literal digit, not a T9-mapped letter, reached the draft.
        editor.pressKeyOnTag("field-name", Key.DirectionCenter)
        editor.waitForIdle()
        assertEquals("2", captured?.name)
    }

    @Test
    fun `hardware digits dispatched before the IME are inserted literally in every field`() {
        var captured: ContactDraft? = null
        lateinit var root: View
        editor.setContent {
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
        editor.waitForIdle()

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
            editor.focusTag(tag)
            editor.waitForIdle()
            editor.runOnUiThread {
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
            editor.waitForIdle()
        }

        editor.assertName("758")
        editor.assertPhone("425")
        editor.assertTagText("field-email", "917")
        editor.assertTagText("field-note", "386")

        editor.pressKeyOnTag("field-note", Key.DirectionCenter)
        editor.waitForIdle()
        assertEquals("758", captured?.name)
        assertEquals("425", captured?.phone)
        assertEquals("917", captured?.email)
        assertEquals("386", captured?.note)

        // Non-digit keys still fall through to the IME.
        editor.runOnIdle {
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
        editor.setContent {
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
        editor.waitForIdle()

        val checks = listOf(
            "field-name" to Pair('7', '5'),
            "field-phone" to Pair('4', '2'),
            "field-email" to Pair('9', '1'),
            "field-note" to Pair('3', '8'),
        )
        for ((tag, digits) in checks) {
            editor.focusTag(tag)
            editor.waitForIdle()
            assertTrue("controller digit handler must be active for $tag", controller.hasDigitHandler())
            editor.runOnIdle {
                assertTrue(controller.handleDigit(digits.first))
                assertTrue(controller.handleDigit(digits.second))
            }
            editor.waitForIdle()
        }

        editor.pressKeyOnTag("field-note", Key.DirectionCenter)
        editor.waitForIdle()
        assertEquals("75", captured?.name)
        assertEquals("42", captured?.phone)
        assertEquals("91", captured?.email)
        assertEquals("38", captured?.note)
    }

    @Test
    fun restoredDraftSaveDoesNotDiscardDraft() {
        var saveAttempts = 0
        editor.setContent {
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
        editor.waitForIdle()
        editor.clearTextInTag("field-name")
        editor.enterName("Updated name")
        editor.assertName("Updated name")
        assertEquals(0, saveAttempts)
        editor.assertTextExists("Resolving contact. Writes are temporarily unavailable.")
    }

    @Test
    fun `restored edit save keeps draft but exposes no save button until lookup resolves`() {
        var restoring by mutableStateOf(true)
        val saved = mutableListOf<ContactDraft>()
        editor.setContent(preserveInstanceState = true) {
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
        editor.enterName("Restored Alice")
        editor.restoreState()

        editor.assertTagExists("contact-resolving")
        editor.hints.assertAbsent(Hint.OK)
        editor.keyDownAndUpOnTag("field-name", androidx.compose.ui.input.key.Key.DirectionCenter)
        editor.assertName("Restored Alice")
        assertEquals("Restored Alice", saved.last().name)

        editor.runOnIdle { restoring = false }
        editor.hints.assertVisible(Hint.OK)
        editor.keyDownAndUpOnTag("field-name", androidx.compose.ui.input.key.Key.DirectionCenter)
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

        editor.setContent {
            RobotWindowInsetsOverride(
                    WindowInsetsCompat.Builder()
                        .setInsets(
                            WindowInsetsCompat.Type.ime(),
                            Insets.of(0, 0, 0, if (imeVisible) 240 else 0),
                        )
                        .setVisible(WindowInsetsCompat.Type.ime(), imeVisible)
                        .build(),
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
        editor.waitForIdle()

        editor.assertTagText("hint-Back", "Hide keyboard", substring = true)
        editor.hints.click(Hint.BACK)
        editor.waitForIdle()
        assertEquals(1, hideCalls)
        assertEquals(0, backCalls)

        editor.enterName("Alice")
        editor.waitForIdle()

        editor.assertTagText("hint-Back", "Erase", substring = true)
        editor.hints.click(Hint.BACK)
        editor.waitForIdle()

        editor.assertName("Alic")
        assertEquals(0, backCalls)

        imeVisible = false
        editor.waitForIdle()

        editor.assertTagText("hint-Back", "Discard", substring = true)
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
