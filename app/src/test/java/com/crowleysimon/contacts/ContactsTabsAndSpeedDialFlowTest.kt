package com.crowleysimon.contacts

import android.Manifest
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.crowleysimon.contacts.data.ContactsRepository
import com.crowleysimon.contacts.testing.permissionsRule
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class ContactsTabsAndSpeedDialFlowTest {
    @get:Rule(order = 0)
    val permissions = permissionsRule(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
    )

    @get:Rule(order = 1)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var repository: ContactsRepository

    private val fake get() = repository as FakeContactsRepository

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun favouritesTabIsDefaultAndNumberKeyOpensStarredContact() {
        fake.seed(
            listOf(
                contact(id = 1L, name = "Alice Smith", starred = false),
                contact(id = 2L, name = "Maya Lin", starred = true),
            ),
        )
        composeRule.awaitText("1 Maya Lin")
        assertTrue(composeRule.onAllNodesWithText("Alice Smith").fetchSemanticsNodes().isEmpty())

        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.awaitTag("detail-screen")
        assertEquals(Screen.Detail(2L), composeRule.activity.navigator.current)
    }

    @Test
    fun emptyFavouritesSwitchesToAllOnDpadRightAndTypingDigitOpensPreseededSearch() {
        fake.seed(
            listOf(
                contact(id = 1L, name = "Alice Smith", phone = "0400 111 222", starred = false),
                contact(id = 2L, name = "Zoe Parker", phone = "0400 999 888", starred = false),
            ),
        )
        composeRule.awaitText("No favourites yet")

        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)
        composeRule.awaitText("Alice Smith")
        composeRule.awaitText("Zoe Parker")

        composeRule.pressKey(KeyEvent.KEYCODE_9)
        composeRule.awaitTag("search-screen")
        assertEquals(Screen.Search, composeRule.activity.navigator.current)
        composeRule.awaitText("1 Zoe Parker")
    }

    @Test
    fun backFromDetailPreservesAllTabAndFocusedRow() {
        fake.seed(
            listOf(
                contact(id = 1L, name = "Alice Smith", starred = false),
                contact(id = 2L, name = "Zoe Parker", starred = false),
            ),
        )
        composeRule.awaitText("No favourites yet")
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)
        composeRule.awaitText("Zoe Parker")

        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.awaitTag("detail-screen")
        assertEquals(Screen.Detail(2L), composeRule.activity.navigator.current)

        composeRule.pressBack()
        composeRule.awaitTag("home-screen")
        composeRule.onNodeWithText("All").assertIsSelected()

        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitTag("actions-screen")
        assertEquals(Screen.Actions(2L), composeRule.activity.navigator.current)
    }

    @Test
    fun starringFromAllMakesContactAppearOnFavouritesAndUnstarringLastReturnsCleanly() {
        fake.seed(listOf(contact(id = 2L, name = "Zoe Parker", starred = false)))
        composeRule.awaitText("No favourites yet")
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)
        composeRule.awaitText("Zoe Parker")

        // Star via * -> OK
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitTag("actions-screen")
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.awaitTag("home-screen")

        // Switch to Favourites -> Zoe appears at slot 1
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_LEFT)
        composeRule.awaitText("1 Zoe Parker")

        // Unstar via * -> OK
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitTag("actions-screen")
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.awaitText("No favourites yet")

        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)
        composeRule.awaitText("Zoe Parker")
    }

    @Test
    fun creatingNewUnstarredContactFromFavouritesShowsInAllWithoutBreakingFavourites() {
        fake.seed(listOf(contact(id = 1L, name = "Existing", starred = false)))
        composeRule.awaitText("No favourites yet")

        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        composeRule.awaitTag("edit-screen")
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Samira")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.awaitText("No favourites yet")

        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)
        composeRule.awaitText("Samira")
    }

    @Test
    fun heldDigitOnAllTabOpensSingleSearchWithSingleDigit() {
        fake.seed(listOf(contact(id = 1L, name = "Bob", starred = false)))
        composeRule.awaitText("No favourites yet")
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)
        composeRule.awaitText("Bob")

        composeRule.holdKey(KeyEvent.KEYCODE_2, repeats = 3)
        composeRule.awaitTag("search-screen")
        composeRule.awaitText("2")
        composeRule.pressBack()
        composeRule.awaitTag("home-screen")
    }

    @Test
    fun activityRecreationPreservesAllTab() {
        fake.seed(listOf(contact(id = 1L, name = "Alice", starred = false)))
        composeRule.awaitText("No favourites yet")
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)
        composeRule.awaitText("Alice")

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        composeRule.awaitText("Alice")
        composeRule.onNodeWithText("All").assertIsSelected()
    }

    private fun AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>.awaitText(
        text: String,
    ) {
        waitUntil(5_000L) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>.awaitTag(
        tag: String,
    ) {
        waitUntil(5_000L) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>.pressKey(
        keyCode: Int,
        repeatCount: Int = 0,
    ) {
        runOnUiThread {
            activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, repeatCount))
            activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_UP, keyCode, 0))
        }
        waitForIdle()
    }

    private fun AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>.holdKey(
        keyCode: Int,
        repeats: Int = 3,
    ) {
        for (repeat in 0..repeats) {
            runOnUiThread {
                activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, repeat))
            }
            waitForIdle()
        }
        runOnUiThread {
            activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_UP, keyCode, 0))
        }
        waitForIdle()
    }

    private fun AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>.pressBack() {
        activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitForIdle()
    }
}
