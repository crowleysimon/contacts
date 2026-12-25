package com.crowleysimon.contacts.testing

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.contacts.MainActivity
import org.junit.rules.ExternalResource
import org.robolectric.Shadows

/**
 * Grants the given runtime permissions before [MainActivity] launches.
 */
fun permissionsRule(vararg permissions: String): ExternalResource = object : ExternalResource() {
    override fun before() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadow = Shadows.shadowOf(app)
        shadow.denyPermissions(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
        )
        if (permissions.isNotEmpty()) {
            shadow.grantPermissions(*permissions)
        }
    }
}
