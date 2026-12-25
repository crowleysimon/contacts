package com.crowleysimon.contacts

import android.Manifest
import android.view.KeyEvent
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.testing.robots.Hint
import com.crowleysimon.contacts.testing.robots.NavigatorRobot
import androidx.lifecycle.ViewModelProvider
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.ContactsViewModel
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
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

    @get:Rule
    val contactsFlow = ContactsFlowHarness(
        this,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
    )

    private val robot get() = contactsFlow.app

    @Inject
    lateinit var repository: FakeContactsRepository

    @Inject
    lateinit var navigator: Navigator

    private val navigation get() = NavigatorRobot(navigator)

    private val home get() = robot.home
    private val actions get() = robot.actions
    private val editor get() = robot.edit

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(
                ContactFixtures.alice(
                    email = "alice@example.com",
                    note = "Old note",
                ),
            ),
        )
        home.awaitText("Alice Smith", substring = true)
    }

    @Test
    fun editExistingContactUpdatesFieldsAndSavesViaHardwareOk() {
        // Home -> Actions(1) via * -> Edit(1) via shortcut 4.
        home.openActions()
        actions.openEditor()
        editor.awaitText("Edit contact")
        editor.awaitTag("field-name")
        navigation.assertEditor(1L)

        editor.assertName("Alice Smith")
        editor.assertPhone("0400 111 222")
        editor.assertTagText("field-email", "alice@example.com")
        editor.assertTagText("field-note", "Old note")

        editor.replaceTextInTag("field-name", "Alice Updated")
        editor.replaceTextInTag("field-note", "New note")
        robot.waitForIdle()

        // Press hardware OK on the focused EditField to save.
        editor.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        actions.awaitText("Add to favourites")
        navigation.assertActions(1L)
        assertEquals("Alice Updated", repository.lastDraft?.name)
        assertEquals("New note", repository.lastDraft?.note)

        // Return to Home and verify updated name is shown.
        robot.pressBack()
        home.awaitText("Alice Updated", substring = true)
        navigation.assertHome()
    }

    @Test
    fun literalHardwareDigitsInPhoneFieldSavePhoneOnlyContact() {
        home.newContactWithHardwareKey()
        editor.awaitText("New contact")
        editor.awaitTag("field-phone")

        // Move focus from Name (0) down to Phone (1).
        editor.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)

        // Dispatch literal hardware digits through MainActivity.dispatchKeyEvent.
        editor.enterHardwareDigits("0412")

        editor.assertPhone("0412")

        // Save via OK with blank name -> phone-only contact is valid.
        editor.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        home.awaitText("0412", substring = true)
        navigation.assertHome()
        assertEquals("", repository.lastDraft?.name)
        assertEquals("0412", repository.lastDraft?.phone)
    }

    @Test
    fun backDuringSaveKeepsPendingDraftAndCompletionOnTheOriginatingEditor() {
        repository.saveGate = kotlinx.coroutines.CompletableDeferred()
        val viewModel = robot.viewModel<ContactsViewModel>()
        home.newContactWithHardwareKey()
        editor.awaitText("New contact")
        editor.awaitTag("field-name")
        editor.enterName("Pending Save")

        editor.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.waitUntil { viewModel.mutationState.value.inFlight }
        val savedDraft = viewModel.pendingSaveDraft.value
        assertEquals(0L, viewModel.pendingSaveId.value)
        assertEquals("Pending Save", savedDraft?.name)

        // Both system Back and a pre-frame Back hint are safe native exits only
        // after this actual outstanding provider write resolves.
        robot.pressBack()
        editor.hints.click(Hint.BACK)
        navigation.assertEditor()
        assertEquals(savedDraft, viewModel.pendingSaveDraft.value)
        editor.discardConfirmation().assertAbsent()

        repository.saveGate?.complete(Unit)
        robot.waitUntil(5_000) { navigator.current == Screen.Home }
        navigation.assertHome()
        robot.waitUntil(5_000) { viewModel.pendingSaveDraft.value == null }
        assertNull(viewModel.pendingSaveDraft.value)
        assertNull(viewModel.mutationState.value.completion)

        home.assertTagDisplayed("home-screen")

        // A later editor must not consume an already handled Saved value.
        home.newContactWithHardwareKey()
        editor.awaitText("New contact")
        robot.waitForIdle()
        navigation.assertEditor()

        // Even an unconsumed result from elsewhere is not this editor's result.
        viewModel.save(
            null,
            com.crowleysimon.contacts.data.ContactDraft(
                name = "Saved elsewhere",
                operationId = "another-editor",
            ),
        )
        robot.waitUntil { viewModel.mutationState.value.savedId != null }
        robot.pressBack()
        robot.waitUntil { navigator.current == Screen.Home }
        home.assertTagDisplayed("home-screen")
        home.newContactWithHardwareKey()
        editor.awaitText("New contact")
        robot.waitForIdle()
        navigation.assertEditor()
    }

    @Test
    fun dirtyEditBackShowsDiscardDialogCancelKeepsDraftAndDiscardPopsWithoutSaving() {
        home.newContactWithHardwareKey()
        editor.awaitText("New contact")
        editor.awaitTag("field-name")

        editor.enterName("Unsaved Person")
        robot.waitForIdle()

        // Back when dirty opens Discard confirmation dialog.
        robot.pressBack()
        editor.discardConfirmation().awaitVisible()
        editor.discardConfirmation().assertLastActionDisplayed("Discard")
        editor.discardConfirmation().assertActionDisplayed("Cancel")

        // Hardware Call shortcut must not save while Discard dialog is open.
        editor.pressKey(KeyEvent.KEYCODE_CALL)
        assertNull("Call must be suppressed while Discard dialog is open", repository.lastDraft)

        // Cancel dismisses dialog and keeps unsaved text.
        editor.discardConfirmation().cancel()
        editor.discardConfirmation().awaitDismissed()
        navigation.assertEditor()
        editor.assertName("Unsaved Person")

        // Back again and confirm Discard -> returns to Home without saving.
        robot.pressBack()
        editor.discardConfirmation().awaitVisible()
        editor.discardConfirmation().confirmWithLastText("Discard")
        home.awaitText("Alice Smith", substring = true)
        navigation.assertHome()
        assertNull("Discarded draft must not be saved", repository.lastDraft)
    }

    @Test
    fun cleanEditBackPopsImmediatelyWithoutDiscardDialog() {
        home.newContactWithHardwareKey()
        editor.awaitText("New contact")
        navigation.assertEditor()

        robot.pressBack()
        home.awaitText("Alice Smith", substring = true)
        navigation.assertHome()
        editor.discardConfirmation().assertAbsent()
    }

    @Test
    fun saveFailureShowsErrorAndStaysOnEditUntilRetrySucceeds() {
        repository.failNextSave = true

        home.newContactWithHardwareKey()
        editor.awaitText("New contact")
        editor.awaitTag("field-name")

        editor.enterName("Retry Contact")
        robot.waitForIdle()

        editor.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        editor.awaitText("Could not save the contact")
        navigation.assertEditor()

        // Second attempt succeeds and returns to Home.
        editor.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        home.awaitText("Retry Contact", substring = true)
        navigation.assertHome()
        assertEquals("Retry Contact", repository.lastDraft?.name)
    }

    @Test
    fun activityRecreationPreservesUnsavedNewContactDraft() {
        home.newContactWithHardwareKey()
        editor.awaitText("New contact")
        editor.awaitTag("field-name")

        editor.enterName("Draft Survivor")
        editor.enterPhone("0455 000 111")
        robot.waitForIdle()

        editor.recreateActivity()
        editor.awaitText("New contact")
        editor.awaitTag("field-name")

        editor.assertName("Draft Survivor")
        editor.assertPhone("0455 000 111")
    }
}
