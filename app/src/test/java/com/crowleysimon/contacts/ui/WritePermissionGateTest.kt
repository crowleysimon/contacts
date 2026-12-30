package com.crowleysimon.contacts.ui

import android.Manifest
import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.contacts.data.ContactSummary
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.contacts.ui.screens.edit.EditScreen
import com.crowleysimon.contacts.ui.screens.home.HomeCallbacks
import com.crowleysimon.contacts.ui.screens.home.HomeScreen
import com.crowleysimon.contacts.ui.screens.home.HomeTab
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** READ_CONTACTS granted, WRITE_CONTACTS denied. */
@RunWith(RobolectricTestRunner::class)
class WritePermissionGateTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun grantReadDenyWrite() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(application).grantPermissions(Manifest.permission.READ_CONTACTS)
        shadowOf(application).denyPermissions(Manifest.permission.WRITE_CONTACTS)
    }

    @Test
    fun writeDeniedKeepsListReadableButHidesNewAndSave() {
        val navigator = Navigator()
        val controller = AppController(navigator)
        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.WindowSize(DpSize(1024.dp, 768.dp)),
            ) {
                ContactsTheme {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            HomeScreen(
                                state = ContactsUiState(
                                    contacts = listOf(
                                        ContactSummary(
                                            id = 1,
                                            lookupKey = null,
                                            displayName = "Alice",
                                            primaryPhone = "0400 111 222",
                                            photoUri = null,
                                            starred = false,
                                        ),
                                    ),
                                ),
                                callbacks = HomeCallbacks(
                                    onOpen = {},
                                    onNew = { navigator.push(Screen.Edit(null)) },
                                    onActions = {},
                                    onSearch = {},
                                ),
                                controller = controller,
                                initialTab = HomeTab.All,
                            )
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            EditScreen(
                                existing = null,
                                loading = false,
                                missing = false,
                                save = { Result.success(1L) },
                                onSaved = {},
                                onBack = {},
                                controller = controller,
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // READ_CONTACTS is still granted, so the address book stays readable.
        composeRule.onNodeWithText("Alice", substring = true).assertIsDisplayed()

        // The missing WRITE_CONTACTS grant is surfaced instead of failing on save.
        composeRule.onNodeWithTag("home-write-denied").assertExists()
        composeRule.onNodeWithTag("edit-write-denied").assertExists()

        // Write affordances are not offered.
        composeRule.onNodeWithTag("hint-Call").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-OK").assertDoesNotExist()
    }
}
