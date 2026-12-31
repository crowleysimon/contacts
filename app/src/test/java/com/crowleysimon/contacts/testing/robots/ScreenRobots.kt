package com.crowleysimon.contacts.testing.robots

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement

private const val DEFAULT_TIMEOUT_MS = 5_000L

private fun ContactsAppRobot.awaitNodeWithText(text: String, substring: Boolean = false) {
    waitUntil(DEFAULT_TIMEOUT_MS) {
        composeRule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes()
            .isNotEmpty()
    }
}

private fun ContactsAppRobot.awaitNodeWithTextGone(text: String, substring: Boolean = false) {
    waitUntil(DEFAULT_TIMEOUT_MS) {
        composeRule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes()
            .isEmpty()
    }
}

private fun ContactsAppRobot.awaitNodeWithTag(tag: String) {
    waitUntil(DEFAULT_TIMEOUT_MS) {
        composeRule.onAllNodesWithTag(tag)
            .fetchSemanticsNodes()
            .isNotEmpty()
    }
}

class HomeRobot(private val app: ContactsAppRobot) {
    fun awaitContact(name: String) = app.awaitNodeWithText(name, substring = true)

    fun awaitNoFavourites() = app.awaitNodeWithText("No favourites yet")

    fun switchToAllTab() {
        app.pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)
    }

    fun switchToFavouritesTab() {
        app.pressKey(KeyEvent.KEYCODE_DPAD_LEFT)
    }

    fun awaitContactCount(count: Int) {
        val label = if (count == 1) "1 contact" else "$count contacts"
        app.awaitNodeWithText(label, substring = true)
    }

    fun awaitEmpty(readOnly: Boolean = false) {
        app.awaitNodeWithText("No contacts yet")
        val subtitle = if (readOnly) "Press # to search" else "Press Call to add one, or # to search"
        app.composeRule.onNodeWithText(subtitle).assertIsDisplayed()
        if (readOnly) {
            check(
                app.composeRule.onAllNodesWithText("Press Call to add one", substring = true)
                    .fetchSemanticsNodes()
                    .isEmpty(),
            ) { "Read-only empty state must not prompt to add contacts" }
        }
    }

    fun awaitWriteDeniedBanner() {
        app.awaitNodeWithTag("home-write-denied")
        app.composeRule.onNodeWithTag("home-write-denied").assertIsDisplayed()
    }

    fun openSelectedContact(): ContactDetailRobot {
        app.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        return app.detail
    }

    fun openContactWithShortcut(number: Int): ContactDetailRobot {
        require(number in 1..9)
        app.pressKey(KeyEvent.KEYCODE_0 + number)
        return app.detail
    }

    fun openActions(): ContactActionsRobot {
        app.pressKey(KeyEvent.KEYCODE_STAR)
        return app.actions
    }

    fun openSearch(): SearchRobot {
        app.pressKey(KeyEvent.KEYCODE_POUND)
        return app.search
    }

    fun newContact(): EditContactRobot {
        app.pressKey(KeyEvent.KEYCODE_CALL)
        return app.edit
    }

    fun assertContactVisible(name: String, substring: Boolean = false) {
        app.composeRule.onNodeWithText(name, substring = substring).assertIsDisplayed()
    }

    fun assertShown() {
        app.composeRule.onNodeWithTag("home-screen").assertIsDisplayed()
    }
}

class ContactDetailRobot(private val app: ContactsAppRobot) {
    fun awaitPhone(phone: String) = app.awaitNodeWithText(phone)

    fun awaitAddress(address: String) = app.awaitNodeWithText(address)

    fun awaitNoPhone() = app.awaitNodeWithText("No phone number")

    fun openActions(): ContactActionsRobot {
        app.pressKey(KeyEvent.KEYCODE_STAR)
        return app.actions
    }

    fun backToHome(): HomeRobot {
        app.pressKey(KeyEvent.KEYCODE_BACK)
        return app.home
    }

    fun assertName(name: String) {
        app.composeRule.onNodeWithText(name).assertIsDisplayed()
    }

    fun assertPhone(phone: String) {
        app.composeRule.onNodeWithText(phone).assertIsDisplayed()
    }

    fun assertEmail(email: String) {
        app.composeRule.onNodeWithText(email).assertIsDisplayed()
    }

    fun assertMissing() {
        app.composeRule.onNodeWithText("Contact not found").assertIsDisplayed()
    }
}

