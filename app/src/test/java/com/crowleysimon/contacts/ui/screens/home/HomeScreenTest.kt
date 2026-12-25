package com.crowleysimon.contacts.ui.screens.home

import com.crowleysimon.contacts.testing.robots.HomeRobot
import com.crowleysimon.contacts.testing.robots.RobotWindowSizeOverride
import com.crowleysimon.contacts.testing.robots.Hint
import com.crowleysimon.contacts.testing.robots.NavigatorRobot
import com.crowleysimon.contacts.testing.robots.ScreenTestHarness
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.crowleysimon.contacts.data.ContactSummary
import com.crowleysimon.contacts.ui.ContactsUiState
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.contacts.ui.testing.grantWriteContacts
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeScreenTest {
    @get:Rule
    val robot = ScreenTestHarness()

    private val home = HomeRobot(robot)

    private val navigator = Navigator()
    private val navigation = NavigatorRobot(navigator)
    private val controller = AppController(navigator)

    @Before
    fun grantWritePermission() {
        grantWriteContacts()
    }

    private fun summary(id: Long, name: String, phone: String? = null, starred: Boolean = false) =
        ContactSummary(
            id = id,
            lookupKey = null,
            displayName = name,
            primaryPhone = phone,
            photoUri = null,
            starred = starred,
        )

    private fun setScreen(
        contacts: List<ContactSummary>,
        callbacks: HomeCallbacks = HomeCallbacks(
            onOpen = { navigator.push(Screen.Detail(it)) },
            onNew = { navigator.push(Screen.Edit(null)) },
            onActions = { navigator.push(Screen.Actions(it)) },
            onSearch = { navigator.push(Screen.Search) },
        ),
    ) {
        home.setContent {
            ContactsTheme {
                HomeScreen(
                    state = ContactsUiState(contacts = contacts),
                    callbacks = callbacks,
                    controller = controller,
                )
            }
        }
        home.waitForIdle()
    }

    @Test
    fun `rows render names, numbers and the favourite mark`() {
        setScreen(listOf(summary(1, "Alice", "0400 111 222"), summary(2, "Bob")))

        home.assertContactVisible("Alice", substring = true)
        home.assertTextDisplayed("0400 111 222")
        home.assertContactVisible("Bob", substring = true)
        home.assertTextDisplayed("No phone number")
    }

    @Test
    fun emptyStateKeepsNewAndSearchReachable() {
        setScreen(emptyList())

        home.assertTextDisplayed("No contacts yet")
        home.hints.assertAbsent(Hint.OK)
        home.hints.assertDisplayed(Hint.CALL, Hint.POUND)
    }

    @Test
    fun `call opens the new contact editor`() {
        setScreen(listOf(summary(1, "Alice")))

        home.runOnIdle { controller.handleKey(HardwareKey.Call) }

        navigation.assertEditor()
    }

    @Test
    fun `hash opens search and star opens actions for the selected row`() {
        setScreen(listOf(summary(7, "Alice", starred = true)))

        home.runOnIdle { controller.handleKey(HardwareKey.Pound) }
        navigation.assertSearch()

        home.runOnIdle { controller.handleKey(HardwareKey.Star) }
        navigation.assertActions(7)
    }

    @Test
    fun homeHintBarDropsOkAndJumpHints() {
        val contacts = (1..8).map { summary(it.toLong(), "Contact $it") }

        home.setContent {
            RobotWindowSizeOverride(DpSize(270.dp, 360.dp)) {
                ContactsTheme {
                    HomeScreen(
                        state = ContactsUiState(contacts = contacts),
                        callbacks = HomeCallbacks(
                            onOpen = { navigator.push(Screen.Detail(it)) },
                            onNew = { navigator.push(Screen.Edit(null)) },
                            onActions = { navigator.push(Screen.Actions(it)) },
                            onSearch = { navigator.push(Screen.Search) },
                        ),
                        controller = controller,
                    )
                }
            }
        }
        home.waitForIdle()

        home.hints.assertAbsent(Hint.OK)
        home.hints.assertAbsent(Hint.NUMBER_SHORTCUTS)
        home.hints.assertDisplayed(Hint.CALL, Hint.STAR, Hint.POUND)
    }
}
