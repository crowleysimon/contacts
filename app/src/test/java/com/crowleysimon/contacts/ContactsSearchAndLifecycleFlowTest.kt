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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@RunWith(RobolectricTestRunner::class)
class ContactsSearchAndLifecycleFlowTest {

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
    private val search get() = robot.search
    private val detail get() = robot.detail

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(
                ContactFixtures.alice(),
                ContactFixtures.zoe(),
            ),
        )
        robot.waitForIdle()
    }

    @Test
    fun poundOpensSearchFiltersAndOpensMatchingContactDetail() {
        home.openSearch()
        navigation.assertSearch()

        search.enterQuery("Zoe")
        robot.waitForIdle()
        search.assertResultVisible("Zoe Parker", substring = true)

        search.pressKeyPair(KeyEvent.KEYCODE_DPAD_DOWN)
        search.openSelectedResult()
        navigation.assertDetail(2L)
        detail.assertPhone("0499 888 777")
    }

    @Test
    fun fullMultiWordNameMatchesInSearch() {
        home.openSearch()
        navigation.assertSearch()

        search.enterQuery("Alice Smith")
        robot.waitForIdle()
        search.assertResultVisible("0400 111 222")
    }

    @Test
    fun heldCallKeyDoesNotPushDuplicateEditScreens() {
        robot.pressKeyPair(KeyEvent.KEYCODE_CALL, repeatCount = 0)
        robot.pressKeyPair(KeyEvent.KEYCODE_CALL, repeatCount = 1)
        robot.pressKeyPair(KeyEvent.KEYCODE_CALL, repeatCount = 2)
        navigation.assertEditor()
        robot.edit.pressKeyPair(KeyEvent.KEYCODE_BACK)
        navigation.assertHome()
    }

    @Test
    fun searchQueryAndResultFocusSurviveActivityRecreation() {
        home.openSearch()
        search.enterQuery("Zoe")
        robot.waitForIdle()
        search.pressKeyPair(KeyEvent.KEYCODE_DPAD_DOWN)

        robot.recreateActivity()
        robot.waitForIdle()

        navigation.assertSearch()
        search.assertResultVisible("Zoe Parker", substring = true)
        search.openSelectedResult()
        navigation.assertDetail(2L)
    }

    @Test
    fun activityRecreationPreservesDetailScreen() {
        home.openContactWithShortcut(2)
        navigation.assertDetail(2L)

        robot.recreateActivity()
        robot.waitForIdle()
        detail.assertTextDisplayed("Zoe Parker")
        detail.assertPhone("0499 888 777")
    }
}
