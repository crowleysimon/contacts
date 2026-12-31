package com.crowleysimon.contacts

import android.Manifest
import android.view.KeyEvent
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.ui.ContactsViewModel
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        home.awaitNoFavourites()
        home.switchToAllTab()
        home.awaitContact("Alice Smith")
    }

    @Test
    fun editExistingContactUpdatesFieldsAndSavesViaHardwareOk() {
        // Home -> Actions(1) via * -> Edit(1) via shortcut 4.
        home.openActions()
        actions.openEditor()
        editor.awaitEditContact()
        editor.awaitNameField()
        assertEquals(Screen.Edit(1L), navigator.current)

        editor.assertName("Alice Smith")
        editor.assertPhone("0400 111 222")
        editor.assertEmail("alice@example.com")
        editor.assertNote("Old note")

        editor.replaceName("Alice Updated")
        editor.replaceNote("New note")
        robot.waitForIdle()

        // Press hardware OK on the focused EditField to save.
        editor.saveWithOk()
        actions.awaitFavoriteAction()
        assertEquals(Screen.Actions(1L), navigator.current)
        assertEquals("Alice Updated", repository.lastDraft?.name)
        assertEquals("New note", repository.lastDraft?.note)

        // Return to Home and verify updated name is shown.
        robot.pressBack()
        home.awaitContact("Alice Updated")
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun literalHardwareDigitsInPhoneFieldSavePhoneOnlyContact() {
        home.newContact()
        editor.awaitNewContact()
        editor.awaitPhoneField()

        // Move focus from Name (0) down to Phone (1).
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)

        // Dispatch literal hardware digits through MainActivity.dispatchKeyEvent.
        editor.enterPhoneDigits("0412")

        editor.assertPhone("0412")

        // Save via OK with blank name -> phone-only contact is valid.
        editor.saveWithOk()
        home.awaitContact("0412")
        assertEquals(Screen.Home, navigator.current)
        assertEquals("", repository.lastDraft?.name)
        assertEquals("0412", repository.lastDraft?.phone)
    }

    @Test
    fun backDuringSaveKeepsPendingDraftAndCompletionOnTheOriginatingEditor() {
        repository.saveGate = CompletableDeferred()
        val viewModel = robot.viewModel<ContactsViewModel>()
        home.newContact()
        editor.awaitNewContact()
        editor.awaitNameField()
        editor.enterName("Pending Save")

        editor.saveWithOk()
        robot.waitUntil { viewModel.mutationState.value.inFlight }
        val savedDraft = viewModel.pendingSaveDraft.value
        assertEquals(0L, viewModel.pendingSaveId.value)
        assertEquals("Pending Save", savedDraft?.name)

        // Both system Back and a pre-frame Back hint are safe native exits only
        // after this actual outstanding provider write resolves.
        robot.pressBack()
        editor.tapBackHint()
        assertEquals(Screen.Edit(null), navigator.current)
        assertEquals(savedDraft, viewModel.pendingSaveDraft.value)
        editor.discardConfirmation().assertAbsent()

        repository.saveGate?.complete(Unit)
        robot.waitUntil(5_000) { navigator.current == Screen.Home }
        assertEquals(Screen.Home, navigator.current)
        robot.waitUntil(5_000) { viewModel.pendingSaveDraft.value == null }
        assertNull(viewModel.pendingSaveDraft.value)
        assertNull(viewModel.mutationState.value.completion)

        home.assertShown()

        // A later editor must not consume an already handled Saved value.
        home.newContact()
        editor.awaitNewContact()
        robot.waitForIdle()
        assertEquals(Screen.Edit(null), navigator.current)

        // Even an unconsumed result from elsewhere is not this editor's result.
        viewModel.save(
            null,
            ContactDraft(
                name = "Saved elsewhere",
                operationId = "another-editor",
            ),
        )
        robot.waitUntil { viewModel.mutationState.value.savedId != null }
        robot.pressBack()
        robot.waitUntil { navigator.current == Screen.Home }
        home.assertShown()
        home.newContact()
        editor.awaitNewContact()
        robot.waitForIdle()
        assertEquals(Screen.Edit(null), navigator.current)
    }

    @Test
    fun dirtyEditBackShowsDiscardDialogCancelKeepsDraftAndDiscardPopsWithoutSaving() {
        home.newContact()
        editor.awaitNewContact()
        editor.awaitNameField()

        editor.enterName("Unsaved Person")
        robot.waitForIdle()

        // Back when dirty opens Discard confirmation dialog.
        robot.pressBack()
        editor.discardConfirmation().awaitVisible()
        editor.discardConfirmation().assertConfirmDisplayed()
        editor.discardConfirmation().assertCancelDisplayed()

        // Hardware Call shortcut must not save while Discard dialog is open.
        robot.pressKey(KeyEvent.KEYCODE_CALL)
        assertNull("Call must be suppressed while Discard dialog is open", repository.lastDraft)

        // Cancel dismisses dialog and keeps unsaved text.
        editor.discardConfirmation().cancel()
        editor.discardConfirmation().awaitDismissed()
        assertEquals(Screen.Edit(null), navigator.current)
        editor.assertName("Unsaved Person")

        // Back again and confirm Discard -> returns to Home without saving.
        robot.pressBack()
        editor.discardConfirmation().awaitVisible()
        editor.discardConfirmation().confirm()
        home.awaitContact("Alice Smith")
        assertEquals(Screen.Home, navigator.current)
        assertNull("Discarded draft must not be saved", repository.lastDraft)
    }

    @Test
    fun cleanEditBackPopsImmediatelyWithoutDiscardDialog() {
        home.newContact()
        editor.awaitNewContact()
        assertEquals(Screen.Edit(null), navigator.current)

        robot.pressBack()
        home.awaitContact("Alice Smith")
        assertEquals(Screen.Home, navigator.current)
        editor.discardConfirmation().assertAbsent()
    }

    @Test
    fun saveFailureShowsErrorAndStaysOnEditUntilRetrySucceeds() {
        repository.failNextSave = true

        home.newContact()
        editor.awaitNewContact()
        editor.awaitNameField()

        editor.enterName("Retry Contact")
        robot.waitForIdle()

        editor.saveWithOk()
        editor.awaitSaveError()
        assertEquals(Screen.Edit(null), navigator.current)

        // Second attempt succeeds and returns to Home.
        editor.saveWithOk()
        home.awaitContact("Retry Contact")
        assertEquals(Screen.Home, navigator.current)
        assertEquals("Retry Contact", repository.lastDraft?.name)
    }

    @Test
    fun activityRecreationPreservesUnsavedNewContactDraft() {
        home.newContact()
        editor.awaitNewContact()
        editor.awaitNameField()

        editor.enterName("Draft Survivor")
        editor.enterPhone("0455 000 111")
        robot.waitForIdle()

        robot.recreateActivity()
        editor.awaitNewContact()
        editor.awaitNameField()

        editor.assertName("Draft Survivor")
        editor.assertPhone("0455 000 111")
    }
}
