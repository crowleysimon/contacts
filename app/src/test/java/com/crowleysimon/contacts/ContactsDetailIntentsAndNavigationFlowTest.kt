package com.crowleysimon.contacts

import android.Manifest
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.contact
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
class ContactsDetailIntentsAndNavigationFlowTest {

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
                ContactFixtures.aliceWithDetails().copy(starred = true),
                ContactFixtures.zaraStarred(),
                ContactFixtures.noDetailsContact().copy(starred = true),
            ),
        )
        home.awaitContact("Alice Smith")
    }

    @Test
    fun homeOrdersFavouritesFirstAndDpadNavigatesToSecondRowDetail() {
        // Alphabetical on Favourites: Alice Smith (id = 1), No Details Contact (id = 3), Zara Star (id = 2).
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        detail.awaitAddress("42 Wallaby Way, Sydney")
        assertEquals(Screen.Detail(1L), navigator.current)

        robot.pressBack()
        home.awaitContact("Zara Star")
        assertEquals(Screen.Home, navigator.current)

        // Move Down to row 3 (Zara Star) and open Detail with OK.
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        detail.awaitPhone("0400 777 888")
        assertEquals(Screen.Detail(2L), navigator.current)
    }

    @Test
    fun detailShortcutsAndDpadDispatchDialEmailAndMapIntents() {
        // Row 1 on Favourites is Alice Smith (id = 1).
        robot.pressKey(KeyEvent.KEYCODE_1)
        detail.awaitAddress("42 Wallaby Way, Sydney")
        assertEquals(Screen.Detail(1L), navigator.current)

        // Row 0 (primary phone) via OK -> ACTION_DIAL with primary phone.
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        intents.assertDial("0400")

        // Shortcut 2 (work phone) -> ACTION_DIAL with secondary phone.
        robot.pressKey(KeyEvent.KEYCODE_2)
        intents.assertDial("9000")

        // Shortcut 3 (email) -> ACTION_SENDTO mailto.
        robot.pressKey(KeyEvent.KEYCODE_3)
        intents.assertEmail("alice")

        // Shortcut 4 (address) -> ACTION_VIEW geo.
        robot.pressKey(KeyEvent.KEYCODE_4)
        intents.assertMap()

        // Shortcut 4 selected Address (index 3); one Down moves onto Note (index 4).
        // OK on the non-actionable Note row must be inert.
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        intents.assertNothingStarted("Non-actionable Note row must not launch an intent")
    }

    @Test
    fun contactWithNoDetailsShowsEmptyStateAndCallKeyIsInert() {
        // Row 2 on Favourites is No Details Contact (id = 3).
        robot.pressKey(KeyEvent.KEYCODE_2)
        detail.awaitNoPhone()
        assertEquals(Screen.Detail(3L), navigator.current)

        robot.composeRule.onNodeWithText("No phone number").assertIsDisplayed()
        assertFalse(
            robot.composeRule.onAllNodesWithText("Dial").fetchSemanticsNodes().isNotEmpty(),
        )

        robot.pressKey(KeyEvent.KEYCODE_CALL)
        intents.assertNothingStarted(
            "Call key on contact without phone must not launch an intent",
        )
    }

    @Test
    fun externalDeletionWhileViewingDetailShowsMissingStateAndBackReturnsHome() {
        robot.pressKey(KeyEvent.KEYCODE_1)
        detail.awaitAddress("42 Wallaby Way, Sydney")
        assertEquals(Screen.Detail(1L), navigator.current)

        // Simulate external removal of the viewed contact.
        repository.seed(
            listOf(contact(id = 2, name = "Zara Star", phone = "0400 777 888", starred = true)),
        )
        detail.assertMissing()

        // Call and * are inert on Missing state.
        robot.pressKey(KeyEvent.KEYCODE_CALL)
        intents.assertNothingStarted()
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        assertEquals(Screen.Detail(1L), navigator.current)

        robot.pressBack()
        home.awaitContact("Zara Star")
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun multiScreenBackStackDetailActionsEditUnwindsCleanly() {
        // Home -> Detail(1)
        robot.pressKey(KeyEvent.KEYCODE_1)
        detail.awaitAddress("42 Wallaby Way, Sydney")
        assertEquals(Screen.Detail(1L), navigator.current)

        // Detail(1) -> Actions(1) via *
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitFavoriteAction(favorited = true)
        assertEquals(Screen.Actions(1L), navigator.current)

        // Actions(1) -> Edit(1) via shortcut 4 (Favorite, Call, Message, Edit)
        robot.pressKey(KeyEvent.KEYCODE_4)
        editor.awaitEditContact()
        assertEquals(Screen.Edit(1L), navigator.current)

        // Unwind: Edit(1) -> Actions(1) -> Detail(1) -> Home
        robot.pressBack()
        actions.awaitFavoriteAction(favorited = true)
        assertEquals(Screen.Actions(1L), navigator.current)

        robot.pressBack()
        detail.awaitAddress("42 Wallaby Way, Sydney")
        assertEquals(Screen.Detail(1L), navigator.current)

        robot.pressBack()
        home.awaitContact("Zara Star")
        assertEquals(Screen.Home, navigator.current)
    }
}
