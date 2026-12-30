package com.crowleysimon.contacts

import android.Manifest
import android.app.Application
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.contacts.testing.awaitTag
import com.crowleysimon.contacts.testing.awaitText
import com.crowleysimon.contacts.testing.permissionsRule
import com.crowleysimon.contacts.testing.pressBack
import com.crowleysimon.contacts.testing.pressKey
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.contact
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
class ContactsNoPermissionFlowTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val denyAllPermissionsRule = permissionsRule()

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var repository: FakeContactsRepository

    @Before
    fun setUp() {
        hiltRule.inject()
        repository.seed(
            listOf(contact(id = 1, name = "Alice Smith", phone = "0400 111 222")),
        )
        composeRule.awaitTag("permission-screen")
    }

    @Test
    fun missingReadPermissionShowsPermissionScreenAndStarOpensAppSettings() {
        composeRule.onNodeWithText("Contacts access").assertIsDisplayed()
        assertEquals(
            2,
            composeRule.onAllNodesWithText("Grant access").fetchSemanticsNodes().size,
        )
        composeRule.onNodeWithText("Open settings").assertIsDisplayed()

        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        val settingsIntent = Shadows.shadowOf(composeRule.activity).nextStartedActivity
        assertNotNull("* on PermissionScreen must open app settings", settingsIntent)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, settingsIntent.action)
        assertEquals(
            "package:${composeRule.activity.packageName}",
            settingsIntent.dataString,
        )
    }

    @Test
    fun grantingPermissionBeforeResumeTransitionsFromPermissionScreenToHome() {
        composeRule.onNodeWithText("Contacts access").assertIsDisplayed()

        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
        )

        // Trigger ON_RESUME as happens when returning from Android Settings.
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        composeRule.awaitText("No favourites yet")
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)
        composeRule.awaitText("Alice Smith", substring = true)
        composeRule.onNodeWithText("1 contact", substring = true).assertIsDisplayed()
    }

    @Test
    fun backOnPermissionScreenFinishesActivity() {
        composeRule.onNodeWithText("Contacts access").assertIsDisplayed()
        composeRule.pressBack()
        assertTrue(
            "Back on PermissionScreen must finish MainActivity",
            composeRule.activity.isFinishing,
        )
    }
}
