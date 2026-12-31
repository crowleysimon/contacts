package com.crowleysimon.contacts.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.crowleysimon.contacts.data.ContactSort
import com.crowleysimon.family.ui.theme.FamilyTheme
import kotlin.math.abs

private data class AvatarTone(val background: Color, val ink: Color)

private val LightAvatarPalette = listOf(
    AvatarTone(Color(0xFFE4F2F0), Color(0xFF0F5C52)), // teal
    AvatarTone(Color(0xFFE8EEF8), Color(0xFF24497A)), // slate-blue
    AvatarTone(Color(0xFFEEEAF7), Color(0xFF4D3887)), // indigo-plum
    AvatarTone(Color(0xFFF6EDE3), Color(0xFF7C4D18)), // muted amber
    AvatarTone(Color(0xFFF4E8EE), Color(0xFF7D2E55)), // dusty rose
    AvatarTone(Color(0xFFE7EDF2), Color(0xFF33495E)), // cool slate
)

private val DarkAvatarPalette = listOf(
    AvatarTone(Color(0xFF15302C), Color(0xFF7CE0CE)), // teal
    AvatarTone(Color(0xFF182538), Color(0xFF9AC2F5)), // slate-blue
    AvatarTone(Color(0xFF241E38), Color(0xFFC1B0F5)), // indigo-plum
    AvatarTone(Color(0xFF2E2416), Color(0xFFE6BE84)), // muted amber
    AvatarTone(Color(0xFF301C27), Color(0xFFEDA3C5)), // dusty rose
    AvatarTone(Color(0xFF1C242E), Color(0xFFABC0D6)), // cool slate
)

private fun avatarToneFor(name: String, isDark: Boolean): AvatarTone {
    val palette = if (isDark) DarkAvatarPalette else LightAvatarPalette
    val key = name.trim().lowercase()
    val index = abs(key.hashCode()) % palette.size
    return palette[index]
}

/**
 * A circular monogram avatar with deterministic per-person muted palette
 * colours. Photo loading via Coil layers cleanly over the monogram fallback.
 */
@Composable
fun ContactAvatar(
    name: String,
    photoUri: String?,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    val tone = avatarToneFor(name, isDark = FamilyTheme.colors.isDark)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(tone.background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = ContactSort.initials(name),
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * 0.34f).sp,
            ),
            color = tone.ink,
        )
        if (!photoUri.isNullOrBlank()) {
            AsyncImage(
                model = photoUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
