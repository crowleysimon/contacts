package com.crowleysimon.contacts.testing.robots

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.PlatformTextInputSession
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.PlatformTextInputMethodTestOverride
import androidx.compose.ui.test.WindowInsets as OverriddenWindowInsets
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.core.view.WindowInsetsCompat
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Owns every Compose-test interaction for a screen test. Test classes describe
 * the screen and the expected outcome; this class owns the mechanics of finding
 * nodes, sending input, waiting, restoring state, and measuring rendered UI.
 */
open class ComposeRobot<R : ComposeContentTestRule>(
    protected val composeRule: R,
) : TestRule, ScreenInteractions {
    private val restorationTester by lazy { StateRestorationTester(composeRule) }

    final override fun apply(base: Statement, description: Description): Statement =
        composeRule.apply(base, description)

    override fun setContent(
        windowSize: DpSize?,
        windowInsets: WindowInsetsCompat?,
        preserveInstanceState: Boolean,
        content: @Composable () -> Unit,
    ) {
        require(windowSize == null || windowInsets == null) {
            "Window-size and window-inset overrides are used separately"
        }
        val configuredContent: @Composable () -> Unit = {
            when {
                windowSize != null -> DeviceConfigurationOverride(
                    DeviceConfigurationOverride.WindowSize(windowSize),
                ) {
                    content()
                }

                windowInsets != null -> DeviceConfigurationOverride(
                    DeviceConfigurationOverride.OverriddenWindowInsets(windowInsets),
                ) {
                    content()
                }

                else -> content()
            }
        }
        if (preserveInstanceState) {
            restorationTester.setContent(configuredContent)
        } else {
            composeRule.setContent(configuredContent)
        }
    }

    override fun restoreState() = restorationTester.emulateSavedInstanceStateRestore()

    override fun waitForIdle() = composeRule.waitForIdle()

    override fun waitUntil(condition: () -> Boolean) = composeRule.waitUntil(condition = condition)

    override fun waitUntil(timeoutMillis: Long, condition: () -> Boolean) =
        composeRule.waitUntil(timeoutMillis = timeoutMillis, condition = condition)

    override fun <T> runOnIdle(action: () -> T): T = composeRule.runOnIdle(action)

    override fun <T> runOnUiThread(action: () -> T): T = composeRule.runOnUiThread(action)

    override fun setClockAutoAdvance(enabled: Boolean) {
        composeRule.mainClock.autoAdvance = enabled
    }

    override fun advanceFrame() = composeRule.mainClock.advanceTimeByFrame()

    override fun awaitText(text: String, substring: Boolean, timeoutMillis: Long) {
        waitUntil(timeoutMillis) { textExists(text, substring) }
    }

    override fun awaitTextGone(text: String, substring: Boolean, timeoutMillis: Long) {
        waitUntil(timeoutMillis) { !textExists(text, substring) }
    }

    override fun awaitTag(tag: String, timeoutMillis: Long) {
        waitUntil(timeoutMillis) {
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    override fun assertTextDisplayed(text: String, substring: Boolean) {
        composeRule.onNodeWithText(text, substring = substring).assertIsDisplayed()
    }

    override fun assertTextExists(text: String, substring: Boolean) {
        composeRule.onNodeWithText(text, substring = substring).assertExists()
    }

    override fun assertTextAbsent(text: String, substring: Boolean) {
        composeRule.onNodeWithText(text, substring = substring).assertDoesNotExist()
    }

    override fun assertLastTextDisplayed(text: String, substring: Boolean) {
        composeRule.onAllNodesWithText(text, substring = substring).onLast().assertIsDisplayed()
    }

    override fun assertLastTextExists(text: String, substring: Boolean) {
        composeRule.onAllNodesWithText(text, substring = substring).onLast().assertExists()
    }

    override fun textExists(text: String, substring: Boolean): Boolean =
        composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    override fun textCount(text: String, substring: Boolean): Int =
        composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().size

    override fun contentDescriptionExists(text: String, substring: Boolean): Boolean =
        composeRule.onAllNodesWithContentDescription(text, substring = substring)
            .fetchSemanticsNodes().isNotEmpty()

    override fun assertTagDisplayed(tag: String) {
        composeRule.onNodeWithTag(tag).assertIsDisplayed()
    }

    override fun assertTagExists(tag: String) {
        composeRule.onNodeWithTag(tag).assertExists()
    }

    override fun assertTagAbsent(tag: String) {
        composeRule.onNodeWithTag(tag).assertDoesNotExist()
    }

    override fun assertTagText(tag: String, text: String, substring: Boolean) {
        composeRule.onNodeWithTag(tag).assertTextContains(text, substring = substring)
    }

    override fun assertTagFocused(tag: String) {
        composeRule.onNodeWithTag(tag).assertIsFocused()
    }

    override fun assertTagNotFocused(tag: String) {
        composeRule.onNodeWithTag(tag).assertIsNotFocused()
    }

    override fun clickText(text: String, substring: Boolean) {
        composeRule.onNodeWithText(text, substring = substring).performClick()
    }

    override fun clickLastText(text: String, substring: Boolean) {
        composeRule.onAllNodesWithText(text, substring = substring).onLast().performClick()
    }

    override fun clickTag(tag: String) {
        composeRule.onNodeWithTag(tag).performClick()
    }

    override fun enterText(text: String, fieldIndex: Int?) {
        if (fieldIndex == null) {
            composeRule.onNode(hasSetTextAction()).performTextInput(text)
        } else {
            composeRule.onAllNodes(hasSetTextAction())[fieldIndex].performTextInput(text)
        }
    }

    override fun enterTextInTag(tag: String, text: String) {
        composeRule.onNodeWithTag(tag).performTextInput(text)
    }

    override fun replaceTextInTag(tag: String, text: String) {
        composeRule.onNodeWithTag(tag).performTextReplacement(text)
    }

    override fun clearTextInTag(tag: String) {
        composeRule.onNodeWithTag(tag).performTextClearance()
    }

    override fun focusTag(tag: String) {
        composeRule.onNodeWithTag(tag).requestFocus()
    }

    override fun pressKeyOnTag(tag: String, key: Key) {
        composeRule.onNodeWithTag(tag).performKeyInput { pressKey(key) }
    }

    override fun pressKeyOnRoot(key: Key) {
        composeRule.onRoot().performKeyInput { pressKey(key) }
    }

    override fun keyDownAndUpOnTag(tag: String, key: Key) {
        composeRule.onNodeWithTag(tag).performKeyInput {
            keyDown(key)
            keyUp(key)
        }
    }

    override fun rootBounds(): DpRect = composeRule.onAllNodes(isRoot())[0].getUnclippedBoundsInRoot()

    override fun tagBounds(tag: String): DpRect = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    override fun captureRootPixels(): PixelMap = composeRule.onRoot().captureToImage().toPixelMap()
}

/** The Compose-test owner for tests that render an isolated composable. */
class ScreenTestHarness : ComposeRobot<ComposeContentTestRule>(createComposeRule())

/** Keeps device-window overrides out of test classes without changing composition nesting. */
@Composable
fun RobotWindowSizeOverride(size: DpSize, content: @Composable () -> Unit) =
    DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(size)) {
        content()
    }

@Composable
fun RobotWindowInsetsOverride(insets: WindowInsetsCompat, content: @Composable () -> Unit) =
    DeviceConfigurationOverride(DeviceConfigurationOverride.OverriddenWindowInsets(insets)) {
        content()
    }

/** Keeps the deprecated platform-input override out of test classes. */
@OptIn(ExperimentalTestApi::class)
@Composable
fun RobotPlatformTextInputOverride(
    session: PlatformTextInputSession,
    content: @Composable () -> Unit,
) = PlatformTextInputMethodTestOverride(session, content)
