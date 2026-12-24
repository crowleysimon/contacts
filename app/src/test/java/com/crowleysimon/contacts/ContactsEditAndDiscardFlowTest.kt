package com.crowleysimon.contacts

import android.Manifest
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import com.crowleysimon.contacts.testing.awaitTag
import com.crowleysimon.contacts.testing.awaitText
import com.crowleysimon.contacts.testing.awaitTextGone
import com.crowleysimon.contacts.testing.permissionsRule
import com.crowleysimon.contacts.testing.pressBack
import com.crowleysimon.contacts.testing.pressKey
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.ContactsViewModel
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w360dp-h800dp")
@RunWith(RobolectricTestRunner::class)
class ContactsEditAndDiscardFlowTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val grantPermissionsRule = permissionsRule(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
    )

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var repository: FakeContactsRepository

    @Inject
    lateinit var navigator: Navigator

    @Before
    fun setUp() {
        hiltRule.inject()
        repository.seed(
            listOf(
                contact(
                    id = 1,
                    name = "Alice Smith",
                    phone = "0400 111 222",
                    email = "alice@example.com",
                    note = "Old note",
                ),
            ),
        )
        composeRule.awaitText("Alice Smith", substring = true)
    }

    @Test
    fun editExistingContactUpdatesFieldsAndSavesViaHardwareOk() {
        // Home -> Actions(1) via * -> Edit(1) via shortcut 4.
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Add to favourites")
        composeRule.pressKey(KeyEvent.KEYCODE_4)
        composeRule.awaitText("Edit contact")
        composeRule.awaitTag("field-name")
        assertEquals(Screen.Edit(1L), navigator.current)

        composeRule.onNodeWithTag("field-name").assertTextContains("Alice Smith")
        composeRule.onNodeWithTag("field-phone").assertTextContains("0400 111 222")
        composeRule.onNodeWithTag("field-email").assertTextContains("alice@example.com")
        composeRule.onNodeWithTag("field-note").assertTextContains("Old note")

        composeRule.onNodeWithTag("field-name").performTextReplacement("Alice Updated")
        composeRule.onNodeWithTag("field-note").performTextReplacement("New note")
        composeRule.waitForIdle()

        // Press hardware OK on the focused EditField to save.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.awaitText("Add to favourites")
        assertEquals(Screen.Actions(1L), navigator.current)
        assertEquals("Alice Updated", repository.lastDraft?.name)
        assertEquals("New note", repository.lastDraft?.note)

        // Return to Home and verify updated name is shown.
        composeRule.pressBack()
        composeRule.awaitText("Alice Updated", substring = true)
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun literalHardwareDigitsInPhoneFieldSavePhoneOnlyContact() {
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        composeRule.awaitText("New contact")
        composeRule.awaitTag("field-phone")

        // Move focus from Name (0) down to Phone (1).
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)

        // Dispatch literal hardware digits through MainActivity.dispatchKeyEvent.
        composeRule.pressKey(KeyEvent.KEYCODE_0)
        composeRule.pressKey(KeyEvent.KEYCODE_4)
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.pressKey(KeyEvent.KEYCODE_2)

        composeRule.onNodeWithTag("field-phone").assertTextContains("0412")

        // Save via OK with blank name -> phone-only contact is valid.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.awaitText("0412", substring = true)
        assertEquals(Screen.Home, navigator.current)
        assertEquals("", repository.lastDraft?.name)
        assertEquals("0412", repository.lastDraft?.phone)
    }

    @Test
    fun backDuringSaveKeepsPendingDraftAndCompletionOnTheOriginatingEditor() {
        repository.saveGate = kotlinx.coroutines.CompletableDeferred()
        lateinit var viewModel: ContactsViewModel
        composeRule.activityRule.scenario.onActivity {
            viewModel = ViewModelProvider(it)[ContactsViewModel::class.java]
        }
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        composeRule.awaitText("New contact")
        composeRule.awaitTag("field-name")
        composeRule.onNodeWithTag("field-name").performTextInput("Pending Save")

        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntil { viewModel.mutationState.value.inFlight }
        val savedDraft = viewModel.pendingSaveDraft.value
        assertEquals(0L, viewModel.pendingSaveId.value)
        assertEquals("Pending Save", savedDraft?.name)

        // Both system Back and a pre-frame Back hint are safe native exits only
        // after this actual outstanding provider write resolves.
        composeRule.pressBack()
        composeRule.onNodeWithTag("hint-Back").performClick()
        assertEquals(Screen.Edit(null), navigator.current)
        assertEquals(savedDraft, viewModel.pendingSaveDraft.value)
        composeRule.onNodeWithText("Discard changes?").assertDoesNotExist()

        repository.saveGate?.complete(Unit)
        composeRule.waitUntil(5_000) { navigator.current == Screen.Home }
        assertEquals(Screen.Home, navigator.current)
        composeRule.waitUntil(5_000) { viewModel.pendingSaveDraft.value == null }
        assertNull(viewModel.pendingSaveDraft.value)
        assertNull(viewModel.mutationState.value.completion)

        composeRule.onNodeWithTag("home-screen").assertIsDisplayed()

        // A later editor must not consume an already handled Saved value.
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        composeRule.awaitText("New contact")
        composeRule.waitForIdle()
        assertEquals(Screen.Edit(null), navigator.current)

        // Even an unconsumed result from elsewhere is not this editor's result.
        viewModel.save(
            null,
            com.crowleysimon.contacts.data.ContactDraft(
                name = "Saved elsewhere",
                operationId = "another-editor",
            ),
        )
        composeRule.waitUntil { viewModel.mutationState.value.savedId != null }
        composeRule.pressBack()
        composeRule.waitUntil { navigator.current == Screen.Home }
        composeRule.onNodeWithTag("home-screen").assertIsDisplayed()
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        composeRule.awaitText("New contact")
        composeRule.waitForIdle()
        assertEquals(Screen.Edit(null), navigator.current)
    }

    @Test
    fun dirtyEditBackShowsDiscardDialogCancelKeepsDraftAndDiscardPopsWithoutSaving() {
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        composeRule.awaitText("New contact")
        composeRule.awaitTag("field-name")

        composeRule.onNodeWithTag("field-name").performTextInput("Unsaved Person")
        composeRule.waitForIdle()

        // Back when dirty opens Discard confirmation dialog.
        composeRule.pressBack()
        composeRule.awaitText("Discard changes?")
        composeRule.onAllNodesWithText("Discard").onLast().assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed()

        // Hardware Call shortcut must not save while Discard dialog is open.
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        assertNull("Call must be suppressed while Discard dialog is open", repository.lastDraft)

        // Cancel dismisses dialog and keeps unsaved text.
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.awaitTextGone("Discard changes?")
        assertEquals(Screen.Edit(null), navigator.current)
        composeRule.onNodeWithTag("field-name").assertTextContains("Unsaved Person")

        // Back again and confirm Discard -> returns to Home without saving.
        composeRule.pressBack()
        composeRule.awaitText("Discard changes?")
        composeRule.onAllNodesWithText("Discard").onLast().performClick()
        composeRule.awaitText("Alice Smith", substring = true)
        assertEquals(Screen.Home, navigator.current)
        assertNull("Discarded draft must not be saved", repository.lastDraft)
    }

    @Test
    fun cleanEditBackPopsImmediatelyWithoutDiscardDialog() {
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        composeRule.awaitText("New contact")
        assertEquals(Screen.Edit(null), navigator.current)

        composeRule.pressBack()
        composeRule.awaitText("Alice Smith", substring = true)
        assertEquals(Screen.Home, navigator.current)
        assertTrue(
            composeRule.onAllNodesWithText("Discard changes?").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun saveFailureShowsErrorAndStaysOnEditUntilRetrySucceeds() {
        repository.failNextSave = true

        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        composeRule.awaitText("New contact")
        composeRule.awaitTag("field-name")

        composeRule.onNodeWithTag("field-name").performTextInput("Retry Contact")
        composeRule.waitForIdle()

        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.awaitText("Could not save the contact")
        assertEquals(Screen.Edit(null), navigator.current)

        // Second attempt succeeds and returns to Home.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.awaitText("Retry Contact", substring = true)
        assertEquals(Screen.Home, navigator.current)
        assertEquals("Retry Contact", repository.lastDraft?.name)
    }

    @Test
    fun activityRecreationPreservesUnsavedNewContactDraft() {
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        composeRule.awaitText("New contact")
        composeRule.awaitTag("field-name")

        composeRule.onNodeWithTag("field-name").performTextInput("Draft Survivor")
        composeRule.onNodeWithTag("field-phone").performTextInput("0455 000 111")
        composeRule.waitForIdle()

        composeRule.activityRule.scenario.recreate()
        composeRule.awaitText("New contact")
        composeRule.awaitTag("field-name")

        composeRule.onNodeWithTag("field-name").assertTextContains("Draft Survivor")
        composeRule.onNodeWithTag("field-phone").assertTextContains("0455 000 111")
    }
}
