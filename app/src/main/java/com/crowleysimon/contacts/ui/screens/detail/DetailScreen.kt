package com.crowleysimon.contacts.ui.screens.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.crowleysimon.contacts.ui.components.phoneKindLabel
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader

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
                    latestContact?.let {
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
                HintBar(hints = listOf(Hint("Back", stringResource(R.string.hint_back), callbacks.onBack)))
            }

            ContactUiState.Missing -> {
                ScreenHeader(title = stringResource(R.string.title_contacts))
                EmptyState(
                    title = stringResource(R.string.detail_not_found),
                    modifier = Modifier.weight(1f),
                )
                HintBar(hints = listOf(Hint("Back", stringResource(R.string.hint_back), callbacks.onBack)))
            }

            is ContactUiState.Loaded -> {
                val name = contact!!.displayName.ifBlank { stringResource(R.string.contact_unnamed) }
                ScreenHeader(
                    title = name,
                    subtitle = if (contact.readOnly) {
                        stringResource(R.string.detail_read_only)
                    } else {
                        contact.accountLabels.joinToString(", ").takeIf { it.isNotBlank() }
                    },
                )
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (items.isEmpty()) {
                        EmptyState(
                            title = stringResource(R.string.contact_no_phone),
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else {
                        DpadList(
                            items = items,
                            keyOf = { it.key },
                            selectedIndex = selected,
                            onSelectedIndexChange = { selected = it },
                            onConfirm = activate,
                            isSelectable = { it.actionable },
                            modifier = Modifier.fillMaxSize(),
                            row = { item, focused ->
                                DetailRow(item, focused, onClick = { activate(item) })
                            },
                        )
                    }
                }
                HintBar(
                    hints = buildList {
                        val selectedItem = items.getOrNull(selected)
                        if (selectedItem?.actionable == true) {
                            add(
                                Hint(
                                    "OK",
                                    stringResource(R.string.hint_open),
                                    { activate(selectedItem) },
                                ),
                            )
                        }
                        contact.primaryPhone?.let { phone ->
                            add(
                                Hint(
                                    "Call",
                                    stringResource(R.string.hint_dial),
                                    { ContactIntents.dial(context, phone.number) },
                                ),
                            )
                        }
                        add(
                            Hint(
                                "*",
                                stringResource(R.string.hint_actions),
                                { callbacks.onActions(contact.id) },
                            ),
                        )
                        add(Hint("Back", stringResource(R.string.hint_back), callbacks.onBack))
                    },
                )
            }
        }
    }
}

@Composable
private fun DetailRow(item: DetailItem, focused: Boolean, onClick: () -> Unit) {
    FocusableRow(
        focused = focused,
        onClick = if (item.actionable) onClick else null,
    ) {
        when (item) {
            is DetailItem.Phone -> {
                val kind = PhoneLabels.kind(item.phone.type)
                Field(
                    label = item.phone.label?.takeIf { it.isNotBlank() }
                        ?: phoneKindLabel(kind),
                    value = item.phone.number,
                )
            }

            is DetailItem.Email -> Field(
                label = stringResource(R.string.detail_email),
                value = item.email.address,
            )

            is DetailItem.Address -> Field(
                label = stringResource(R.string.detail_address),
                value = item.text,
            )

            is DetailItem.Note -> Field(
                label = stringResource(R.string.detail_note),
                value = item.text,
                maxLines = 4,
            )

            is DetailItem.Groups -> Field(
                label = stringResource(R.string.detail_groups),
                value = item.text,
                maxLines = 2,
            )

            is DetailItem.Accounts -> Field(
                label = stringResource(R.string.detail_accounts),
                value = item.text,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun Field(label: String, value: String, maxLines: Int = 2) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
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
    viewModel: ContactsViewModel,
    navigator: Navigator,
    controller: AppController,
) {
    val state by remember(id) { viewModel.contactState(id) }
        .collectAsStateWithLifecycle(initialValue = ContactUiState.Loading)
    DetailScreen(
        state = state,
        callbacks = DetailCallbacks(
            onActions = { navigator.push(Screen.Actions(it)) },
            onBack = { navigator.pop() },
        ),
        controller = controller,
    )
}
