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

/** One contact list row, shared by Home and Search. */
@Composable
fun ContactRow(
    contact: ContactSummary,
    index: Int,
    focused: Boolean,
    onClick: () -> Unit,
) {
    val label = contact.displayName.ifBlank { stringResource(R.string.contact_unnamed) }
    FocusableRow(
        focused = focused,
        shortcutNumber = shortcutNumberFor(index),
        hideShortcutSemantics = true,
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
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .numberedSemantics(index, label),
                    )
                    if (contact.starred) {
                        Icon(
                            imageVector = FamilyIcons.Star,
                            contentDescription = stringResource(R.string.favourite_mark),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .size(16.dp),
                        )
                    }
                }
                Text(
                    text = contact.primaryPhone ?: stringResource(R.string.contact_no_phone),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ContactAvatar(name = label, photoUri = contact.photoUri)
        }
    }
}
