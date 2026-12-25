package com.crowleysimon.contacts.ui.screens.detail

import android.app.Application
import android.content.Intent
import androidx.compose.ui.input.key.Key
import com.crowleysimon.contacts.testing.robots.ContactDetailRobot
import com.crowleysimon.contacts.testing.robots.Hint
import com.crowleysimon.contacts.testing.robots.NavigatorRobot
import com.crowleysimon.contacts.testing.robots.StartedIntentRobot
import com.crowleysimon.contacts.testing.robots.ScreenTestHarness
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.contacts.data.EmailAddress
import com.crowleysimon.contacts.data.PhoneNumber
import com.crowleysimon.contacts.ui.ContactUiState
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class DetailScreenTest {
    @get:Rule
    val robot = ScreenTestHarness()

    private val detail = ContactDetailRobot(robot)

    private val navigator = Navigator()
    private val navigation = NavigatorRobot(navigator)
    private val controller = AppController(navigator)

    private fun setScreen(readOnly: Boolean = false) {
        val contact = contact(
            id = 5,
            name = "Alice Smith",
            phone = "0400 111 222",
            email = "alice@example.com",
            note = "Call after lunch",
            readOnly = readOnly,
        )
        detail.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Loaded(contact),
                    callbacks = DetailCallbacks(
                        onActions = { navigator.push(Screen.Actions(it)) },
                        onBack = { navigator.pop() },
                    ),
                    controller = controller,
                )
            }
        }
        detail.waitForIdle()
    }

    @Test
    fun `detail shows the phone, email and note`() {
        setScreen()

        detail.assertTextDisplayed("Alice Smith")
        detail.assertTextDisplayed("0400 111 222")
        detail.assertTextDisplayed("alice@example.com")
        detail.assertTextDisplayed("Call after lunch")
        detail.assertTextDisplayed("Mobile")
    }

    @Test
    fun `star opens the actions screen`() {
        setScreen()

        detail.runOnIdle { controller.handleKey(HardwareKey.Star) }

        navigation.assertActions(5)
    }

    @Test
    fun `star stays inert for a display-only restored contact`() {
        detail.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Loaded(
                        contact(id = 5, name = "Alice", phone = "0400"),
                        restored = true,
                    ),
                    callbacks = DetailCallbacks(
                        onActions = { navigator.push(Screen.Actions(it)) },
                        onBack = {},
                    ),
                    controller = controller,
                )
            }
        }

        detail.assertTagExists("contact-resolving")
        detail.hints.assertAbsent(Hint.STAR)
        detail.runOnIdle { controller.handleKey(HardwareKey.Star) }
        navigation.assertHome()
    }

    @Test
    fun `read-only contacts say so and still show the data`() {
        setScreen(readOnly = true)

        detail.assertTextDisplayed("Read-only account", substring = true)
        detail.assertTextDisplayed("0400 111 222")
    }

    @Test
    fun `missing contact shows the honest empty state`() {
        detail.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Missing,
                    callbacks = DetailCallbacks(onActions = {}, onBack = {}),
                )
            }
        }

        detail.assertTextDisplayed("Contact not found")
    }

    @Test
    fun `duplicate phone numbers and emails do not crash LazyColumn keys`() {
        val dupContact = contact(id = 9, name = "Multi Account").copy(
            phones = listOf(
                PhoneNumber("0420 861 557", android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null, true),
                PhoneNumber("0420 861 557", android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null, false),
            ),
            emails = listOf(
                EmailAddress("same@example.com", android.provider.ContactsContract.CommonDataKinds.Email.TYPE_HOME, null, true),
                EmailAddress("same@example.com", android.provider.ContactsContract.CommonDataKinds.Email.TYPE_WORK, null, false),
            ),
        )
        detail.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Loaded(dupContact),
                    callbacks = DetailCallbacks(onActions = {}, onBack = {}),
                    controller = controller,
                )
            }
        }
        detail.waitForIdle()
        detail.assertTextDisplayed("Multi Account")
    }

    @Test
    fun dpadNavigatesToReadOnlyNoteRowWithoutStartingIntent() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val intents = StartedIntentRobot { shadowOf(app).nextStartedActivity }
        val testContact = contact(
            id = 5,
            name = "Alice Smith",
            phone = "0400 111 222",
            email = "alice@example.com",
            note = "Call after lunch",
        ).copy(accountLabels = emptyList())
        detail.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Loaded(testContact),
                    callbacks = DetailCallbacks(
                        onActions = { navigator.push(Screen.Actions(it)) },
                        onBack = { navigator.pop() },
                    ),
                    controller = controller,
                )
            }
        }
        detail.waitForIdle()

        detail.pressKeyOnRoot(Key.DirectionDown)
        detail.waitForIdle()
        detail.pressKeyOnRoot(Key.DirectionDown)
        detail.waitForIdle()

        detail.pressKeyOnRoot(Key.DirectionCenter)
        detail.waitForIdle()
        intents.assertNothingStarted()

        detail.pressKeyOnRoot(Key.DirectionDown)
        detail.waitForIdle()
        detail.pressKeyOnRoot(Key.DirectionCenter)
        detail.waitForIdle()
        intents.assertDial()
    }

    @Test
    fun detailHintBarOmitsOkAndBackHintsOnLoaded() {
        setScreen()

        detail.hints.assertAbsent(Hint.OK, Hint.BACK)
        detail.hints.assertVisible(Hint.CALL, Hint.STAR)
    }

    @Test
    fun detailHintBarOmitsBackHintOnMissing() {
        detail.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Missing,
                    callbacks = DetailCallbacks(onActions = {}, onBack = {}),
                )
            }
        }
        detail.waitForIdle()

        detail.hints.assertAbsent(Hint.BACK)
    }

    @Test
    fun detailHintBarOmitsBackHintOnLoading() {
        detail.setClockAutoAdvance(false)
        detail.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Loading,
                    callbacks = DetailCallbacks(onActions = {}, onBack = {}),
                )
            }
        }
        detail.advanceFrame()

        detail.assertTagExists("detail-loading")
        detail.hints.assertAbsent(Hint.BACK)
    }

    @Test
    fun numberShortcutActivatesEmailAndOmitsNote() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val intents = StartedIntentRobot { shadowOf(app).nextStartedActivity }
        setScreen()

        detail.assertTextDisplayed("1 Mobile")
        detail.assertTextDisplayed("2 Email")
        detail.assertTextAbsent("3 Note")
        detail.assertTextAbsent("3")

        detail.pressKeyOnRoot(Key.Two)
        detail.waitForIdle()

        intents.assertAction(Intent.ACTION_SENDTO)
    }
}
