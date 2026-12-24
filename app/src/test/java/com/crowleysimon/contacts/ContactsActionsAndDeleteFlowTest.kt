package com.crowleysimon.contacts

import android.Manifest
import android.content.Intent
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.contacts.data.toSavedJson
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.testing.awaitText
import com.crowleysimon.contacts.testing.awaitTextGone
import com.crowleysimon.contacts.testing.permissionsRule
import com.crowleysimon.contacts.testing.pressBack
import com.crowleysimon.contacts.testing.pressKey
import com.crowleysimon.contacts.ui.ContactsViewModel
import com.crowleysimon.contacts.ui.MutationCompletion
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.contacts.ui.screens.actions.ActionsRoute
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
                contact(id = 1, name = "Alice Smith", phone = "0400 111 222"),
                contact(id = 2, name = "Zara Parker", phone = "0400 555 666"),
                contact(id = 3, name = "No Phone Person", phone = ""),
            ),
        )
        composeRule.awaitText("Alice Smith", substring = true)
    }

    @Test
    fun actionsCallAndMessageDispatchDialAndSmsIntentsViaKeypad() {
        // Open Actions for Alice Smith (row 0).
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Add to favourites")
        assertEquals(Screen.Actions(1L), navigator.current)

        val shadowActivity = Shadows.shadowOf(composeRule.activity)

        // D-pad Down twice from row 0 to Message (index 2) and press hardware Call key -> chooses selected item.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        val callKeySms = shadowActivity.nextStartedActivity
        assertNotNull("Hardware Call on selected Message row must launch ACTION_SENDTO", callKeySms)
        assertEquals(Intent.ACTION_SENDTO, callKeySms.action)
        assertTrue(callKeySms.dataString.orEmpty().startsWith("smsto:"))

        // Shortcut 2 -> Call (ACTION_DIAL)
        composeRule.pressKey(KeyEvent.KEYCODE_2)
        val dialIntent = shadowActivity.nextStartedActivity
        assertNotNull("Shortcut 2 on Actions must launch ACTION_DIAL", dialIntent)
        assertEquals(Intent.ACTION_DIAL, dialIntent.action)
        assertTrue(dialIntent.dataString.orEmpty().contains("0400"))

        // Shortcut 3 -> Message (ACTION_SENDTO smsto:)
        composeRule.pressKey(KeyEvent.KEYCODE_3)
        val smsIntent = shadowActivity.nextStartedActivity
        assertNotNull("Shortcut 3 on Actions must launch ACTION_SENDTO", smsIntent)
        assertEquals(Intent.ACTION_SENDTO, smsIntent.action)
        assertTrue(smsIntent.dataString.orEmpty().startsWith("smsto:"))
        assertTrue(smsIntent.dataString.orEmpty().contains("0400"))
    }

    @Test
    fun favouriteToggleRoundTripReordersHomeList() {
        // Row 2 is Zara Parker (index 2 after Alice, No Phone Person? Wait: alphabetical: Alice, No Phone Person, Zara).
        // Select Zara Parker (row index 2).
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Zara Parker", substring = true)
        composeRule.awaitText("Add to favourites")
        assertEquals(Screen.Actions(2L), navigator.current)

        // Activate row 0 (Add to favourites) via OK -> pops to Home, Zara now sorts first.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.awaitText("3 contacts", substring = true)
        assertEquals(Screen.Home, navigator.current)
        assertEquals(2L to true, repository.lastFavorite)

        // Open row 1 (shortcut 1) -> must now be Zara Parker (id = 2).
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.awaitText("0400 555 666")
        assertEquals(Screen.Detail(2L), navigator.current)

        // Open Actions from Detail -> shows "Remove from favourites".
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Remove from favourites")
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.awaitText("0400 555 666")
        assertEquals(Screen.Detail(2L), navigator.current)
        assertEquals(2L to false, repository.lastFavorite)
    }

    @Test
    fun backDuringFavoriteWriteStaysOnActionsUntilCompletion() {
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.awaitText("0400 111 222")
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Add to favourites")
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        repository.favoriteGate = gate

        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.pressBack()
        composeRule.waitUntil { repository.lastFavorite == 1L to true }
        assertEquals(Screen.Actions(1L), navigator.current)
        // An immediately repeated Back is still blocked until this route applies
        // Favorite, and cannot fall through to Home when completion arrives.
        composeRule.pressBack()
        assertEquals(Screen.Actions(1L), navigator.current)

        gate.complete(Unit)
        composeRule.awaitText("0400 111 222")
        assertEquals(Screen.Detail(1L), navigator.current)
        assertEquals(1L to true, repository.lastFavorite)
    }

    @Test
    fun deleteFromDetailActionsCancelKeepsContactAndConfirmPopsToRoot() {
        // Home -> Detail(1) -> Actions(1)
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.awaitText("0400 111 222")
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Add to favourites")
        assertEquals(Screen.Actions(1L), navigator.current)

        // Shortcut 5 -> Delete -> ConfirmDialog
        composeRule.pressKey(KeyEvent.KEYCODE_5)
        composeRule.awaitText("Delete contact?")
        composeRule.onNodeWithText("Delete contact").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed()

        // Cancel dismisses dialog and leaves contact intact.
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.awaitTextGone("Delete contact?")
        assertEquals(Screen.Actions(1L), navigator.current)
        assertNull(repository.lastDeletedId)

        // Trigger Delete again and confirm -> popToRoot returns to Home (not Detail(1)).
        composeRule.pressKey(KeyEvent.KEYCODE_5)
        composeRule.awaitText("Delete contact?")
        composeRule.onNodeWithText("Delete contact").performClick()
        composeRule.awaitText("2 contacts", substring = true)
        assertEquals(1L, repository.lastDeletedId)
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun unrelatedErrorAndNullCompletionsDoNotTrapBackOnActions() {
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.awaitText("0400 111 222")
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Add to favourites")
        lateinit var viewModel: ContactsViewModel
        composeRule.activityRule.scenario.onActivity {
            viewModel = androidx.lifecycle.ViewModelProvider(it)[ContactsViewModel::class.java]
        }
        viewModel.viewModelScope.launch {
            viewModel.contactState(2L).collect()
        }
        composeRule.waitForIdle() // Resolve Zara, without selecting her on this Actions route.
        repository.failNextFavorite = true
        viewModel.setFavorite(2L, true) // This route still displays Alice.
        composeRule.waitUntil { viewModel.mutationState.value.error }
        assertEquals(Screen.Actions(1L), navigator.current)
        composeRule.pressBack()
        assertEquals(Screen.Detail(1L), navigator.current)

        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Add to favourites")
        assertTrue(viewModel.mutationState.value.error)
        viewModel.clearMutation() // The null rest state is not a local write.
        composeRule.pressBack()
        assertEquals(Screen.Detail(1L), navigator.current)
    }

    @Test
    fun unrelatedFavoriteWriteDoesNotTrapBackOnActions() {
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.awaitText("0400 111 222")
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Add to favourites")
        lateinit var viewModel: ContactsViewModel
        composeRule.activityRule.scenario.onActivity {
            viewModel = androidx.lifecycle.ViewModelProvider(it)[ContactsViewModel::class.java]
        }
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        repository.favoriteGate = gate
        viewModel.viewModelScope.launch {
            viewModel.contactState(2L).collect()
        }
        composeRule.waitForIdle() // Resolve Zara, without selecting her on this Actions route.
        viewModel.setFavorite(2L, true) // Another route's pending mutation.
        composeRule.waitUntil { viewModel.mutationState.value.inFlight }

        composeRule.pressBack()
        assertEquals(Screen.Detail(1L), navigator.current)
        gate.complete(Unit)
    }

    @Test
    fun unrelatedSavedResultDoesNotTrapBackOnActions() {
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.awaitText("0400 111 222")
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Add to favourites")
        lateinit var viewModel: ContactsViewModel
        composeRule.activityRule.scenario.onActivity {
            viewModel = androidx.lifecycle.ViewModelProvider(it)[ContactsViewModel::class.java]
        }
        viewModel.save(null, ContactDraft(name = "Saved elsewhere", operationId = "other-editor"))
        composeRule.waitUntil { viewModel.mutationState.value.savedId != null }
        assertEquals(Screen.Actions(1L), navigator.current)

        composeRule.pressBack()
        assertEquals(Screen.Detail(1L), navigator.current)
        assertEquals(MutationCompletion.Saved, viewModel.mutationState.value.completion)
    }

    @Test
    fun recreatedActionsSuppressWritesUntilThePendingLookupCompletes() {
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Add to favourites")
        val saved = contact(id = 1, name = "Alice Smith", phone = "0400 111 222").toSavedJson()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        repository.contactGate = gate
        // Model process restoration with a new ViewModel, not a configuration-only
        // recreation that retains the old ViewModel's still-fresh shared observation.
        val restored = ContactsViewModel(
            repository,
            SavedStateHandle(mapOf("contacts.detail.1.legacy" to saved)),
        )
        composeRule.activityRule.scenario.onActivity { activity ->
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
        composeRule.awaitText("Resolving contact. Writes are temporarily unavailable.")
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.pressKey(KeyEvent.KEYCODE_5)
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        assertNull(repository.lastFavorite)
        assertNull(repository.lastDeletedId)
        composeRule.onNodeWithText("Delete contact?").assertDoesNotExist()
        assertEquals(Screen.Actions(1L), navigator.current)

        gate.complete(Unit)
        composeRule.awaitText("Add to favourites")
        composeRule.onNodeWithText("Resolving contact. Writes are temporarily unavailable.")
            .assertDoesNotExist()
    }

    @Test
    fun contactWithoutPhoneOmitsCallAndMessageInActions() {
        // Row index 1 is "No Phone Person" (id = 3).
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("No Phone Person", substring = true)
        composeRule.awaitText("Add to favourites")
        assertEquals(Screen.Actions(3L), navigator.current)

        composeRule.onNodeWithText("Edit").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithContentDescription(", Call", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(composeRule.onAllNodesWithText("Message").fetchSemanticsNodes().isEmpty())

        // Shortcut 2 goes straight to Edit (skipping omitted Call and Message).
        composeRule.pressKey(KeyEvent.KEYCODE_2)
        composeRule.awaitText("Edit contact")
        assertEquals(Screen.Edit(3L), navigator.current)
    }

    @Test
    fun favoriteAndDeleteFailuresShowErrorAndStayOnActions() {
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Add to favourites")
        assertEquals(Screen.Actions(1L), navigator.current)

        repository.failNextFavorite = true
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.awaitText("Could not change the contact")
        assertEquals(Screen.Actions(1L), navigator.current)

        repository.failNextDelete = true
        composeRule.pressKey(KeyEvent.KEYCODE_5)
        composeRule.awaitText("Delete contact?")
        composeRule.onNodeWithText("Delete contact").performClick()
        composeRule.awaitTextGone("Delete contact?")
        composeRule.onNodeWithText("Could not change the contact").assertIsDisplayed()
        assertEquals(Screen.Actions(1L), navigator.current)
    }
}
