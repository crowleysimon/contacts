package com.crowleysimon.contacts

import android.Manifest
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.contacts.testing.awaitTag
import com.crowleysimon.contacts.testing.awaitText
import com.crowleysimon.contacts.testing.permissionsRule
import com.crowleysimon.contacts.testing.pressKey
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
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

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val readOnlyPermissionRule = permissionsRule(Manifest.permission.READ_CONTACTS)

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
            listOf(contact(id = 1, name = "Alice Smith", phone = "0400 111 222", starred = true)),
        )
        composeRule.awaitText("Alice Smith", substring = true)
    }

    @Test
    fun writeDeniedBlocksNewContactAndHidesWriteActionsWhileKeepingDialAndMessage() {
        composeRule.awaitTag("home-write-denied")
        composeRule.onNodeWithTag("home-write-denied").assertIsDisplayed()

        // Hardware Call on Home must not push Edit when WRITE_CONTACTS is denied.
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        assertEquals(Screen.Home, navigator.current)

        // Open Actions via * -> only Call and Message are shown; write actions are hidden.
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Message")
        assertEquals(Screen.Actions(1L), navigator.current)

        assertTrue(composeRule.onAllNodesWithText("Call").fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithText("Message").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Add to favourites").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Edit").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Delete").fetchSemanticsNodes().isEmpty())

        // Shortcut 1 is now Call -> dispatches ACTION_DIAL.
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        val dialIntent = Shadows.shadowOf(composeRule.activity).nextStartedActivity
        assertNotNull("Shortcut 1 in read-only Actions must launch ACTION_DIAL", dialIntent)
        assertEquals(Intent.ACTION_DIAL, dialIntent.action)
    }

    @Test
    fun emptyListInReadOnlyModeShowsSearchOnlySubtitle() {
        repository.seed(emptyList())
        composeRule.awaitText("No contacts yet")
        composeRule.onNodeWithText("Press # to search").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithText("Press Call to add one", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )
    }
}
