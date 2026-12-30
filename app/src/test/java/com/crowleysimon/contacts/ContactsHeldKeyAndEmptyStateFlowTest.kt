package com.crowleysimon.contacts

import android.Manifest
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.contacts.testing.awaitText
import com.crowleysimon.contacts.testing.holdKey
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
class ContactsHeldKeyAndEmptyStateFlowTest {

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
            listOf(contact(id = 1, name = "Alice Smith", phone = "0400 111 222", starred = true)),
        )
        composeRule.awaitText("Alice Smith", substring = true)
    }

    @Test
    fun heldHardwareShortcutsPushOnlySingleDestination() {
        // Held Call stream (DOWN 0..3, UP) -> single Edit screen.
        composeRule.holdKey(KeyEvent.KEYCODE_CALL, repeats = 3)
        composeRule.awaitText("New contact")
        assertEquals(Screen.Edit(null), navigator.current)
        composeRule.pressBack()
        composeRule.awaitText("Alice Smith", substring = true)
        assertEquals(Screen.Home, navigator.current)

        // Held * stream -> single Actions screen.
        composeRule.holdKey(KeyEvent.KEYCODE_STAR, repeats = 3)
        composeRule.awaitText("Remove from favourites")
        assertEquals(Screen.Actions(1L), navigator.current)
        composeRule.pressBack()
        composeRule.awaitText("Alice Smith", substring = true)
        assertEquals(Screen.Home, navigator.current)

        // Held # stream -> single Search screen.
        composeRule.holdKey(KeyEvent.KEYCODE_POUND, repeats = 3)
        composeRule.awaitText("Name or number")
        assertEquals(Screen.Search, navigator.current)
        composeRule.pressBack()
        composeRule.awaitText("Alice Smith", substring = true)
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun heldCallOnDetailLaunchesOnlySingleDialIntent() {
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.awaitText("0400 111 222")
        assertEquals(Screen.Detail(1L), navigator.current)

        composeRule.holdKey(KeyEvent.KEYCODE_CALL, repeats = 3)

        val shadowActivity = Shadows.shadowOf(composeRule.activity)
        val firstIntent = shadowActivity.nextStartedActivity
        assertNotNull("Held Call must launch one ACTION_DIAL", firstIntent)
        assertEquals(Intent.ACTION_DIAL, firstIntent.action)
        assertNull("Held Call repeats must not launch duplicate dial intents", shadowActivity.nextStartedActivity)
    }

    @Test
    fun heldDigitInSearchFieldInsertsOnlyOneDigit() {
        composeRule.pressKey(KeyEvent.KEYCODE_POUND)
        composeRule.awaitText("Name or number")

        composeRule.holdKey(KeyEvent.KEYCODE_2, repeats = 3)
        composeRule.onNodeWithTag("search-field").assertTextContains("2")
        // Verify it did NOT insert "2222": Alice Smith still matches "2" (T9 for A),
        // whereas "2222" would show "No contacts match".
        composeRule.awaitText("Alice Smith", substring = true)
    }

    @Test
    fun emptyContactsListHidesActionsAndStillAllowsNewAndSearch() {
        repository.seed(emptyList())
        composeRule.awaitText("No contacts yet")
        composeRule.onNodeWithText("Press Call to add one, or # to search").assertIsDisplayed()

        // * is inert when there are no contacts.
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        assertEquals(Screen.Home, navigator.current)

        // Call still opens New contact.
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        composeRule.awaitText("New contact")
        assertEquals(Screen.Edit(null), navigator.current)
        composeRule.pressBack()
        composeRule.awaitText("No contacts yet")

        // # still opens Search.
        composeRule.pressKey(KeyEvent.KEYCODE_POUND)
        composeRule.awaitText("Name or number")
        assertEquals(Screen.Search, navigator.current)
    }
}
