package com.crowleysimon.contacts.ui.screens.home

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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.contacts.R
import com.crowleysimon.contacts.ui.ContactsUiState
import com.crowleysimon.contacts.ui.ContactsViewModel
import com.crowleysimon.contacts.ui.LocalCanWriteContacts
import com.crowleysimon.contacts.ui.hasWriteContacts
import com.crowleysimon.contacts.ui.components.ContactRow
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader

data class HomeCallbacks(
    val onOpen: (Long) -> Unit,
    val onNew: () -> Unit,
    val onActions: (Long) -> Unit,
    val onSearch: () -> Unit,
    val onRetry: () -> Unit = {},
)

@Composable
fun HomeScreen(
    state: ContactsUiState,
    callbacks: HomeCallbacks,
    controller: AppController? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val contextCanWrite = remember(context) { context.hasWriteContacts() }
    val canWrite = LocalCanWriteContacts.current ?: contextCanWrite
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val owner = remember { Any() }
    val latestContacts by rememberUpdatedState(state.contacts)
    val latestSelected by rememberUpdatedState(selected)
    val latestCallbacks by rememberUpdatedState(callbacks)
    val latestCanWrite by rememberUpdatedState(canWrite)
    val indexById = remember(state.contacts) {
        state.contacts.mapIndexed { index, contact -> contact.id to index }.toMap()
    }

    LaunchedEffect(state.contacts.size) {
        selected = selected.coerceIn(0, maxOf(0, state.contacts.lastIndex))
    }

    DisposableEffect(controller) {
        controller?.setKeyOverride(owner) { key ->
            when (key) {
                HardwareKey.Call -> {
                    if (!latestCanWrite) return@setKeyOverride false
                    latestCallbacks.onNew()
                    true
                }

                HardwareKey.Star -> {
                    latestContacts.getOrNull(latestSelected)?.let {
                        latestCallbacks.onActions(it.id)
                        true
                    } ?: false
                }

                HardwareKey.Pound -> {
                    latestCallbacks.onSearch()
                    true
                }
            }
        }
        onDispose { controller?.clearKeyOverride(owner) }
    }

    Column(modifier = modifier.fillMaxSize().testTag("home-screen")) {
        ScreenHeader(
            title = stringResource(R.string.title_contacts),
            subtitle = stringResource(R.string.list_subtitle, state.contacts.size),
        )
        if (!canWrite) {
            Text(
                text = stringResource(R.string.permission_write_denied),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .testTag("home-write-denied"),
            )
        }
        if (state.error) {
            Text(
                text = stringResource(R.string.list_provider_error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                state.loading -> CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).testTag("list-loading"),
                )

                state.error && state.contacts.isEmpty() -> EmptyState(
                    title = stringResource(
                        if (state.permissionDenied) R.string.permission_denied_title else R.string.list_error,
                    ),
                    subtitle = stringResource(R.string.list_retry),
                    modifier = Modifier.align(Alignment.Center),
                )

                state.contacts.isEmpty() -> EmptyState(
                    title = stringResource(R.string.list_empty_title),
                    subtitle = stringResource(
                        if (canWrite) {
                            R.string.list_empty_subtitle
                        } else {
                            R.string.list_empty_subtitle_read_only
                        },
                    ),
                    modifier = Modifier.align(Alignment.Center),
                )

                else -> DpadList(
                    items = state.contacts,
                    keyOf = { it.id },
                    selectedIndex = selected,
                    onSelectedIndexChange = { selected = it },
                    onConfirm = { callbacks.onOpen(it.id) },
                    numberedItems = minOf(state.contacts.size, 9),
                    modifier = Modifier.fillMaxSize(),
                    row = { contact, focused ->
                        ContactRow(
                            contact = contact,
                            index = indexById[contact.id] ?: 0,
                            focused = focused,
                            onClick = { callbacks.onOpen(contact.id) },
                        )
                    },
                )
            }
        }
        HintBar(
            hints = buildList {
                if (state.error) add(Hint("Retry", stringResource(R.string.hint_retry), callbacks.onRetry))
                if (canWrite) {
                    add(Hint("Call", stringResource(R.string.hint_new), callbacks.onNew))
                }
                if (state.contacts.isNotEmpty()) {
                    add(
                        Hint(
                            "*",
                            stringResource(R.string.hint_actions),
                            {
                                state.contacts.getOrNull(selected)?.let { c ->
                                    callbacks.onActions(c.id)
                                }
                            },
                        ),
                    )
                }
                add(Hint("#", stringResource(R.string.hint_search), callbacks.onSearch))
            },
        )
    }
}

@Composable
fun HomeRoute(
    viewModel: ContactsViewModel,
    navigator: Navigator,
    controller: AppController,
) {
    val state by viewModel.listState.collectAsStateWithLifecycle()
    HomeScreen(
        state = state,
        callbacks = HomeCallbacks(
            onOpen = { id ->
                navigator.push(Screen.Detail(id, state.contacts.firstOrNull { it.id == id }?.lookupKey))
            },
            onNew = { navigator.push(Screen.Edit(null)) },
            onActions = { id ->
                navigator.push(Screen.Actions(id, state.contacts.firstOrNull { it.id == id }?.lookupKey))
            },
            onSearch = { navigator.push(Screen.Search) },
            onRetry = viewModel::refresh,
        ),
        controller = controller,
    )
}
