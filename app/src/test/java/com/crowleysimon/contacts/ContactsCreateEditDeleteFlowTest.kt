package com.crowleysimon.contacts

import android.Manifest
import android.app.Application
import android.view.KeyEvent
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.testing.robots.NavigatorRobot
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

    private val navigation get() = NavigatorRobot(navigator)

    private val home get() = robot.home
    private val detail get() = robot.detail
    private val actions get() = robot.actions
    private val editor get() = robot.edit

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(
                ContactFixtures.alice(),
                ContactFixtures.readOnlyContact(),
            ),
        )
        robot.waitForIdle()
    }

    @Test
    fun callOnHomeCreatesNewContactAndValidationClearsOnceTyped() {
        val editor = home.newContact()
        navigation.assertEditor()

        // Attempt empty save -> validation error appears.
        editor.clickText("Save")
        robot.waitForIdle()
        editor.assertTextDisplayed("Enter a name or a phone number", substring = true)

        // Typing a name clears the validation error and enables saving.
        editor.enterText("Clara Oswald", fieldIndex = 0)
        robot.waitForIdle()
        assertFalse(editor.textExists("Enter a name or a phone number", substring = true))

        editor.clickText("Save")
        robot.waitForIdle()
        assertEquals("Clara Oswald", repository.lastDraft?.name)
    }

    @Test
    fun actionsMenuFavoriteToggleAndDeleteConfirmFlow() {
        // Open Actions from Home via * on Alice Smith.
        home.openActionsWithKeyPair()
        navigation.assertActions(1L)

        // Shortcut 1 toggles favorite.
        actions.pressKeyPair(KeyEvent.KEYCODE_1)
        assertEquals(1L to true, repository.lastFavorite)

        // Reopen Actions if popped, then delete via shortcut 5 -> ConfirmDialog.
        if (navigator.current != Screen.Actions(1L)) {
            home.openActionsWithKeyPair()
        }
        actions.clickText("Delete", substring = true)
        robot.waitForIdle()
        actions.deleteConfirmation().assertActionDisplayed("Cancel")

        // Confirm delete removes contact and returns to Home.
        actions.deleteConfirmation().confirmWithText("Delete contact")
        robot.waitForIdle()
        assertEquals(1L, repository.lastDeletedId)
        navigation.assertHome()
    }

    @Test
    fun readOnlyContactHidesEditAndDeleteInActions() {
        val detail = home.openContactWithShortcut(2)
        navigation.assertDetail(2L)
        detail.pressKeyPair(KeyEvent.KEYCODE_STAR)
        navigation.assertActions(2L)

        assertFalse(actions.textExists("Edit", substring = true))
        assertFalse(actions.textExists("Delete", substring = true))
    }
}
