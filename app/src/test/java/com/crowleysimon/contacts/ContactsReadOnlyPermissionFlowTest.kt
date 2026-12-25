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
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w360dp-h800dp")
@RunWith(RobolectricTestRunner::class)
class ContactsReadOnlyPermissionFlowTest {

    @get:Rule
    val contactsFlow = ContactsFlowHarness(this, Manifest.permission.READ_CONTACTS)

    private val robot get() = contactsFlow.app

    @Inject
    lateinit var repository: FakeContactsRepository

    @Inject
    lateinit var navigator: Navigator

    private val navigation get() = NavigatorRobot(navigator)
    private val intents get() = StartedIntentRobot { robot.nextStartedActivity() }

    private val home get() = robot.home
    private val actions get() = robot.actions

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(ContactFixtures.alice()),
        )
        home.awaitText("Alice Smith", substring = true)
    }

    @Test
    fun writeDeniedBlocksNewContactAndHidesWriteActionsWhileKeepingDialAndMessage() {
        home.awaitTag("home-write-denied")
        home.assertTagDisplayed("home-write-denied")

        // Hardware Call on Home must not push Edit when WRITE_CONTACTS is denied.
        home.pressKey(KeyEvent.KEYCODE_CALL)
        navigation.assertHome()

        // Open Actions via * -> only Call and Message are shown; write actions are hidden.
        home.openActions()
        actions.awaitText("Message")
        navigation.assertActions(1L)

        assertTrue(actions.textExists("Call"))
        actions.assertTextDisplayed("Message")
        assertFalse(actions.textExists("Add to favourites"))
        assertFalse(actions.textExists("Edit"))
        assertFalse(actions.textExists("Delete"))

        // Shortcut 1 is now Call -> dispatches ACTION_DIAL.
        actions.pressKey(KeyEvent.KEYCODE_1)
        intents.assertDial()
    }

    @Test
    fun emptyListInReadOnlyModeShowsSearchOnlySubtitle() {
        repository.seed(emptyList())
        home.awaitText("No contacts yet")
        home.assertTextDisplayed("Press # to search")
        assertFalse(home.textExists("Press Call to add one", substring = true))
    }
}
