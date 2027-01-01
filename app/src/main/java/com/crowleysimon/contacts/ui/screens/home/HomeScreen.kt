package com.crowleysimon.contacts.ui.screens.home

import androidx.compose.foundation.focusable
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.contacts.R
import com.crowleysimon.contacts.ui.ContactsUiState
import com.crowleysimon.contacts.ui.ContactsViewModel
import com.crowleysimon.contacts.ui.LocalCanWriteContacts
import com.crowleysimon.contacts.ui.components.ContactRow
import com.crowleysimon.contacts.ui.hasWriteContacts
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.HomeTabs
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.components.Softkey
import com.crowleysimon.family.ui.components.SoftkeyBar
import com.crowleysimon.family.ui.icons.FamilyIcons

enum class HomeTab { Favourites, All }

data class HomeCallbacks(
    val onOpen: (Long) -> Unit,
    val onNew: () -> Unit,
    val onActions: (Long) -> Unit,
    val onSearch: () -> Unit,
    val onDigitSearch: (Char) -> Unit = {},
    val onRetry: () -> Unit = {},
)

@Composable
fun HomeScreen(
    state: ContactsUiState,
    callbacks: HomeCallbacks,
    controller: AppController? = null,
    initialTab: HomeTab = HomeTab.Favourites,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val contextCanWrite = remember(context) { context.hasWriteContacts() }
    val canWrite = LocalCanWriteContacts.current ?: contextCanWrite

    var activeTab by rememberSaveable { mutableStateOf(initialTab) }
    var selectedFavourites by rememberSaveable { mutableIntStateOf(0) }
    var selectedAll by rememberSaveable { mutableIntStateOf(0) }

    val favourites = remember(state.contacts) { state.favourites }
    val allAlphabetical = remember(state.contacts) { state.allAlphabetical }
    val visibleContacts = if (activeTab == HomeTab.Favourites) favourites else allAlphabetical
    val canRetry = !state.loading && state.error && state.contacts.isEmpty() && !state.permissionDenied
    val selected = if (activeTab == HomeTab.Favourites) selectedFavourites else selectedAll
    val setSelected: (Int) -> Unit = { value ->
        if (activeTab == HomeTab.Favourites) {
            selectedFavourites = value
        } else {
            selectedAll = value
        }
    }

    val owner = remember { Any() }
    val emptyFocus = remember { FocusRequester() }
    val latestVisible by rememberUpdatedState(visibleContacts)
    val latestSelected by rememberUpdatedState(selected)
    val latestCallbacks by rememberUpdatedState(callbacks)
    val latestCanWrite by rememberUpdatedState(canWrite)
    val latestCanRetry by rememberUpdatedState(canRetry)
    val indexById = remember(visibleContacts) {
        visibleContacts.mapIndexed { index, contact -> contact.id to index }.toMap()
    }

    val switchTab: (Int) -> Unit = { direction ->
        val count = HomeTab.entries.size
        activeTab = HomeTab.entries[(activeTab.ordinal + direction + count) % count]
    }

    LaunchedEffect(activeTab, visibleContacts.size) {
        setSelected(selected.coerceIn(0, maxOf(0, visibleContacts.lastIndex)))
    }

    LaunchedEffect(activeTab, visibleContacts.isEmpty(), state.loading, state.error) {
        if (!state.loading && !state.error && visibleContacts.isEmpty()) {
            emptyFocus.requestFocus()
        }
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
                    if (latestCanRetry) {
                        latestCallbacks.onRetry()
                        true
                    } else {
                        latestVisible.getOrNull(latestSelected)?.let {
                            latestCallbacks.onActions(it.id)
                            true
                        } ?: false
                    }
                }

                HardwareKey.Pound -> {
                    latestCallbacks.onSearch()
                    true
                }
            }
        }
        onDispose { controller?.clearKeyOverride(owner) }
    }

    // On All, digits 0–9 jump straight into pre-seeded T9 Search; on
    // Favourites, clear the handler so 1–9 reach DpadList speed-dial slots.
    DisposableEffect(controller, activeTab) {
        if (activeTab == HomeTab.All) {
            controller?.setDigitHandler(owner) { digit ->
                latestCallbacks.onDigitSearch(digit)
                true
            }
        } else {
            controller?.clearDigitHandler(owner)
        }
        onDispose { controller?.clearDigitHandler(owner) }
    }

    val subtitle = if (activeTab == HomeTab.Favourites) {
        pluralStringResource(R.plurals.favourites_subtitle, favourites.size, favourites.size)
    } else {
        pluralStringResource(R.plurals.all_contacts_subtitle, allAlphabetical.size, allAlphabetical.size)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("home-screen"),
    ) {
        ScreenHeader(
            title = stringResource(R.string.title_contacts),
            subtitle = subtitle,
        )
        HomeTabs(
            labels = listOf(
                stringResource(R.string.tab_favourites),
                stringResource(R.string.tab_all),
            ),
            selectedIndex = activeTab.ordinal,
            onSelect = { activeTab = HomeTab.entries[it] },
        )
        if (!canWrite) {
            Text(
                text = stringResource(R.string.permission_write_denied),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 11.dp, vertical = 4.dp)
                    .testTag("home-write-denied"),
            )
        }
        if (state.error && state.contacts.isNotEmpty()) {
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
                    subtitle = stringResource(
                        if (state.permissionDenied) R.string.permission_denied_body else R.string.list_retry,
                    ),
                    icon = FamilyIcons.Phone,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .focusRequester(emptyFocus)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    switchTab(-1)
                                    true
                                }

                                Key.DirectionRight -> {
                                    switchTab(1)
                                    true
                                }

                                else -> false
                            }
                        },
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
                    icon = FamilyIcons.Phone,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .focusRequester(emptyFocus)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    switchTab(-1)
                                    true
                                }

                                Key.DirectionRight -> {
                                    switchTab(1)
                                    true
                                }

                                else -> false
                            }
                        },
                )

                activeTab == HomeTab.Favourites && favourites.isEmpty() -> EmptyState(
                    title = stringResource(R.string.favourites_empty_title),
                    subtitle = stringResource(
                        if (canWrite) {
                            R.string.favourites_empty_subtitle
                        } else {
                            R.string.favourites_empty_subtitle_read_only
                        },
                    ),
                    icon = FamilyIcons.StarOutline,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .focusRequester(emptyFocus)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    switchTab(-1)
                                    true
                                }

                                Key.DirectionRight -> {
                                    switchTab(1)
                                    true
                                }

                                else -> false
                            }
                        },
                )

                else -> key(activeTab) {
                    DpadList(
                        items = visibleContacts,
                        keyOf = { "${activeTab.name}:${it.id}" },
                        selectedIndex = selected,
                        onSelectedIndexChange = setSelected,
                        onConfirm = { callbacks.onOpen(it.id) },
                        numberedItems = if (activeTab == HomeTab.Favourites) minOf(visibleContacts.size, 9) else 0,
                        onHorizontal = { direction ->
                            switchTab(direction)
                            true
                        },
                        modifier = Modifier.fillMaxSize(),
                        row = { contact, focused ->
                            ContactRow(
                                contact = contact,
                                index = indexById[contact.id] ?: 0,
                                focused = focused,
                                onClick = { callbacks.onOpen(contact.id) },
                                showShortcut = activeTab == HomeTab.Favourites,
                                showFavouriteMark = activeTab == HomeTab.All,
                            )
                        },
                    )
                }
            }
        }
        SoftkeyBar(
            left = if (canWrite) {
                Softkey("Call", stringResource(R.string.hint_new), callbacks.onNew)
            } else {
                null
            },
            center = if (canRetry) {
                Softkey("*", stringResource(R.string.hint_retry), callbacks.onRetry)
            } else if (visibleContacts.isNotEmpty()) {
                Softkey(
                    "*",
                    stringResource(R.string.hint_actions),
                    {
                        visibleContacts.getOrNull(selected)?.let { c ->
                            callbacks.onActions(c.id)
                        }
                    },
                )
            } else {
                null
            },
            right = Softkey("#", stringResource(R.string.hint_search), callbacks.onSearch),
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
            onDigitSearch = { digit ->
                viewModel.setQuery(digit.toString())
                navigator.push(Screen.Search)
            },
            onRetry = viewModel::refresh,
        ),
        controller = controller,
    )
}
