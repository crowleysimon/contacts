package com.crowleysimon.contacts.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.crowleysimon.family.ui.theme.FamilyAccent
import com.crowleysimon.family.ui.theme.FamilyTheme

/** Calibrated teal accent for `family-ui` v2 (spec §4.2). */
val ContactsAccent = FamilyAccent(
    lightPrimary = Color(0xFF0D7A6B),
    lightOnPrimary = Color(0xFFFFFFFF),
    lightPrimaryContainer = Color(0xFFE4F6F3),
    lightOnPrimaryContainer = Color(0xFF04332C),
    darkPrimary = Color(0xFF56D4BE),
    darkOnPrimary = Color(0xFF041A16),
    darkPrimaryContainer = Color(0xFF0D2622),
    darkOnPrimaryContainer = Color(0xFFB8F2E6),
)

@Composable
fun ContactsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    FamilyTheme(
        accent = ContactsAccent,
        darkTheme = darkTheme,
        content = content,
    )
}
