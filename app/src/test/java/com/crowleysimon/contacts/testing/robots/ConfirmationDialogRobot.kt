package com.crowleysimon.contacts.testing.robots

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick

/** Shared confirmation-dialog actions for Delete and Discard prompts. */
class ConfirmationDialogRobot(
    private val app: ContactsAppRobot,
    private val title: String,
    private val confirmLabel: String,
    private val useLastConfirm: Boolean = false,
) {
    fun awaitVisible() {
        app.waitUntil(5_000L) {
            app.composeRule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
        }
    }

    fun awaitDismissed() {
        app.waitUntil(5_000L) {
            app.composeRule.onAllNodesWithText(title).fetchSemanticsNodes().isEmpty()
        }
    }

    fun assertAbsent() {
        app.composeRule.onNodeWithText(title).assertDoesNotExist()
    }

    fun assertCancelDisplayed() {
        app.composeRule.onNodeWithText("Cancel").assertIsDisplayed()
    }

    fun assertConfirmDisplayed() {
        confirmNode().assertIsDisplayed()
    }

    fun cancel() {
        app.composeRule.onNodeWithText("Cancel").performClick()
    }

    fun confirm() {
        confirmNode().performClick()
    }

    private fun confirmNode() = if (useLastConfirm) {
        app.composeRule.onAllNodesWithText(confirmLabel).onLast()
    } else {
        app.composeRule.onNodeWithText(confirmLabel)
    }
}
