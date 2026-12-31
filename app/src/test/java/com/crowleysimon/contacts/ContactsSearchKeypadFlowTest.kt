package com.crowleysimon.contacts

import android.Manifest
import android.view.KeyEvent
import androidx.compose.ui.test.onAllNodesWithText
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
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
class ContactsSearchKeypadFlowTest {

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
    private val search get() = robot.search
    private val intents get() = robot.intents

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(
                ContactFixtures.alice(),
                ContactFixtures.alan(),
                ContactFixtures.zoe(id = 3),
            ),
        )
        home.awaitNoFavourites()
        home.switchToAllTab()
        home.awaitContact("Alice Smith")
    }

    @Test
    fun t9HardwareDigitsMatchNameAndPhoneNumber() {
        home.openSearch()
        search.awaitReady()
        assertEquals(Screen.Search, navigator.current)

        // T9 digits "254" match "Ali" (Alice Smith) and not Zoe Parker.
        search.enterKeypadDigits("254")
        search.awaitResult("Alice Smith")
        assertFalse(
            robot.composeRule.onAllNodesWithText("Zoe Parker", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )

        // Erase "254" with Back (one character per press), then search by phone digits "888".
        repeat(3) { robot.pressKey(KeyEvent.KEYCODE_BACK) }
        search.awaitResultGone("Alice Smith")
        assertEquals(Screen.Search, navigator.current)

        search.enterKeypadDigits("888")
        search.awaitResult("Zoe Parker")
        assertFalse(
            robot.composeRule.onAllNodesWithText("Alice Smith", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )
    }

    @Test
    fun backErasesQueryOneCharAtATimeThenClosesSearchWhenEmpty() {
        home.openSearch()
        search.awaitReady()
        assertEquals(Screen.Search, navigator.current)

        search.enterKeypadDigits("59")
        search.awaitNoMatches()

        // Two Back presses erase "59" while staying on Search.
        robot.pressKey(KeyEvent.KEYCODE_BACK)
        assertEquals(Screen.Search, navigator.current)
        robot.pressKey(KeyEvent.KEYCODE_BACK)
        search.awaitNoMatchesGone()
        assertEquals(Screen.Search, navigator.current)

        // Back on empty search field closes Search and returns to Home.
        robot.pressBack()
        home.awaitContactCount(3)
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun dpadTransitionsBetweenFieldAndResultsAndBackFromResultsReturnsToField() {
        home.openSearch()
        search.awaitReady()

        // T9 "25" matches both Alan Turing and Alice Smith.
        search.enterKeypadDigits("25")
        search.awaitResult("Alan Turing")
        search.awaitResult("Alice Smith")

        // Down moves focus to results; HintBar updates to show "Field" back hint.
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        search.awaitFocusOnResults()

        // Back while results are focused returns focus to the field without closing Search.
        robot.pressBack()
        search.awaitFocusOnField()
        assertEquals(Screen.Search, navigator.current)

        // Down back to results, then Up at row 0 also returns focus to the field.
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        search.awaitFocusOnResults()
        robot.pressKey(KeyEvent.KEYCODE_DPAD_UP)
        search.awaitFocusOnField()
        assertEquals(Screen.Search, navigator.current)
    }

    @Test
    fun resultsFocusEnablesCallDialStarActionsAndNumberShortcuts() {
        home.openSearch()
        search.awaitReady()

        // T9 "25" matches Alan Turing (row 1, id = 2) and Alice Smith (row 2, id = 1).
        search.enterKeypadDigits("25")
        search.awaitResult("Alan Turing")
        search.awaitResult("Alice Smith")

        // Move focus to results.
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        search.awaitFocusOnResults()

        // Hardware Call dials the selected result (Alan Turing).
        robot.pressKey(KeyEvent.KEYCODE_CALL)
        intents.assertDial("333")

        // Hardware * opens Actions for Alan Turing (id = 2).
        search.openActions()
        actions.awaitFavoriteAction()
        assertEquals(Screen.Actions(2L), navigator.current)

        // Back returns to Search with results still shown and focused.
        robot.pressBack()
        search.awaitResult("Alice Smith")
        assertEquals(Screen.Search, navigator.current)

        // Number shortcut 2 opens the second matching result (Alice Smith, id = 1).
        search.openResultWithShortcut(2)
        detail.awaitPhone("0400 111 222")
        assertEquals(Screen.Detail(1L), navigator.current)
        detail.assertName("Alice Smith")
    }
}
