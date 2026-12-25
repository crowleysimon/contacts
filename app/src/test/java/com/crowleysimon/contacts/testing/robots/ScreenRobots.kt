package com.crowleysimon.contacts.testing.robots

import android.content.Intent
import android.view.KeyEvent
import androidx.lifecycle.Lifecycle
import com.crowleysimon.contacts.MainActivity

/** A screen-facing robot. Compose mechanics are delegated to the active test harness. */
abstract class ScreenRobot(
    interactions: ScreenInteractions,
) : ScreenInteractions by interactions {
    private val app: ContactsAppRobot? = interactions as? ContactsAppRobot

    protected fun app(): ContactsAppRobot = checkNotNull(app) {
        "This operation needs the MainActivity harness"
    }

    fun pressKey(keyCode: Int) = app().pressKey(keyCode)

    fun pressKeyPair(keyCode: Int, repeatCount: Int = 0) = app().pressKeyPair(keyCode, repeatCount)

    fun holdKey(keyCode: Int, repeats: Int = 3) = app().holdKey(keyCode, repeats)

    fun pressBack() = app().pressBack()

    fun nextStartedActivity(): Intent? = app().nextStartedActivity()

    fun onActivity(action: (MainActivity) -> Unit) = app().onActivity(action)

    val hints get() = HintBarRobot(this)

    fun enterHardwareDigits(digits: String) {
        digits.forEach { digit ->
            require(digit.isDigit()) { "Expected only hardware digits, got $digits" }
            pressKey(KeyEvent.KEYCODE_0 + digit.digitToInt())
        }
    }

    fun recreateActivity() = app().recreateActivity()

    fun moveActivityTo(state: Lifecycle.State) = app().moveActivityTo(state)
}

class HomeRobot(interactions: ScreenInteractions) : ScreenRobot(interactions) {
    fun openSelectedContact(): ContactDetailRobot {
        pressKeyPair(KeyEvent.KEYCODE_DPAD_CENTER)
        return app().detail
    }

    fun openContactWithShortcut(number: Int): ContactDetailRobot {
        require(number in 1..9)
        pressKeyPair(KeyEvent.KEYCODE_0 + number)
        return app().detail
    }

    fun openActions(): ContactActionsRobot {
        pressKey(KeyEvent.KEYCODE_STAR)
        return app().actions
    }

    fun openSearch(): SearchRobot {
        pressKeyPair(KeyEvent.KEYCODE_POUND)
        return app().search
    }

    fun openActionsWithKeyPair(): ContactActionsRobot {
        pressKeyPair(KeyEvent.KEYCODE_STAR)
        return app().actions
    }

    fun openSearchUsingKeypad(): SearchRobot {
        pressKey(KeyEvent.KEYCODE_POUND)
        return app().search
    }

    fun newContact(): EditContactRobot {
        pressKeyPair(KeyEvent.KEYCODE_CALL)
        return app().edit
    }

    fun newContactWithHardwareKey(): EditContactRobot {
        pressKey(KeyEvent.KEYCODE_CALL)
        return app().edit
    }

    fun assertContactVisible(name: String, substring: Boolean = false) {
        assertTextDisplayed(name, substring = substring)
    }
}

class ContactDetailRobot(interactions: ScreenInteractions) : ScreenRobot(interactions) {
    fun openActions(): ContactActionsRobot {
        pressKey(KeyEvent.KEYCODE_STAR)
        return app().actions
    }

    fun backToHome(): HomeRobot {
        pressKeyPair(KeyEvent.KEYCODE_BACK)
        return app().home
    }

    fun assertPhone(phone: String) = assertTextDisplayed(phone)

    fun assertEmail(email: String) = assertTextDisplayed(email)

    fun assertMissing() = assertTextDisplayed("Contact not found")
}

class ContactActionsRobot(interactions: ScreenInteractions) : ScreenRobot(interactions) {
    fun deleteConfirmation() = ConfirmationDialogRobot(this, "Delete contact?")

    fun backToDetail(): ContactDetailRobot {
        pressBack()
        return app().detail
    }

    fun openEditor(): EditContactRobot {
        pressKey(KeyEvent.KEYCODE_4)
        return app().edit
    }
}

class EditContactRobot(interactions: ScreenInteractions) : ScreenRobot(interactions) {
    fun discardConfirmation() = ConfirmationDialogRobot(this, "Discard changes?")

    fun enterName(name: String) = enterTextInTag("field-name", name)

    fun enterPhone(phone: String) = enterTextInTag("field-phone", phone)

    fun assertName(name: String) = assertTagText("field-name", name)

    fun assertPhone(phone: String) = assertTagText("field-phone", phone)
}

class SearchRobot(interactions: ScreenInteractions) : ScreenRobot(interactions) {
    fun enterQuery(query: String) = enterText(query)

    fun openSelectedResult(): ContactDetailRobot {
        pressKeyPair(KeyEvent.KEYCODE_DPAD_CENTER)
        return app().detail
    }

    fun openResultWithShortcut(number: Int): ContactDetailRobot {
        require(number in 1..9)
        pressKey(KeyEvent.KEYCODE_0 + number)
        return app().detail
    }

    fun openActions(): ContactActionsRobot {
        pressKey(KeyEvent.KEYCODE_STAR)
        return app().actions
    }

    fun backToResults(): SearchRobot {
        pressBack()
        return this
    }

    fun assertResultVisible(name: String, substring: Boolean = false) {
        assertTextDisplayed(name, substring = substring)
    }
}

class PermissionRobot(interactions: ScreenInteractions) : ScreenRobot(interactions) {
    fun assertPermissionScreen() = assertTextDisplayed("Contacts access")
}

class HintBarRobot(interactions: ScreenInteractions) : ScreenRobot(interactions) {
    fun assertVisible(vararg hints: Hint) = hints.forEach { assertTagExists(it.tag) }

    fun assertDisplayed(vararg hints: Hint) = hints.forEach { assertTagDisplayed(it.tag) }

    fun assertAbsent(vararg hints: Hint) = hints.forEach { assertTagAbsent(it.tag) }

    fun click(hint: Hint) = clickTag(hint.tag)

    fun assertPinnedToRootBottom() {
        // DeviceConfigurationOverride exposes the host and content roots; either
        // carries the same full-window bounds.
        val root = rootBounds()
        val bar = tagBounds("hint-bar")

        org.junit.Assert.assertEquals("hint bar must span the app width", root.left.value, bar.left.value, 0.5f)
        org.junit.Assert.assertEquals("hint bar must span the app width", root.right.value, bar.right.value, 0.5f)
        org.junit.Assert.assertEquals(
            "hint bar must stay pinned to the app root while the IME inset shows",
            root.bottom.value,
            bar.bottom.value,
            0.5f,
        )
    }
}

enum class Hint(val tag: String) {
    OK("hint-OK"),
    CALL("hint-Call"),
    BACK("hint-Back"),
    STAR("hint-*"),
    POUND("hint-#"),
    NUMBER_SHORTCUTS("hint-1–9"),
}
