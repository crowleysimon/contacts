package com.crowleysimon.contacts.ui.screens.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.crowleysimon.contacts.data.ContactSummary
import com.crowleysimon.contacts.ui.ContactsUiState
import com.crowleysimon.contacts.ui.LocalCanWriteContacts
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.contacts.ui.testing.grantWriteContacts
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val navigator = Navigator()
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
        canWrite: Boolean = true,
        initialTab: HomeTab = HomeTab.Favourites,
        callbacks: HomeCallbacks = HomeCallbacks(
            onOpen = { navigator.push(Screen.Detail(it)) },
            onNew = { navigator.push(Screen.Edit(null)) },
            onActions = { navigator.push(Screen.Actions(it)) },
            onSearch = { navigator.push(Screen.Search) },
        ),
        state: ContactsUiState = ContactsUiState(contacts = contacts),
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalCanWriteContacts provides canWrite) {
                ContactsTheme {
                    HomeScreen(
                        state = state,
                        callbacks = callbacks,
                        controller = controller,
                        initialTab = initialTab,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun defaultsToFavouritesTabShowingOnlyStarredWithShortcuts() {
        setScreen(
            listOf(
                summary(1, "Zara", "0400 111 222", starred = true),
                summary(2, "Alice", "0400 333 444", starred = false),
            ),
        )

        composeRule.onNodeWithText("Favourites").assertIsSelected()
        composeRule.onNodeWithText("1 Zara").assertIsDisplayed()
        composeRule.onNodeWithText("1 favourite").assertIsDisplayed()
        composeRule.onNodeWithText("Alice", substring = true).assertDoesNotExist()
    }

    @Test
    fun switchingToAllTabShowsAlphabeticalListWithoutShortcutChips() {
        setScreen(
            listOf(
                summary(1, "Zara", "0400 111 222", starred = true),
                summary(2, "Alice", null, starred = false),
            ),
        )

        composeRule.onNodeWithText("All").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("All").assertIsSelected()
        composeRule.onNodeWithText("2 contacts").assertIsDisplayed()
        composeRule.onNodeWithText("Alice").assertIsDisplayed()
        composeRule.onNodeWithText("No phone number").assertIsDisplayed()
        composeRule.onNodeWithText("Zara").assertIsDisplayed()
        composeRule.onNodeWithText("1 Alice").assertDoesNotExist()
    }

    @Test
    fun numberOnlyNameEqualToPhoneIsNotRepeatedAsSubtitle() {
        setScreen(listOf(summary(1, "#111#", "#111#", starred = true)))

        composeRule.onNodeWithText("All").performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("#111#").assertCountEquals(1)
    }

    @Test
    fun emptyFavouritesShowsGuidanceAndAllowsSwitchingToAllWithDpadRight() {
        setScreen(listOf(summary(1, "Alice", "0400 111 222", starred = false)))

        composeRule.onNodeWithText("No favourites yet").assertIsDisplayed()
        composeRule.onNodeWithText("Press → for all contacts, or star one from Actions").assertIsDisplayed()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("All").assertIsSelected()
        composeRule.onNodeWithText("Alice").assertIsDisplayed()
    }

    @Test
    fun emptyFavouritesReadOnlyUsesReadOnlyGuidance() {
        setScreen(
            contacts = listOf(summary(1, "Alice", starred = false)),
            canWrite = false,
        )

        composeRule.onNodeWithText("No favourites yet").assertIsDisplayed()
        composeRule.onNodeWithText("Press → for all contacts").assertIsDisplayed()
        composeRule.onNodeWithText("Actions", substring = true).assertDoesNotExist()
    }

    @Test
    fun digitOnAllTabTriggersDigitSearchWhileFavouritesKeepsSpeedDial() {
        var receivedDigit: Char? = null
        setScreen(
            contacts = listOf(summary(1, "Zara", starred = true)),
            callbacks = HomeCallbacks(
                onOpen = { navigator.push(Screen.Detail(it)) },
                onNew = { navigator.push(Screen.Edit(null)) },
                onActions = { navigator.push(Screen.Actions(it)) },
                onSearch = { navigator.push(Screen.Search) },
                onDigitSearch = { receivedDigit = it },
            ),
        )

        composeRule.runOnIdle {
            assertFalse(controller.hasDigitHandler())
            assertFalse(controller.handleDigit('2'))
        }

        composeRule.onNodeWithText("All").performClick()
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertTrue(controller.hasDigitHandler())
            assertTrue(controller.handleDigit('2'))
            assertEquals('2', receivedDigit)
        }

        composeRule.onNodeWithText("Favourites").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertFalse(controller.hasDigitHandler()) }
    }

    @Test
    fun emptyStateKeepsNewAndSearchReachable() {
        setScreen(emptyList())

        composeRule.onNodeWithText("No contacts yet").assertIsDisplayed()
        composeRule.onNodeWithTag("hint-OK").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-Call").assertIsDisplayed()
        composeRule.onNodeWithTag("hint-#").assertIsDisplayed()
    }

    @Test
    fun `call opens the new contact editor`() {
        setScreen(listOf(summary(1, "Alice", starred = true)))

        composeRule.runOnIdle { controller.handleKey(HardwareKey.Call) }

        assertEquals(Screen.Edit(null), navigator.current)
    }

    @Test
    fun `hash opens search and star opens actions for the selected row`() {
        setScreen(listOf(summary(7, "Alice", starred = true)))

        composeRule.runOnIdle { controller.handleKey(HardwareKey.Pound) }
        assertEquals(Screen.Search, navigator.current)

        composeRule.runOnIdle { controller.handleKey(HardwareKey.Star) }
        assertEquals(Screen.Actions(7), navigator.current)
    }

    @Test
    fun emptyProviderErrorOffersAndActivatesRetry() {
        var retries = 0
        setScreen(
            contacts = emptyList(),
            state = ContactsUiState(error = true),
            callbacks = HomeCallbacks(
                onOpen = {},
                onNew = {},
                onActions = {},
                onSearch = {},
                onRetry = { retries++ },
            ),
        )

        composeRule.onNodeWithText("Could not read contacts").assertIsDisplayed()
        composeRule.onNodeWithText("Select Retry to try again. Previous entries remain available when present.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Contacts could not be refreshed. Showing the last available data.")
            .assertDoesNotExist()
        composeRule.onNodeWithTag("hint-*").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Retry").assertIsDisplayed()
        composeRule.onNodeWithTag("hint-Call").assertIsDisplayed()
        composeRule.onNodeWithTag("hint-#").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(1, retries)
            assertTrue(controller.handleKey(HardwareKey.Star))
        }
        composeRule.runOnIdle { assertEquals(2, retries) }
    }

    @Test
    fun normalEmptyStateDoesNotOfferRetry() {
        var retries = 0
        setScreen(
            contacts = emptyList(),
            initialTab = HomeTab.All,
            callbacks = HomeCallbacks(
                onOpen = {},
                onNew = {},
                onActions = {},
                onSearch = {},
                onRetry = { retries++ },
            ),
        )

        composeRule.onNodeWithText("No contacts yet").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-*").assertDoesNotExist()
        composeRule.runOnIdle {
            assertFalse(controller.handleKey(HardwareKey.Star))
            assertEquals(0, retries)
        }
    }

    @Test
    fun cachedProviderErrorKeepsRowsAndActionsInsteadOfRetry() {
        val retained = listOf(summary(7, "Alice", starred = true))
        var retries = 0
        val actions = mutableListOf<Long>()
        setScreen(
            contacts = retained,
            state = ContactsUiState(contacts = retained, error = true),
            callbacks = HomeCallbacks(
                onOpen = {},
                onNew = {},
                onActions = { actions += it },
                onSearch = {},
                onRetry = { retries++ },
            ),
        )

        composeRule.onNodeWithText("Contacts could not be refreshed. Showing the last available data.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("1 Alice").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-*").performClick()
        composeRule.runOnIdle {
            assertTrue(controller.handleKey(HardwareKey.Star))
            assertEquals(listOf(7L, 7L), actions)
            assertEquals(0, retries)
        }
    }

    @Test
    fun cachedErrorWithEmptyFavouritesOnlyRetainsAllTabActions() {
        val retained = listOf(summary(7, "Alice", starred = false))
        var retries = 0
        var actions: Long? = null
        setScreen(
            contacts = retained,
            state = ContactsUiState(contacts = retained, error = true),
            callbacks = HomeCallbacks(
                onOpen = {},
                onNew = {},
                onActions = { actions = it },
                onSearch = {},
                onRetry = { retries++ },
            ),
        )

        composeRule.onNodeWithText("No favourites yet").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-*").assertDoesNotExist()
        composeRule.runOnIdle {
            assertFalse(controller.handleKey(HardwareKey.Star))
            assertEquals(0, retries)
        }

        composeRule.onNodeWithText("All").performClick()
        composeRule.onNodeWithText("Alice").assertIsDisplayed()
        composeRule.onNodeWithText("Actions").assertIsDisplayed()
        composeRule.runOnIdle {
            assertTrue(controller.handleKey(HardwareKey.Star))
            assertEquals(7L, actions)
            assertEquals(0, retries)
        }
    }

    @Test
    fun readOnlyProviderErrorAllowsRetryWithoutUnlockingNew() {
        var retries = 0
        setScreen(
            contacts = emptyList(),
            canWrite = false,
            state = ContactsUiState(error = true),
            callbacks = HomeCallbacks(
                onOpen = {},
                onNew = { navigator.push(Screen.Edit(null)) },
                onActions = {},
                onSearch = { navigator.push(Screen.Search) },
                onRetry = { retries++ },
            ),
        )

        composeRule.onNodeWithTag("hint-Call").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-*").assertIsDisplayed().performClick()
        composeRule.runOnIdle {
            assertFalse(controller.handleKey(HardwareKey.Call))
            assertEquals(1, retries)
        }
        composeRule.onNodeWithTag("hint-#").performClick()
        assertEquals(Screen.Search, navigator.current)
    }

    @Test
    fun starRetryUsesLatestStateAndReturnsToRowActionsWhenDataArrives() {
        val state = mutableStateOf(ContactsUiState())
        var retries = 0
        var actions: Long? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalCanWriteContacts provides true) {
                ContactsTheme {
                    HomeScreen(
                        state = state.value,
                        callbacks = HomeCallbacks(
                            onOpen = {},
                            onNew = {},
                            onActions = { actions = it },
                            onSearch = {},
                            onRetry = { retries++ },
                        ),
                        controller = controller,
                    )
                }
            }
        }

        composeRule.onNodeWithText("No contacts yet").assertIsDisplayed()
        composeRule.runOnIdle {
            assertFalse(controller.handleKey(HardwareKey.Star))
            assertEquals(0, retries)
        }

        composeRule.runOnIdle { state.value = ContactsUiState(error = true) }
        composeRule.onNodeWithText("Could not read contacts").assertIsDisplayed()
        composeRule.runOnIdle {
            assertTrue(controller.handleKey(HardwareKey.Star))
            assertEquals(1, retries)
            assertEquals(null, actions)
        }

        composeRule.runOnIdle { state.value = ContactsUiState(contacts = listOf(summary(7, "Alice", starred = true))) }
        composeRule.onNodeWithText("1 Alice").assertIsDisplayed()
        composeRule.runOnIdle {
            assertTrue(controller.handleKey(HardwareKey.Star))
            assertEquals(7L, actions)
            assertEquals(1, retries)
        }

        composeRule.runOnIdle {
            controller.clearKeyOverride(controller.overrideOwner()!!)
            assertFalse(controller.handleKey(HardwareKey.Star))
            assertEquals(1, retries)
            assertEquals(7L, actions)
        }
    }

    @Test
    fun deniedEmptyStateExplainsPermissionWithoutRetry() {
        var retries = 0
        setScreen(
            contacts = emptyList(),
            state = ContactsUiState(error = true, permissionDenied = true),
            callbacks = HomeCallbacks(
                onOpen = {},
                onNew = {},
                onActions = {},
                onSearch = {},
                onRetry = { retries++ },
            ),
        )

        composeRule.onNodeWithText("Contacts access is off").assertIsDisplayed()
        composeRule.onNodeWithText("Allow contacts access in Settings to see and edit your address book.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Contacts could not be refreshed. Showing the last available data.")
            .assertDoesNotExist()
        composeRule.onNodeWithText("Select Retry", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Retry").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-*").assertDoesNotExist()
        composeRule.runOnIdle {
            assertFalse(controller.handleKey(HardwareKey.Star))
            assertEquals(0, retries)
        }
    }

    @Test
    fun loadingEmptyErrorDoesNotOfferRetry() {
        var retries = 0
        setScreen(
            contacts = emptyList(),
            state = ContactsUiState(loading = true, error = true),
            callbacks = HomeCallbacks(
                onOpen = {},
                onNew = {},
                onActions = {},
                onSearch = {},
                onRetry = { retries++ },
            ),
        )

        composeRule.onNodeWithTag("list-loading").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-*").assertDoesNotExist()
        composeRule.runOnIdle {
            assertFalse(controller.handleKey(HardwareKey.Star))
            assertEquals(0, retries)
        }
    }

    @Test
    fun homeHintBarDropsOkAndJumpHints() {
        val contacts = (1..8).map { summary(it.toLong(), "Contact $it", starred = true) }

        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.WindowSize(DpSize(270.dp, 360.dp)),
            ) {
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
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hint-OK").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-1–9").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-Call").assertIsDisplayed()
        composeRule.onNodeWithTag("hint-*").assertIsDisplayed()
        composeRule.onNodeWithTag("hint-#").assertIsDisplayed()
    }
}
