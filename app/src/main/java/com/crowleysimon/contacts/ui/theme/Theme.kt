package com.crowleysimon.contacts.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.crowleysimon.family.ui.theme.FamilyAccent
import com.crowleysimon.family.ui.theme.FamilyTheme

/** Mint accent from the shared icon kit (#6FD6C2). */
val ContactsAccent = FamilyAccent(
    lightPrimary = Color(0xFF007567),
    lightOnPrimary = Color(0xFFFFFFFF),
    lightPrimaryContainer = Color(0xFFCFEFE9),
    lightOnPrimaryContainer = Color(0xFF00332C),
    darkPrimary = Color(0xFF6FD6C2),
    darkOnPrimary = Color(0xFF002620),
    darkPrimaryContainer = Color(0xFF0D3D35),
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
