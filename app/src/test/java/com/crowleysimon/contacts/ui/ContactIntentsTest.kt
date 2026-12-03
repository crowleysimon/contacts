package com.crowleysimon.contacts.ui

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ContactIntentsTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `dial uses ACTION_DIAL and never requests CALL_PHONE`() {
        ContactIntents.dial(app, "0400 111 222")

        val intent = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_DIAL, intent.action)
        assertEquals("tel", intent.data?.scheme)
        assertEquals("0400 111 222", intent.data?.schemeSpecificPart)
    }

    @Test
    fun `message and email use ACTION_SENDTO`() {
        ContactIntents.message(app, "0400 111 222")
        assertEquals(Intent.ACTION_SENDTO, shadowOf(app).nextStartedActivity.action)

        ContactIntents.email(app, "alice@example.com")
        val email = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO, email.action)
        assertEquals("mailto", email.data?.scheme)
    }
}
