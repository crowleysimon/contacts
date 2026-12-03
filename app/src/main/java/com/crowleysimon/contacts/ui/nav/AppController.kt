package com.crowleysimon.contacts.ui.nav

enum class HardwareKey { Call, Star, Pound }

/**
 * Hardware-key routing. A screen installs an owner-keyed override while it is
 * composed, so a departing screen cannot clear the incoming screen's handler.
 * With no override a key is deliberately inert.
 */
class AppController(private val navigator: Navigator) {
    var hardwareShortcutsEnabled: Boolean = true

    private var keyOverrideOwner: Any? = null
    private var keyOverride: ((HardwareKey) -> Boolean)? = null

    private var digitOwner: Any? = null
    private var digitHandler: ((Char) -> Boolean)? = null

    fun setKeyOverride(owner: Any, handler: (HardwareKey) -> Boolean) {
        keyOverrideOwner = owner
        keyOverride = handler
    }

    fun clearKeyOverride(owner: Any) {
        if (keyOverrideOwner === owner) {
            keyOverrideOwner = null
            keyOverride = null
        }
    }

    /** Registers a receiver for literal digits before the IME can remap them. */
    fun setDigitHandler(owner: Any, handler: (Char) -> Boolean) {
        digitOwner = owner
        digitHandler = handler
    }

    fun clearDigitHandler(owner: Any) {
        if (digitOwner === owner) {
            digitOwner = null
            digitHandler = null
        }
    }

    fun hasDigitHandler(): Boolean = digitHandler != null

    fun handleDigit(digit: Char): Boolean = digitHandler?.invoke(digit) == true

    /** Returns true only when a visible screen consumed the key. */
    fun handleKey(key: HardwareKey): Boolean {
        if (!hardwareShortcutsEnabled) return false
        return keyOverride?.invoke(key) == true
    }

    internal fun overrideOwner(): Any? = keyOverrideOwner

    internal fun navigate(): Navigator = navigator
}
