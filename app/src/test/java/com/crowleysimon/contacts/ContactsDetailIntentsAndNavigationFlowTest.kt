package com.crowleysimon.contacts

import android.Manifest
import android.content.Intent
import android.provider.ContactsContract
import android.view.KeyEvent
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.testing.robots.NavigatorRobot
import com.crowleysimon.contacts.testing.robots.StartedIntentRobot
import com.crowleysimon.contacts.data.EmailAddress
import com.crowleysimon.contacts.data.PhoneNumber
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

    private val navigation get() = NavigatorRobot(navigator)
    private val intents get() = StartedIntentRobot { robot.nextStartedActivity() }

    private val home get() = robot.home
    private val detail get() = robot.detail
    private val actions get() = robot.actions
    private val editor get() = robot.edit

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(
                ContactFixtures.aliceWithDetails(),
                ContactFixtures.zaraStarred(),
                ContactFixtures.noDetailsContact(),
            ),
        )
        home.awaitText("Zara Star", substring = true)
    }

    @Test
    fun homeOrdersFavouritesFirstAndDpadNavigatesToSecondRowDetail() {
        // Starred contact Zara Star sorts ahead of Alice Smith.
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        detail.awaitText("0400 777 888")
        navigation.assertDetail(2L)

        robot.pressBack()
        home.awaitText("Alice Smith", substring = true)
        navigation.assertHome()

        // Move Down to row 2 (Alice Smith) and open Detail with OK.
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        detail.awaitText("42 Wallaby Way, Sydney")
        navigation.assertDetail(1L)
    }

    @Test
    fun detailShortcutsAndDpadDispatchDialEmailAndMapIntents() {
        // Row 2 on Home is Alice Smith (id = 1).
        robot.pressKey(KeyEvent.KEYCODE_2)
        detail.awaitText("42 Wallaby Way, Sydney")
        navigation.assertDetail(1L)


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
        // Row 3 on Home is No Details Contact (id = 3).
        robot.pressKey(KeyEvent.KEYCODE_3)
        detail.awaitText("No phone number")
        navigation.assertDetail(3L)

        detail.assertTextDisplayed("No phone number")
        assertFalse(detail.textExists("Dial"))

        robot.pressKey(KeyEvent.KEYCODE_CALL)
        intents.assertNothingStarted(
            "Call key on contact without phone must not launch an intent"
        )
    }

    @Test
    fun externalDeletionWhileViewingDetailShowsMissingStateAndBackReturnsHome() {
        robot.pressKey(KeyEvent.KEYCODE_2)
        detail.awaitText("42 Wallaby Way, Sydney")
        navigation.assertDetail(1L)

        // Simulate external removal of the viewed contact.
        repository.seed(
            listOf(contact(id = 2, name = "Zara Star", phone = "0400 777 888", starred = true)),
        )
        detail.assertMissing()

        // Call and * are inert on Missing state.
        robot.pressKey(KeyEvent.KEYCODE_CALL)
        intents.assertNothingStarted()
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        navigation.assertDetail(1L)

        robot.pressBack()
        home.awaitText("Zara Star", substring = true)
        navigation.assertHome()
    }

    @Test
    fun multiScreenBackStackDetailActionsEditUnwindsCleanly() {
        // Home -> Detail(1)
        robot.pressKey(KeyEvent.KEYCODE_2)
        detail.awaitText("42 Wallaby Way, Sydney")
        navigation.assertDetail(1L)

        // Detail(1) -> Actions(1) via *
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        actions.awaitText("Add to favourites")
        navigation.assertActions(1L)

        // Actions(1) -> Edit(1) via shortcut 4 (Favorite, Call, Message, Edit)
        robot.pressKey(KeyEvent.KEYCODE_4)
        editor.awaitText("Edit contact")
        navigation.assertEditor(1L)

        // Unwind: Edit(1) -> Actions(1) -> Detail(1) -> Home
        robot.pressBack()
        actions.awaitText("Add to favourites")
        navigation.assertActions(1L)

        robot.pressBack()
        detail.awaitText("42 Wallaby Way, Sydney")
        navigation.assertDetail(1L)

        robot.pressBack()
        home.awaitText("Zara Star", substring = true)
        navigation.assertHome()
    }
}
