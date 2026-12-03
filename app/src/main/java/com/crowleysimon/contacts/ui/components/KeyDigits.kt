package com.crowleysimon.contacts.ui.components

import android.view.KeyEvent

/**
 * The literal digit carried by a hardware key event.
 *
 * Reading the native key code as well as Compose's [androidx.compose.ui.input.key.Key]
 * matters when an IME is visible: a T9 IME can otherwise turn KEYCODE_2 into
 * "a" before a focused text field's Compose key mapping sees it.
 */
fun KeyEvent.literalDigitChar(): Char? = when (keyCode) {
    KeyEvent.KEYCODE_0 -> '0'
    KeyEvent.KEYCODE_1 -> '1'
    KeyEvent.KEYCODE_2 -> '2'
    KeyEvent.KEYCODE_3 -> '3'
    KeyEvent.KEYCODE_4 -> '4'
    KeyEvent.KEYCODE_5 -> '5'
    KeyEvent.KEYCODE_6 -> '6'
    KeyEvent.KEYCODE_7 -> '7'
    KeyEvent.KEYCODE_8 -> '8'
    KeyEvent.KEYCODE_9 -> '9'
    else -> null
}
