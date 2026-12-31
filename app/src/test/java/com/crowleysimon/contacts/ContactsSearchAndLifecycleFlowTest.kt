package com.crowleysimon.contacts

import android.Manifest
import android.view.KeyEvent
import com.crowleysimon.contacts.testing.fixtures.ContactFixtures
import com.crowleysimon.contacts.testing.robots.ContactsFlowHarness
import com.crowleysimon.contacts.ui.FakeContactsRepository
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

    private val home get() = robot.home
    private val search get() = robot.search
    private val detail get() = robot.detail

    @Before
    fun setUp() {
        contactsFlow.inject()
        repository.seed(
            listOf(
                ContactFixtures.alice().copy(starred = true),
                ContactFixtures.zoe().copy(starred = true),
            ),
        )
        robot.waitForIdle()
    }

    @Test
    fun poundOpensSearchFiltersAndOpensMatchingContactDetail() {
        home.openSearch()
        assertEquals(Screen.Search, navigator.current)

        search.enterQuery("Zoe")
        search.assertResultVisible("Zoe Parker", substring = true)

        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        search.openSelectedResult()
        assertEquals(Screen.Detail(2L), navigator.current)
        detail.assertPhone("0499 888 777")
    }

    @Test
    fun fullMultiWordNameMatchesInSearch() {
        home.openSearch()
        assertEquals(Screen.Search, navigator.current)

        search.enterQuery("Alice Smith")
        search.assertResultVisible("0400 111 222")
    }

    @Test
    fun heldCallKeyDoesNotPushDuplicateEditScreens() {
        robot.pressKey(KeyEvent.KEYCODE_CALL, repeatCount = 0)
        robot.pressKey(KeyEvent.KEYCODE_CALL, repeatCount = 1)
        robot.pressKey(KeyEvent.KEYCODE_CALL, repeatCount = 2)
        assertEquals(Screen.Edit(null), navigator.current)
        robot.pressKey(KeyEvent.KEYCODE_BACK)
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun searchQueryAndResultFocusSurviveActivityRecreation() {
        home.openSearch()
        search.enterQuery("Zoe")
        robot.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)

        robot.recreateActivity()
        robot.waitForIdle()

        assertEquals(Screen.Search, navigator.current)
        search.assertResultVisible("Zoe Parker", substring = true)
        search.openSelectedResult()
        assertEquals(Screen.Detail(2L), navigator.current)
    }

    @Test
    fun activityRecreationPreservesDetailScreen() {
        home.openContactWithShortcut(2)
        assertEquals(Screen.Detail(2L), navigator.current)

        robot.recreateActivity()
        robot.waitForIdle()
        detail.assertName("Zoe Parker")
        detail.assertPhone("0499 888 777")
    }
}
