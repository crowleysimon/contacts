package com.crowleysimon.contacts.testing.robots

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.core.view.WindowInsetsCompat

/** Compose operations shared by the activity harness and each screen robot. */
interface ScreenInteractions {
    fun setContent(
        windowSize: DpSize? = null,
        windowInsets: WindowInsetsCompat? = null,
        preserveInstanceState: Boolean = false,
        content: @Composable () -> Unit,
    )

    fun restoreState()
    fun waitForIdle()
    fun waitUntil(condition: () -> Boolean)
    fun waitUntil(timeoutMillis: Long, condition: () -> Boolean)
    fun <T> runOnIdle(action: () -> T): T
    fun <T> runOnUiThread(action: () -> T): T
    fun setClockAutoAdvance(enabled: Boolean)
    fun advanceFrame()
    fun awaitText(text: String, substring: Boolean = false, timeoutMillis: Long = 5_000)
    fun awaitTextGone(text: String, substring: Boolean = false, timeoutMillis: Long = 5_000)
    fun awaitTag(tag: String, timeoutMillis: Long = 5_000)
    fun assertTextDisplayed(text: String, substring: Boolean = false)
    fun assertTextExists(text: String, substring: Boolean = false)
    fun assertTextAbsent(text: String, substring: Boolean = false)
    fun assertLastTextDisplayed(text: String, substring: Boolean = false)
    fun assertLastTextExists(text: String, substring: Boolean = false)
    fun textExists(text: String, substring: Boolean = false): Boolean
    fun textCount(text: String, substring: Boolean = false): Int
    fun contentDescriptionExists(text: String, substring: Boolean = false): Boolean
    fun assertTagDisplayed(tag: String)
    fun assertTagExists(tag: String)
    fun assertTagAbsent(tag: String)
    fun assertTagText(tag: String, text: String, substring: Boolean = false)
    fun assertTagFocused(tag: String)
    fun assertTagNotFocused(tag: String)
    fun clickText(text: String, substring: Boolean = false)
    fun clickLastText(text: String, substring: Boolean = false)
    fun clickTag(tag: String)
    fun enterText(text: String, fieldIndex: Int? = null)
    fun enterTextInTag(tag: String, text: String)
    fun replaceTextInTag(tag: String, text: String)
    fun clearTextInTag(tag: String)
    fun focusTag(tag: String)
    fun pressKeyOnTag(tag: String, key: Key)
    fun pressKeyOnRoot(key: Key)
    fun keyDownAndUpOnTag(tag: String, key: Key)
    fun rootBounds(): DpRect
    fun tagBounds(tag: String): DpRect
    fun captureRootPixels(): PixelMap
}
