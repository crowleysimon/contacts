package com.crowleysimon.contacts

import android.Manifest
import android.app.Application
import android.content.Intent
import android.provider.ContactsContract
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.contacts.data.EmailAddress
import com.crowleysimon.contacts.data.PhoneNumber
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
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@RunWith(RobolectricTestRunner::class)
class ContactsBrowseAndDetailFlowTest {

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
                contact(id = 1, name = "Alice Smith", phone = "0400 111 222", email = "alice@example.com", note = "Call after lunch", starred = true),
                contact(id = 2, name = "Bob Jones", phone = "0400 333 444", starred = true),
                contact(id = 3, name = "Multi Account", phone = "0420 861 557", email = "same@example.com", note = "Synced from Google and WhatsApp", starred = true).copy(
                    phones = listOf(
                        PhoneNumber("0420 861 557", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null, true),
                        PhoneNumber("0420 861 557", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null, false),
                    ),
                    emails = listOf(
                        EmailAddress("same@example.com", ContactsContract.CommonDataKinds.Email.TYPE_HOME, null, true),
                        EmailAddress("same@example.com", ContactsContract.CommonDataKinds.Email.TYPE_WORK, null, false),
                    ),
                    groups = listOf("Family", "Work"),
                    accountLabels = listOf("Google", "WhatsApp"),
                ),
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
    fun homeListsSeededContactsAndOkOpensDetailThenBackReturns() {
        composeRule.onNodeWithText("Alice Smith", substring = true).assertIsDisplayed()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(Screen.Detail(1L), navigator.current)
        composeRule.onNodeWithText("0400 111 222").assertIsDisplayed()
        composeRule.onNodeWithText("alice@example.com").assertIsDisplayed()

        press(KeyEvent.KEYCODE_BACK)
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun selectingAggregatedContactWithDuplicatePhonesAndEmailsDoesNotCrash() {
        // Row 3 is "Multi Account" with duplicate phones and duplicate emails.
        press(KeyEvent.KEYCODE_3)
        assertEquals(Screen.Detail(3L), navigator.current)
        composeRule.onNodeWithText("Multi Account").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithText("0420 861 557").fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            composeRule.onAllNodesWithText("same@example.com").fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Test
    fun callKeyOnDetailLaunchesDialIntentWithPrimaryNumber() {
        press(KeyEvent.KEYCODE_1)
        assertEquals(Screen.Detail(1L), navigator.current)

        press(KeyEvent.KEYCODE_CALL)
        val started = Shadows.shadowOf(composeRule.activity).nextStartedActivity
        assertNotNull("Call on Detail must launch ACTION_DIAL", started)
        assertEquals(Intent.ACTION_DIAL, started!!.action)
        assertTrue(started.dataString.orEmpty().contains("0400"))
    }
}
