package com.crowleysimon.contacts

import android.Manifest
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.contacts.testing.awaitText
import com.crowleysimon.contacts.testing.awaitTextGone
import com.crowleysimon.contacts.testing.permissionsRule
import com.crowleysimon.contacts.testing.pressBack
import com.crowleysimon.contacts.testing.pressKey
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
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
        composeRule.awaitText("No favourites yet")
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)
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
        // Alphabetical on All: Alice (0), No Phone Person (1), Zara Parker (2).
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Zara Parker", substring = true)
        composeRule.awaitText("Add to favourites")
        assertEquals(Screen.Actions(2L), navigator.current)

        // Activate row 0 (Add to favourites) via OK -> pops to Home (All tab).
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.awaitText("3 contacts", substring = true)
        assertEquals(Screen.Home, navigator.current)
        assertEquals(2L to true, repository.lastFavorite)

        // Switch to Favourites -> Zara Parker appears at speed-dial slot 1.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_LEFT)
        composeRule.awaitText("1 Zara Parker", substring = true)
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

        // Return to Favourites -> Zara is removed and empty state shows cleanly.
        composeRule.pressBack()
        composeRule.awaitText("No favourites yet")
    }

    @Test
    fun deleteFromDetailActionsCancelKeepsContactAndConfirmPopsToRoot() {
        // Home (All) -> Detail(1) via OK -> Actions(1) via *.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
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

        // Trigger Delete again and confirm -> popToRoot returns to Home (All tab, 2 remaining).
        composeRule.pressKey(KeyEvent.KEYCODE_5)
        composeRule.awaitText("Delete contact?")
        composeRule.onNodeWithText("Delete contact").performClick()
        composeRule.awaitText("2 contacts", substring = true)
        assertEquals(1L, repository.lastDeletedId)
        assertEquals(Screen.Home, navigator.current)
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
