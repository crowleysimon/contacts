package com.crowleysimon.contacts

import android.Manifest
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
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
class ContactsSearchKeypadFlowTest {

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
                contact(id = 2, name = "Alan Turing", phone = "0400 333 444"),
                contact(id = 3, name = "Zoe Parker", phone = "0499 888 777"),
            ),
        )
        composeRule.awaitText("No favourites yet")
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)
        composeRule.awaitText("Alice Smith", substring = true)
    }

    @Test
    fun t9HardwareDigitsMatchNameAndPhoneNumber() {
        composeRule.pressKey(KeyEvent.KEYCODE_POUND)
        composeRule.awaitText("Name or number")
        assertEquals(Screen.Search, navigator.current)

        // T9 digits "254" match "Ali" (Alice Smith) and not Zoe Parker.
        composeRule.pressKey(KeyEvent.KEYCODE_2)
        composeRule.pressKey(KeyEvent.KEYCODE_5)
        composeRule.pressKey(KeyEvent.KEYCODE_4)
        composeRule.awaitText("Alice Smith", substring = true)
        assertTrue(
            composeRule.onAllNodesWithText("Zoe Parker", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )

        // Erase "254" with Back (one character per press), then search by phone digits "888".
        repeat(3) { composeRule.pressKey(KeyEvent.KEYCODE_BACK) }
        composeRule.awaitTextGone("Alice Smith", substring = true)
        assertEquals(Screen.Search, navigator.current)

        composeRule.pressKey(KeyEvent.KEYCODE_8)
        composeRule.pressKey(KeyEvent.KEYCODE_8)
        composeRule.pressKey(KeyEvent.KEYCODE_8)
        composeRule.awaitText("Zoe Parker", substring = true)
        assertTrue(
            composeRule.onAllNodesWithText("Alice Smith", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun backErasesQueryOneCharAtATimeThenClosesSearchWhenEmpty() {
        composeRule.pressKey(KeyEvent.KEYCODE_POUND)
        composeRule.awaitText("Name or number")
        assertEquals(Screen.Search, navigator.current)

        composeRule.pressKey(KeyEvent.KEYCODE_5)
        composeRule.pressKey(KeyEvent.KEYCODE_9)
        composeRule.awaitText("No contacts match")

        // Two Back presses erase "59" while staying on Search.
        composeRule.pressKey(KeyEvent.KEYCODE_BACK)
        assertEquals(Screen.Search, navigator.current)
        composeRule.pressKey(KeyEvent.KEYCODE_BACK)
        composeRule.awaitTextGone("No contacts match")
        assertEquals(Screen.Search, navigator.current)

        // Back on empty search field closes Search and returns to Home.
        composeRule.pressBack()
        composeRule.awaitText("3 contacts", substring = true)
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun dpadTransitionsBetweenFieldAndResultsAndBackFromResultsReturnsToField() {
        composeRule.pressKey(KeyEvent.KEYCODE_POUND)
        composeRule.awaitText("Name or number")

        // T9 "25" matches both Alan Turing and Alice Smith.
        composeRule.pressKey(KeyEvent.KEYCODE_2)
        composeRule.pressKey(KeyEvent.KEYCODE_5)
        composeRule.awaitText("Alan Turing", substring = true)
        composeRule.awaitText("Alice Smith", substring = true)

        // Down moves focus to results; HintBar updates to show "Field" back hint.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.awaitText("Field")

        // Back while results are focused returns focus to the field without closing Search.
        composeRule.pressBack()
        composeRule.awaitText("Erase")
        assertEquals(Screen.Search, navigator.current)

        // Down back to results, then Up at row 0 also returns focus to the field.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.awaitText("Field")
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_UP)
        composeRule.awaitText("Erase")
        assertEquals(Screen.Search, navigator.current)
    }

    @Test
    fun resultsFocusEnablesCallDialStarActionsAndNumberShortcuts() {
        composeRule.pressKey(KeyEvent.KEYCODE_POUND)
        composeRule.awaitText("Name or number")

        // T9 "25" matches Alan Turing (row 1, id = 2) and Alice Smith (row 2, id = 1).
        composeRule.pressKey(KeyEvent.KEYCODE_2)
        composeRule.pressKey(KeyEvent.KEYCODE_5)
        composeRule.awaitText("Alan Turing", substring = true)
        composeRule.awaitText("Alice Smith", substring = true)

        // Move focus to results.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.awaitText("Field")

        // Hardware Call dials the selected result (Alan Turing).
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        val dialIntent = Shadows.shadowOf(composeRule.activity).nextStartedActivity
        assertNotNull("Call on focused Search result must launch ACTION_DIAL", dialIntent)
        assertEquals(Intent.ACTION_DIAL, dialIntent.action)
        assertTrue(dialIntent.dataString.orEmpty().contains("333"))

        // Hardware * opens Actions for Alan Turing (id = 2).
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Add to favourites")
        assertEquals(Screen.Actions(2L), navigator.current)

        // Back returns to Search with results still shown and focused.
        composeRule.pressBack()
        composeRule.awaitText("Alice Smith", substring = true)
        assertEquals(Screen.Search, navigator.current)

        // Number shortcut 2 opens the second matching result (Alice Smith, id = 1).
        composeRule.pressKey(KeyEvent.KEYCODE_2)
        composeRule.awaitText("0400 111 222")
        assertEquals(Screen.Detail(1L), navigator.current)
        composeRule.onNodeWithText("Alice Smith").assertIsDisplayed()
    }
}
