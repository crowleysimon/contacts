package com.crowleysimon.contacts

import android.Manifest
import android.content.Intent
import android.view.KeyEvent
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.testing.robots.NavigatorRobot
import com.crowleysimon.contacts.testing.robots.StartedIntentRobot
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

    private val navigation get() = NavigatorRobot(navigator)
    private val intents get() = StartedIntentRobot { robot.nextStartedActivity() }

    private val home get() = robot.home
    private val detail get() = robot.detail
    private val actions get() = robot.actions
    private val search get() = robot.search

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
        home.awaitText("Alice Smith", substring = true)
    }

    @Test
    fun t9HardwareDigitsMatchNameAndPhoneNumber() {
        home.openSearchUsingKeypad()
        search.awaitText("Name or number")
        navigation.assertSearch()

        // T9 digits "254" match "Ali" (Alice Smith) and not Zoe Parker.
        search.enterHardwareDigits("254")
        search.awaitText("Alice Smith", substring = true)
        assertFalse(search.textExists("Zoe Parker", substring = true))

        // Erase "254" with Back (one character per press), then search by phone digits "888".
        repeat(3) { search.pressKey(KeyEvent.KEYCODE_BACK) }
        search.awaitTextGone("Alice Smith", substring = true)
        navigation.assertSearch()

        search.enterHardwareDigits("888")
        search.awaitText("Zoe Parker", substring = true)
        assertFalse(search.textExists("Alice Smith", substring = true))
    }

    @Test
    fun backErasesQueryOneCharAtATimeThenClosesSearchWhenEmpty() {
        home.openSearchUsingKeypad()
        search.awaitText("Name or number")
        navigation.assertSearch()

        search.enterHardwareDigits("59")
        search.awaitText("No contacts match")

        // Two Back presses erase "59" while staying on Search.
        search.pressKey(KeyEvent.KEYCODE_BACK)
        navigation.assertSearch()
        search.pressKey(KeyEvent.KEYCODE_BACK)
        search.awaitTextGone("No contacts match")
        navigation.assertSearch()

        // Back on empty search field closes Search and returns to Home.
        search.pressBack()
        home.awaitText("3 contacts", substring = true)
        navigation.assertHome()
    }

    @Test
    fun dpadTransitionsBetweenFieldAndResultsAndBackFromResultsReturnsToField() {
        home.openSearchUsingKeypad()
        search.awaitText("Name or number")

        // T9 "25" matches both Alan Turing and Alice Smith.
        search.enterHardwareDigits("25")
        search.awaitText("Alan Turing", substring = true)
        search.awaitText("Alice Smith", substring = true)

        // Down moves focus to results; HintBar updates to show "Field" back hint.
        search.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        search.awaitText("Field")

        // Back while results are focused returns focus to the field without closing Search.
        search.pressBack()
        search.awaitText("Erase")
        navigation.assertSearch()

        // Down back to results, then Up at row 0 also returns focus to the field.
        search.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        search.awaitText("Field")
        search.pressKey(KeyEvent.KEYCODE_DPAD_UP)
        search.awaitText("Erase")
        navigation.assertSearch()
    }

    @Test
    fun resultsFocusEnablesCallDialStarActionsAndNumberShortcuts() {
        home.openSearchUsingKeypad()
        search.awaitText("Name or number")

        // T9 "25" matches Alan Turing (row 1, id = 2) and Alice Smith (row 2, id = 1).
        search.enterHardwareDigits("25")
        search.awaitText("Alan Turing", substring = true)
        search.awaitText("Alice Smith", substring = true)

        // Move focus to results.
        search.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        search.awaitText("Field")

        // Hardware Call dials the selected result (Alan Turing).
        search.pressKey(KeyEvent.KEYCODE_CALL)
        intents.assertDial("333")

        // Hardware * opens Actions for Alan Turing (id = 2).
        search.openActions()
        actions.awaitText("Add to favourites")
        navigation.assertActions(2L)

        // Back returns to Search with results still shown and focused.
        search.pressBack()
        search.awaitText("Alice Smith", substring = true)
        navigation.assertSearch()

        // Number shortcut 2 opens the second matching result (Alice Smith, id = 1).
        search.openResultWithShortcut(2)
        detail.awaitText("0400 111 222")
        navigation.assertDetail(1L)
        detail.assertTextDisplayed("Alice Smith")
    }
}
