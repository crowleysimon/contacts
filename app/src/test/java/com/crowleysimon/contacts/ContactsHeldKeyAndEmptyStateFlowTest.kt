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
import org.junit.Assert.assertNotNull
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
class ContactsHeldKeyAndEmptyStateFlowTest {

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
    private val edit get() = robot.edit
    private val search get() = robot.search

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(ContactFixtures.alice()),
        )
        home.awaitText("Alice Smith", substring = true)
    }

    @Test
    fun heldHardwareShortcutsPushOnlySingleDestination() {
        // Held Call stream (DOWN 0..3, UP) -> single Edit screen.
        home.holdKey(KeyEvent.KEYCODE_CALL, repeats = 3)
        edit.awaitText("New contact")
        navigation.assertEditor()
        robot.pressBack()
        home.awaitText("Alice Smith", substring = true)
        navigation.assertHome()

        // Held * stream -> single Actions screen.
        home.holdKey(KeyEvent.KEYCODE_STAR, repeats = 3)
        actions.awaitText("Add to favourites")
        navigation.assertActions(1L)
        robot.pressBack()
        home.awaitText("Alice Smith", substring = true)
        navigation.assertHome()

        // Held # stream -> single Search screen.
        home.holdKey(KeyEvent.KEYCODE_POUND, repeats = 3)
        search.awaitText("Name or number")
        navigation.assertSearch()
        robot.pressBack()
        home.awaitText("Alice Smith", substring = true)
        navigation.assertHome()
    }

    @Test
    fun heldCallOnDetailLaunchesOnlySingleDialIntent() {
        home.pressKey(KeyEvent.KEYCODE_1)
        detail.awaitText("0400 111 222")
        navigation.assertDetail(1L)
        detail.holdKey(KeyEvent.KEYCODE_CALL, repeats = 3)

        intents.assertDial()
        intents.assertNothingStarted("Held Call repeats must not launch duplicate dial intents")
    }

    @Test
    fun heldDigitInSearchFieldInsertsOnlyOneDigit() {
        home.pressKey(KeyEvent.KEYCODE_POUND)
        search.awaitText("Name or number")

        search.holdKey(KeyEvent.KEYCODE_2, repeats = 3)
        search.assertTagText("search-field", "2")
search.awaitText("Alice Smith", substring = true)
    }

    @Test
    fun emptyContactsListHidesActionsAndStillAllowsNewAndSearch() {
        repository.seed(emptyList())
        home.awaitText("No contacts yet")
        home.assertTextDisplayed("Press Call to add one, or # to search")

        // * is inert when there are no contacts.
        home.pressKey(KeyEvent.KEYCODE_STAR)
        navigation.assertHome()

        // Call still opens New contact.
        home.pressKey(KeyEvent.KEYCODE_CALL)
        edit.awaitText("New contact")
        navigation.assertEditor()
        robot.pressBack()
        home.awaitText("No contacts yet")

        // # still opens Search.
        home.pressKey(KeyEvent.KEYCODE_POUND)
        search.awaitText("Name or number")
        navigation.assertSearch()
    }
}
