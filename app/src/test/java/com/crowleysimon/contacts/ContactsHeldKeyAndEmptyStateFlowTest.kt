package com.crowleysimon.contacts

import android.Manifest
import android.view.KeyEvent
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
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

    private val home get() = robot.home
    private val detail get() = robot.detail
    private val actions get() = robot.actions
    private val edit get() = robot.edit
    private val search get() = robot.search
    private val intents get() = robot.intents

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(ContactFixtures.alice().copy(starred = true)),
        )
        home.awaitContact("Alice Smith")
    }

    @Test
    fun heldHardwareShortcutsPushOnlySingleDestination() {
        // Held Call stream (DOWN 0..3, UP) -> single Edit screen.
        robot.holdKey(KeyEvent.KEYCODE_CALL, repeats = 3)
        edit.awaitNewContact()
        assertEquals(Screen.Edit(null), navigator.current)
        robot.pressBack()
        home.awaitContact("Alice Smith")
        assertEquals(Screen.Home, navigator.current)

        // Held * stream -> single Actions screen.
        robot.holdKey(KeyEvent.KEYCODE_STAR, repeats = 3)
        actions.awaitFavoriteAction(favorited = true)
        assertEquals(Screen.Actions(1L), navigator.current)
        robot.pressBack()
        home.awaitContact("Alice Smith")
        assertEquals(Screen.Home, navigator.current)

        // Held # stream -> single Search screen.
        robot.holdKey(KeyEvent.KEYCODE_POUND, repeats = 3)
        search.awaitReady()
        assertEquals(Screen.Search, navigator.current)
        robot.pressBack()
        home.awaitContact("Alice Smith")
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun heldCallOnDetailLaunchesOnlySingleDialIntent() {
        robot.pressKey(KeyEvent.KEYCODE_1)
        detail.awaitPhone("0400 111 222")
        assertEquals(Screen.Detail(1L), navigator.current)
        robot.holdKey(KeyEvent.KEYCODE_CALL, repeats = 3)

        intents.assertDial()
        intents.assertNothingStarted("Held Call repeats must not launch duplicate dial intents")
    }

    @Test
    fun heldDigitInSearchFieldInsertsOnlyOneDigit() {
        robot.pressKey(KeyEvent.KEYCODE_POUND)
        search.awaitReady()

        robot.holdKey(KeyEvent.KEYCODE_2, repeats = 3)
        search.assertQuery("2")
        search.awaitResult("Alice Smith")
    }

    @Test
    fun emptyContactsListHidesActionsAndStillAllowsNewAndSearch() {
        repository.seed(emptyList())
        home.awaitEmpty()

        // * is inert when there are no contacts.
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        assertEquals(Screen.Home, navigator.current)

        // Call still opens New contact.
        robot.pressKey(KeyEvent.KEYCODE_CALL)
        edit.awaitNewContact()
        assertEquals(Screen.Edit(null), navigator.current)
        robot.pressBack()
        home.awaitEmpty()

        // # still opens Search.
        robot.pressKey(KeyEvent.KEYCODE_POUND)
        search.awaitReady()
        assertEquals(Screen.Search, navigator.current)
    }
}
