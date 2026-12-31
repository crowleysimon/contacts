package com.crowleysimon.contacts

import android.Manifest
import android.app.Application
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.ui.FakeContactsRepository
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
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
class ContactsNoPermissionFlowTest {

    @get:Rule
    val contactsFlow = ContactsFlowHarness(this)

    private val robot get() = contactsFlow.app

    @Inject
    lateinit var repository: FakeContactsRepository

    private val home get() = robot.home
    private val intents get() = robot.intents

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(ContactFixtures.alice()),
        )
        robot.waitUntil {
            robot.composeRule.onAllNodesWithTag("permission-screen").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun missingReadPermissionShowsPermissionScreenAndStarOpensAppSettings() {
        robot.composeRule.onNodeWithText("Contacts access").assertIsDisplayed()
        assertEquals(
            2,
            robot.composeRule.onAllNodesWithText("Grant access").fetchSemanticsNodes().size,
        )
        robot.composeRule.onNodeWithText("Open settings").assertIsDisplayed()

        robot.pressKey(KeyEvent.KEYCODE_STAR)
        intents.assertAppSettings(robot.activity.packageName)
    }

    @Test
    fun grantingPermissionBeforeResumeTransitionsFromPermissionScreenToHome() {
        robot.composeRule.onNodeWithText("Contacts access").assertIsDisplayed()

        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
        )

        // Trigger ON_RESUME as happens when returning from Android Settings.
        robot.moveActivityTo(Lifecycle.State.STARTED)
        robot.moveActivityTo(Lifecycle.State.RESUMED)

        home.awaitNoFavourites()
        home.switchToAllTab()
        home.awaitContact("Alice Smith")
        home.awaitContactCount(1)
    }

    @Test
    fun backOnPermissionScreenFinishesActivity() {
        robot.composeRule.onNodeWithText("Contacts access").assertIsDisplayed()
        robot.pressBack()
        assertTrue(
            "Back on PermissionScreen must finish MainActivity",
            robot.activity.isFinishing,
        )
    }
}
