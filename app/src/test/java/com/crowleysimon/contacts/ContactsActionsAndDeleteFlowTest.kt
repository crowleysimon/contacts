package com.crowleysimon.contacts

import android.Manifest
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.data.toSavedJson
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.ui.ContactsViewModel
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.MutationCompletion
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.contacts.ui.screens.actions.ActionsRoute
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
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

    private val home get() = robot.home
    private val detail get() = robot.detail
    private val actions get() = robot.actions
    private val editor get() = robot.edit
    private val intents get() = robot.intents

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
        home.awaitNoFavourites()
        home.switchToAllTab()
        home.awaitContact("Alice Smith")
    }

    @Test
    fun actionsCallAndMessageDispatchDialAndSmsIntentsViaKeypad() {
        // Open Actions for Alice Smith (row 0).
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitFavoriteAction()
        assertEquals(Screen.Actions(1L), navigator.current)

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
        // Row 2 is Zara Parker (alphabetical: Alice, No Phone Person, Zara).
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        home.awaitContact("Zara Parker")
        actions.awaitFavoriteAction()
        assertEquals(Screen.Actions(2L), navigator.current)

        // Activate row 0 (Add to favourites) via OK -> pops to Home (All tab).
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        home.awaitContactCount(3)
        assertEquals(Screen.Home, navigator.current)
        assertEquals(2L to true, repository.lastFavorite)

        // Switch to Favourites -> Zara Parker appears at speed-dial slot 1.
        home.switchToFavouritesTab()
        home.awaitContact("1 Zara Parker")
        robot.pressKey(KeyEvent.KEYCODE_1)
        detail.awaitPhone("0400 555 666")
        assertEquals(Screen.Detail(2L), navigator.current)

        // Open Actions from Detail -> shows "Remove from favourites".
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitFavoriteAction(favorited = true)
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        detail.awaitPhone("0400 555 666")
        assertEquals(Screen.Detail(2L), navigator.current)
        assertEquals(2L to false, repository.lastFavorite)

        // Return to Favourites -> Zara is removed and empty state shows cleanly.
        robot.pressBack()
        home.awaitNoFavourites()
    }

    @Test
    fun backDuringFavoriteWriteStaysOnActionsUntilCompletion() {
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        detail.awaitPhone("0400 111 222")
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitFavoriteAction()
        val gate = CompletableDeferred<Unit>()
        repository.favoriteGate = gate

        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.pressBack()
        robot.waitUntil { repository.lastFavorite == 1L to true }
        assertEquals(Screen.Actions(1L), navigator.current)
        // An immediately repeated Back is still blocked until this route applies
        // Favorite, and cannot fall through to Home when completion arrives.
        robot.pressBack()
        assertEquals(Screen.Actions(1L), navigator.current)

        gate.complete(Unit)
        detail.awaitPhone("0400 111 222")
        assertEquals(Screen.Detail(1L), navigator.current)
        assertEquals(1L to true, repository.lastFavorite)
    }

    @Test
    fun deleteFromDetailActionsCancelKeepsContactAndConfirmPopsToRoot() {
        // Home (All) -> Detail(1) via OK -> Actions(1) via *.
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        detail.awaitPhone("0400 111 222")
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitFavoriteAction()
        assertEquals(Screen.Actions(1L), navigator.current)

        // Shortcut 5 -> Delete -> ConfirmDialog
        robot.pressKey(KeyEvent.KEYCODE_5)
        actions.deleteConfirmation().awaitVisible()
        actions.deleteConfirmation().assertConfirmDisplayed()
        actions.deleteConfirmation().assertCancelDisplayed()

        // Cancel dismisses dialog and leaves contact intact.
        actions.deleteConfirmation().cancel()
        actions.deleteConfirmation().awaitDismissed()
        assertEquals(Screen.Actions(1L), navigator.current)
        assertNull(repository.lastDeletedId)

        // Trigger Delete again and confirm -> popToRoot returns to Home (not Detail(1)).
        robot.pressKey(KeyEvent.KEYCODE_5)
        actions.deleteConfirmation().awaitVisible()
        actions.deleteConfirmation().confirm()
        home.awaitContactCount(2)
        assertEquals(1L, repository.lastDeletedId)
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun unrelatedErrorAndNullCompletionsDoNotTrapBackOnActions() {
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        detail.awaitPhone("0400 111 222")
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitFavoriteAction()
        val viewModel = robot.viewModel<ContactsViewModel>()
        viewModel.viewModelScope.launch {
            viewModel.contactState(2L).collect()
        }
        robot.waitForIdle() // Resolve Zara, without selecting her on this Actions route.
        repository.failNextFavorite = true
        viewModel.setFavorite(2L, true) // This route still displays Alice.
        robot.waitUntil { viewModel.mutationState.value.error }
        assertEquals(Screen.Actions(1L), navigator.current)
        robot.pressBack()
        assertEquals(Screen.Detail(1L), navigator.current)

        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitFavoriteAction()
        assertTrue(viewModel.mutationState.value.error)
        viewModel.clearMutation() // The null rest state is not a local write.
        robot.pressBack()
        assertEquals(Screen.Detail(1L), navigator.current)
    }

    @Test
    fun unrelatedFavoriteWriteDoesNotTrapBackOnActions() {
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        detail.awaitPhone("0400 111 222")
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitFavoriteAction()
        val viewModel = robot.viewModel<ContactsViewModel>()
        val gate = CompletableDeferred<Unit>()
        repository.favoriteGate = gate
        viewModel.viewModelScope.launch {
            viewModel.contactState(2L).collect()
        }
        robot.waitForIdle() // Resolve Zara, without selecting her on this Actions route.
        viewModel.setFavorite(2L, true) // Another route's pending mutation.
        robot.waitUntil { viewModel.mutationState.value.inFlight }

        robot.pressBack()
        assertEquals(Screen.Detail(1L), navigator.current)
        gate.complete(Unit)
    }

    @Test
    fun unrelatedSavedResultDoesNotTrapBackOnActions() {
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        detail.awaitPhone("0400 111 222")
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitFavoriteAction()
        val viewModel = robot.viewModel<ContactsViewModel>()
        viewModel.save(null, ContactDraft(name = "Saved elsewhere", operationId = "other-editor"))
        robot.waitUntil { viewModel.mutationState.value.savedId != null }
        assertEquals(Screen.Actions(1L), navigator.current)

        robot.pressBack()
        assertEquals(Screen.Detail(1L), navigator.current)
        assertEquals(MutationCompletion.Saved, viewModel.mutationState.value.completion)
    }

    @Test
    fun recreatedActionsSuppressWritesUntilThePendingLookupCompletes() {
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitFavoriteAction()
        val saved = contact(id = 1, name = "Alice Smith", phone = "0400 111 222").toSavedJson()
        val gate = CompletableDeferred<Unit>()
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
        actions.awaitResolvingWritesDisabled()
        robot.pressKey(KeyEvent.KEYCODE_1)
        robot.pressKey(KeyEvent.KEYCODE_5)
        robot.pressKey(KeyEvent.KEYCODE_CALL)
        assertNull(repository.lastFavorite)
        assertNull(repository.lastDeletedId)
        actions.deleteConfirmation().assertAbsent()
        assertEquals(Screen.Actions(1L), navigator.current)

        gate.complete(Unit)
        actions.awaitFavoriteAction()
        robot.composeRule.onNodeWithText("Resolving contact. Writes are temporarily unavailable.")
            .assertDoesNotExist()
    }

    @Test
    fun contactWithoutPhoneOmitsCallAndMessageInActions() {
        // Row index 1 is "No Phone Person" (id = 3).
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitContactHeader("No Phone Person")
        actions.awaitFavoriteAction()
        assertEquals(Screen.Actions(3L), navigator.current)

        robot.composeRule.onNodeWithText("Edit").assertIsDisplayed()
        robot.composeRule.onNodeWithText("Delete").assertIsDisplayed()
        assertFalse(
            robot.composeRule.onAllNodesWithContentDescription(", Call", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )
        assertFalse(
            robot.composeRule.onAllNodesWithText("Message").fetchSemanticsNodes().isNotEmpty(),
        )

        // Shortcut 2 goes straight to Edit (skipping omitted Call and Message).
        robot.pressKey(KeyEvent.KEYCODE_2)
        editor.awaitEditContact()
        assertEquals(Screen.Edit(3L), navigator.current)
    }

    @Test
    fun favoriteAndDeleteFailuresShowErrorAndStayOnActions() {
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitFavoriteAction()
        assertEquals(Screen.Actions(1L), navigator.current)

        repository.failNextFavorite = true
        robot.pressKey(KeyEvent.KEYCODE_1)
        actions.awaitError()
        assertEquals(Screen.Actions(1L), navigator.current)

        repository.failNextDelete = true
        robot.pressKey(KeyEvent.KEYCODE_5)
        actions.deleteConfirmation().awaitVisible()
        actions.deleteConfirmation().confirm()
        actions.deleteConfirmation().awaitDismissed()
        robot.composeRule.onNodeWithText("Could not change the contact").assertIsDisplayed()
        assertEquals(Screen.Actions(1L), navigator.current)
    }
}
