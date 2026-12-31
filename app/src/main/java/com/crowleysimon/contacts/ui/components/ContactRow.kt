package com.crowleysimon.contacts.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.crowleysimon.contacts.R
import com.crowleysimon.contacts.data.ContactSummary
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.icons.FamilyIcons
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.family.ui.theme.FamilyTheme

/** One contact list row, shared by Home (`Favourites` / `All`) and Search. */
@Composable
fun ContactRow(
    contact: ContactSummary,
    index: Int,
    focused: Boolean,
    onClick: () -> Unit,
    showShortcut: Boolean = true,
    showFavouriteMark: Boolean = true,
) {
    val colors = FamilyTheme.colors
    val label = contact.displayName.ifBlank { stringResource(R.string.contact_unnamed) }
    val subtitle = contact.primaryPhone ?: stringResource(R.string.contact_no_phone)
    val showSubtitle = contact.primaryPhone == null ||
        !subtitle.trim().equals(contact.displayName.trim(), ignoreCase = true)
    FocusableRow(
        focused = focused,
        shortcutNumber = if (showShortcut) shortcutNumberFor(index) else null,
        hideShortcutSemantics = showShortcut,
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .then(if (showShortcut) Modifier.numberedSemantics(index, label) else Modifier),
                    )
                    if (showFavouriteMark && contact.starred) {
                        Icon(
                            imageVector = FamilyIcons.Star,
                            contentDescription = stringResource(R.string.favourite_mark),
                            tint = colors.accent,
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .size(14.dp),
                        )
                    }
                }
                if (showSubtitle) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (focused) colors.textSecondaryFocused else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            ContactAvatar(name = label, photoUri = contact.photoUri)
        }
    }
}
