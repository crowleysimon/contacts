package com.crowleysimon.contacts

import android.Manifest
import android.app.Application
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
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
class ContactsSearchAndLifecycleFlowTest {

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
                contact(id = 1, name = "Alice Smith", phone = "0400 111 222"),
                contact(id = 2, name = "Zoe Parker", phone = "0499 888 777"),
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
    fun poundOpensSearchFiltersAndOpensMatchingContactDetail() {
        press(KeyEvent.KEYCODE_POUND)
        assertEquals(Screen.Search, navigator.current)

        composeRule.onNode(hasSetTextAction()).performTextInput("Zoe")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Zoe Parker", substring = true).assertIsDisplayed()

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(Screen.Detail(2L), navigator.current)
        composeRule.onNodeWithText("0499 888 777").assertIsDisplayed()
    }

    @Test
    fun fullMultiWordNameMatchesInSearch() {
        press(KeyEvent.KEYCODE_POUND)
        assertEquals(Screen.Search, navigator.current)

        composeRule.onNode(hasSetTextAction()).performTextInput("Alice Smith")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("0400 111 222").assertIsDisplayed()
    }

    @Test
    fun heldCallKeyDoesNotPushDuplicateEditScreens() {
        press(KeyEvent.KEYCODE_CALL, repeatCount = 0)
        press(KeyEvent.KEYCODE_CALL, repeatCount = 1)
        press(KeyEvent.KEYCODE_CALL, repeatCount = 2)
        assertEquals(Screen.Edit(null), navigator.current)
        press(KeyEvent.KEYCODE_BACK)
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun searchQueryAndResultFocusSurviveActivityRecreation() {
        press(KeyEvent.KEYCODE_POUND)
        composeRule.onNode(hasSetTextAction()).performTextInput("Zoe")
        composeRule.waitForIdle()
        press(KeyEvent.KEYCODE_DPAD_DOWN)

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()

        assertEquals(Screen.Search, navigator.current)
        composeRule.onNodeWithText("Zoe Parker", substring = true).assertIsDisplayed()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(Screen.Detail(2L), navigator.current)
    }

    @Test
    fun activityRecreationPreservesDetailScreen() {
        press(KeyEvent.KEYCODE_2)
        assertEquals(Screen.Detail(2L), navigator.current)

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Zoe Parker").assertIsDisplayed()
        composeRule.onNodeWithText("0499 888 777").assertIsDisplayed()
    }
}
