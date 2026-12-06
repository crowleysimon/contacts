package com.crowleysimon.contacts.ui.testing

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf

/**
 * The screens now gate their write affordances on WRITE_CONTACTS. Tests that
 * exercise those affordances compose the screens directly, so grant the
 * permission they assume.
 */
fun grantWriteContacts() {
    val application = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(application).grantPermissions(Manifest.permission.WRITE_CONTACTS)
}
