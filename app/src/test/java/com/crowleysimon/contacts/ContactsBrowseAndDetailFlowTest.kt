package com.crowleysimon.contacts

import android.Manifest
import android.view.KeyEvent
import androidx.compose.ui.test.onAllNodesWithText
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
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

    private val home get() = robot.home
    private val intents get() = robot.intents

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(
                ContactFixtures.alice(
                    email = "alice@example.com",
                    note = "Call after lunch",
                ).copy(starred = true),
                ContactFixtures.bob().copy(starred = true),
                ContactFixtures.multiAccount().copy(starred = true),
            ),
        )
        robot.waitForIdle()
    }

    @Test
    fun homeListsSeededContactsAndOkOpensDetailThenBackReturns() {
        home.assertContactVisible("Alice Smith", substring = true)
        val detail = home.openSelectedContact()
        assertEquals(Screen.Detail(1L), navigator.current)
        detail.assertPhone("0400 111 222")
        detail.assertEmail("alice@example.com")

        detail.backToHome()
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun selectingAggregatedContactWithDuplicatePhonesAndEmailsDoesNotCrash() {
        // Row 3 is "Multi Account" with duplicate phones and duplicate emails.
        val detail = home.openContactWithShortcut(3)
        assertEquals(Screen.Detail(3L), navigator.current)
        detail.assertName("Multi Account")
        assertTrue(
            robot.composeRule.onAllNodesWithText("0420 861 557").fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            robot.composeRule.onAllNodesWithText("same@example.com").fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Test
    fun callKeyOnDetailLaunchesDialIntentWithPrimaryNumber() {
        home.openContactWithShortcut(1)
        assertEquals(Screen.Detail(1L), navigator.current)

        robot.pressKey(KeyEvent.KEYCODE_CALL)
        intents.assertDial("0400")
    }
}
