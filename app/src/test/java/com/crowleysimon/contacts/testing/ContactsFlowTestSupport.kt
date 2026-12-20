package com.crowleysimon.contacts.testing

import android.Manifest
import android.app.Application
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.crowleysimon.contacts.MainActivity
import org.junit.rules.ExternalResource
import org.robolectric.Shadows

typealias ContactsComposeRule = AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>

/**
 * Grants the given runtime permissions before [MainActivity] launches.
 */
fun permissionsRule(vararg permissions: String): ExternalResource = object : ExternalResource() {
    override fun before() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadow = Shadows.shadowOf(app)
        shadow.denyPermissions(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
        )
        if (permissions.isNotEmpty()) {
            shadow.grantPermissions(*permissions)
        }
    }
}

/** Dispatches a single hardware key press (`ACTION_DOWN(0)` followed by `ACTION_UP(0)`). */
fun ContactsComposeRule.pressKey(keyCode: Int) {
    runOnUiThread {
        activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, 0))
        activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_UP, keyCode, 0))
    }
    waitForIdle()
}

/**
 * Dispatches a realistic held-key stream: `DOWN(0), DOWN(1), ..., DOWN(repeats), UP(0)`,
 * advancing a frame between each event with no `ACTION_UP` between repeats.
 */
fun ContactsComposeRule.holdKey(keyCode: Int, repeats: Int = 3) {
    for (repeat in 0..repeats) {
        runOnUiThread {
            activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, repeat))
        }
        waitForIdle()
    }
    runOnUiThread {
        activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_UP, keyCode, 0))
    }
    waitForIdle()
}

/** Dispatches Back via the Activity's [androidx.activity.OnBackPressedDispatcher]. */
fun ContactsComposeRule.pressBack() {
    activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    waitForIdle()
}

/** Condition-based wait for text unique to the destination screen or loaded async data. */
fun ContactsComposeRule.awaitText(
    text: String,
    substring: Boolean = false,
    timeoutMs: Long = 5_000L,
) {
    waitUntil(timeoutMs) {
        onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
    }
}

/** Condition-based wait for text to disappear. */
fun ContactsComposeRule.awaitTextGone(
    text: String,
    substring: Boolean = false,
    timeoutMs: Long = 5_000L,
) {
    waitUntil(timeoutMs) {
        onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isEmpty()
    }
}

/** Condition-based wait for a node with [tag]. */
fun ContactsComposeRule.awaitTag(
    tag: String,
    timeoutMs: Long = 5_000L,
) {
    waitUntil(timeoutMs) {
        onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }
}
