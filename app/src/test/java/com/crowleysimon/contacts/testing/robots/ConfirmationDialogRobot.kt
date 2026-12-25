package com.crowleysimon.contacts.testing.robots

/** The shared confirmation-dialog mechanics used by actions and editor screens. */
class ConfirmationDialogRobot(
    interactions: ScreenInteractions,
    private val title: String,
) : ScreenRobot(interactions) {
    fun assertExists() = assertTextExists(title)

    fun awaitVisible() = awaitText(title)

    fun assertActionDisplayed(label: String) = assertTextDisplayed(label)

    fun assertLastActionDisplayed(label: String) = assertLastTextDisplayed(label)

    fun assertActionExists(label: String) = assertTextExists(label)

    fun assertDisplayed() = assertTextDisplayed(title)

    fun assertAbsent() = assertTextAbsent(title)

    fun awaitDismissed() = awaitTextGone(title)

    fun cancel() = clickText("Cancel")

    fun confirmWithText(label: String) = clickText(label)

    fun confirmWithLastText(label: String) = clickLastText(label)

    fun confirmWithTag(tag: String = "confirm-action") = clickTag(tag)
}
