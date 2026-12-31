package com.crowleysimon.contacts

import android.Manifest
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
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
class ContactsReadOnlyPermissionFlowTest {

    @get:Rule
    val contactsFlow = ContactsFlowHarness(this, Manifest.permission.READ_CONTACTS)

    private val robot get() = contactsFlow.app

    @Inject
    lateinit var repository: FakeContactsRepository

    @Inject
    lateinit var navigator: Navigator

    private val home get() = robot.home
    private val actions get() = robot.actions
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
    fun writeDeniedBlocksNewContactAndHidesWriteActionsWhileKeepingDialAndMessage() {
        home.awaitWriteDeniedBanner()

        // Hardware Call on Home must not push Edit when WRITE_CONTACTS is denied.
        robot.pressKey(KeyEvent.KEYCODE_CALL)
        assertEquals(Screen.Home, navigator.current)

        // Open Actions via * -> only Call and Message are shown; write actions are hidden.
        home.openActions()
        actions.awaitMessageAction()
        assertEquals(Screen.Actions(1L), navigator.current)

        assertTrue(
            robot.composeRule.onAllNodesWithText("Call").fetchSemanticsNodes().isNotEmpty(),
        )
        robot.composeRule.onNodeWithText("Message").assertIsDisplayed()
        assertFalse(
            robot.composeRule.onAllNodesWithText("Add to favourites").fetchSemanticsNodes().isNotEmpty(),
        )
        assertFalse(
            robot.composeRule.onAllNodesWithText("Edit").fetchSemanticsNodes().isNotEmpty(),
        )
        assertFalse(
            robot.composeRule.onAllNodesWithText("Delete").fetchSemanticsNodes().isNotEmpty(),
        )

        // Shortcut 1 is now Call -> dispatches ACTION_DIAL.
        robot.pressKey(KeyEvent.KEYCODE_1)
        intents.assertDial()
    }

    @Test
    fun emptyListInReadOnlyModeShowsSearchOnlySubtitle() {
        repository.seed(emptyList())
        home.awaitEmpty(readOnly = true)
    }
}
