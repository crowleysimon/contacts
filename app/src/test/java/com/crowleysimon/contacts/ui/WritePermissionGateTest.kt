package com.crowleysimon.contacts.ui

import android.Manifest
import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.crowleysimon.contacts.testing.robots.EditContactRobot
import com.crowleysimon.contacts.testing.robots.Hint
import com.crowleysimon.contacts.testing.robots.HomeRobot
import com.crowleysimon.contacts.testing.robots.RobotWindowSizeOverride
import com.crowleysimon.contacts.testing.robots.ScreenTestHarness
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
    val robot = ScreenTestHarness()

    private val home = HomeRobot(robot)
    private val editor = EditContactRobot(robot)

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
        home.setContent {
            RobotWindowSizeOverride(DpSize(1024.dp, 768.dp)) {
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
        home.waitForIdle()

        // READ_CONTACTS is still granted, so the address book stays readable.
        home.assertContactVisible("Alice", substring = true)

        // The missing WRITE_CONTACTS grant is surfaced instead of failing on save.
        home.assertTagExists("home-write-denied")
        editor.assertTagExists("edit-write-denied")

        // Write affordances are not offered.
        home.hints.assertAbsent(Hint.CALL)
        editor.hints.assertAbsent(Hint.OK)
    }
}
