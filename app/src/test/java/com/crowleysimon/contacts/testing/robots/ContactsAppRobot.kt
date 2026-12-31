package com.crowleysimon.contacts.testing.robots

import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.crowleysimon.contacts.MainActivity
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.robolectric.Shadows

/** Owns MainActivity, real hardware keys, lifecycle, and started intents for Layer-4 flow tests. */
class ContactsAppRobot : TestRule {
    internal val composeRule: ActivityComposeRule = createAndroidComposeRule<MainActivity>()

    val home = HomeRobot(this)
    val detail = ContactDetailRobot(this)
    val actions = ContactActionsRobot(this)
    val edit = EditContactRobot(this)
    val search = SearchRobot(this)

    val intents = StartedIntentRobot { nextStartedActivity() }

    val activity: MainActivity get() = composeRule.activity

    override fun apply(base: Statement, description: Description): Statement =
        composeRule.apply(base, description)

    inline fun <reified T : ViewModel> viewModel(): T =
        ViewModelProvider(activity)[T::class.java]

    fun onActivity(action: (MainActivity) -> Unit) {
        composeRule.activityRule.scenario.onActivity(action)
    }

    fun recreateActivity() {
        composeRule.activityRule.scenario.recreate()
    }

    fun moveActivityTo(state: Lifecycle.State) {
        composeRule.activityRule.scenario.moveToState(state)
    }

    fun waitForIdle() = composeRule.waitForIdle()

    fun waitUntil(timeoutMillis: Long = 5_000L, condition: () -> Boolean) =
        composeRule.waitUntil(timeoutMillis = timeoutMillis, condition = condition)

    fun nextStartedActivity(): Intent? = Shadows.shadowOf(activity).nextStartedActivity

    /** Dispatches a single hardware key press (`ACTION_DOWN(repeatCount)` followed by `ACTION_UP(0)`). */
    fun pressKey(keyCode: Int, repeatCount: Int = 0) {
        composeRule.runOnUiThread {
            activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, repeatCount))
            activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_UP, keyCode, 0))
        }
        waitForIdle()
    }

    /** Dispatches a held-key stream: `DOWN(0), ..., DOWN(repeats), UP(0)`, idling after each event. */
    fun holdKey(keyCode: Int, repeats: Int = 3) {
        for (repeat in 0..repeats) {
            onActivity { it.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, repeat)) }
            waitForIdle()
        }
        onActivity { it.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_UP, keyCode, 0)) }
        waitForIdle()
    }

    fun pressBack() {
        onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitForIdle()
    }

    internal fun enterHardwareDigits(digits: String) {
        digits.forEach { digit ->
            require(digit.isDigit()) { "Expected only hardware digits, got $digits" }
            pressKey(KeyEvent.KEYCODE_0 + digit.digitToInt())
        }
    }
}

typealias ActivityComposeRule = AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>
