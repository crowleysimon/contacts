package com.crowleysimon.contacts.ui.screens.detail

import android.app.Application
import android.content.Intent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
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
    val composeRule = createComposeRule()

    private val navigator = Navigator()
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
        composeRule.setContent {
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
        composeRule.waitForIdle()
    }

    @Test
    fun `detail shows the phone, email and note`() {
        setScreen()

        composeRule.onNodeWithText("Alice Smith").assertIsDisplayed()
        composeRule.onNodeWithText("0400 111 222").assertIsDisplayed()
        composeRule.onNodeWithText("alice@example.com").assertIsDisplayed()
        composeRule.onNodeWithText("Call after lunch").assertIsDisplayed()
        composeRule.onNodeWithText("Mobile").assertIsDisplayed()
    }

    @Test
    fun `star opens the actions screen`() {
        setScreen()

        composeRule.runOnIdle { controller.handleKey(HardwareKey.Star) }

        assertEquals(Screen.Actions(5), navigator.current)
    }

    @Test
    fun `star stays inert for a display-only restored contact`() {
        composeRule.setContent {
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

        composeRule.onNodeWithTag("contact-resolving").assertExists()
        composeRule.onNodeWithTag("hint-*").assertDoesNotExist()
        composeRule.runOnIdle { controller.handleKey(HardwareKey.Star) }
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun `read-only contacts say so and still show the data`() {
        setScreen(readOnly = true)

        composeRule.onNodeWithText("Read-only account", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("0400 111 222").assertIsDisplayed()
    }

    @Test
    fun `missing contact shows the honest empty state`() {
        composeRule.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Missing,
                    callbacks = DetailCallbacks(onActions = {}, onBack = {}),
                )
            }
        }

        composeRule.onNodeWithText("Contact not found").assertIsDisplayed()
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
        composeRule.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Loaded(dupContact),
                    callbacks = DetailCallbacks(onActions = {}, onBack = {}),
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Multi Account").assertIsDisplayed()
    }

    @Test
    fun dpadNavigatesToReadOnlyNoteRowWithoutStartingIntent() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val testContact = contact(
            id = 5,
            name = "Alice Smith",
            phone = "0400 111 222",
            email = "alice@example.com",
            note = "Call after lunch",
        ).copy(accountLabels = emptyList())
        composeRule.setContent {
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
        composeRule.waitForIdle()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertNull(shadowOf(app).nextStartedActivity)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        val dialIntent = shadowOf(app).nextStartedActivity
        assertNotNull(dialIntent)
        assertEquals(Intent.ACTION_DIAL, dialIntent.action)
    }

    @Test
    fun detailHintBarOmitsOkAndBackHintsOnLoaded() {
        setScreen()

        composeRule.onNodeWithTag("hint-OK").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-Back").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-Call").assertExists()
        composeRule.onNodeWithTag("hint-*").assertExists()
    }

    @Test
    fun detailHintBarOmitsBackHintOnMissing() {
        composeRule.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Missing,
                    callbacks = DetailCallbacks(onActions = {}, onBack = {}),
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hint-Back").assertDoesNotExist()
    }

    @Test
    fun detailHintBarOmitsBackHintOnLoading() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ContactsTheme {
                DetailScreen(
                    state = ContactUiState.Loading,
                    callbacks = DetailCallbacks(onActions = {}, onBack = {}),
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithTag("detail-loading").assertExists()
        composeRule.onNodeWithTag("hint-Back").assertDoesNotExist()
    }

    @Test
    fun numberShortcutActivatesEmailAndOmitsNote() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        setScreen()

        composeRule.onNodeWithText("1 Mobile").assertIsDisplayed()
        composeRule.onNodeWithText("2 Email").assertIsDisplayed()
        composeRule.onNodeWithText("3 Note").assertDoesNotExist()
        composeRule.onNodeWithText("3").assertDoesNotExist()

        composeRule.onRoot().performKeyInput { pressKey(Key.Two) }
        composeRule.waitForIdle()

        val emailIntent = shadowOf(app).nextStartedActivity
        assertNotNull(emailIntent)
        assertEquals(Intent.ACTION_SENDTO, emailIntent.action)
    }
}
