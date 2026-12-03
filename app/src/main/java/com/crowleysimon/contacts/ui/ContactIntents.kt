package com.crowleysimon.contacts.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/** Platform hand-offs. The app never requests CALL_PHONE. */
object ContactIntents {
    fun dial(context: Context, number: String) {
        start(context, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    }

    fun message(context: Context, number: String) {
        start(context, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)))
    }

    fun email(context: Context, address: String) {
        start(context, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(address)}")))
    }

    fun map(context: Context, address: String) {
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(address)}")))
    }

    private fun start(context: Context, intent: Intent) {
        try {
            if (context !is android.app.Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // No dialer/mail/maps app on this device: leave the screen intact.
        }
    }
}
