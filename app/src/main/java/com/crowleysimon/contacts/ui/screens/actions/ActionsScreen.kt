package com.crowleysimon.contacts.ui.screens.actions

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.contacts.R
import com.crowleysimon.contacts.data.Contact
import com.crowleysimon.contacts.ui.ContactIntents
import com.crowleysimon.contacts.ui.ContactUiState
import com.crowleysimon.contacts.ui.MutationCompletion
import com.crowleysimon.contacts.ui.ContactsViewModel
import com.crowleysimon.contacts.ui.LocalCanWriteContacts
import com.crowleysimon.contacts.ui.hasWriteContacts
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.family.ui.components.ConfirmDialog
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor

private sealed interface ActionItem {
    val key: String

    data class Favorite(val favorite: Boolean) : ActionItem {
        override val key = "favorite"
    }

    data class Dial(val number: String) : ActionItem {
        override val key = "dial"
    }

    data class Message(val number: String) : ActionItem {
        override val key = "message"
    }

    data object Edit : ActionItem {
        override val key = "edit"
    }

    data object Delete : ActionItem {
        override val key = "delete"
    }
}

private fun actionItems(contact: Contact, canWrite: Boolean): List<ActionItem> = buildList {
    if (canWrite) add(ActionItem.Favorite(contact.starred))
    contact.primaryPhone?.let {
        add(ActionItem.Dial(it.number))
        add(ActionItem.Message(it.number))
    }
    if (canWrite && !contact.readOnly) {
        add(ActionItem.Edit)
        add(ActionItem.Delete)
    }
}

