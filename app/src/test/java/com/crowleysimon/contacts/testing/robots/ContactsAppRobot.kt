package com.crowleysimon.contacts.testing.robots

import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.crowleysimon.contacts.MainActivity
import org.robolectric.Shadows

/** The robot for full Contacts flows: real MainActivity, real hardware keys and lifecycle. */
class ContactsAppRobot : ComposeRobot<ActivityComposeRule>(createAndroidComposeRule<MainActivity>()) {
    val home = HomeRobot(this)
    val detail = ContactDetailRobot(this)
    val actions = ContactActionsRobot(this)
    val edit = EditContactRobot(this)
    val search = SearchRobot(this)
    val permission = PermissionRobot(this)

    val intents by lazy { StartedIntentRobot { nextStartedActivity() } }

    val activity: MainActivity get() = composeRule.activity

    inline fun <reified T : androidx.lifecycle.ViewModel> viewModel(): T =
        androidx.lifecycle.ViewModelProvider(activity)[T::class.java]

    fun onActivity(action: (MainActivity) -> Unit) {
        composeRule.activityRule.scenario.onActivity(action)
    }

    fun recreateActivity() {
        composeRule.activityRule.scenario.recreate()
    }

    fun moveActivityTo(state: Lifecycle.State) {
        composeRule.activityRule.scenario.moveToState(state)
    }

    fun nextStartedActivity(): Intent? = Shadows.shadowOf(activity).nextStartedActivity

    fun pressKey(keyCode: Int, repeatCount: Int = 0) {
        dispatchKeyStream(keyEvents(keyCode, repeatCount = 0, repeats = repeatCount))
    }

    /** Exact two-event dispatch used by the older per-class helpers. */
    fun pressKeyPair(keyCode: Int, repeatCount: Int = 0) {
        runOnUiThread {
            activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, repeatCount))
            activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_UP, keyCode, 0))
        }
        waitForIdle()
    }

    fun holdKey(keyCode: Int, repeats: Int = 3) {
        dispatchKeyStream(keyEvents(keyCode, repeatCount = 0, repeats = repeats))
    }

    fun pressBack() {
        onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitForIdle()
    }

    private fun dispatchKeyStream(events: List<KeyEvent>) {
        events.forEach { event ->
            onActivity { it.dispatchKeyEvent(event) }
            waitForIdle()
        }
    }

    private fun keyEvents(keyCode: Int, repeatCount: Int, repeats: Int): List<KeyEvent> = buildList {
        add(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, repeatCount))
        repeat(repeats) { index ->
            add(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, index + 1))
        }
        add(KeyEvent(0L, 0L, KeyEvent.ACTION_UP, keyCode, 0))
    }
}

typealias ActivityComposeRule = AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>
