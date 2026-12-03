package com.crowleysimon.contacts

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.crowleysimon.contacts.ui.ContactsRoot
import com.crowleysimon.contacts.ui.LocalAppController
import com.crowleysimon.contacts.ui.components.literalDigitChar
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var navigator: Navigator

    private val controller: AppController by lazy { AppController(navigator) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        navigator.restoreState(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ContactsTheme {
                CompositionLocalProvider(LocalAppController provides controller) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        ContactsRoot(navigator = navigator, controller = controller)
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        navigator.saveState(outState)
    }

    /**
     * Hardware Call/`*`/`#` are interception keys, not text input: dispatch is
     * the reliable point before Compose focus. D-pad and OK are left to the
     * Compose focus system.
     */
    @Suppress("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // A screen that owns a numeric field registers a digit handler;
        // dispatch is ahead of the IME, so a T9 IME cannot remap these.
        // Consume press and release so the IME never sees the digit either.
        val digit = event.literalDigitChar()
        if (digit != null && controller.hasDigitHandler()) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                controller.handleDigit(digit)
            }
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_CALL -> {
                    if (event.repeatCount == 0 && controller.hardwareShortcutsEnabled) {
                        controller.handleKey(HardwareKey.Call)
                    }
                    return true
                }

                KeyEvent.KEYCODE_STAR -> {
                    if (event.repeatCount == 0 && controller.hardwareShortcutsEnabled) {
                        controller.handleKey(HardwareKey.Star)
                        return true
                    }
                }

                KeyEvent.KEYCODE_POUND -> {
                    if (event.repeatCount == 0 && controller.hardwareShortcutsEnabled) {
                        controller.handleKey(HardwareKey.Pound)
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}