class ContactActionsRobot(private val app: ContactsAppRobot) {
    fun deleteConfirmation() = ConfirmationDialogRobot(
        app = app,
        title = "Delete contact?",
        confirmLabel = "Delete contact",
    )

    fun awaitFavoriteAction(favorited: Boolean = false) {
        app.awaitNodeWithText(if (favorited) "Remove from favourites" else "Add to favourites")
    }

    fun awaitMessageAction() = app.awaitNodeWithText("Message")

    fun awaitContactHeader(name: String) = app.awaitNodeWithText(name, substring = true)

    fun awaitResolvingWritesDisabled() =
        app.awaitNodeWithText("Resolving contact. Writes are temporarily unavailable.")

    fun awaitError() = app.awaitNodeWithText("Could not change the contact")

    fun openEditor(): EditContactRobot {
        app.pressKey(KeyEvent.KEYCODE_4)
        return app.edit
    }

    fun backToDetail(): ContactDetailRobot {
        app.pressBack()
        return app.detail
    }
}

class EditContactRobot(private val app: ContactsAppRobot) {
    fun discardConfirmation() = ConfirmationDialogRobot(
        app = app,
        title = "Discard changes?",
        confirmLabel = "Discard",
        useLastConfirm = true,
    )

    fun awaitNewContact() = app.awaitNodeWithText("New contact")

    fun awaitEditContact() = app.awaitNodeWithText("Edit contact")

    fun awaitNameField() = app.awaitNodeWithTag("field-name")

    fun awaitPhoneField() = app.awaitNodeWithTag("field-phone")

    fun awaitSaveError() = app.awaitNodeWithText("Could not save the contact")

    fun enterName(name: String) {
        app.composeRule.onNodeWithTag("field-name").performTextInput(name)
    }

    fun enterPhone(phone: String) {
        app.composeRule.onNodeWithTag("field-phone").performTextInput(phone)
    }

    fun replaceName(name: String) {
        app.composeRule.onNodeWithTag("field-name").performTextReplacement(name)
    }

    fun replaceNote(note: String) {
        app.composeRule.onNodeWithTag("field-note").performTextReplacement(note)
    }

    fun enterPhoneDigits(digits: String) = app.enterHardwareDigits(digits)

    fun tapSave() {
        app.composeRule.onNodeWithText("Save").performClick()
        app.waitForIdle()
    }

    fun tapBackHint() {
        app.composeRule.onNodeWithTag("hint-Back").performClick()
    }

    fun saveWithOk() = app.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)

    fun assertName(name: String) {
        app.composeRule.onNodeWithTag("field-name").assertTextContains(name)
    }

    fun assertPhone(phone: String) {
        app.composeRule.onNodeWithTag("field-phone").assertTextContains(phone)
    }

    fun assertEmail(email: String) {
        app.composeRule.onNodeWithTag("field-email").assertTextContains(email)
    }

    fun assertNote(note: String) {
        app.composeRule.onNodeWithTag("field-note").assertTextContains(note)
    }
}

class SearchRobot(private val app: ContactsAppRobot) {
    fun awaitReady() = app.awaitNodeWithText("Name or number")

    fun awaitResult(name: String) = app.awaitNodeWithText(name, substring = true)

    fun awaitResultGone(name: String) = app.awaitNodeWithTextGone(name, substring = true)

    fun awaitNoMatches() = app.awaitNodeWithText("No contacts match")

    fun awaitNoMatchesGone() = app.awaitNodeWithTextGone("No contacts match")

    fun awaitFocusOnResults() = app.awaitNodeWithText("Field")

    fun awaitFocusOnField() = app.awaitNodeWithText("Erase")

    fun enterQuery(query: String) {
        app.composeRule.onNode(hasSetTextAction()).performTextInput(query)
        app.waitForIdle()
    }

    fun enterKeypadDigits(digits: String) = app.enterHardwareDigits(digits)

    fun openSelectedResult(): ContactDetailRobot {
        app.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        return app.detail
    }

    fun openResultWithShortcut(number: Int): ContactDetailRobot {
        require(number in 1..9)
        app.pressKey(KeyEvent.KEYCODE_0 + number)
        return app.detail
    }

    fun openActions(): ContactActionsRobot {
        app.pressKey(KeyEvent.KEYCODE_STAR)
        return app.actions
    }

    fun assertQuery(query: String) {
        app.composeRule.onNodeWithTag("search-field").assertTextContains(query)
    }

    fun assertResultVisible(name: String, substring: Boolean = false) {
        app.composeRule.onNodeWithText(name, substring = substring).assertIsDisplayed()
    }
}
