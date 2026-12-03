package com.crowleysimon.contacts.ui.screens.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.contacts.R
import com.crowleysimon.contacts.ui.ContactsUiState
import com.crowleysimon.contacts.ui.ContactsViewModel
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
)

@Composable
fun HomeScreen(
    state: ContactsUiState,
    callbacks: HomeCallbacks,
    controller: AppController? = null,
    modifier: Modifier = Modifier,
) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val owner = remember { Any() }
    val latestContacts by rememberUpdatedState(state.contacts)
    val latestSelected by rememberUpdatedState(selected)
    val latestCallbacks by rememberUpdatedState(callbacks)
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
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                state.loading -> CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).testTag("list-loading"),
                )

                state.error -> EmptyState(
                    title = stringResource(R.string.list_error),
                    subtitle = stringResource(R.string.permission_denied_body),
                    modifier = Modifier.align(Alignment.Center),
                )

                state.contacts.isEmpty() -> EmptyState(
                    title = stringResource(R.string.list_empty_title),
                    subtitle = stringResource(R.string.list_empty_subtitle),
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
            hints = if (state.contacts.isEmpty()) {
                listOf(
                    Hint("OK", stringResource(R.string.hint_new), callbacks.onNew),
                    Hint("Call", stringResource(R.string.hint_new), callbacks.onNew),
                    Hint("#", stringResource(R.string.hint_search), callbacks.onSearch),
                )
            } else {
                listOf(
                    Hint(
                        "OK",
                        stringResource(R.string.hint_open),
                        {
                            state.contacts.getOrNull(selected)?.let { c -> callbacks.onOpen(c.id) }
                        },
                    ),
                    Hint("Call", stringResource(R.string.hint_new), callbacks.onNew),
                    Hint(
                        "*",
                        stringResource(R.string.hint_actions),
                        {
                            state.contacts.getOrNull(selected)?.let { c -> callbacks.onActions(c.id) }
                        },
                    ),
                    Hint("#", stringResource(R.string.hint_search), callbacks.onSearch),
                    Hint("1–9", stringResource(R.string.hint_jump)),
                )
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
            onOpen = { navigator.push(Screen.Detail(it)) },
            onNew = { navigator.push(Screen.Edit(null)) },
            onActions = { navigator.push(Screen.Actions(it)) },
            onSearch = { navigator.push(Screen.Search) },
        ),
        controller = controller,
    )
}
