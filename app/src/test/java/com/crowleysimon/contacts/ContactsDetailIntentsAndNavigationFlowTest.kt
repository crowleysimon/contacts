package com.crowleysimon.contacts

import android.Manifest
import android.content.Intent
import android.provider.ContactsContract
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.contacts.data.EmailAddress
import com.crowleysimon.contacts.data.PhoneNumber
import com.crowleysimon.contacts.testing.awaitText
import com.crowleysimon.contacts.testing.permissionsRule
import com.crowleysimon.contacts.testing.pressBack
import com.crowleysimon.contacts.testing.pressKey
import com.crowleysimon.contacts.ui.FakeContactsRepository
import com.crowleysimon.contacts.ui.contact
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w360dp-h800dp")
@RunWith(RobolectricTestRunner::class)
class ContactsDetailIntentsAndNavigationFlowTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val grantPermissionsRule = permissionsRule(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
    )

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var repository: FakeContactsRepository

    @Inject
    lateinit var navigator: Navigator

    @Before
    fun setUp() {
        hiltRule.inject()
        repository.seed(
            listOf(
                contact(
                    id = 1,
                    name = "Alice Smith",
                    phone = "0400 111 222",
                    email = "alice@example.com",
                    note = "Call after lunch",
                    starred = true,
                ).copy(
                    phones = listOf(
                        PhoneNumber("0400 111 222", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null, true),
                        PhoneNumber("02 9000 1234", ContactsContract.CommonDataKinds.Phone.TYPE_WORK, null, false),
                    ),
                    emails = listOf(
                        EmailAddress("alice@example.com", ContactsContract.CommonDataKinds.Email.TYPE_HOME, null, true),
                    ),
                    address = "42 Wallaby Way, Sydney",
                    groups = listOf("Family"),
                    accountLabels = listOf("Google"),
                ),
                contact(
                    id = 2,
                    name = "Zara Star",
                    phone = "0400 777 888",
                    starred = true,
                ),
                contact(
                    id = 3,
                    name = "No Details Contact",
                    phone = "",
                    email = "",
                    note = "",
                    starred = true,
                ).copy(accountLabels = emptyList()),
            ),
        )
        composeRule.awaitText("Zara Star", substring = true)
    }

    @Test
    fun homeOrdersFavouritesFirstAndDpadNavigatesToSecondRowDetail() {
        // Alphabetical on Favourites: Alice Smith (1), No Details Contact (2), Zara Star (3).
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.awaitText("42 Wallaby Way, Sydney")
        assertEquals(Screen.Detail(1L), navigator.current)

        composeRule.pressBack()
        composeRule.awaitText("No Details Contact", substring = true)
        assertEquals(Screen.Home, navigator.current)

        // Move Down to row 3 (Zara Star) and open Detail with OK.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.awaitText("0400 777 888")
        assertEquals(Screen.Detail(2L), navigator.current)
    }

    @Test
    fun detailShortcutsAndDpadDispatchDialEmailAndMapIntents() {
        // Row 1 on Favourites is Alice Smith (id = 1).
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.awaitText("42 Wallaby Way, Sydney")
        assertEquals(Screen.Detail(1L), navigator.current)

        val shadowActivity = Shadows.shadowOf(composeRule.activity)

        // Row 0 (primary phone) via OK -> ACTION_DIAL with primary phone.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        val primaryDial = shadowActivity.nextStartedActivity
        assertNotNull("OK on primary phone must launch ACTION_DIAL", primaryDial)
        assertEquals(Intent.ACTION_DIAL, primaryDial.action)
        assertTrue(primaryDial.dataString.orEmpty().contains("0400"))

        // Shortcut 2 (work phone) -> ACTION_DIAL with secondary phone.
        composeRule.pressKey(KeyEvent.KEYCODE_2)
        val workDial = shadowActivity.nextStartedActivity
        assertNotNull("Shortcut 2 on work phone must launch ACTION_DIAL", workDial)
        assertEquals(Intent.ACTION_DIAL, workDial.action)
        assertTrue(workDial.dataString.orEmpty().contains("9000"))

        // Shortcut 3 (email) -> ACTION_SENDTO mailto.
        composeRule.pressKey(KeyEvent.KEYCODE_3)
        val emailIntent = shadowActivity.nextStartedActivity
        assertNotNull("Shortcut 3 on email must launch ACTION_SENDTO", emailIntent)
        assertEquals(Intent.ACTION_SENDTO, emailIntent.action)
        assertTrue(emailIntent.dataString.orEmpty().startsWith("mailto:"))
        assertTrue(emailIntent.dataString.orEmpty().contains("alice"))

        // Shortcut 4 (address) -> ACTION_VIEW geo.
        composeRule.pressKey(KeyEvent.KEYCODE_4)
        val mapIntent = shadowActivity.nextStartedActivity
        assertNotNull("Shortcut 4 on address must launch ACTION_VIEW", mapIntent)
        assertEquals(Intent.ACTION_VIEW, mapIntent.action)
        assertTrue(mapIntent.dataString.orEmpty().startsWith("geo:0,0?q="))

        // Shortcut 4 selected Address (index 3); one Down moves onto Note (index 4).
        // OK on the non-actionable Note row must be inert.
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.pressKey(KeyEvent.KEYCODE_DPAD_CENTER)
        assertNull("Non-actionable Note row must not launch an intent", shadowActivity.nextStartedActivity)
    }

    @Test
    fun contactWithNoDetailsShowsEmptyStateAndCallKeyIsInert() {
        // Row 2 on Favourites is No Details Contact (id = 3).
        composeRule.pressKey(KeyEvent.KEYCODE_2)
        composeRule.awaitText("No phone number")
        assertEquals(Screen.Detail(3L), navigator.current)

        composeRule.onNodeWithText("No phone number").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithText("Dial").fetchSemanticsNodes().isEmpty(),
        )

        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        assertNull(
            "Call key on contact without phone must not launch an intent",
            Shadows.shadowOf(composeRule.activity).nextStartedActivity,
        )
    }

    @Test
    fun externalDeletionWhileViewingDetailShowsMissingStateAndBackReturnsHome() {
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.awaitText("42 Wallaby Way, Sydney")
        assertEquals(Screen.Detail(1L), navigator.current)

        // Simulate external removal of the viewed contact.
        repository.seed(
            listOf(contact(id = 2, name = "Zara Star", phone = "0400 777 888", starred = true)),
        )
        composeRule.awaitText("Contact not found")

        // Call and * are inert on Missing state.
        composeRule.pressKey(KeyEvent.KEYCODE_CALL)
        assertNull(Shadows.shadowOf(composeRule.activity).nextStartedActivity)
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        assertEquals(Screen.Detail(1L), navigator.current)

        composeRule.pressBack()
        composeRule.awaitText("Zara Star", substring = true)
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun multiScreenBackStackDetailActionsEditUnwindsCleanly() {
        // Home -> Detail(1)
        composeRule.pressKey(KeyEvent.KEYCODE_1)
        composeRule.awaitText("42 Wallaby Way, Sydney")
        assertEquals(Screen.Detail(1L), navigator.current)

        // Detail(1) -> Actions(1) via *
        composeRule.pressKey(KeyEvent.KEYCODE_STAR)
        composeRule.awaitText("Remove from favourites")
        assertEquals(Screen.Actions(1L), navigator.current)

        // Actions(1) -> Edit(1) via shortcut 4 (Favorite, Call, Message, Edit)
        composeRule.pressKey(KeyEvent.KEYCODE_4)
        composeRule.awaitText("Edit contact")
        assertEquals(Screen.Edit(1L), navigator.current)

        // Unwind: Edit(1) -> Actions(1) -> Detail(1) -> Home
        composeRule.pressBack()
        composeRule.awaitText("Remove from favourites")
        assertEquals(Screen.Actions(1L), navigator.current)

        composeRule.pressBack()
        composeRule.awaitText("42 Wallaby Way, Sydney")
        assertEquals(Screen.Detail(1L), navigator.current)

        composeRule.pressBack()
        composeRule.awaitText("Zara Star", substring = true)
        assertEquals(Screen.Home, navigator.current)
    }
}
