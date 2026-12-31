package com.crowleysimon.contacts.ui.screens.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.contacts.R
import com.crowleysimon.contacts.data.Contact
import com.crowleysimon.contacts.data.EmailAddress
import com.crowleysimon.contacts.data.PhoneLabels
import com.crowleysimon.contacts.data.PhoneNumber
import com.crowleysimon.contacts.ui.ContactIntents
import com.crowleysimon.contacts.ui.ContactUiState
import com.crowleysimon.contacts.ui.ContactsViewModel
import com.crowleysimon.contacts.ui.components.ContactAvatar
import com.crowleysimon.contacts.ui.components.phoneKindLabel
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.components.Softkey
import com.crowleysimon.family.ui.components.SoftkeyBar
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.family.ui.theme.FamilyTheme

private sealed interface DetailItem {
    val key: String
    val actionable: Boolean

    data class Phone(val index: Int, val phone: PhoneNumber) : DetailItem {
        override val key = "phone:$index:${phone.number}"
        override val actionable = true
    }

    data class Email(val index: Int, val email: EmailAddress) : DetailItem {
        override val key = "email:$index:${email.address}"
        override val actionable = true
    }

    data class Address(val text: String) : DetailItem {
        override val key = "address"
        override val actionable = true
    }

    data class Note(val text: String) : DetailItem {
        override val key = "note"
        override val actionable = false
    }

    data class Groups(val text: String) : DetailItem {
        override val key = "groups"
        override val actionable = false
    }

    data class Accounts(val text: String) : DetailItem {
        override val key = "accounts"
        override val actionable = false
    }
}

data class DetailCallbacks(
    val onActions: (Long) -> Unit,
    val onBack: () -> Unit,
    val onRetry: () -> Unit = {},
)

@Composable
fun DetailScreen(
    state: ContactUiState,
    callbacks: DetailCallbacks,
    controller: AppController? = null,
    modifier: Modifier = Modifier,
) {
    val contact = (state as? ContactUiState.Loaded)?.contact
    val context = LocalContext.current
    val items = remember(contact) { contact?.let(::detailItems) ?: emptyList() }
    var selected by rememberSaveable(contact?.id) { mutableIntStateOf(0) }
    val owner = remember { Any() }
    val latestContact by rememberUpdatedState(contact)
    val identityResolved = (state as? ContactUiState.Loaded)?.restored == false
    val latestIdentityResolved by rememberUpdatedState(identityResolved)

    LaunchedEffect(items.size) {
        selected = selected.coerceIn(0, maxOf(0, items.lastIndex))
    }

    DisposableEffect(controller, contact?.id) {
        controller?.setKeyOverride(owner) { key ->
            when (key) {
                HardwareKey.Call -> {
                    latestContact?.primaryPhone?.let { phone ->
                        ContactIntents.dial(context, phone.number)
                        true
                    } ?: false
                }

                HardwareKey.Star -> {
                    latestContact?.takeIf { latestIdentityResolved }?.let {
                        callbacks.onActions(it.id)
                        true
                    } ?: false
                }

                HardwareKey.Pound -> false
            }
        }
        onDispose { controller?.clearKeyOverride(owner) }
    }

    val activate: (DetailItem) -> Unit = { item ->
        when (item) {
            is DetailItem.Phone -> ContactIntents.dial(context, item.phone.number)
            is DetailItem.Email -> ContactIntents.email(context, item.email.address)
            is DetailItem.Address -> ContactIntents.map(context, item.text)
            else -> Unit
        }
    }

    Column(modifier = modifier.fillMaxSize().testTag("detail-screen")) {
        when (state) {
            ContactUiState.Loading -> {
                ScreenHeader(title = stringResource(R.string.title_contacts))
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center).testTag("detail-loading"),
                    )
                }
                SoftkeyBar()
            }

            ContactUiState.Missing -> {
                ScreenHeader(title = stringResource(R.string.title_contacts))
                EmptyState(
                    title = stringResource(R.string.detail_not_found),
                    modifier = Modifier.weight(1f),
                )
                SoftkeyBar()
            }

            ContactUiState.PermissionDenied -> {
                ScreenHeader(title = stringResource(R.string.title_contacts))
                EmptyState(
                    title = stringResource(R.string.permission_denied_title),
                    modifier = Modifier.weight(1f),
                )
                SoftkeyBar(
                    left = Softkey("Retry", stringResource(R.string.hint_retry), callbacks.onRetry),
                )
            }

            is ContactUiState.Error -> {
                ScreenHeader(title = stringResource(R.string.title_contacts))
                EmptyState(
                    title = stringResource(R.string.list_error),
                    subtitle = stringResource(R.string.list_retry),
                    modifier = Modifier.weight(1f),
                )
                SoftkeyBar(
                    left = Softkey("Retry", stringResource(R.string.hint_retry), callbacks.onRetry),
                )
            }

            is ContactUiState.Loaded -> {
                val name = contact!!.displayName.ifBlank { stringResource(R.string.contact_unnamed) }
                val metaSubtitle = if (contact.readOnly) {
                    stringResource(R.string.detail_read_only)
                } else {
                    contact.accountLabels.joinToString(", ").takeIf { it.isNotBlank() }
                }
                if (state.restored) {
                    Text(
                        text = stringResource(R.string.contact_resolving),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .padding(horizontal = 20.dp, vertical = 4.dp)
                            .testTag("contact-resolving"),
                    )
                }
                if (state.error) {
                    Text(
                        text = stringResource(R.string.list_provider_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (items.isEmpty()) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            DetailIdentityHeader(
                                name = name,
                                photoUri = contact.photoUri,
                                subtitle = metaSubtitle,
                            )
                            EmptyState(
                                title = stringResource(R.string.contact_no_phone),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        DpadList(
                            items = items,
                            keyOf = { it.key },
                            selectedIndex = selected,
                            onSelectedIndexChange = { selected = it },
                            onConfirm = activate,
                            numberedItems = items.count { it.actionable }.coerceAtMost(9),
                            header = {
                                DetailIdentityHeader(
                                    name = name,
                                    photoUri = contact.photoUri,
                                    subtitle = metaSubtitle,
                                )
                            },
                            modifier = Modifier.fillMaxSize(),
                            row = { item, focused ->
                                DetailRow(
                                    item = item,
                                    index = items.indexOf(item),
                                    focused = focused,
                                    onClick = { activate(item) },
                                )
                            },
                        )
                    }
                }
                SoftkeyBar(
                    left = if (state.error) {
                        Softkey("Retry", stringResource(R.string.hint_retry), callbacks.onRetry)
                    } else {
                        contact.primaryPhone?.let { phone ->
                            Softkey(
                                "Call",
                                stringResource(R.string.hint_dial),
                                { ContactIntents.dial(context, phone.number) },
                            )
                        }
                    },
                    center = if (!state.restored) {
                        Softkey(
                            "*",
                            stringResource(R.string.hint_actions),
                            { callbacks.onActions(contact.id) },
                        )
                    } else null,
                )
            }
        }
    }
}

