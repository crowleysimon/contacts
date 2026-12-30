package com.crowleysimon.contacts

import android.Manifest
import android.app.Application
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@RunWith(RobolectricTestRunner::class)
class ContactsCreateEditDeleteFlowTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val grantPermissionsRule = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<Application>()
            Shadows.shadowOf(app).grantPermissions(
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.WRITE_CONTACTS,
            )
        }
    }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var repository: FakeContactsRepository

    @Inject
    lateinit var navigator: Navigator

    @Before
    fun setUp() {
        hiltRule.inject()
        repository.seed(
            listOf(
                contact(id = 1, name = "Alice Smith", phone = "0400 111 222", starred = true),
                contact(id = 2, name = "Read Only Contact", phone = "0400 999 000", readOnly = true, starred = true),
            ),
        )
        composeRule.waitForIdle()
    }

    private fun press(keyCode: Int, repeatCount: Int = 0) {
        composeRule.runOnUiThread {
            composeRule.activity.dispatchKeyEvent(
                KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, repeatCount),
            )
            composeRule.activity.dispatchKeyEvent(
                KeyEvent(0L, 0L, KeyEvent.ACTION_UP, keyCode, 0),
            )
        }
        composeRule.waitForIdle()
    }

    @Test
    fun callOnHomeCreatesNewContactAndValidationClearsOnceTyped() {
        press(KeyEvent.KEYCODE_CALL)
        assertEquals(Screen.Edit(null), navigator.current)

        // Attempt empty save -> validation error appears.
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Enter a name or a phone number", substring = true).assertIsDisplayed()

        // Typing a name clears the validation error and enables saving.
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Clara Oswald")
        composeRule.waitForIdle()
        assertTrue(
            composeRule.onAllNodesWithText("Enter a name or a phone number", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )

        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitForIdle()
        assertEquals("Clara Oswald", repository.lastDraft?.name)
    }

    @Test
    fun actionsMenuFavoriteToggleAndDeleteConfirmFlow() {
        // Open Actions from Home via * on Alice Smith.
        press(KeyEvent.KEYCODE_STAR)
        assertEquals(Screen.Actions(1L), navigator.current)

        // Shortcut 1 toggles favorite (Alice starts starred on Favourites).
        press(KeyEvent.KEYCODE_1)
        assertEquals(1L to false, repository.lastFavorite)

        // Alice moved off Favourites to All; switch to All to reopen her Actions.
        if (navigator.current != Screen.Actions(1L)) {
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            press(KeyEvent.KEYCODE_STAR)
        }
        composeRule.onNodeWithText("Delete", substring = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed()

        // Confirm delete removes contact and returns to Home.
        composeRule.onNodeWithText("Delete contact").performClick()
        composeRule.waitForIdle()
        assertEquals(1L, repository.lastDeletedId)
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun readOnlyContactHidesEditAndDeleteInActions() {
        press(KeyEvent.KEYCODE_2)
        assertEquals(Screen.Detail(2L), navigator.current)
        press(KeyEvent.KEYCODE_STAR)
        assertEquals(Screen.Actions(2L), navigator.current)

        assertTrue(composeRule.onAllNodesWithText("Edit", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Delete", substring = true).fetchSemanticsNodes().isEmpty())
    }
}
