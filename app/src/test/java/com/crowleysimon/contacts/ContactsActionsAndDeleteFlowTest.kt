package com.crowleysimon.contacts

import android.Manifest
import android.content.Intent
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.testing.robots.NavigatorRobot
import com.crowleysimon.contacts.testing.robots.StartedIntentRobot
import com.crowleysimon.contacts.data.toSavedJson
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.ui.ContactsViewModel
import com.crowleysimon.contacts.ui.MutationCompletion
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.contacts.ui.screens.actions.ActionsRoute
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w360dp-h800dp")
@RunWith(RobolectricTestRunner::class)
class ContactsActionsAndDeleteFlowTest {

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
    private val intents get() = StartedIntentRobot { robot.nextStartedActivity() }

    private val home get() = robot.home
    private val detail get() = robot.detail
    private val actions get() = robot.actions
    private val editor get() = robot.edit

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(
                ContactFixtures.alice(),
                ContactFixtures.zaraParker(),
                ContactFixtures.noPhonePerson(),
            ),
        )
        home.awaitText("Alice Smith", substring = true)
    }

    @Test
    fun actionsCallAndMessageDispatchDialAndSmsIntentsViaKeypad() {
        // Open Actions for Alice Smith (row 0).
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitText("Add to favourites")
        navigation.assertActions(1L)


        // D-pad Down twice from row 0 to Message (index 2) and press hardware Call key -> chooses selected item.
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.pressKey(KeyEvent.KEYCODE_CALL)
        intents.assertSms()

        // Shortcut 2 -> Call (ACTION_DIAL)
        robot.pressKey(KeyEvent.KEYCODE_2)
        intents.assertDial("0400")

        // Shortcut 3 -> Message (ACTION_SENDTO smsto:)
        robot.pressKey(KeyEvent.KEYCODE_3)
        intents.assertSms("0400")
    }

    @Test
    fun favouriteToggleRoundTripReordersHomeList() {
        // Row 2 is Zara Parker (index 2 after Alice, No Phone Person? Wait: alphabetical: Alice, No Phone Person, Zara).
        // Select Zara Parker (row index 2).
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        home.awaitText("Zara Parker", substring = true)
        actions.awaitText("Add to favourites")
        navigation.assertActions(2L)

        // Activate row 0 (Add to favourites) via OK -> pops to Home, Zara now sorts first.
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        home.awaitText("3 contacts", substring = true)
        navigation.assertHome()
        assertEquals(2L to true, repository.lastFavorite)

        // Open row 1 (shortcut 1) -> must now be Zara Parker (id = 2).
        robot.pressKey(KeyEvent.KEYCODE_1)
        detail.awaitText("0400 555 666")
        navigation.assertDetail(2L)

        // Open Actions from Detail -> shows "Remove from favourites".
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitText("Remove from favourites")
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        detail.awaitText("0400 555 666")
        navigation.assertDetail(2L)
        assertEquals(2L to false, repository.lastFavorite)
    }

    @Test
    fun backDuringFavoriteWriteStaysOnActionsUntilCompletion() {
        robot.pressKey(KeyEvent.KEYCODE_1)
        detail.awaitText("0400 111 222")
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitText("Add to favourites")
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        repository.favoriteGate = gate

        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        actions.pressBack()
        actions.waitUntil { repository.lastFavorite == 1L to true }
        navigation.assertActions(1L)
        // An immediately repeated Back is still blocked until this route applies
        // Favorite, and cannot fall through to Home when completion arrives.
        actions.pressBack()
        navigation.assertActions(1L)

        gate.complete(Unit)
        detail.awaitText("0400 111 222")
        navigation.assertDetail(1L)
        assertEquals(1L to true, repository.lastFavorite)
    }

    @Test
    fun deleteFromDetailActionsCancelKeepsContactAndConfirmPopsToRoot() {
        // Home -> Detail(1) -> Actions(1)
        robot.pressKey(KeyEvent.KEYCODE_1)
        detail.awaitText("0400 111 222")
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitText("Add to favourites")
        navigation.assertActions(1L)

        // Shortcut 5 -> Delete -> ConfirmDialog
        robot.pressKey(KeyEvent.KEYCODE_5)
        actions.deleteConfirmation().awaitVisible()
        actions.assertTextDisplayed("Delete contact")
        actions.assertTextDisplayed("Cancel")

        // Cancel dismisses dialog and leaves contact intact.
        actions.deleteConfirmation().cancel()
        actions.deleteConfirmation().awaitDismissed()
        navigation.assertActions(1L)
        assertNull(repository.lastDeletedId)

        // Trigger Delete again and confirm -> popToRoot returns to Home (not Detail(1)).
        robot.pressKey(KeyEvent.KEYCODE_5)
        actions.deleteConfirmation().awaitVisible()
        actions.deleteConfirmation().confirmWithText("Delete contact")
        home.awaitText("2 contacts", substring = true)
        assertEquals(1L, repository.lastDeletedId)
        navigation.assertHome()
    }

    @Test
    fun unrelatedErrorAndNullCompletionsDoNotTrapBackOnActions() {
        robot.pressKey(KeyEvent.KEYCODE_1)
        detail.awaitText("0400 111 222")
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitText("Add to favourites")
        val viewModel = robot.viewModel<ContactsViewModel>()
        viewModel.viewModelScope.launch {
            viewModel.contactState(2L).collect()
        }
        actions.waitForIdle() // Resolve Zara, without selecting her on this Actions route.
        repository.failNextFavorite = true
        viewModel.setFavorite(2L, true) // This route still displays Alice.
        actions.waitUntil { viewModel.mutationState.value.error }
        navigation.assertActions(1L)
        actions.pressBack()
        navigation.assertDetail(1L)

        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitText("Add to favourites")
        assertTrue(viewModel.mutationState.value.error)
        viewModel.clearMutation() // The null rest state is not a local write.
        actions.pressBack()
        navigation.assertDetail(1L)
    }

    @Test
    fun unrelatedFavoriteWriteDoesNotTrapBackOnActions() {
        robot.pressKey(KeyEvent.KEYCODE_1)
        detail.awaitText("0400 111 222")
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitText("Add to favourites")
        val viewModel = robot.viewModel<ContactsViewModel>()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        repository.favoriteGate = gate
        viewModel.viewModelScope.launch {
            viewModel.contactState(2L).collect()
        }
        actions.waitForIdle() // Resolve Zara, without selecting her on this Actions route.
        viewModel.setFavorite(2L, true) // Another route's pending mutation.
        actions.waitUntil { viewModel.mutationState.value.inFlight }

        actions.pressBack()
        navigation.assertDetail(1L)
        gate.complete(Unit)
    }

    @Test
    fun unrelatedSavedResultDoesNotTrapBackOnActions() {
        robot.pressKey(KeyEvent.KEYCODE_1)
        detail.awaitText("0400 111 222")
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitText("Add to favourites")
        val viewModel = robot.viewModel<ContactsViewModel>()
        viewModel.save(null, ContactDraft(name = "Saved elsewhere", operationId = "other-editor"))
        actions.waitUntil { viewModel.mutationState.value.savedId != null }
        navigation.assertActions(1L)

        actions.pressBack()
        navigation.assertDetail(1L)
        assertEquals(MutationCompletion.Saved, viewModel.mutationState.value.completion)
    }

    @Test
    fun recreatedActionsSuppressWritesUntilThePendingLookupCompletes() {
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitText("Add to favourites")
        val saved = contact(id = 1, name = "Alice Smith", phone = "0400 111 222").toSavedJson()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        repository.contactGate = gate
        // Model process restoration with a new ViewModel, not a configuration-only
        // recreation that retains the old ViewModel's still-fresh shared observation.
        val restored = ContactsViewModel(
            repository,
            SavedStateHandle(mapOf("contacts.detail.1.legacy" to saved)),
        )
        robot.onActivity { activity ->
            activity.setContent {
                ContactsTheme {
                    ActionsRoute(
                        id = 1L,
                        lookupKey = null,
                        viewModel = restored,
                        navigator = navigator,
                        controller = AppController(navigator),
                    )
                }
            }
        }
        actions.awaitText("Resolving contact. Writes are temporarily unavailable.")
        robot.pressKey(KeyEvent.KEYCODE_1)
        robot.pressKey(KeyEvent.KEYCODE_5)
        robot.pressKey(KeyEvent.KEYCODE_CALL)
        assertNull(repository.lastFavorite)
        assertNull(repository.lastDeletedId)
        actions.deleteConfirmation().assertAbsent()
        navigation.assertActions(1L)

        gate.complete(Unit)
        actions.awaitText("Add to favourites")
        actions.assertTextAbsent("Resolving contact. Writes are temporarily unavailable.")
    }

    @Test
    fun contactWithoutPhoneOmitsCallAndMessageInActions() {
        // Row index 1 is "No Phone Person" (id = 3).
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitText("No Phone Person", substring = true)
        actions.awaitText("Add to favourites")
        navigation.assertActions(3L)

        actions.assertTextDisplayed("Edit")
        actions.assertTextDisplayed("Delete")
        assertFalse(actions.contentDescriptionExists(", Call", substring = true))
        assertFalse(actions.textExists("Message"))

        // Shortcut 2 goes straight to Edit (skipping omitted Call and Message).
        robot.pressKey(KeyEvent.KEYCODE_2)
        editor.awaitText("Edit contact")
        navigation.assertEditor(3L)
    }

    @Test
    fun favoriteAndDeleteFailuresShowErrorAndStayOnActions() {
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitText("Add to favourites")
        navigation.assertActions(1L)

        repository.failNextFavorite = true
        robot.pressKey(KeyEvent.KEYCODE_1)
        actions.awaitText("Could not change the contact")
        navigation.assertActions(1L)

        repository.failNextDelete = true
        robot.pressKey(KeyEvent.KEYCODE_5)
        actions.deleteConfirmation().awaitVisible()
        actions.deleteConfirmation().confirmWithText("Delete contact")
        actions.deleteConfirmation().awaitDismissed()
        actions.assertTextDisplayed("Could not change the contact")
        navigation.assertActions(1L)
    }
}
