package com.crowleysimon.contacts

import android.Manifest
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
@Config(application = HiltTestApplication::class)
@RunWith(RobolectricTestRunner::class)
class ContactsCreateEditDeleteFlowTest {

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
    private val actions get() = robot.actions

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(
                ContactFixtures.alice().copy(starred = true),
                ContactFixtures.readOnlyContact().copy(starred = true),
            ),
        )
        robot.waitForIdle()
    }

    @Test
    fun callOnHomeCreatesNewContactAndValidationClearsOnceTyped() {
        val editor = home.newContact()
        assertEquals(Screen.Edit(null), navigator.current)

        // Attempt empty save -> validation error appears.
        editor.tapSave()
        robot.composeRule.onNodeWithText("Enter a name or a phone number", substring = true)
            .assertIsDisplayed()

        // Typing a name clears the validation error and enables saving.
        editor.enterName("Clara Oswald")
        robot.waitForIdle()
        assertFalse(
            robot.composeRule.onAllNodesWithText("Enter a name or a phone number", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )

        editor.tapSave()
        assertEquals("Clara Oswald", repository.lastDraft?.name)
    }

    @Test
    fun actionsMenuFavoriteToggleAndDeleteConfirmFlow() {
        // Open Actions from Home via * on Alice Smith.
        home.openActions()
        assertEquals(Screen.Actions(1L), navigator.current)

        // Shortcut 1 toggles favorite (Alice starts starred on Favourites).
        robot.pressKey(KeyEvent.KEYCODE_1)
        assertEquals(1L to false, repository.lastFavorite)

        // Alice moved off Favourites to All; switch to All to reopen her Actions.
        if (navigator.current != Screen.Actions(1L)) {
            home.switchToAllTab()
            home.openActions()
        }
        robot.composeRule.onNodeWithText("Delete", substring = true).performClick()
        robot.waitForIdle()
        actions.deleteConfirmation().assertCancelDisplayed()

        // Confirm delete removes contact and returns to Home.
        actions.deleteConfirmation().confirm()
        robot.waitForIdle()
        assertEquals(1L, repository.lastDeletedId)
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun readOnlyContactHidesEditAndDeleteInActions() {
        home.openContactWithShortcut(2)
        assertEquals(Screen.Detail(2L), navigator.current)
        robot.pressKey(KeyEvent.KEYCODE_STAR)
        assertEquals(Screen.Actions(2L), navigator.current)

        assertFalse(
            robot.composeRule.onAllNodesWithText("Edit", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )
        assertFalse(
            robot.composeRule.onAllNodesWithText("Delete", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )
    }
}
