package com.crowleysimon.contacts

import android.Manifest
import android.app.Application
import android.provider.Settings
import android.view.KeyEvent
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.testing.robots.StartedIntentRobot
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.contact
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

    @get:Rule
    val contactsFlow = ContactsFlowHarness(this)

    private val robot get() = contactsFlow.app

    @Inject
    lateinit var repository: FakeContactsRepository

    private val permission get() = robot.permission
    private val home get() = robot.home
    private val intents get() = StartedIntentRobot { robot.nextStartedActivity() }

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(ContactFixtures.alice()),
        )
        permission.awaitTag("permission-screen")
    }

    @Test
    fun missingReadPermissionShowsPermissionScreenAndStarOpensAppSettings() {
        permission.assertPermissionScreen()
        assertEquals(
            2,
            permission.textCount("Grant access"),
        )
        permission.assertTextDisplayed("Open settings")

        permission.pressKey(KeyEvent.KEYCODE_STAR)
        intents.assertAppSettings(robot.activity.packageName)
    }

    @Test
    fun grantingPermissionBeforeResumeTransitionsFromPermissionScreenToHome() {
        permission.assertPermissionScreen()

        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
        )

        // Trigger ON_RESUME as happens when returning from Android Settings.
        permission.moveActivityTo(Lifecycle.State.STARTED)
        permission.moveActivityTo(Lifecycle.State.RESUMED)

        home.awaitText("Alice Smith", substring = true)
        home.assertTextDisplayed("1 contacts", substring = true)
    }

    @Test
    fun backOnPermissionScreenFinishesActivity() {
        permission.assertPermissionScreen()
        permission.pressBack()
        assertTrue(
            "Back on PermissionScreen must finish MainActivity",
            robot.activity.isFinishing,
        )
    }
}