@Composable
fun ActionsScreen(
    state: ContactUiState,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onEdit: (Long) -> Unit,
    onBack: () -> Unit,
    error: Boolean = false,
    resolving: Boolean = false,
    onRetry: () -> Unit = {},
    controller: AppController? = null,
    modifier: Modifier = Modifier,
) {
    val contact = (state as? ContactUiState.Loaded)?.contact
    val context = LocalContext.current
    val contextCanWrite = remember(context) { context.hasWriteContacts() }
    val canWrite = (LocalCanWriteContacts.current ?: contextCanWrite) && !resolving
    val items = remember(contact, canWrite, resolving) {
        contact?.let { actionItems(it, canWrite) } ?: emptyList()
    }
    var selected by rememberSaveable(contact?.id) { mutableIntStateOf(0) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val owner = remember { Any() }
    val latestItems by rememberUpdatedState(items)
    val latestSelected by rememberUpdatedState(selected)
    val latestContact by rememberUpdatedState(contact)

    LaunchedEffect(items.size) {
        selected = selected.coerceIn(0, maxOf(0, items.lastIndex))
    }

    LaunchedEffect(confirmDelete) {
        controller?.hardwareShortcutsEnabled = !confirmDelete
    }
    DisposableEffect(controller) {
        onDispose { controller?.hardwareShortcutsEnabled = true }
    }

    val activate: (ActionItem) -> Unit = { item ->
        when (item) {
            is ActionItem.Favorite -> contact?.let { onToggleFavorite(it.id, !item.favorite) }
            is ActionItem.Dial -> ContactIntents.dial(context, item.number)
            is ActionItem.Message -> ContactIntents.message(context, item.number)
            ActionItem.Edit -> contact?.let { onEdit(it.id) }
            ActionItem.Delete -> confirmDelete = true
        }
    }

    DisposableEffect(controller, contact?.id) {
        controller?.setKeyOverride(owner) { key ->
            when (key) {
                HardwareKey.Call -> {
                    latestItems.getOrNull(latestSelected)?.let {
                        when (it) {
                            is ActionItem.Favorite -> latestContact?.let { c ->
                                onToggleFavorite(c.id, !it.favorite)
                                true
                            } ?: false

                            is ActionItem.Dial -> {
                                ContactIntents.dial(context, it.number)
                                true
                            }

                            is ActionItem.Message -> {
                                ContactIntents.message(context, it.number)
                                true
                            }

                            ActionItem.Edit -> {
                                latestContact?.let { c -> onEdit(c.id); true } ?: false
                            }

                            ActionItem.Delete -> {
                                confirmDelete = true
                                true
                            }
                        }
                    } ?: false
                }

                HardwareKey.Star, HardwareKey.Pound -> false
            }
        }
        onDispose { controller?.clearKeyOverride(owner) }
    }

    Column(modifier = modifier.fillMaxSize().testTag("actions-screen")) {
        when (state) {
            ContactUiState.Loading -> {
                ScreenHeader(title = stringResource(R.string.title_actions))
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
            }

            ContactUiState.Missing -> {
                ScreenHeader(title = stringResource(R.string.title_actions))
                EmptyState(
                    title = stringResource(R.string.detail_not_found),
                    modifier = Modifier.weight(1f),
                )
            }

            ContactUiState.PermissionDenied, is ContactUiState.Error -> {
                ScreenHeader(title = stringResource(R.string.title_actions))
                EmptyState(
                    title = stringResource(
                        if (state == ContactUiState.PermissionDenied) {
                            R.string.permission_denied_title
                        } else {
                            R.string.list_error
                        },
                    ),
                    modifier = Modifier.weight(1f),
                )
            }

            is ContactUiState.Loaded -> {
                val loaded = contact!!
                ScreenHeader(
                    title = stringResource(R.string.title_actions),
                    subtitle = loaded.displayName.ifBlank { stringResource(R.string.contact_unnamed) },
                )
                if (resolving) {
                    Text(
                        text = stringResource(R.string.contact_resolving),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .padding(horizontal = 20.dp, vertical = 4.dp)
                            .testTag("contact-resolving"),
                    )
                }
                if (error) {
                    Text(
                        text = stringResource(R.string.action_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                DpadList(
                    items = items,
                    keyOf = { it.key },
                    selectedIndex = selected,
                    onSelectedIndexChange = { selected = it },
                    onConfirm = activate,
                    numberedItems = items.size.coerceAtMost(9),
                    modifier = Modifier.weight(1f),
                    row = { item, focused ->
                        val index = items.indexOf(item)
                        val label = actionLabel(item)
                        val shortcut = shortcutNumberFor(index)
                        FocusableRow(
                            focused = focused,
                            shortcutNumber = shortcut,
                            hideShortcutSemantics = shortcut != null,
                            onClick = { activate(item) },
                            modifier = if (shortcut != null) {
                                Modifier.numberedSemantics(index, label)
                            } else {
                                Modifier
                            },
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (item is ActionItem.Delete) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    },
                )
            }
        }
        HintBar(
            hints = buildList {
                if (resolving) {
                    add(Hint("Retry", stringResource(R.string.hint_retry), onRetry))
                }
                val selectedItem = latestItems.getOrNull(latestSelected)
                if (selectedItem != null) {
                    add(
                        Hint(
                            "OK",
                            stringResource(R.string.hint_choose),
                            { activate(selectedItem) },
                        ),
                    )
                    add(
                        Hint(
                            "Call",
                            stringResource(R.string.hint_choose),
                            { activate(selectedItem) },
                        ),
                    )
                }
            },
        )
    }

    if (confirmDelete && !resolving) {
        ConfirmDialog(
            title = stringResource(R.string.action_delete_title),
            message = contact?.let { current ->
                val localLabel = stringResource(R.string.account_this_device)
                val writable = current.rawAccounts.filter { !it.readOnly }.map { it.label ?: localLabel }.distinct()
                val affected = writable.ifEmpty { current.accountLabels }.joinToString(", ")
                val preserved = current.rawAccounts.filter { it.readOnly }.map { it.label ?: localLabel }.distinct()
                stringResource(R.string.action_delete_message, affected) +
                    if (preserved.isEmpty()) "" else stringResource(
                        R.string.action_delete_preserved,
                        preserved.joinToString(", "),
                    )
            } ?: stringResource(R.string.action_delete_title),
            confirmLabel = stringResource(R.string.action_delete_confirm),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                confirmDelete = false
                contact?.let { onDelete(it.id) }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun actionLabel(item: ActionItem): String = when (item) {
    is ActionItem.Favorite -> stringResource(
        if (item.favorite) R.string.action_unfavourite else R.string.action_favourite,
    )

    is ActionItem.Dial -> stringResource(R.string.action_call)
    is ActionItem.Message -> stringResource(R.string.action_message)
    ActionItem.Edit -> stringResource(R.string.action_edit)
    ActionItem.Delete -> stringResource(R.string.action_delete)
}

@Composable
fun ActionsRoute(
    id: Long,
    lookupKey: String? = null,
    viewModel: ContactsViewModel,
    navigator: Navigator,
    controller: AppController,
) {
    val state by remember(id, lookupKey) { viewModel.contactState(id, lookupKey) }
        .collectAsStateWithLifecycle(initialValue = ContactUiState.Loading)
    val mutation by viewModel.mutationState.collectAsStateWithLifecycle()
    val contact = (state as? ContactUiState.Loaded)?.contact
    var pendingAction by rememberSaveable { mutableStateOf<MutationCompletion?>(null) }
    val currentPendingAction by rememberUpdatedState(pendingAction)
    fun canNavigateAway(): Boolean =
        currentPendingAction == null ||
            (viewModel.mutationState.value.completion == currentPendingAction &&
                !viewModel.mutationState.value.inFlight)
    // Only an operation started on this route owns Back. In particular, a Saved
    // result left by an Editor is unrelated and must never trap Back on Actions.
    BackHandler {
        if (canNavigateAway()) navigator.pop()
    }
    LaunchedEffect(state) {
        val loaded = state as? ContactUiState.Loaded
        if (loaded != null && !loaded.restored &&
            (contact != null && (contact.id != id || contact.lookupKey != lookupKey))
        ) {
            navigator.reconcileContact(id, lookupKey, contact.id, contact.lookupKey)
        }
    }
    LaunchedEffect(mutation, pendingAction) {
        val requested = pendingAction ?: return@LaunchedEffect
        if (mutation.inFlight) return@LaunchedEffect
        pendingAction = null
        when (mutation.completion) {
            MutationCompletion.Favorite if requested == MutationCompletion.Favorite -> {
                viewModel.clearMutation()
                if ((navigator.current as? Screen.Actions)?.id == id) navigator.pop()
            }
            MutationCompletion.Deleted if requested == MutationCompletion.Deleted -> {
                val remains = mutation.contactRemains
                viewModel.clearMutation()
                if ((navigator.current as? Screen.Actions)?.id == id) {
                    if (remains) navigator.pop() else navigator.popToRoot()
                }
            }
            else -> Unit
        }
    }

    ActionsScreen(
        state = state,
        onToggleFavorite = { contactId, favorite ->
            // Synchronous acceptance identifies the route that owns this write,
            // even if an already-completed fake provider bypasses any in-flight frame.
            if (viewModel.setFavorite(contactId, favorite, contact?.lookupKey ?: lookupKey)) {
                pendingAction = MutationCompletion.Favorite
            }
        },
        onDelete = { contactId ->
            if (viewModel.delete(contactId, contact?.lookupKey ?: lookupKey)) {
                pendingAction = MutationCompletion.Deleted
            }
        },
        onEdit = { navigator.push(Screen.Edit(it, contact?.lookupKey)) },
        onBack = { if (canNavigateAway()) navigator.pop() },
        error = mutation.error,
        resolving = (state as? ContactUiState.Loaded)?.restored == true || mutation.resolving,
        onRetry = viewModel::refresh,
        controller = controller,
    )
}
