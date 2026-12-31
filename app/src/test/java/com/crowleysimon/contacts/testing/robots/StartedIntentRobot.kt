package com.crowleysimon.contacts.testing.robots

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

/** Owns started-intent retrieval and common protocol assertions while preserving queue order. */
class StartedIntentRobot(private val nextStartedIntent: () -> Intent?) {
    fun assertAction(action: String) {
        requireIntent(action)
    }

    /** Escape hatch for intent attributes that do not have a domain-specific assertion yet. */
    fun next(): Intent? = nextStartedIntent()

    fun assertDial(phoneFragment: String? = null) {
        val intent = requireIntent(Intent.ACTION_DIAL)
        assertPhoneUri(intent, phoneFragment)
    }

    fun assertSms(phoneFragment: String? = null) {
        val intent = requireIntent(Intent.ACTION_SENDTO)
        assertTrue("Expected an SMS URI", intent.dataString.orEmpty().startsWith("smsto:"))
        assertPhoneUri(intent, phoneFragment)
    }

    fun assertEmail(addressFragment: String? = null) {
        val intent = requireIntent(Intent.ACTION_SENDTO)
        assertTrue("Expected a mailto URI", intent.dataString.orEmpty().startsWith("mailto:"))
        if (addressFragment != null) {
            assertTrue("Email URI must contain $addressFragment", intent.dataString.orEmpty().contains(addressFragment))
        }
    }

    fun assertMap() {
        val intent = requireIntent(Intent.ACTION_VIEW)
        assertTrue(
            "Expected a geo query URI",
            intent.dataString.orEmpty().startsWith("geo:0,0?q="),
        )
    }

    fun assertAppSettings(packageName: String) {
        val intent = requireIntent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        assertEquals("package:$packageName", intent.dataString)
    }

    fun assertNothingStarted(message: String? = null) {
        assertNull(message, next())
    }

    private fun requireIntent(action: String): Intent {
        val intent = requireNotNull(next()) { "Expected $action but no activity was started" }
        assertEquals(action, intent.action)
        return intent
    }

    private fun assertPhoneUri(intent: Intent, phoneFragment: String?) {
        if (phoneFragment != null) {
            assertTrue(
                "Phone URI must contain $phoneFragment",
                intent.dataString.orEmpty().contains(phoneFragment),
            )
        }
    }
}
