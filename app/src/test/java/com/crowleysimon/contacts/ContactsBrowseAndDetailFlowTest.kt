package com.crowleysimon.contacts

import android.Manifest
import android.app.Application
import android.content.Intent
import android.provider.ContactsContract
import android.view.KeyEvent
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.testing.robots.NavigatorRobot
import com.crowleysimon.contacts.testing.robots.StartedIntentRobot
import com.crowleysimon.contacts.data.EmailAddress
import com.crowleysimon.contacts.data.PhoneNumber
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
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
import org.robolectric.annotation.Config

@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@RunWith(RobolectricTestRunner::class)
class ContactsBrowseAndDetailFlowTest {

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
    private val intents get() = StartedIntentRobot { robot.nextStartedActivity() }

    private val home get() = robot.home
    private val detail get() = robot.detail

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(
                ContactFixtures.alice(
                    email = "alice@example.com",
                    note = "Call after lunch",
                ),
                ContactFixtures.bob(),
                ContactFixtures.multiAccount(),
            ),
        )
        home.waitForIdle()
    }

    @Test
    fun homeListsSeededContactsAndOkOpensDetailThenBackReturns() {
        home.assertContactVisible("Alice Smith", substring = true)
        val detail = home.openSelectedContact()
        navigation.assertDetail(1L)
        detail.assertPhone("0400 111 222")
        detail.assertEmail("alice@example.com")

        detail.backToHome()
        navigation.assertHome()
    }

    @Test
    fun selectingAggregatedContactWithDuplicatePhonesAndEmailsDoesNotCrash() {
        // Row 3 is "Multi Account" with duplicate phones and duplicate emails.
        val detail = home.openContactWithShortcut(3)
        navigation.assertDetail(3L)
        detail.assertTextDisplayed("Multi Account")
        assertTrue(detail.textExists("0420 861 557"))
        assertTrue(detail.textExists("same@example.com"))
    }

    @Test
    fun callKeyOnDetailLaunchesDialIntentWithPrimaryNumber() {
        val detail = home.openContactWithShortcut(1)
        navigation.assertDetail(1L)

        detail.pressKeyPair(KeyEvent.KEYCODE_CALL)
        intents.assertDial("0400")
    }
}