@Composable
private fun DetailIdentityHeader(
    name: String,
    photoUri: String?,
    subtitle: String?,
) {
    val colors = FamilyTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 11.dp, vertical = 8.dp)
            .testTag("detail-identity-header"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ContactAvatar(
            name = name,
            photoUri = photoUri,
            size = 42.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DetailRow(item: DetailItem, index: Int, focused: Boolean, onClick: () -> Unit) {
    val label = when (item) {
        is DetailItem.Phone -> {
            val kind = PhoneLabels.kind(item.phone.type)
            item.phone.label?.takeIf { it.isNotBlank() } ?: phoneKindLabel(kind)
        }

        is DetailItem.Email -> stringResource(R.string.detail_email)

        is DetailItem.Address -> stringResource(R.string.detail_address)

        is DetailItem.Note -> stringResource(R.string.detail_note)

        is DetailItem.Groups -> stringResource(R.string.detail_groups)

        is DetailItem.Accounts -> stringResource(R.string.detail_accounts)
    }
    val value = when (item) {
        is DetailItem.Phone -> item.phone.number
        is DetailItem.Email -> item.email.address
        is DetailItem.Address -> item.text
        is DetailItem.Note -> item.text
        is DetailItem.Groups -> item.text
        is DetailItem.Accounts -> item.text
    }
    val maxLines = if (item is DetailItem.Note) 4 else 2
    val shortcut = if (item.actionable) shortcutNumberFor(index) else null
    FocusableRow(
        focused = focused,
        shortcutNumber = shortcut,
        hideShortcutSemantics = shortcut != null,
        onClick = if (item.actionable) onClick else null,
        modifier = if (shortcut != null) {
            Modifier.numberedSemantics(index, label)
        } else {
            Modifier
        },
    ) {
        Field(label = label, value = value, maxLines = maxLines, focused = focused)
    }
}

@Composable
private fun Field(label: String, value: String, maxLines: Int = 2, focused: Boolean = false) {
    val colors = FamilyTheme.colors
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (focused) colors.textSecondaryFocused else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun detailItems(contact: Contact): List<DetailItem> = buildList {
    contact.phones.forEachIndexed { index, phone -> add(DetailItem.Phone(index, phone)) }
    contact.emails.forEachIndexed { index, email -> add(DetailItem.Email(index, email)) }
    contact.address?.takeIf { it.isNotBlank() }?.let { add(DetailItem.Address(it)) }
    contact.note?.takeIf { it.isNotBlank() }?.let { add(DetailItem.Note(it)) }
    if (contact.groups.isNotEmpty()) {
        add(DetailItem.Groups(contact.groups.joinToString(", ")))
    }
    if (contact.accountLabels.isNotEmpty()) {
        add(DetailItem.Accounts(contact.accountLabels.joinToString(", ")))
    }
}

@Composable
fun DetailRoute(
    id: Long,
    lookupKey: String? = null,
    viewModel: ContactsViewModel,
    navigator: Navigator,
    controller: AppController,
) {
    val state by remember(id, lookupKey) { viewModel.contactState(id, lookupKey) }
        .collectAsStateWithLifecycle(initialValue = ContactUiState.Loading)
    val contact = (state as? ContactUiState.Loaded)?.contact
    LaunchedEffect(state) {
        val loaded = state as? ContactUiState.Loaded
        if (loaded != null && !loaded.restored &&
            (contact != null && (contact.id != id || contact.lookupKey != lookupKey))
        ) {
            navigator.reconcileContact(id, lookupKey, contact.id, contact.lookupKey)
        }
    }
    DetailScreen(
        state = state,
        callbacks = DetailCallbacks(
            onActions = { navigator.push(Screen.Actions(it, contact?.lookupKey)) },
            onBack = { navigator.pop() },
            onRetry = viewModel::refresh,
        ),
        controller = controller,
    )
}
